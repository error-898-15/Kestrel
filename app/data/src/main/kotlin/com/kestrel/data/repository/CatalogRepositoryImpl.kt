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
import com.kestrel.domain.repository.PluginRuntimeLoader
import com.kestrel.domain.repository.UniversalScraperRepository
import com.kestrel.domain.repository.ProviderCatalogResult
import com.kestrel.domain.repository.ProviderSearchResult
import com.kestrel.pluginhost.metaaddons.MetaAddonHub
import com.kestrel.pluginhost.nuvio.CinemetaCatalogClient
import com.kestrel.pluginhost.nuvio.NuvioNiche
import com.kestrel.pluginhost.nuvio.ResolvedExternalIds
import com.kestrel.pluginhost.settings.ProviderSettingsStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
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
                if (provider.repoType == RepoType.NUVIO) {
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
            try {
                metaAddonHub.enrich(details)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                details
            }
        }

    override fun enrichDetailsProgressive(details: MediaDetails): Flow<MediaDetails> =
        metaAddonHub.enrichProgressive(details)
            .catch { }
            .flowOn(ioDispatcher)

    override suspend fun heroTrailer(item: MediaSummary): TrailerInfo? =
        withContext(ioDispatcher) {
            if (item.type == MediaType.LIVE) return@withContext null
            try {
                metaAddonHub.heroTrailer(
                    title = item.title,
                    year = item.year,
                    isMovie = item.type == MediaType.MOVIE,
                    url = item.url
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }

    override suspend fun heroTrailers(item: MediaSummary): List<TrailerInfo> =
        withContext(ioDispatcher) {
            if (item.type == MediaType.LIVE) return@withContext emptyList()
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
            } catch (e: Exception) {
                emptyList()
            }
        }

    override suspend fun fetchServiceRows(service: StreamingServiceFilter): List<CatalogRow> =
        withContext(ioDispatcher) {
            try {
                metaAddonHub.serviceRows(service)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
        }

    override suspend fun fetchServicePage(service: StreamingServiceFilter, page: Int): ServicePage =
        withContext(ioDispatcher) {
            try {
                metaAddonHub.servicePage(service, page)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                ServicePage(emptyList(), hasMore = true, failed = true)
            }
        }

    override suspend fun fetchSearchDiscovery(service: StreamingServiceFilter): List<MediaSummary> =
        withContext(ioDispatcher) {
            try {
                metaAddonHub.searchDiscovery(service)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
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
        } catch (e: Exception) {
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
        } catch (e: Exception) {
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
        } catch (e: Exception) {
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
        } catch (e: Exception) {
            emptyMap()
        }
    }

    override suspend fun fetchVerifiedNewReleases(): List<MediaSummary> =
        withContext(ioDispatcher) {
            try {
                metaAddonHub.fetchVerifiedNewReleases()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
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
        if (resolved.streams.isEmpty()) return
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
            provider.getLinks(dataUrl).also { res ->
                res.getOrNull()?.let { putCachedLinks(providerId, dataUrl, it) }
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

        val candidates = if (onlyOriginProvider && originProvider != null) {
            listOfNotNull(originProvider)
        } else {
            val selected = LinkedHashMap<String, SourceProvider>()
            if (originProvider != null) {
                selected[originProvider.providerId] = originProvider
            }
            for (provider in allActive) {
                if (provider.providerId in selected) continue
                val include = if (settings.searchAllInstalled) {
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
                        // No per-family selection exists for these yet: installed AnymeX and
                        // configured Home Server providers are always searched; Legado is novel-only.
                        RepoType.ANYMEX, RepoType.HOME_SERVER -> true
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
                            RepoType.LEGADO -> 9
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
                .distinctBy { "${it.providerId}|${it.url}" }
                .sortedWith(
                    compareByDescending<StreamSource> { it.qualityScore }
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

                    val result = semaphore.withPermit {
                        withTimeoutOrNull(timeoutMs) {
                            resolveForSingleProvider(
                                provider = provider,
                                target = target,
                                externalIds = resolvedExternalIds,
                                timeoutMs = timeoutMs
                            )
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
                            errorMessage = errorMsg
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
                val imdbId = externalIds.imdbId?.takeIf { it.isNotBlank() }
                    ?: return Result.success(ResolvedLinks())
                val stremioType = if (target.mediaType == MediaType.MOVIE) "movie" else "series"
                val stremioId = if (
                    stremioType != "movie" &&
                    target.season != null &&
                    target.episode != null
                ) {
                    "$imdbId:${target.season}:${target.episode}"
                } else {
                    imdbId
                }
                val token = "$stremioType::$stremioId"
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
                        // Never silently play Episode 1 of another season or wrong content when a specific episode was requested
                        loaded.episodes.firstOrNull { ep -> ep.season == s && ep.episodeNumber == e }
                    }
                    matchedEp?.dataUrl ?: return Result.success(ResolvedLinks())
                } else {
                    if (target.mediaType != MediaType.MOVIE && (target.season != null || target.episode != null)) {
                        // Series target matched a movie-only entry with no episodes — skip to avoid wrong content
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

    private fun buildNuvioDataToken(id: String, target: ServerSearchTarget): String {
        val mediaKind = if (target.mediaType == MediaType.MOVIE) "movie" else "tv"
        return if (mediaKind == "tv" && target.season != null && target.episode != null) {
            "tmdb:$id:$mediaKind:${target.season}:${target.episode}"
        } else {
            "tmdb:$id:$mediaKind"
        }
    }

    private fun pickBestSummaryMatch(
        results: List<com.kestrel.domain.model.MediaSummary>,
        title: String,
        year: Int?,
        mediaType: MediaType
    ): com.kestrel.domain.model.MediaSummary? {
        if (results.isEmpty()) return null
        val normTarget = normalizeTitle(title)
        if (normTarget.length < 2) return null
        val targetTokens = tokenizeTitle(title)
        val targetSeasonNum = extractTrailingSeasonOrPart(title)

        var best: com.kestrel.domain.model.MediaSummary? = null
        var bestScore = 0
        for (item in results) {
            val normItem = normalizeTitle(item.title)
            if (normItem.isBlank()) continue

            // Reject glaring year mismatches (> 2 years apart) so remakes / unrelated titles don't collide
            if (year != null && item.year != null && abs(year - item.year!!) > 2) continue

            // Reject mismatched season/part numbers (e.g. target has Season 2, candidate has Season 1 or 3)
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
                    // All meaningful words match cleanly (ignoring language/quality tags stripped by tokenizeTitle)
                    targetCoverage >= 0.99 && itemCoverage >= 0.70 -> score += 95
                    jaccard >= 0.72 -> score += (80 * jaccard).toInt()
                    // Allow strict prefix containment ONLY when target is sufficiently specific (>= 2 tokens or >= 6 chars)
                    // and the candidate does not add a completely different franchise subtitle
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
        return null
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

