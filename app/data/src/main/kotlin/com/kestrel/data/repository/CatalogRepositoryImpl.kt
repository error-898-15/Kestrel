// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.repository

import com.kestrel.core.di.IoDispatcher
import com.kestrel.data.local.PluginDao
import com.kestrel.data.local.toDomain
import com.kestrel.data.local.toEntity
import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.MetaAddons
import com.kestrel.domain.model.MultiServerResolutionUpdate
import com.kestrel.domain.model.PluginInstallState
import com.kestrel.domain.model.PluginMetadata
import com.kestrel.domain.model.ProviderServerProgress
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.model.ResolvedLinks
import com.kestrel.domain.model.SearchContentCategory
import com.kestrel.domain.model.ServerSearchSettings
import com.kestrel.domain.model.ServerSearchTarget
import com.kestrel.domain.model.ServicePage
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.model.StreamingServiceFilter
import com.kestrel.domain.model.SubtitleTrack
import com.kestrel.domain.model.TrailerInfo
import com.kestrel.domain.provider.SourceProvider
import com.kestrel.domain.repository.CatalogRepository
import com.kestrel.domain.repository.EchoMusicItemKind
import com.kestrel.domain.repository.EchoMusicRuntimeBridge
import com.kestrel.domain.repository.PluginTestResult
import com.kestrel.domain.repository.PluginTestStage
import com.kestrel.domain.repository.PluginRuntimeLoader
import com.kestrel.domain.repository.ProviderCatalogResult
import com.kestrel.domain.repository.ProviderSearchResult
import com.kestrel.domain.repository.UniversalScraperRepository
import com.kestrel.pluginhost.metaaddons.MetaAddonConfig
import com.kestrel.pluginhost.metaaddons.MetaAddonHub
import com.kestrel.pluginhost.nuvio.CinemetaCatalogClient
import com.kestrel.pluginhost.nuvio.NuvioAdapter
import com.kestrel.pluginhost.nuvio.NuvioNiche
import com.kestrel.pluginhost.nuvio.ResolvedExternalIds
import com.kestrel.pluginhost.seanime.SeanimeDirectResolver
import com.kestrel.pluginhost.seanime.SeanimeProviderCapabilities
import com.kestrel.pluginhost.settings.ProviderSettingsStore
import com.kestrel.pluginhost.stremio.StremioAdapter
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

