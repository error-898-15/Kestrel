// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.remote

import com.kestrel.core.di.IoDispatcher
import com.kestrel.domain.model.DiscoveredGitHubRepo
import com.kestrel.domain.model.DiscoveredProviderPreview
import com.kestrel.domain.model.RepoEcosystemCategory
import com.kestrel.domain.repository.ExtensionRepository
import com.kestrel.domain.repository.GitHubRepoBrowserRepository
import com.kestrel.domain.repository.MangaRepository
import com.kestrel.pluginhost.PluginSandbox
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Automatic GitHub Repository Discovery engine for Settings -> Browse Repository.
 * Finds both added and not-yet-added repositories across CloudStream (CS3), Nuvio, Stremio,
 * AnymeX, Legado, Vega, Zangetsu, SkyStream, Hikari, and Aniyomi/Manga directly from GitHub,
 * resolves raw manifest files, inspects providers, and supports 1-tap Add + Install.
 */
@Singleton
class GitHubRepoDiscoveryService @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val extensionRepository: ExtensionRepository,
    private val mangaRepository: MangaRepository,
    private val urlResolver: RepoUrlResolver,
    private val repoJsonParser: RepoJsonParser,
    private val aniyomiRepoParser: AniyomiRepoParser,
    private val anymeXAndLegadoParsers: AnymeXAndLegadoParsers,
    private val json: Json,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : GitHubRepoBrowserRepository {

    private var cachedResults: List<DiscoveredGitHubRepo> = emptyList()
    private var lastFetchEpochMs: Long = 0L

    override suspend fun discoverRepositories(
        ecosystem: RepoEcosystemCategory,
        query: String,
        forceRefresh: Boolean
    ): Result<List<DiscoveredGitHubRepo>> = withContext(ioDispatcher) {
        runCatching {
            val installedVideoRepos = extensionRepository.repositories.first()
            val installedMangaRepos = mangaRepository.repositories.first()
            val addedUrlToId = buildMap {
                installedVideoRepos.forEach {
                    put(normalizeUrlKey(it.url), it.id)
                    put(normalizeUrlKey(it.resolvedUrl), it.id)
                }
                installedMangaRepos.forEach {
                    put(normalizeUrlKey(it.url), it.id)
                    put(normalizeUrlKey(it.resolvedUrl), it.id)
                }
            }

            val shouldFetchRemote = forceRefresh ||
                cachedResults.isEmpty() ||
                (System.currentTimeMillis() - lastFetchEpochMs) > CACHE_TTL_MS ||
                query.isNotBlank()

            val combined = if (shouldFetchRemote) {
                val targetCategories = if (ecosystem == RepoEcosystemCategory.ALL) {
                    listOf(
                        RepoEcosystemCategory.CLOUDSTREAM,
                        RepoEcosystemCategory.NUVIO,
                        RepoEcosystemCategory.STREMIO,
                        RepoEcosystemCategory.ANYMEX,
                        RepoEcosystemCategory.LEGADO,
                        RepoEcosystemCategory.VEGA,
                        RepoEcosystemCategory.SKYSTREAM,
                        RepoEcosystemCategory.MANGA_ANIYOMI
                    )
                } else {
                    listOf(ecosystem)
                }

                val liveDiscovered = coroutineScope {
                    targetCategories.map { cat ->
                        async { searchGitHubForEcosystem(cat, query) }
                    }.awaitAll().flatten()
                }

                val merged = (CURATED_VERIFIED_REPOS + liveDiscovered)
                    .distinctBy { it.fullName.lowercase() }
                    .sortedWith(
                        compareByDescending<DiscoveredGitHubRepo> { it.isCurated }
                            .thenByDescending { it.stars }
                    )

                if (query.isBlank() && ecosystem == RepoEcosystemCategory.ALL) {
                    cachedResults = merged
                    lastFetchEpochMs = System.currentTimeMillis()
                }
                merged
            } else {
                cachedResults
            }

            combined
                .filter { repo ->
                    (ecosystem == RepoEcosystemCategory.ALL || repo.ecosystem == ecosystem) &&
                        (query.isBlank() ||
                            repo.displayName.contains(query, true) ||
                            repo.fullName.contains(query, true) ||
                            repo.description.contains(query, true) ||
                            repo.ecosystem.label.contains(query, true))
                }
                .map { repo ->
                    val matchedId = addedUrlToId[normalizeUrlKey(repo.manifestUrl)]
                        ?: addedUrlToId[normalizeUrlKey(repo.htmlUrl)]
                        ?: addedUrlToId.entries.firstOrNull { (k, _) ->
                            k.contains(repo.fullName.lowercase())
                        }?.value
                    repo.copy(isAdded = matchedId != null, addedRepoId = matchedId)
                }
        }
    }

    override suspend fun addDiscoveredRepo(repo: DiscoveredGitHubRepo): Result<String> =
        withContext(ioDispatcher) {
            runCatching {
                val manifestUrl = resolveBestManifestUrl(repo)
                if (isMangaOrNovelEcosystem(repo.ecosystem)) {
                    val added = mangaRepository.addRepository(manifestUrl).getOrThrow()
                    added.id
                } else {
                    val added = extensionRepository.addRepository(manifestUrl).getOrThrow()
                    added.id
                }
            }
        }

    override suspend fun inspectRepoProviders(
        repo: DiscoveredGitHubRepo
    ): Result<List<DiscoveredProviderPreview>> = withContext(ioDispatcher) {
        runCatching {
            val manifestUrl = resolveBestManifestUrl(repo)
            val installedVideoPlugins = extensionRepository.plugins.first()
                .associateBy { it.downloadUrl.lowercase() }
            val installedMangaExts = mangaRepository.extensions.first()
                .associateBy { it.packageName.lowercase() }

            val (resolvedUrl, bodyText) = urlResolver.fetchText(manifestUrl)

            when {
                anymeXAndLegadoParsers.isLegadoPayload(bodyText, resolvedUrl) -> {
                    val parsed = anymeXAndLegadoParsers.parseLegadoRepo(manifestUrl, resolvedUrl, bodyText)
                    parsed.extensions.map { ext ->
                        DiscoveredProviderPreview(
                            id = ext.id,
                            name = ext.name,
                            language = ext.lang,
                            version = ext.versionName,
                            description = ext.sources.firstOrNull()?.baseUrl.orEmpty(),
                            iconUrl = ext.iconUrl,
                            types = listOf("Novel", "Legado"),
                            isInstalled = installedMangaExts[ext.packageName.lowercase()]?.isEnabled == true,
                            pluginId = installedMangaExts[ext.packageName.lowercase()]?.id ?: ext.id,
                            isMangaOrNovel = true
                        )
                    }
                }
                anymeXAndLegadoParsers.isAnymeXPayload(bodyText, resolvedUrl) && isMangaOrNovelEcosystem(repo.ecosystem) -> {
                    val parsed = anymeXAndLegadoParsers.parseAnymeXMangaNovelRepo(manifestUrl, resolvedUrl, bodyText)
                    parsed.extensions.map { ext ->
                        DiscoveredProviderPreview(
                            id = ext.id,
                            name = ext.name,
                            language = ext.lang,
                            version = ext.versionName,
                            description = ext.sources.firstOrNull()?.baseUrl.orEmpty(),
                            iconUrl = ext.iconUrl,
                            types = listOf(if (ext.isNovelExtension) "Novel" else "Manga", "AnymeX"),
                            isInstalled = installedMangaExts[ext.packageName.lowercase()]?.isEnabled == true,
                            pluginId = installedMangaExts[ext.packageName.lowercase()]?.id ?: ext.id,
                            isMangaOrNovel = true
                        )
                    }
                }
                anymeXAndLegadoParsers.isAnymeXPayload(bodyText, resolvedUrl) -> {
                    val parsed = anymeXAndLegadoParsers.parseAnymeXAnimeRepo(manifestUrl, resolvedUrl, bodyText)
                    parsed.animePlugins.map { p ->
                        DiscoveredProviderPreview(
                            id = p.id,
                            name = p.displayName,
                            language = p.language,
                            version = "v${p.version}",
                            description = p.description,
                            iconUrl = p.iconUrl,
                            types = p.tvTypes,
                            isInstalled = installedVideoPlugins[p.downloadUrl.lowercase()]?.isEnabled == true,
                            pluginId = installedVideoPlugins[p.downloadUrl.lowercase()]?.id ?: p.id,
                            isMangaOrNovel = false
                        )
                    }
                }
                isMangaOrNovelEcosystem(repo.ecosystem) -> {
                    val parsed = aniyomiRepoParser.parseBytes(manifestUrl, resolvedUrl, bodyText.toByteArray())
                    parsed.extensions.map { ext ->
                        DiscoveredProviderPreview(
                            id = ext.id,
                            name = ext.name,
                            language = ext.lang,
                            version = ext.versionName,
                            description = ext.packageName,
                            iconUrl = ext.iconUrl,
                            types = listOf(ext.pluginKind.badge),
                            isInstalled = installedMangaExts[ext.packageName.lowercase()]?.isEnabled == true,
                            pluginId = installedMangaExts[ext.packageName.lowercase()]?.id ?: ext.id,
                            isMangaOrNovel = true
                        )
                    }
                }
                else -> {
                    val parsed = repoJsonParser.parseRepositoryManifest(manifestUrl, resolvedUrl, bodyText)
                    val plugins = when (parsed) {
                        is ParsedRepoPayload.CloudStream -> parsed.inlinePlugins.ifEmpty {
                            parsed.pluginListUrls.take(3).flatMap { listUrl ->
                                runCatching {
                                    val (_, listBody) = urlResolver.fetchText(listUrl)
                                    repoJsonParser.parseCloudStreamPluginsList(
                                        repoId = parsed.repo.id,
                                        listUrl = listUrl,
                                        rawJson = listBody,
                                        supportedApiVersion = PluginSandbox.SUPPORTED_CLOUDSTREAM_API_VERSION
                                    )
                                }.getOrDefault(emptyList())
                            }
                        }
                        is ParsedRepoPayload.Nuvio -> parsed.plugins
                        is ParsedRepoPayload.Stremio -> listOf(parsed.addonPlugin)
                        is ParsedRepoPayload.Vega -> parsed.plugins
                        is ParsedRepoPayload.Zangetsu -> parsed.plugins
                        is ParsedRepoPayload.SkyStream -> parsed.inlinePlugins
                        is ParsedRepoPayload.Hikari -> parsed.plugins
                        else -> emptyList()
                    }
                    plugins.map { p ->
                        val existing = installedVideoPlugins[p.downloadUrl.lowercase()]
                        DiscoveredProviderPreview(
                            id = p.id,
                            name = p.displayName,
                            language = p.language,
                            version = "v${p.version}",
                            description = p.description,
                            iconUrl = p.iconUrl,
                            types = p.tvTypes.ifEmpty { listOf(p.repoType.name) },
                            isInstalled = existing?.isEnabled == true,
                            pluginId = existing?.id ?: p.id,
                            isMangaOrNovel = false
                        )
                    }
                }
            }
        }
    }

    override suspend fun installProviderFromBrowser(
        repo: DiscoveredGitHubRepo,
        provider: DiscoveredProviderPreview
    ): Result<Unit> = withContext(ioDispatcher) {
        runCatching {
            val repoId = repo.addedRepoId ?: addDiscoveredRepo(repo).getOrThrow()
            if (provider.isMangaOrNovel || isMangaOrNovelEcosystem(repo.ecosystem)) {
                val target = mangaRepository.extensions.first().firstOrNull {
                    it.repoId == repoId && (it.id == provider.pluginId || it.name.equals(provider.name, true))
                } ?: error("Extension ${provider.name} not found after adding repo")
                mangaRepository.installExtension(target.id).getOrThrow()
            } else {
                val target = extensionRepository.plugins.first().firstOrNull {
                    it.repoId == repoId && (it.id == provider.pluginId || it.displayName.equals(provider.name, true))
                } ?: error("Provider ${provider.name} not found after adding repo")
                extensionRepository.installPlugin(target.id).getOrThrow()
                extensionRepository.setPluginEnabled(target.id, true).getOrThrow()
            }
            Unit
        }
    }

    private fun searchGitHubForEcosystem(
        ecosystem: RepoEcosystemCategory,
        userQuery: String
    ): List<DiscoveredGitHubRepo> {
        val baseTerms = when (ecosystem) {
            RepoEcosystemCategory.CLOUDSTREAM -> "cloudstream extensions OR cloudstream3 repo.json"
            RepoEcosystemCategory.NUVIO -> "nuvio providers OR nuvio scrapers manifest.json"
            RepoEcosystemCategory.STREMIO -> "stremio addon manifest.json"
            RepoEcosystemCategory.ANYMEX -> "mangayomi extensions OR anymex extensions OR sora modules"
            RepoEcosystemCategory.LEGADO -> "legado bookSource.json OR yuedu booksource"
            RepoEcosystemCategory.VEGA -> "vega providers manifest.json"
            RepoEcosystemCategory.ZANGETSU -> "zangetsu providers"
            RepoEcosystemCategory.SKYSTREAM -> "skystream plugins"
            RepoEcosystemCategory.HIKARI -> "hikari extensions"
            RepoEcosystemCategory.MANGA_ANIYOMI -> "aniyomi extensions OR tachiyomi keiyoushi extensions"
            RepoEcosystemCategory.ALL -> "cloudstream OR anymex OR legado OR nuvio"
        }
        val finalQuery = if (userQuery.isNotBlank()) "$userQuery $baseTerms" else baseTerms
        val encoded = URLEncoder.encode(finalQuery, "UTF-8")
        val url = "https://api.github.com/search/repositories?q=$encoded&sort=stars&order=desc&per_page=10"

        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Kestrel-Android-RepoBrowser/1.0")
                .get()
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val items = root["items"] as? JsonArray ?: return emptyList()
                items.mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    val fullName = obj.str("full_name") ?: return@mapNotNull null
                    val htmlUrl = obj.str("html_url") ?: return@mapNotNull null
                    val defaultBranch = obj.str("default_branch") ?: "main"
                    val owner = (obj["owner"] as? JsonObject)?.str("login") ?: fullName.substringBefore('/')
                    val topics = (obj["topics"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
                    DiscoveredGitHubRepo(
                        id = stableId("gh:$fullName"),
                        fullName = fullName,
                        displayName = obj.str("name") ?: fullName,
                        owner = owner,
                        description = obj.str("description").orEmpty(),
                        htmlUrl = htmlUrl,
                        manifestUrl = guessDefaultManifestUrl(fullName, defaultBranch, ecosystem),
                        ecosystem = ecosystem,
                        stars = obj.int("stargazers_count") ?: 0,
                        updatedAtIso = obj.str("updated_at").orEmpty(),
                        language = obj.str("language").orEmpty(),
                        topics = topics,
                        isCurated = false
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun resolveBestManifestUrl(repo: DiscoveredGitHubRepo): String {
        if (repo.isCurated) return repo.manifestUrl
        val candidates = buildList {
            add(repo.manifestUrl)
            addAll(anymeXAndLegadoParsers.candidateManifestUrlsForGitHubRepo(repo.htmlUrl))
        }.distinct()
        for (candidate in candidates.take(8)) {
            val ok = runCatching {
                val req = Request.Builder()
                    .url(candidate)
                    .header("User-Agent", RepoUrlResolver.BROWSER_USER_AGENT)
                    .head()
                    .build()
                okHttpClient.newCall(req).execute().use { it.isSuccessful }
            }.getOrDefault(false)
            if (ok) return candidate
        }
        return repo.manifestUrl
    }

    private fun guessDefaultManifestUrl(fullName: String, branch: String, ecosystem: RepoEcosystemCategory): String {
        val raw = "https://raw.githubusercontent.com/$fullName/$branch"
        return when (ecosystem) {
            RepoEcosystemCategory.CLOUDSTREAM -> "$raw/repo.json"
            RepoEcosystemCategory.NUVIO -> "$raw/manifest.json"
            RepoEcosystemCategory.STREMIO -> "$raw/manifest.json"
            RepoEcosystemCategory.ANYMEX -> "$raw/anime_index.json"
            RepoEcosystemCategory.LEGADO -> "$raw/bookSource.json"
            RepoEcosystemCategory.VEGA -> "$raw/manifest.json"
            RepoEcosystemCategory.ZANGETSU -> "$raw/index.json"
            RepoEcosystemCategory.SKYSTREAM -> "$raw/repo.json"
            RepoEcosystemCategory.HIKARI -> "$raw/repo.json"
            RepoEcosystemCategory.MANGA_ANIYOMI -> "https://raw.githubusercontent.com/$fullName/repo/index.min.json"
            RepoEcosystemCategory.ALL -> "$raw/repo.json"
        }
    }

    private fun isMangaOrNovelEcosystem(cat: RepoEcosystemCategory): Boolean =
        cat == RepoEcosystemCategory.LEGADO || cat == RepoEcosystemCategory.MANGA_ANIYOMI

    private fun normalizeUrlKey(url: String): String =
        url.trim().lowercase().removeSuffix("/")

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
    private fun stableId(seed: String): String =
        MessageDigest.getInstance("SHA-256").digest(seed.toByteArray())
            .take(12).joinToString("") { "%02x".format(it) }

    private companion object {
        const val CACHE_TTL_MS = 10 * 60 * 1000L

        val CURATED_VERIFIED_REPOS = listOf(
            DiscoveredGitHubRepo(
                id = "curated_anymex_anime",
                fullName = "kodjodevf/mangayomi-extensions",
                displayName = "AnymeX · Mangayomi Anime Repo",
                owner = "kodjodevf",
                description = "Official AnymeX / Mangayomi anime JS & Dart extension index for playback & catalogs.",
                htmlUrl = "https://github.com/kodjodevf/mangayomi-extensions",
                manifestUrl = "https://raw.githubusercontent.com/kodjodevf/mangayomi-extensions/main/anime_index.json",
                ecosystem = RepoEcosystemCategory.ANYMEX,
                stars = 620,
                isCurated = true
            ),
            DiscoveredGitHubRepo(
                id = "curated_anymex_novel",
                fullName = "kodjodevf/mangayomi-extensions#novels",
                displayName = "AnymeX · Mangayomi Novel Repo",
                owner = "kodjodevf",
                description = "AnymeX / Mangayomi light novel & web novel extension sources.",
                htmlUrl = "https://github.com/kodjodevf/mangayomi-extensions",
                manifestUrl = "https://raw.githubusercontent.com/kodjodevf/mangayomi-extensions/main/novel_index.json",
                ecosystem = RepoEcosystemCategory.ANYMEX,
                stars = 620,
                isCurated = true
            ),
            DiscoveredGitHubRepo(
                id = "curated_legado_kotahv",
                fullName = "KotaHv/legadoBookSource",
                displayName = "Legado 3.0 · Verified BookSource Repo",
                owner = "KotaHv",
                description = "Community-maintained Legado 3.0 JSON novel sources ready for instant chapter reading.",
                htmlUrl = "https://github.com/KotaHv/legadoBookSource",
                manifestUrl = "https://raw.githubusercontent.com/KotaHv/legadoBookSource/main/bookSource.json",
                ecosystem = RepoEcosystemCategory.LEGADO,
                stars = 480,
                isCurated = true
            ),
            DiscoveredGitHubRepo(
                id = "curated_legado_orokapei",
                fullName = "Orokapei/BookSource",
                displayName = "Legado · Orokapei Novel Collection",
                owner = "Orokapei",
                description = "Multi-site Legado BookSource JSON collection for web novels.",
                htmlUrl = "https://github.com/Orokapei/BookSource",
                manifestUrl = "https://raw.githubusercontent.com/Orokapei/BookSource/main/bookSource.json",
                ecosystem = RepoEcosystemCategory.LEGADO,
                stars = 310,
                isCurated = true
            ),
            DiscoveredGitHubRepo(
                id = "curated_cs3_phisher",
                fullName = "phisher98/cloudstream-extensions-phisher",
                displayName = "CloudStream · Phisher98 Repo",
                owner = "phisher98",
                description = "Large CloudStream 3 (.cs3) multi-language movie, TV, and anime extension repo.",
                htmlUrl = "https://github.com/phisher98/cloudstream-extensions-phisher",
                manifestUrl = "https://raw.githubusercontent.com/phisher98/cloudstream-extensions-phisher/builds/repo.json",
                ecosystem = RepoEcosystemCategory.CLOUDSTREAM,
                stars = 940,
                isCurated = true
            ),
            DiscoveredGitHubRepo(
                id = "curated_cs3_rowdy",
                fullName = "Rowdy-Avocado/Rowdycado-Extensions",
                displayName = "CloudStream · Rowdycado Repo",
                owner = "Rowdy-Avocado",
                description = "Popular CloudStream 3 streaming providers repository.",
                htmlUrl = "https://github.com/Rowdy-Avocado/Rowdycado-Extensions",
                manifestUrl = "https://raw.githubusercontent.com/Rowdy-Avocado/Rowdycado-Extensions/builds/repo.json",
                ecosystem = RepoEcosystemCategory.CLOUDSTREAM,
                stars = 530,
                isCurated = true
            ),
            DiscoveredGitHubRepo(
                id = "curated_nuvio_tapframe",
                fullName = "tapframe/nuvio-providers",
                displayName = "Nuvio · Official Providers",
                owner = "tapframe",
                description = "JavaScript movie & TV scrapers built for the Nuvio runtime.",
                htmlUrl = "https://github.com/tapframe/nuvio-providers",
                manifestUrl = "https://raw.githubusercontent.com/tapframe/nuvio-providers/main/manifest.json",
                ecosystem = RepoEcosystemCategory.NUVIO,
                stars = 420,
                isCurated = true
            ),
            DiscoveredGitHubRepo(
                id = "curated_stremio_cinemeta",
                fullName = "Stremio/stremio-cinemeta",
                displayName = "Stremio · Cinemeta Official Catalog",
                owner = "Stremio",
                description = "Official Stremio movie & series metadata and catalog addon.",
                htmlUrl = "https://github.com/Stremio/stremio-cinemeta",
                manifestUrl = "https://v3-cinemeta.strem.io/manifest.json",
                ecosystem = RepoEcosystemCategory.STREMIO,
                stars = 510,
                isCurated = true
            ),
            DiscoveredGitHubRepo(
                id = "curated_vega_dhr",
                fullName = "DHR-Store/vega-providers",
                displayName = "Vega · DHR Providers",
                owner = "DHR-Store",
                description = "Multi-module Vega movie, series, and regional streaming providers.",
                htmlUrl = "https://github.com/DHR-Store/vega-providers",
                manifestUrl = "https://raw.githubusercontent.com/DHR-Store/vega-providers/main/manifest.json",
                ecosystem = RepoEcosystemCategory.VEGA,
                stars = 290,
                isCurated = true
            ),
            DiscoveredGitHubRepo(
                id = "curated_keiyoushi",
                fullName = "keiyoushi/extensions",
                displayName = "Keiyoushi · Manga Extensions",
                owner = "keiyoushi",
                description = "Community Tachiyomi / Mihon / Aniyomi manga extension repository.",
                htmlUrl = "https://github.com/keiyoushi/extensions",
                manifestUrl = "https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.json",
                ecosystem = RepoEcosystemCategory.MANGA_ANIYOMI,
                stars = 3200,
                isCurated = true
            )
        )
    }
}