@Singleton
class CatalogRepositoryImpl @Inject constructor(
    private val pluginDao: PluginDao,
    private val installer: PluginInstaller,
    private val runtimeLoader: PluginRuntimeLoader,
    private val universalScraperRepository: UniversalScraperRepository,
    private val cinemetaCatalogClient: CinemetaCatalogClient,
    private val metaAddonHub: MetaAddonHub,
    private val providerSettingsStore: ProviderSettingsStore,
    private val echoMusicBridge: EchoMusicRuntimeBridge,
    private val json: Json,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : CatalogRepository {

    private data class CachedEntry<T>(
        val storedAtMs: Long,
        val value: T
    )

    private val syncMutex = Mutex()
    @Volatile
    private var syncedOnce = false

    private val detailsCache = object : LinkedHashMap<String, CachedEntry<MediaDetails>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedEntry<MediaDetails>>?): Boolean =
            size > MAX_DETAILS_CACHE
    }

    private val linksCache = object : LinkedHashMap<String, CachedEntry<ResolvedLinks>>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedEntry<ResolvedLinks>>?): Boolean =
            size > MAX_LINKS_CACHE
    }

    override val activeProviders: Flow<List<SourceProvider>> = runtimeLoader.activeProviders
    override val homeReloadRequests: Flow<Unit> = runtimeLoader.homeReloadRequests

    override suspend fun syncEnabledPlugins(force: Boolean) = withContext(ioDispatcher) {
        if (!force && syncedOnce) return@withContext
        syncMutex.withLock {
            if (!force && syncedOnce) return@withContext
            val allPlugins = pluginDao.observeAll().first().map { it.toDomain(json) }
            val activeIds = runtimeLoader.activeProviders.first().mapTo(HashSet()) { it.pluginId }
            val toLoad = mutableListOf<com.kestrel.domain.model.PluginMetadata>()
            allPlugins.forEach { plugin ->
                if (plugin.repoType != RepoType.STREMIO &&
                    (plugin.installState == PluginInstallState.INSTALLED ||
                        plugin.installState == PluginInstallState.UPDATE_AVAILABLE) &&
                    !installer.isInstalledOnDisk(plugin)
                ) {
                    runtimeLoader.unloadPlugin(plugin.id)
                    pluginDao.upsert(
                        plugin.copy(
                            localFilePath = null,
                            isEnabled = false,
                            installState = PluginInstallState.NOT_INSTALLED,
                            lastError = null
                        ).toEntity(json)
                    )
                } else if (plugin.isEnabled &&
                    (plugin.installState == PluginInstallState.INSTALLED ||
                        plugin.installState == PluginInstallState.UPDATE_AVAILABLE) &&
                    plugin.id !in activeIds
                ) {
                    toLoad.add(plugin)
                }
            }
            if (toLoad.isNotEmpty()) {
                val loadSemaphore = Semaphore(MAX_CONCURRENT_PLUGIN_LOADS)
                supervisorScope {
                    toLoad.map { plugin ->
                        async {
                            loadSemaphore.withPermit {
                                val result = runtimeLoader.loadPlugin(plugin)
                                if (result.isFailure) {
                                    pluginDao.upsert(
                                        plugin.copy(
                                            isEnabled = false,
                                            lastError = result.exceptionOrNull()?.message ?: "Runtime load failed"
                                        ).toEntity(json)
                                    )
                                }
                            }
                        }
                    }.awaitAll()
                }
            }
            universalScraperRepository.syncActiveScrapers()
            syncedOnce = true
        }
    }

    override fun fetchHomeCatalogsStream(
        providerFilterId: String?,
        page: Int
    ): Flow<ProviderCatalogResult> = channelFlow {
        syncEnabledPlugins(force = false)
        val matching = runtimeLoader.activeProviders.first()
            .filter { it.hasCatalog }
            .filter { providerFilterId == null || it.providerId == providerFilterId }

        val providers = if (providerFilterId == null) {
            val seenNuvioNiches = HashSet<NuvioNiche>()
            matching.filter { provider ->
                if (provider is NuvioAdapter && !provider.hasNativeScriptCatalog()) {
                    val niche = cinemetaCatalogClient.classifyNiche(
                        internalName = provider.providerId,
                        displayName = provider.name,
                        description = "",
                        language = provider.language,
                        supportedTypes = provider.supportedTypes
                    )
                    seenNuvioNiches.add(niche)
                } else {
                    true
                }
            }
        } else {
            matching
        }

        val semaphore = Semaphore(MAX_CONCURRENT_PROVIDERS)
        supervisorScope {
            providers.forEach { provider ->
                launch {
                    val item = semaphore.withPermit {
                        val result = withTimeoutOrNull(PROVIDER_CATALOG_TIMEOUT_MS) {
                            provider.getCatalog(page)
                        } ?: Result.failure(IllegalStateException("Provider timed out"))
                        ProviderCatalogResult(
                            providerId = provider.providerId,
                            providerName = provider.name,
                            rows = result.getOrDefault(emptyList()),
                            errorMessage = result.exceptionOrNull()?.message
                        )
                    }
                    send(item)
                }
            }
        }
    }.flowOn(ioDispatcher)

    override suspend fun fetchHomeCatalogs(
        providerFilterId: String?,
        page: Int
    ): List<ProviderCatalogResult> = fetchHomeCatalogsStream(providerFilterId, page).toList()

    override suspend fun searchAll(
        query: String,
        page: Int,
        providerFilterId: String?,
        providerFilterIds: Set<String>?
    ): List<ProviderSearchResult> = withContext(ioDispatcher) {
        if (query.isBlank()) return@withContext emptyList()
        syncEnabledPlugins(force = false)
        val allProviders = runtimeLoader.activeProviders.first()
        val effectiveIds = when {
            !providerFilterIds.isNullOrEmpty() -> providerFilterIds
            !providerFilterId.isNullOrBlank() -> setOf(providerFilterId)
            else -> null
        }
        val providers = if (effectiveIds != null) {
            allProviders.filter { it.providerId in effectiveIds || it.pluginId in effectiveIds }
        } else {
            allProviders
        }
        val semaphore = Semaphore(MAX_CONCURRENT_PROVIDERS)
        supervisorScope {
            providers.map { provider ->
                async {
                    semaphore.withPermit {
                        val result = provider.search(query.trim(), page)
                        ProviderSearchResult(
                            providerId = provider.providerId,
                            providerName = provider.name,
                            items = result.getOrDefault(emptyList()),
                            errorMessage = result.exceptionOrNull()?.message
                        )
                    }
                }
            }.awaitAll()
        }
    }

    override suspend fun loadDetails(providerId: String, url: String): Result<MediaDetails> =
        withContext(ioDispatcher) {
            val cacheKey = "$providerId|$url"
            val now = System.currentTimeMillis()
            synchronized(detailsCache) {
                detailsCache[cacheKey]?.takeIf { now - it.storedAtMs < DETAILS_CACHE_TTL_MS }?.value
            }?.let { return@withContext Result.success(it) }

            val result = if (providerId == MetaAddons.PROVIDER_ID) {
                metaAddonHub.loadVirtualDetails(url)
            } else {
                if (runtimeLoader.getProvider(providerId) == null) {
                    syncEnabledPlugins(force = true)
                }
                val provider = runtimeLoader.getProvider(providerId)
                    ?: return@withContext Result.failure(IllegalStateException("Provider unavailable"))
                provider.load(url)
            }
            result.getOrNull()?.let { loaded ->
                synchronized(detailsCache) {
                    detailsCache[cacheKey] = CachedEntry(System.currentTimeMillis(), loaded)
                }
            }
            result
        }

    override suspend fun enrichDetails(details: MediaDetails): MediaDetails =
        withContext(ioDispatcher) {
            val fromHub = try {
                metaAddonHub.enrich(details)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                details
            }
            enrichWithStremioAddons(fromHub)
        }

    override fun enrichDetailsProgressive(details: MediaDetails): Flow<MediaDetails> = flow {
        var latest = details
        metaAddonHub.enrichProgressive(details)
            .catch { }
            .collect { updated ->
                latest = updated
                emit(updated)
            }
        val withStremio = runCatching { enrichWithStremioAddons(latest) }.getOrDefault(latest)
        if (withStremio != latest) {
            emit(withStremio)
        }
    }.flowOn(ioDispatcher)

    override suspend fun heroTrailer(item: MediaSummary): TrailerInfo? =
        withContext(ioDispatcher) {
            if (item.type == MediaType.LIVE) return@withContext null
            val fromHub = try {
                metaAddonHub.heroTrailer(
                    title = item.title,
                    year = item.year,
                    isMovie = item.type == MediaType.MOVIE,
                    url = item.url
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            fromHub ?: fetchStremioTrailers(
                title = item.title,
                year = item.year,
                mediaType = item.type,
                rawUrl = item.url
            ).firstOrNull()
        }

    override suspend fun heroTrailers(item: MediaSummary): List<TrailerInfo> =
        withContext(ioDispatcher) {
            if (item.type == MediaType.LIVE) return@withContext emptyList()
            supervisorScope {
                val hubDeferred = async {
                    try {
                        metaAddonHub.heroTrailers(
                            title = item.title,
                            year = item.year,
                            isMovie = item.type == MediaType.MOVIE,
                            url = item.url,
                            mediaId = item.id,
                            mediaType = item.type
                        )
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
                val stremioDeferred = async {
                    runCatching {
                        fetchStremioTrailers(
                            title = item.title,
                            year = item.year,
                            mediaType = item.type,
                            rawUrl = item.url
                        )
                    }.getOrDefault(emptyList())
                }
                val stremioTrailers = stremioDeferred.await()
                val hubTrailers = hubDeferred.await()
                (stremioTrailers + hubTrailers).distinctBy { it.url }
            }
        }

    override suspend fun fetchServiceRows(service: StreamingServiceFilter): List<CatalogRow> =
        withContext(ioDispatcher) {
            try {
                metaAddonHub.serviceRows(service)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }

    override suspend fun fetchServicePage(service: StreamingServiceFilter, page: Int): ServicePage =
        withContext(ioDispatcher) {
            try {
                metaAddonHub.servicePage(service, page)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                ServicePage(emptyList(), hasMore = true, failed = true)
            }
        }

    override suspend fun fetchSearchDiscovery(service: StreamingServiceFilter): List<MediaSummary> =
        withContext(ioDispatcher) {
            try {
                metaAddonHub.searchDiscovery(service)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }

    override suspend fun searchSuggestions(
        query: String,
        service: StreamingServiceFilter
    ): List<MediaSummary> = withContext(ioDispatcher) {
        try {
            metaAddonHub.searchSuggestions(query, service)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    override suspend fun searchSuggestionsByCategory(
        query: String,
        category: SearchContentCategory
    ): List<MediaSummary> = withContext(ioDispatcher) {
        try {
            metaAddonHub.searchSuggestionsByCategory(query, category)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    override suspend fun discoverByGenre(
        genreId: Int,
        category: SearchContentCategory,
        page: Int
    ): ServicePage = withContext(ioDispatcher) {
        try {
            metaAddonHub.discoverByGenre(genreId, category, page)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            ServicePage(emptyList(), hasMore = true, failed = true)
        }
    }

    override suspend fun fetchGenreArtwork(
        category: SearchContentCategory
    ): Map<String, String> = withContext(ioDispatcher) {
        try {
            metaAddonHub.fetchGenreArtwork(category)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyMap()
        }
    }

    override suspend fun fetchVerifiedNewReleases(): List<MediaSummary> =
        withContext(ioDispatcher) {
            try {
                metaAddonHub.fetchVerifiedNewReleases()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }

    private fun getCachedLinks(providerId: String, dataUrl: String): ResolvedLinks? {
        val key = "$providerId|$dataUrl"
        val now = System.currentTimeMillis()
        return synchronized(linksCache) {
            linksCache[key]?.takeIf { now - it.storedAtMs < LINKS_CACHE_TTL_MS }?.value
        }
    }

    private fun putCachedLinks(providerId: String, dataUrl: String, resolved: ResolvedLinks) {
        if (resolved.streams.isEmpty() && resolved.subtitles.isEmpty()) return
        val key = "$providerId|$dataUrl"
        synchronized(linksCache) {
            linksCache[key] = CachedEntry(System.currentTimeMillis(), resolved)
        }
    }

    override suspend fun resolveLinks(providerId: String, dataUrl: String): Result<ResolvedLinks> =
        withContext(ioDispatcher) {
            getCachedLinks(providerId, dataUrl)?.let { return@withContext Result.success(it) }
            if (runtimeLoader.getProvider(providerId) == null) {
                syncEnabledPlugins(force = true)
            }
            val provider = runtimeLoader.getProvider(providerId)
                ?: return@withContext Result.failure(IllegalStateException("Provider unavailable"))
            val baseResult = provider.getLinks(dataUrl)
            val baseLinks = baseResult.getOrNull() ?: return@withContext baseResult

            // Also merge subtitles from any active Stremio subtitle addons when we have a Stremio-compatible ID.
            val extraSubs = fetchExtraStremioSubtitlesFromDataUrl(dataUrl, excludeProviderId = providerId)
            val merged = if (extraSubs.isEmpty()) {
                baseLinks
            } else {
                baseLinks.copy(subtitles = (baseLinks.subtitles + extraSubs).distinctBy { it.url })
            }
            putCachedLinks(providerId, dataUrl, merged)
            Result.success(merged)
        }

    override suspend fun resolvePlayableStream(source: StreamSource): Result<StreamSource> =
        withContext(ioDispatcher) {
            runCatching {
                val provider = runtimeLoader.getProvider(source.providerId)
                    ?: runtimeLoader.activeProviders.first().firstOrNull { it.providerId == source.providerId }
                val resolver = provider as? SeanimeDirectResolver
                if (resolver != null) {
                    resolver.resolveTorrentPlaybackUrl(source, timeoutMs = 18_000L).getOrElse { source }
                } else {
                    source
                }
            }
        }

    override fun resolveLinksMultiServer(
        target: ServerSearchTarget,
        settings: ServerSearchSettings,
        onlyOriginProvider: Boolean
    ): Flow<MultiServerResolutionUpdate> = channelFlow {
        syncEnabledPlugins(force = false)
        val allActive = runtimeLoader.activeProviders.first()
        val originProvider = allActive.firstOrNull { it.providerId == target.originProviderId }
            ?: runtimeLoader.getProvider(target.originProviderId)

        val stremioSubtitleAddons = allActive.filter { provider ->
            provider is StremioAdapter && provider.supportsSubtitles()
        }

        val explicitTargetId = target.queryOptions.targetProviderId
            ?.takeIf { it.isNotBlank() && !target.queryOptions.searchAcrossProviders }
        val explicitTargetProvider = explicitTargetId?.let { id ->
            allActive.firstOrNull { it.providerId == id } ?: runtimeLoader.getProvider(id)
        }

        val candidates = if (explicitTargetProvider != null) {
            listOf(explicitTargetProvider)
        } else if (onlyOriginProvider && originProvider != null) {
            val selected = LinkedHashMap<String, SourceProvider>()
            selected[originProvider.providerId] = originProvider
            // Always query active Stremio subtitle addons so external subtitles load for every video
            stremioSubtitleAddons.forEach { subAddon ->
                if (subAddon.providerId !in selected) {
                    selected[subAddon.providerId] = subAddon
                }
            }
            selected.values.toList()
        } else {
            val selected = LinkedHashMap<String, SourceProvider>()
            if (originProvider != null) {
                selected[originProvider.providerId] = originProvider
            }
            for (provider in allActive) {
                if (provider.providerId in selected) continue
                val isStremioSubtitleAddon = provider is StremioAdapter && provider.supportsSubtitles()
                val include = if (settings.searchAllInstalled || isStremioSubtitleAddon) {
                    true
                } else {
                    when (provider.repoType) {
                        RepoType.NUVIO -> settings.searchEveryNuvio ||
                            provider.providerId in settings.selectedNuvioIds ||
                            provider.pluginId in settings.selectedNuvioIds
                        RepoType.STREMIO -> settings.searchEveryStremio ||
                            provider.providerId in settings.selectedStremioIds ||
                            provider.pluginId in settings.selectedStremioIds
                        RepoType.CLOUDSTREAM -> settings.searchEveryCloudStream ||
                            provider.providerId in settings.selectedCloudStreamIds ||
                            provider.pluginId in settings.selectedCloudStreamIds
                        RepoType.VEGA -> settings.searchEveryVega ||
                            provider.providerId in settings.selectedVegaIds ||
                            provider.pluginId in settings.selectedVegaIds
                        RepoType.ZANGETSU -> settings.searchEveryZangetsu ||
                            provider.providerId in settings.selectedZangetsuIds ||
                            provider.pluginId in settings.selectedZangetsuIds
                        RepoType.SKYSTREAM -> settings.searchEverySkyStream ||
                            provider.providerId in settings.selectedSkyStreamIds ||
                            provider.pluginId in settings.selectedSkyStreamIds
                        RepoType.HIKARI -> settings.searchEveryHikari ||
                            provider.providerId in settings.selectedHikariIds ||
                            provider.pluginId in settings.selectedHikariIds
                        RepoType.ANYMEX, RepoType.ECHO, RepoType.SEANIME, RepoType.HOME_SERVER -> true
                        RepoType.LEGADO -> false
                    }
                }
                if (include) {
                    selected[provider.providerId] = provider
                }
            }
            selected.values.sortedWith(
                compareBy<SourceProvider>(
                    { it.providerId != target.originProviderId },
                    {
                        when (it.repoType) {
                            RepoType.NUVIO -> 0
                            RepoType.STREMIO -> 1
                            RepoType.CLOUDSTREAM -> 2
                            RepoType.HIKARI -> 3
                            RepoType.SKYSTREAM -> 4
                            RepoType.VEGA -> 5
                            RepoType.ZANGETSU -> 6
                            RepoType.ANYMEX -> 7
                            RepoType.HOME_SERVER -> 8
                            RepoType.ECHO -> 9
                            RepoType.SEANIME -> 10
                            RepoType.LEGADO -> 11
                        }
                    },
                    { it.name.lowercase(Locale.US) }
                )
            )
        }

        if (candidates.isEmpty()) {
            send(
                MultiServerResolutionUpdate(
                    providers = emptyList(),
                    allStreams = emptyList(),
                    allSubtitles = emptyList(),
                    isComplete = true,
                    completedCount = 0,
                    totalCount = 0
                )
            )
            return@channelFlow
        }

        val stateMutex = Mutex()
        val progressByProvider = LinkedHashMap<String, ProviderServerProgress>()
        candidates.forEach { p ->
            progressByProvider[p.providerId] = ProviderServerProgress(
                providerId = p.providerId,
                providerName = p.name,
                repoType = p.repoType,
                isFetching = true
            )
        }

        fun snapshot(completed: Int): MultiServerResolutionUpdate {
            val list = progressByProvider.values.toList()
            val streams = list.flatMap { it.streams }
                .distinctBy { "${it.providerId}|${it.url.ifBlank { it.id }}" }
                .sortedWith(
                    compareByDescending<StreamSource> { it.isBestRelease }
                        .thenByDescending { it.isConfirmed }
                        .thenByDescending { it.qualityScore }
                        .thenByDescending { it.seeders ?: -1 }
                        .thenBy { it.providerId != target.originProviderId }
                )
            val subs = list.flatMap { it.subtitles }.distinctBy { it.url }
            return MultiServerResolutionUpdate(
                providers = list,
                allStreams = streams,
                allSubtitles = subs,
                isComplete = completed >= candidates.size,
                completedCount = completed,
                totalCount = candidates.size
            )
        }

        send(snapshot(completed = 0))

        val needsIdResolution = candidates.any {
            it.repoType == RepoType.NUVIO || it.repoType == RepoType.STREMIO
        }
        var completedCount = 0
        val semaphore = Semaphore(MAX_CONCURRENT_SERVER_SEARCH)

        supervisorScope {
            val externalIdsDeferred = if (needsIdResolution) {
                val tmdbKey = findConfiguredTmdbKey(candidates)
                async {
                    runCatching {
                        cinemetaCatalogClient.resolveExternalIds(
                            title = target.title,
                            year = target.year,
                            mediaType = target.mediaType,
                            rawMediaUrl = target.rawMediaUrl,
                            originDataUrl = target.originDataUrl,
                            tmdbApiKey = tmdbKey
                        )
                    }.getOrDefault(ResolvedExternalIds())
                }
            } else {
                null
            }

            candidates.forEach { provider ->
                launch {
                    val timeoutSec = if (settings.sameSearchTimeForAll) {
                        settings.globalSearchTimeoutSec
                    } else {
                        settings.perExtensionTimeoutsSec[provider.providerId]
                            ?: settings.perExtensionTimeoutsSec[provider.pluginId]
                            ?: settings.globalSearchTimeoutSec
                    }
                    val timeoutMs = timeoutSec.coerceIn(5, 120) * 1000L

                    val providerNeedsExternalIds =
                        provider.repoType == RepoType.STREMIO ||
                            (provider.repoType == RepoType.NUVIO && (
                                provider.providerId != target.originProviderId ||
                                    target.originDataUrl.startsWith("tmdb:tt", ignoreCase = true)
                                ))
                    val resolvedExternalIds = if (providerNeedsExternalIds && externalIdsDeferred != null) {
                        externalIdsDeferred.await()
                    } else {
                        ResolvedExternalIds()
                    }

                    var seanimeCaps: SeanimeProviderCapabilities? = null
                    val result = semaphore.withPermit {
                        withTimeoutOrNull(timeoutMs) {
                            val seanimeResolver = provider as? SeanimeDirectResolver
                            if (provider.repoType == RepoType.SEANIME && seanimeResolver != null) {
                                val direct = seanimeResolver.resolveDirectForTarget(target, timeoutMs)
                                seanimeCaps = direct.getOrNull()?.capabilities
                                    ?: runCatching { seanimeResolver.probeCapabilities() }.getOrNull()
                                direct.map { it.links }
                            } else {
                                resolveForSingleProvider(
                                    provider = provider,
                                    target = target,
                                    externalIds = resolvedExternalIds,
                                    timeoutMs = timeoutMs
                                )
                            }
                        } ?: Result.failure(IllegalStateException("Timed out after ${timeoutSec}s"))
                    }

                    val update = stateMutex.withLock {
                        completedCount++
                        val resolved = result.getOrNull()
                        val errorMsg = result.exceptionOrNull()?.message
                        val streams = resolved?.streams.orEmpty()
                        val subs = resolved?.subtitles.orEmpty()
                        progressByProvider[provider.providerId] = ProviderServerProgress(
                            providerId = provider.providerId,
                            providerName = provider.name,
                            repoType = provider.repoType,
                            isFetching = false,
                            streams = streams,
                            subtitles = subs,
                            errorMessage = errorMsg,
                            supportsSmartSearch = seanimeCaps?.canSmartSearch ?: false,
                            smartSearchFilters = seanimeCaps?.smartSearchFilters.orEmpty(),
                            isTorrentProvider = seanimeCaps?.isTorrentProvider ?: false
                        )
                        snapshot(completedCount)
                    }
                    send(update)
                }
            }
        }
    }.flowOn(ioDispatcher)

    private suspend fun resolveForSingleProvider(
        provider: SourceProvider,
        target: ServerSearchTarget,
        externalIds: ResolvedExternalIds,
        timeoutMs: Long
    ): Result<ResolvedLinks> {
        if (provider.providerId == target.originProviderId) {
            val resolvedTmdbId = externalIds.tmdbId?.takeIf { it.isNotBlank() }
            val effectiveOriginData = if (
                provider.repoType == RepoType.NUVIO &&
                target.originDataUrl.startsWith("tmdb:tt", ignoreCase = true) &&
                resolvedTmdbId != null
            ) {
                buildNuvioDataToken(resolvedTmdbId, target)
            } else {
                target.originDataUrl
            }
            getCachedLinks(provider.providerId, effectiveOriginData)?.let {
                return Result.success(it)
            }
            return provider.getLinks(effectiveOriginData, timeoutMs).also { res ->
                res.getOrNull()?.let { putCachedLinks(provider.providerId, effectiveOriginData, it) }
            }
        }

        return when (provider.repoType) {
            RepoType.NUVIO -> {
                val idToUse = externalIds.tmdbId?.takeIf { it.isNotBlank() }
                    ?: externalIds.imdbId?.takeIf { it.isNotBlank() }
                    ?: return Result.success(ResolvedLinks())
                val token = buildNuvioDataToken(idToUse, target)
                getCachedLinks(provider.providerId, token)?.let { return Result.success(it) }
                provider.getLinks(token, timeoutMs).also { res ->
                    res.getOrNull()?.let { putCachedLinks(provider.providerId, token, it) }
                }
            }

            RepoType.STREMIO -> {
                val stremioAdapter = provider as? StremioAdapter
                if (stremioAdapter != null && !stremioAdapter.supportsStream() && !stremioAdapter.supportsSubtitles()) {
                    return Result.success(ResolvedLinks())
                }
                val stremioType = when {
                    target.mediaType == MediaType.MOVIE -> "movie"
                    target.mediaType == MediaType.ANIME && stremioAdapter?.supportsType("anime") == true -> "anime"
                    else -> "series"
                }
                val candidateIds = buildStremioCandidateIds(
                    target = target,
                    externalIds = externalIds,
                    isMovie = stremioType == "movie"
                )
                if (candidateIds.isEmpty()) return Result.success(ResolvedLinks())

                val chosenId = if (stremioAdapter != null) {
                    candidateIds.firstOrNull { id ->
                        (stremioAdapter.supportsStream() && stremioAdapter.acceptsId(id, "stream")) ||
                            (stremioAdapter.supportsSubtitles() && stremioAdapter.acceptsId(id, "subtitles"))
                    }
                } else {
                    candidateIds.firstOrNull()
                } ?: return Result.success(ResolvedLinks())

                val token = "$stremioType::$chosenId"
                getCachedLinks(provider.providerId, token)?.let { return Result.success(it) }
                provider.getLinks(token, timeoutMs).also { res ->
                    res.getOrNull()?.let { putCachedLinks(provider.providerId, token, it) }
                }
            }

            RepoType.CLOUDSTREAM,
            RepoType.VEGA,
            RepoType.ZANGETSU,
            RepoType.SKYSTREAM,
            RepoType.HIKARI,
            RepoType.ANYMEX,
            RepoType.SEANIME -> {
                val seanimeResolver = provider as? SeanimeDirectResolver
                    ?: return Result.success(ResolvedLinks())
                seanimeResolver.resolveDirectForTarget(target, timeoutMs).map { it.links }
            }

            RepoType.ECHO,
            RepoType.HOME_SERVER -> {
                val query = target.title
                    .replace(Regex("\\(\\d{4}\\)"), " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                if (query.isBlank()) return Result.success(ResolvedLinks())
                val searchResults = provider.search(query, 1).getOrDefault(emptyList())
                val bestMatch = pickBestSummaryMatch(searchResults, query, target.year, target.mediaType)
                    ?: return Result.success(ResolvedLinks())
                val loaded = loadDetails(provider.providerId, bestMatch.url).getOrNull()
                    ?: return Result.success(ResolvedLinks())
                val linkData = if (loaded.episodes.isNotEmpty()) {
                    val s = target.season ?: 1
                    val e = target.episode ?: 1
                    val matchedEp = loaded.episodes.firstOrNull { ep ->
                        (ep.season == null || ep.season == s) && ep.episodeNumber == e
                    } ?: if (target.season == null && target.episode == null) {
                        loaded.episodes.firstOrNull()
                    } else {
                        loaded.episodes.firstOrNull { ep -> ep.season == s && ep.episodeNumber == e }
                    }
                    matchedEp?.dataUrl ?: return Result.success(ResolvedLinks())
                } else {
                    if (target.mediaType != MediaType.MOVIE && (target.season != null || target.episode != null)) {
                        if (loaded.type == MediaType.MOVIE) return Result.success(ResolvedLinks())
                    }
                    loaded.playDataUrl ?: loaded.url
                }
                getCachedLinks(provider.providerId, linkData)?.let { return Result.success(it) }
                provider.getLinks(linkData, timeoutMs).also { res ->
                    res.getOrNull()?.let { putCachedLinks(provider.providerId, linkData, it) }
                }
            }

            // Legado book sources are text-only and never provide video links.
            RepoType.LEGADO -> Result.success(ResolvedLinks())
        }
    }

    /**
     * Enriches [details] using any user-installed Stremio metadata/trailer addons so installed
     * Stremio meta addons supply plots, logos, genres, directors, cast, and trailers.
     */
    private suspend fun enrichWithStremioAddons(details: MediaDetails): MediaDetails {
        val stremioAddons = runtimeLoader.activeProviders.first()
            .filterIsInstance<StremioAdapter>()
            .filter { it.providerId != details.providerId && (it.supportsMeta() || it.supportsTrailers()) }
        if (stremioAddons.isEmpty()) return details

        val externalIds = runCatching {
            cinemetaCatalogClient.resolveExternalIds(
                title = details.title,
                year = details.year,
                mediaType = details.type,
                rawMediaUrl = details.url,
                originDataUrl = details.playDataUrl,
                tmdbApiKey = findConfiguredTmdbKey(runtimeLoader.activeProviders.first())
            )
        }.getOrDefault(ResolvedExternalIds())

        val stremioType = when (details.type) {
            MediaType.MOVIE -> "movie"
            MediaType.ANIME -> "anime"
            else -> "series"
        }
        val baseIds = buildList {
            externalIds.imdbId?.takeIf { it.isNotBlank() }?.let { add(it) }
            externalIds.tmdbId?.takeIf { it.isNotBlank() }?.let { add("tmdb:$it") }
            extractPrefixedId(details.url)?.let { add(it) }
        }.distinct()
        if (baseIds.isEmpty()) return details

        val addonResults = supervisorScope {
            stremioAddons.take(4).map { addon ->
                async {
                    val effectiveType = if (stremioType == "anime" && !addon.supportsType("anime")) "series" else stremioType
                    val metaId = baseIds.firstOrNull { addon.acceptsId(it, "meta") }
                    val meta = if (metaId != null && addon.supportsMeta()) {
                        withTimeoutOrNull(6_000L) { addon.fetchMetaForId(effectiveType, metaId, 6_000L) }
                    } else {
                        null
                    }
                    val trailers = if (addon.supportsTrailers()) {
                        val trId = baseIds.firstOrNull { addon.acceptsId(it, "meta") || addon.acceptsId(it, "stream") }
                        if (trId != null) {
                            withTimeoutOrNull(5_000L) { addon.fetchTrailersForId(effectiveType, trId, 5_000L) }
                                .orEmpty()
                        } else {
                            emptyList()
                        }
                    } else {
                        emptyList()
                    }
                    meta to trailers
                }
            }.awaitAll()
        }

        var merged = details
        for ((meta, extraTrailers) in addonResults) {
            if (meta != null) {
                merged = merged.copy(
                    plot = merged.plot?.takeIf { it.isNotBlank() } ?: meta.plot,
                    posterUrl = merged.posterUrl?.takeIf { it.isNotBlank() } ?: meta.posterUrl,
                    backdropUrl = merged.backdropUrl?.takeIf { it.isNotBlank() } ?: meta.backdropUrl,
                    logoUrl = merged.logoUrl?.takeIf { it.isNotBlank() } ?: meta.logoUrl,
                    year = merged.year ?: meta.year,
                    durationMinutes = merged.durationMinutes ?: meta.durationMinutes,
                    rating = merged.rating ?: meta.rating,
                    director = merged.director?.takeIf { it.isNotBlank() } ?: meta.director,
                    tags = (merged.tags + meta.tags).distinctBy { it.lowercase(Locale.US) },
                    actors = if (merged.actors.isNotEmpty()) merged.actors else meta.actors,
                    trailers = (merged.trailers + meta.trailers).distinctBy { it.url }
                )
            }
            if (extraTrailers.isNotEmpty()) {
                merged = merged.copy(
                    trailers = (merged.trailers + extraTrailers).distinctBy { it.url }
                )
            }
        }
        return merged
    }

    private suspend fun fetchStremioTrailers(
        title: String,
        year: Int?,
        mediaType: MediaType,
        rawUrl: String
    ): List<TrailerInfo> {
        val stremioAddons = runtimeLoader.activeProviders.first()
            .filterIsInstance<StremioAdapter>()
            .filter { it.supportsTrailers() }
        if (stremioAddons.isEmpty()) return emptyList()

        val externalIds = runCatching {
            cinemetaCatalogClient.resolveExternalIds(
                title = title,
                year = year,
                mediaType = mediaType,
                rawMediaUrl = rawUrl,
                originDataUrl = rawUrl,
                tmdbApiKey = findConfiguredTmdbKey(runtimeLoader.activeProviders.first())
            )
        }.getOrDefault(ResolvedExternalIds())

        val stremioType = if (mediaType == MediaType.MOVIE) "movie" else "series"
        val ids = buildList {
            externalIds.imdbId?.takeIf { it.isNotBlank() }?.let { add(it) }
            externalIds.tmdbId?.takeIf { it.isNotBlank() }?.let { add("tmdb:$it") }
            extractPrefixedId(rawUrl)?.let { add(it) }
        }.distinct()
        if (ids.isEmpty()) return emptyList()

        return supervisorScope {
            stremioAddons.take(4).map { addon ->
                async {
                    val chosenId = ids.firstOrNull { addon.acceptsId(it, "meta") || addon.acceptsId(it, "stream") }
                        ?: return@async emptyList()
                    withTimeoutOrNull(5_000L) {
                        addon.fetchTrailersForId(stremioType, chosenId, 5_000L)
                    }.orEmpty()
                }
            }.awaitAll().flatten().distinctBy { it.url }
        }
    }

    private suspend fun fetchExtraStremioSubtitlesFromDataUrl(
        dataUrl: String,
        excludeProviderId: String
    ): List<SubtitleTrack> {
        val subAddons = runtimeLoader.activeProviders.first()
            .filterIsInstance<StremioAdapter>()
            .filter { it.providerId != excludeProviderId && it.supportsSubtitles() }
        if (subAddons.isEmpty()) return emptyList()

        val imdbMatch = Regex("""(tt\d{6,9}(?::\d+:\d+)?)""", RegexOption.IGNORE_CASE).find(dataUrl)?.groupValues?.get(1)
        val tmdbMatch = Regex("""tmdb:(?:(?:movie|tv|series):)?(\d{1,9}(?::\d+:\d+)?)""", RegexOption.IGNORE_CASE)
            .find(dataUrl)?.groupValues?.get(1)?.let { "tmdb:$it" }
        val candidateIds = listOfNotNull(imdbMatch, tmdbMatch).distinct()
        if (candidateIds.isEmpty()) return emptyList()

        val type = if (candidateIds.first().count { it == ':' } >= 2 || dataUrl.contains("series", ignoreCase = true)) {
            "series"
        } else {
            "movie"
        }

        return supervisorScope {
            subAddons.take(4).map { addon ->
                async {
                    val chosen = candidateIds.firstOrNull { addon.acceptsId(it, "subtitles") }
                        ?: return@async emptyList()
                    withTimeoutOrNull(8_000L) {
                        addon.fetchSubtitlesForId(type, chosen, 8_000L)
                    }.orEmpty()
                }
            }.awaitAll().flatten().distinctBy { it.url }
        }
    }

    private fun buildStremioCandidateIds(
        target: ServerSearchTarget,
        externalIds: ResolvedExternalIds,
        isMovie: Boolean
    ): List<String> {
        val suffix = if (!isMovie && target.season != null && target.episode != null) {
            ":${target.season}:${target.episode}"
        } else {
            ""
        }
        return buildList {
            externalIds.imdbId?.takeIf { it.isNotBlank() }?.let { add("$it$suffix") }
            externalIds.tmdbId?.takeIf { it.isNotBlank() }?.let { add("tmdb:$it$suffix") }
            extractPrefixedId(target.originDataUrl)?.let { raw ->
                add(if (raw.contains(":") && raw.count { it == ':' } >= 2) raw else "$raw$suffix")
            }
            extractPrefixedId(target.rawMediaUrl)?.let { raw ->
                add(if (raw.contains(":") && raw.count { it == ':' } >= 2) raw else "$raw$suffix")
            }
        }.distinct()
    }

    private fun extractPrefixedId(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val token = raw.substringAfter("::", raw).trim()
        return when {
            token.startsWith("kitsu:", ignoreCase = true) ||
                token.startsWith("mal:", ignoreCase = true) ||
                token.startsWith("anilist:", ignoreCase = true) -> token
            else -> null
        }
    }

    private fun buildNuvioDataToken(id: String, target: ServerSearchTarget): String {
        val mediaKind = if (target.mediaType == MediaType.MOVIE) "movie" else "tv"
        return if (mediaKind == "tv" && target.season != null && target.episode != null) {
            "tmdb:$id:$mediaKind:${target.season}:${target.episode}"
        } else {
            "tmdb:$id:$mediaKind"
        }
    }

    private fun pickBestSummaryMatch(
        results: List<MediaSummary>,
        title: String,
        year: Int?,
        mediaType: MediaType
    ): MediaSummary? {
        if (results.isEmpty()) return null
        val normTarget = normalizeTitle(title)
        if (normTarget.length < 2) return null
        val targetTokens = tokenizeTitle(title)
        val targetSeasonNum = extractTrailingSeasonOrPart(title)
        var best: MediaSummary? = null
        var bestScore = 0
        for (item in results) {
            val normItem = normalizeTitle(item.title)
            if (normItem.isBlank()) continue
            if (year != null && item.year != null && abs(year - item.year!!) > 2) continue
            val itemSeasonNum = extractTrailingSeasonOrPart(item.title)
            if (targetSeasonNum != null && itemSeasonNum != null && targetSeasonNum != itemSeasonNum) continue
            val itemTokens = tokenizeTitle(item.title)
            var score = 0
            if (normItem == normTarget) {
                score += 120
            } else if (targetTokens.isNotEmpty() && itemTokens.isNotEmpty()) {
                val intersection = targetTokens.intersect(itemTokens).size
                val union = targetTokens.union(itemTokens).size
                val jaccard = intersection.toDouble() / union.coerceAtLeast(1)
                val targetCoverage = intersection.toDouble() / targetTokens.size
                val itemCoverage = intersection.toDouble() / itemTokens.size
                when {
                    targetCoverage >= 0.99 && itemCoverage >= 0.70 -> score += 95
                    jaccard >= 0.72 -> score += (80 * jaccard).toInt()
                    (targetTokens.size >= 2 || normTarget.length >= 6) &&
                        targetCoverage >= 0.85 && itemCoverage >= 0.55 -> score += 62
                    else -> continue
                }
            } else {
                continue
            }
            if (item.type == mediaType) score += 20
            if (year != null && item.year != null) {
                val diff = abs(year - item.year!!)
                if (diff == 0) score += 40 else if (diff == 1) score += 15
            }
            if (score >= 65 && score > bestScore) {
                bestScore = score
                best = item
            }
        }
        return best
    }

    private fun tokenizeTitle(raw: String): Set<String> {
        val stopWords = setOf(
            "the", "a", "an", "of", "and", "in", "on", "to", "for", "with",
            "sub", "dub", "eng", "hindi", "dual", "audio", "hd", "4k", "1080p",
            "720p", "480p", "webrip", "webdl", "bluray", "uncensored", "full", "movie", "series"
        )
        return raw
            .lowercase(Locale.US)
            .replace(Regex("""\(\d{4}\)"""), " ")
            .replace(Regex("""\[[^\]]*]"""), " ")
            .replace(Regex("""[^a-z0-9]+"""), " ")
            .trim()
            .split(" ")
            .filter { it.length >= 2 && it !in stopWords }
            .toSet()
    }

    private fun extractTrailingSeasonOrPart(raw: String): Int? {
        val m = Regex("""\b(?:season|s|part|cour)\s*0?(\d{1,2})\b""", RegexOption.IGNORE_CASE).find(raw)
        return m?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    private fun normalizeTitle(raw: String): String = raw
        .lowercase(Locale.US)
        .replace(Regex("""\(\d{4}\)"""), "")
        .replace(Regex("""\[[^\]]*]"""), "")
        .replace(Regex("""\b(hindi|english|bengali|dual audio|sub|dub|4k|1080p|720p|480p|web-?dl|bluray)\b"""), "")
        .replace(Regex("[^a-z0-9]"), "")

    private fun findConfiguredTmdbKey(providers: List<SourceProvider>): String? {
        for (p in providers) {
            if (p.repoType == RepoType.NUVIO) {
                val values = providerSettingsStore.getValues(p.pluginId)
                val key = values["tmdbApiKey"] ?: values["tmdb_api_key"] ?: values["TMDB_API_KEY"]
                if (!key.isNullOrBlank()) return key.trim()
            }
        }
        return MetaAddonConfig.TMDB_API_KEYS.firstOrNull()
    }

    override suspend fun testPlugin(plugin: PluginMetadata): PluginTestResult = withContext(ioDispatcher) {
        val startedAt = System.currentTimeMillis()
        val stages = mutableListOf<PluginTestStage>()
        val isAlreadyInstalled = (plugin.installState == PluginInstallState.INSTALLED ||
            plugin.installState == PluginInstallState.UPDATE_AVAILABLE) &&
            installer.isInstalledOnDisk(plugin)

        var tempPlugin: PluginMetadata? = null
        var tempFile: java.io.File? = null
        try {
            // 1. Resolve or transiently load the provider (works for both installed & uninstalled!)
            var providers: List<SourceProvider> = emptyList()
            var echoMusicProviderId: String? = null

            if (isAlreadyInstalled) {
                providers = runtimeLoader.activeProviders.first().filter { it.pluginId == plugin.id }
                echoMusicProviderId = echoMusicBridge.installedMusicProviders.value
                    .firstOrNull { it.pluginId == plugin.id }?.id
                if (providers.isEmpty() && echoMusicProviderId == null) {
                    val loaded = runtimeLoader.loadPlugin(plugin).getOrNull().orEmpty()
                    providers = loaded
                    echoMusicProviderId = echoMusicBridge.installedMusicProviders.value
                        .firstOrNull { it.pluginId == plugin.id }?.id
                }
            } else {
                val probeId = "__test__:${plugin.id}"
                val probePlugin = if (plugin.repoType == RepoType.STREMIO) {
                    plugin.copy(id = probeId, installState = PluginInstallState.INSTALLED)
                } else {
                    val downloaded = withTimeoutOrNull(25_000L) {
                        installer.downloadAndVerify(
                            plugin.copy(
                                id = probeId,
                                repoId = "__test_cache__"
                            )
                        )
                    } ?: error("Download timed out while preparing test sandbox")
                    tempFile = downloaded
                    plugin.copy(
                        id = probeId,
                        localFilePath = downloaded.absolutePath,
                        installState = PluginInstallState.INSTALLED
                    )
                }
                tempPlugin = probePlugin
                val loaded = withTimeoutOrNull(20_000L) {
                    runtimeLoader.loadPlugin(probePlugin).getOrThrow()
                } ?: error("Provider failed to initialize within 20s")
                providers = loaded
                echoMusicProviderId = echoMusicBridge.installedMusicProviders.value
                    .firstOrNull { it.pluginId == probeId }?.id
            }

            // 2A. Echo Music provider diagnostic flow (Home -> Search -> Stream)
            if (echoMusicProviderId != null && providers.isEmpty()) {
                val homeRes = withTimeoutOrNull(18_000L) { echoMusicBridge.fetchHome(echoMusicProviderId) }
                val homeShelves = homeRes?.getOrNull().orEmpty()
                val homeItems = homeShelves.flatMap { it.items }
                val homeErr = homeRes?.exceptionOrNull()?.message
                stages.add(
                    PluginTestStage(
                        label = "Home",
                        passed = homeItems.isNotEmpty(),
                        detail = if (homeItems.isNotEmpty()) "${homeItems.size} items" else (homeErr ?: "Empty")
                    )
                )

                val searchRes = withTimeoutOrNull(16_000L) { echoMusicBridge.search(echoMusicProviderId, "weeknd") }
                val searchItems = searchRes?.getOrNull().orEmpty().flatMap { it.items }
                stages.add(
                    PluginTestStage(
                        label = "Search",
                        passed = searchItems.isNotEmpty(),
                        detail = if (searchItems.isNotEmpty()) "${searchItems.size} hits" else (searchRes?.exceptionOrNull()?.message ?: "Empty")
                    )
                )

                val candidateTrack = (homeItems + searchItems).firstOrNull { it.kind == EchoMusicItemKind.TRACK }
                    ?: run {
                        val coll = (homeItems + searchItems).firstOrNull {
                            it.kind == EchoMusicItemKind.ALBUM || it.kind == EchoMusicItemKind.PLAYLIST
                        }
                        if (coll != null) {
                            withTimeoutOrNull(12_000L) {
                                echoMusicBridge.loadCollection(echoMusicProviderId, coll.id, coll.kind).getOrNull()
                            }?.tracks?.firstOrNull()
                        } else null
                    }

                var streamOk = false
                if (candidateTrack != null) {
                    val streamRes = withTimeoutOrNull(15_000L) {
                        echoMusicBridge.resolveStream(echoMusicProviderId, candidateTrack.id)
                    }
                    val stream = streamRes?.getOrNull()
                    streamOk = stream != null && stream.url.isNotBlank()
                    stages.add(
                        PluginTestStage(
                            label = "Playback",
                            passed = streamOk,
                            detail = if (streamOk) "${stream!!.codec} OK" else (streamRes?.exceptionOrNull()?.message ?: "No audio URL")
                        )
                    )
                } else {
                    stages.add(PluginTestStage("Playback", false, "No test track found"))
                }

                val elapsed = System.currentTimeMillis() - startedAt
                val passed = homeItems.isNotEmpty() || searchItems.isNotEmpty() || streamOk
                val summary = stages.joinToString(" • ") { s ->
                    "${s.label}: ${if (s.passed) "✓ ${s.detail}" else "✗ ${s.detail}"}"
                } + " • ${elapsed}ms"
                return@withContext PluginTestResult(
                    pluginId = plugin.id,
                    passed = passed,
                    latencyMs = elapsed,
                    summary = summary,
                    stages = stages,
                    error = if (!passed) (homeErr ?: "Provider returned no playable items") else null
                )
            }

            // 2B. Video / Anime / Movie / Seanime / CloudStream / Nuvio / Stremio / Vega diagnostic flow
            val provider = providers.firstOrNull()
                ?: error("Provider loaded with 0 active sources")

            // Stage 1: Home / Catalog
            val catalogRes = withTimeoutOrNull(20_000L) { provider.getCatalog(1) }
            val catalogItems = catalogRes?.getOrNull().orEmpty().flatMap { it.items }
            val homePassed = catalogItems.isNotEmpty()
            stages.add(
                PluginTestStage(
                    label = "Home",
                    passed = homePassed,
                    detail = if (homePassed) "${catalogItems.size} items" else (catalogRes?.exceptionOrNull()?.message ?: "No catalog")
                )
            )

            // Fallback Search if Home is empty
            var testItem = catalogItems.firstOrNull()
            if (testItem == null) {
                for (q in listOf("one piece", "avengers", "naruto")) {
                    val sr = withTimeoutOrNull(14_000L) { provider.search(q, 1) }?.getOrNull().orEmpty()
                    if (sr.isNotEmpty()) {
                        testItem = sr.first()
                        stages.add(PluginTestStage("Search", true, "${sr.size} hits"))
                        break
                    }
                }
            }

            // Stage 2: Load Details / Episodes
            var details: MediaDetails? = null
            if (testItem != null) {
                val loadRes = withTimeoutOrNull(20_000L) { provider.load(testItem.url) }
                details = loadRes?.getOrNull()
                val epCount = details?.episodes?.size ?: 0
                val hasPlayable = !details?.playDataUrl.isNullOrBlank() || epCount > 0
                stages.add(
                    PluginTestStage(
                        label = "Details",
                        passed = details != null && hasPlayable,
                        detail = when {
                            details == null -> loadRes?.exceptionOrNull()?.message ?: "Load failed"
                            epCount > 0 -> "$epCount eps"
                            !details.playDataUrl.isNullOrBlank() -> "Movie OK"
                            else -> "0 episodes"
                        }
                    )
                )
            } else {
                stages.add(PluginTestStage("Details", false, "No item to load"))
            }

            // Stage 3: Servers / Playback Links
            val linkTarget = details?.playDataUrl ?: details?.episodes?.firstOrNull()?.dataUrl
            var streamCount = 0
            if (!linkTarget.isNullOrBlank()) {
                val linkRes = withTimeoutOrNull(22_000L) { provider.getLinks(linkTarget) }
                val resolved = linkRes?.getOrNull()
                streamCount = resolved?.streams?.size ?: 0
                stages.add(
                    PluginTestStage(
                        label = "Servers",
                        passed = streamCount > 0,
                        detail = if (streamCount > 0) "$streamCount stream(s)" else (linkRes?.exceptionOrNull()?.message ?: "0 servers")
                    )
                )
            } else {
                stages.add(PluginTestStage("Servers", false, "No episode/data URL"))
            }

            val elapsed = System.currentTimeMillis() - startedAt
            val passed = streamCount > 0 || (homePassed && details != null)
            val summary = stages.joinToString(" • ") { s ->
                "${s.label}: ${if (s.passed) "✓ ${s.detail}" else "✗ ${s.detail}"}"
            } + " • ${elapsed}ms"

            PluginTestResult(
                pluginId = plugin.id,
                passed = passed,
                latencyMs = elapsed,
                summary = summary,
                stages = stages,
                error = if (!passed) stages.firstOrNull { !it.passed }?.detail else null
            )
        } catch (t: Throwable) {
            val elapsed = System.currentTimeMillis() - startedAt
            val msg = t.message?.take(120) ?: t.javaClass.simpleName
            PluginTestResult(
                pluginId = plugin.id,
                passed = false,
                latencyMs = elapsed,
                summary = "Failed: $msg • ${elapsed}ms",
                stages = stages + PluginTestStage("Init", false, msg),
                error = msg
            )
        } finally {
            tempPlugin?.let { tp ->
                runCatching { runtimeLoader.unloadPlugin(tp.id) }
            }
            tempFile?.let { tf ->
                runCatching {
                    tf.setWritable(true)
                    tf.delete()
                }
            }
        }
    }

    companion object {
        private const val MAX_CONCURRENT_PROVIDERS = 10
        private const val MAX_CONCURRENT_SERVER_SEARCH = 6
        private const val MAX_CONCURRENT_PLUGIN_LOADS = 6
        private const val PROVIDER_CATALOG_TIMEOUT_MS = 18_000L
        private const val MAX_DETAILS_CACHE = 64
        private const val MAX_LINKS_CACHE = 48
        private const val DETAILS_CACHE_TTL_MS = 10L * 60L * 1000L
        private const val LINKS_CACHE_TTL_MS = 3L * 60L * 1000L
    }
}
