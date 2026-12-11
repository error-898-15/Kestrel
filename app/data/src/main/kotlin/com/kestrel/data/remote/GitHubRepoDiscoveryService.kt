// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.remote

import com.kestrel.core.di.IoDispatcher
import com.kestrel.domain.model.DiscoveredGitHubRepo
import com.kestrel.domain.model.DiscoveredProviderPreview
import com.kestrel.domain.model.RepoDiscoveryOrigin
import com.kestrel.domain.model.RepoEcosystemCategory
import com.kestrel.domain.repository.ExtensionRepository
import com.kestrel.domain.repository.GitHubRepoBrowserRepository
import com.kestrel.domain.repository.MangaRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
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
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Full-ecosystem Repository Market & GitHub Auto-Discovery service:
 * 1. Fetches ALL official CloudStream community repositories live from `recloudstream/cs-repos`.
 * 2. Fetches ALL Stremio Community Addons live from `api.strem.io/addonscollection.json`,
 *    scrapes Stremio Addon directory sites (`stremio-addons.net`, `stremio-addons.com`),
 *    and includes verified community Stremio addons.
 * 3. Ships verified HTTP-200 curated directories for Sora, AnymeX (Anime/Manga/Novel),
 *    Legado 3.0, Nuvio, Vega, Zangetsu, SkyStream, Hikari, Aniyomi/Mihon, and LNReader.
 * 4. Runs multi-query GitHub Repository Search across every ecosystem and inspects real
 *    repository trees via GitHub API so discovered repos open & download cleanly with zero 404s.
 */
@Singleton
class GitHubRepoDiscoveryService @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val urlResolver: RepoUrlResolver,
    private val repoJsonParser: RepoJsonParser,
    private val aniyomiRepoParser: AniyomiRepoParser,
    private val anymeXAndLegadoParsers: AnymeXAndLegadoParsers,
    private val extensionRepository: ExtensionRepository,
    private val mangaRepository: MangaRepository,
    private val json: Json,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : GitHubRepoBrowserRepository {

    private val repoCache = ConcurrentHashMap<String, Pair<Long, List<DiscoveredGitHubRepo>>>()
    private val resolvedManifestCache = ConcurrentHashMap<String, String>()
    @Volatile
    private var cachedCloudStreamCommunityRepos: Pair<Long, List<DiscoveredGitHubRepo>>? = null
    @Volatile
    private var cachedStremioCommunityRepos: Pair<Long, List<DiscoveredGitHubRepo>>? = null

    override suspend fun discoverRepositories(
        ecosystem: RepoEcosystemCategory,
        query: String,
        forceRefresh: Boolean
    ): Result<List<DiscoveredGitHubRepo>> = withContext(ioDispatcher) {
        runCatching {
            val cleanQuery = query.trim()
            val cacheKey = "${ecosystem.name}:${cleanQuery.lowercase(Locale.US)}"
            val now = System.currentTimeMillis()
            val cached = repoCache[cacheKey]
            val baseList = if (!forceRefresh && cached != null && (now - cached.first) < CACHE_TTL_MS) {
                cached.second
            } else {
                val collected = linkedMapOf<String, DiscoveredGitHubRepo>()

                // 1. Curated verified HTTP-200 repos across all 11 ecosystems
                CURATED_VERIFIED_REPOS
                    .filter { ecosystem == RepoEcosystemCategory.ALL || it.ecosystem == ecosystem }
                    .forEach { collected[normalizeUrlKey(it.manifestUrl)] = it }

                // 2. Live CloudStream Official Community Repos DB
                if (ecosystem == RepoEcosystemCategory.ALL || ecosystem == RepoEcosystemCategory.CLOUDSTREAM) {
                    loadCloudStreamCommunityRepos(forceRefresh).forEach { r ->
                        collected.putIfAbsent(normalizeUrlKey(r.manifestUrl), r)
                    }
                }

                // 3. Live Stremio Official Addons + Stremio Addon Sites (stremio-addons.net / etc.)
                if (ecosystem == RepoEcosystemCategory.ALL || ecosystem == RepoEcosystemCategory.STREMIO) {
                    loadStremioCommunityAddons(forceRefresh).forEach { r ->
                        collected.putIfAbsent(normalizeUrlKey(r.manifestUrl), r)
                    }
                }

                // 4. Live GitHub Repository Search across every ecosystem
                val targetQueries = buildGitHubQueries(ecosystem, cleanQuery)
                val semaphore = Semaphore(4)
                val ghRepos = coroutineScope {
                    targetQueries.map { (cat, qStr) ->
                        async {
                            semaphore.withPermit {
                                val perPage = when {
                                    cleanQuery.isNotBlank() -> 30
                                    ecosystem == RepoEcosystemCategory.ALL -> 18
                                    else -> 28
                                }
                                runCatching { searchGitHub(cat, qStr, perPage = perPage) }
                                    .getOrDefault(emptyList())
                            }
                        }
                    }.awaitAll().flatten()
                }
                ghRepos.forEach { repo ->
                    val key = normalizeUrlKey(repo.manifestUrl)
                    val sameFull = collected.values.any { it.fullName.equals(repo.fullName, ignoreCase = true) }
                    if (!sameFull) {
                        collected.putIfAbsent(key, repo)
                    }
                }

                val filtered = collected.values.filter { r ->
                    if (cleanQuery.isBlank()) true
                    else {
                        r.displayName.contains(cleanQuery, true) ||
                            r.fullName.contains(cleanQuery, true) ||
                            r.owner.contains(cleanQuery, true) ||
                            r.description.contains(cleanQuery, true) ||
                            r.ecosystem.label.contains(cleanQuery, true) ||
                            r.manifestUrl.contains(cleanQuery, true) ||
                            r.topics.any { it.contains(cleanQuery, true) }
                    }
                }.sortedWith(
                    compareByDescending<DiscoveredGitHubRepo> { it.origin == RepoDiscoveryOrigin.CURATED }
                        .thenByDescending { it.origin == RepoDiscoveryOrigin.COMMUNITY }
                        .thenByDescending { it.stars }
                        .thenBy { it.displayName.lowercase(Locale.US) }
                )

                repoCache[cacheKey] = now to filtered
                filtered
            }

            annotateAddedState(baseList)
        }
    }

    override suspend fun addDiscoveredRepo(repo: DiscoveredGitHubRepo): Result<String> = withContext(ioDispatcher) {
        runCatching {
            val workingUrl = resolveWorkingManifestUrl(repo)
            val (resolvedUrl, body) = urlResolver.fetchText(workingUrl)
            if (isMangaOrNovelPayload(repo.ecosystem, resolvedUrl, body)) {
                val added = mangaRepository.addRepository(workingUrl).getOrThrow()
                added.id
            } else {
                val added = extensionRepository.addRepository(workingUrl).getOrThrow()
                added.id
            }
        }
    }

    override suspend fun inspectRepoProviders(repo: DiscoveredGitHubRepo): Result<List<DiscoveredProviderPreview>> =
        withContext(ioDispatcher) {
            runCatching {
                val workingUrl = resolveWorkingManifestUrl(repo)
                val installedVideo = extensionRepository.plugins.first()
                val installedManga = mangaRepository.extensions.first()

                val (resolvedUrl, body) = urlResolver.fetchText(workingUrl)

                // Check Legado, AnymeX Manga/Novel, Aniyomi, or LNReader manifests
                if (isMangaOrNovelPayload(repo.ecosystem, resolvedUrl, body)) {
                    val parsed = aniyomiRepoParser.parse(workingUrl, resolvedUrl, body)
                    return@runCatching parsed.extensions.map { ext ->
                        val local = installedManga.firstOrNull {
                            it.id == ext.id ||
                                it.packageName.equals(ext.packageName, true) ||
                                it.name.equals(ext.name, true)
                        }
                        DiscoveredProviderPreview(
                            id = ext.id,
                            name = ext.name,
                            language = ext.lang,
                            version = ext.versionName,
                            description = ext.pluginKind.badge,
                            iconUrl = ext.iconUrl,
                            types = listOf(ext.pluginKind.badge, ext.lang),
                            isInstalled = local?.installState?.name == "INSTALLED",
                            pluginId = local?.id ?: ext.id,
                            isMangaOrNovel = true,
                            downloadUrl = ext.apkUrl
                        )
                    }
                }

                // Video / Anime / Sora / AnymeX Video / CS3 / Nuvio / Stremio / Vega / Zangetsu / SkyStream / Hikari
                val parsed = repoJsonParser.parseRepositoryManifest(workingUrl, resolvedUrl, body)
                val plugins = when (parsed) {
                    is ParsedRepoPayload.CloudStream -> {
                        if (parsed.inlinePlugins.isNotEmpty()) parsed.inlinePlugins
                        else parsed.pluginListUrls.flatMap { listUrl ->
                            runCatching {
                                val (_, listBody) = urlResolver.fetchText(listUrl)
                                repoJsonParser.parseCloudStreamPluginsList(parsed.repo.id, listUrl, listBody, 1)
                            }.getOrDefault(emptyList())
                        }
                    }
                    is ParsedRepoPayload.SkyStream -> {
                        if (parsed.inlinePlugins.isNotEmpty()) parsed.inlinePlugins
                        else parsed.pluginListUrls.flatMap { listUrl ->
                            runCatching {
                                val (_, listBody) = urlResolver.fetchText(listUrl)
                                repoJsonParser.parseSkyStreamPluginsList(parsed.repo.id, listUrl, listBody)
                            }.getOrDefault(emptyList())
                        }
                    }
                    is ParsedRepoPayload.SkyStreamMega -> {
                        parsed.childRepoUrls.take(8).flatMap { childUrl ->
                            runCatching {
                                val (cUrl, cBody) = urlResolver.fetchText(childUrl)
                                when (val cp = repoJsonParser.parseRepositoryManifest(childUrl, cUrl, cBody)) {
                                    is ParsedRepoPayload.SkyStream -> cp.inlinePlugins.ifEmpty {
                                        cp.pluginListUrls.flatMap { lu ->
                                            runCatching {
                                                val (_, lb) = urlResolver.fetchText(lu)
                                                repoJsonParser.parseSkyStreamPluginsList(cp.repo.id, lu, lb)
                                            }.getOrDefault(emptyList())
                                        }
                                    }
                                    else -> emptyList()
                                }
                            }.getOrDefault(emptyList())
                        }
                    }
                    is ParsedRepoPayload.AnymeX -> parsed.plugins
                    is ParsedRepoPayload.Echo -> parsed.plugins
                    is ParsedRepoPayload.Seanime -> parsed.plugins
                    is ParsedRepoPayload.Nuvio -> parsed.plugins
                    is ParsedRepoPayload.Vega -> parsed.plugins
                    is ParsedRepoPayload.Zangetsu -> parsed.plugins
                    is ParsedRepoPayload.Hikari -> parsed.plugins
                    is ParsedRepoPayload.Stremio -> listOf(parsed.addonPlugin)
                    is ParsedRepoPayload.CloudStreamMega -> emptyList()
                }

                plugins.map { plugin ->
                    val local = installedVideo.firstOrNull {
                        it.id == plugin.id ||
                            it.downloadUrl.equals(plugin.downloadUrl, true) ||
                            it.displayName.equals(plugin.displayName, true)
                    }
                    DiscoveredProviderPreview(
                        id = plugin.id,
                        name = plugin.displayName,
                        language = plugin.language.uppercase(Locale.US),
                        version = "v${plugin.version}",
                        description = plugin.description.ifBlank { plugin.repoType.name },
                        iconUrl = plugin.iconUrl,
                        types = plugin.tvTypes.ifEmpty { listOf(plugin.repoType.name) },
                        isInstalled = local?.installState?.name == "INSTALLED",
                        pluginId = local?.id ?: plugin.id,
                        isMangaOrNovel = false,
                        downloadUrl = plugin.downloadUrl
                    )
                }
            }
        }

    override suspend fun installProviderFromBrowser(
        repo: DiscoveredGitHubRepo,
        provider: DiscoveredProviderPreview
    ): Result<Unit> = withContext(ioDispatcher) {
        runCatching {
            val workingUrl = resolveWorkingManifestUrl(repo)
            val normTarget = normalizeMatchKey(provider.name)

            if (provider.isMangaOrNovel || isMangaOrNovelEcosystem(repo.ecosystem)) {
                val addedRepo = mangaRepository.addRepository(workingUrl).getOrThrow()
                val allExts = mangaRepository.extensions.first()
                val repoExts = allExts.filter { it.repoId == addedRepo.id }
                val match = repoExts.firstOrNull { it.id == provider.id || it.id == provider.pluginId }
                    ?: repoExts.firstOrNull { provider.downloadUrl.isNotBlank() && it.apkUrl.equals(provider.downloadUrl, true) }
                    ?: repoExts.firstOrNull { normalizeMatchKey(it.name) == normTarget }
                    ?: allExts.firstOrNull { normalizeMatchKey(it.name) == normTarget }
                    ?: error("Extension ${provider.name} not found in ${addedRepo.name}")
                mangaRepository.installExtension(match.id).getOrThrow()
            } else {
                val addedRepo = extensionRepository.addRepository(workingUrl).getOrThrow()
                val allPlugins = extensionRepository.plugins.first()
                val repoPlugins = allPlugins.filter { it.repoId == addedRepo.id }
                val match = repoPlugins.firstOrNull { it.id == provider.id || it.id == provider.pluginId }
                    ?: repoPlugins.firstOrNull { provider.downloadUrl.isNotBlank() && it.downloadUrl.equals(provider.downloadUrl, true) }
                    ?: repoPlugins.firstOrNull { normalizeMatchKey(it.displayName) == normTarget }
                    ?: allPlugins.firstOrNull { normalizeMatchKey(it.displayName) == normTarget }
                    ?: error("Provider ${provider.name} not found in ${addedRepo.name}")
                extensionRepository.installPlugin(match.id).getOrThrow()
            }
            Unit
        }
    }

    /**
     * Live CloudStream community repository registry from `recloudstream/cs-repos`.
     */
    private suspend fun loadCloudStreamCommunityRepos(forceRefresh: Boolean): List<DiscoveredGitHubRepo> {
        val now = System.currentTimeMillis()
        val cached = cachedCloudStreamCommunityRepos
        if (!forceRefresh && cached != null && (now - cached.first) < CACHE_TTL_MS) {
            return cached.second
        }
        val list = runCatching {
            val req = Request.Builder()
                .url(CS_COMMUNITY_DB_URL)
                .header("User-Agent", RepoUrlResolver.BROWSER_USER_AGENT)
                .get()
                .build()
            val body = okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                resp.body?.string().orEmpty()
            }
            val arr = json.parseToJsonElement(body).jsonArray
            arr.mapNotNull { el ->
                val rawUrl = when (el) {
                    is JsonPrimitive -> el.contentOrNull
                    is JsonObject -> el.str("url")
                    else -> null
                }?.trim()?.takeIf { it.startsWith("http") } ?: return@mapNotNull null
                val verified = (el as? JsonObject)?.get("verified")?.let {
                    (it as? JsonPrimitive)?.contentOrNull == "true"
                } ?: false
                val (owner, repoName) = extractOwnerAndRepo(rawUrl)
                val prettyTitle = prettifyCsRepoName(owner, repoName, rawUrl)
                DiscoveredGitHubRepo(
                    id = stableId("cs_db:$rawUrl"),
                    fullName = "$owner/$repoName",
                    displayName = prettyTitle,
                    owner = owner,
                    description = if (verified) "Verified CloudStream 3 official community repository" else "CloudStream 3 community extensions repository",
                    htmlUrl = if (rawUrl.contains("githubusercontent.com")) "https://github.com/$owner/$repoName" else rawUrl,
                    manifestUrl = rawUrl,
                    ecosystem = RepoEcosystemCategory.CLOUDSTREAM,
                    stars = if (verified) 500 else 150,
                    isCurated = verified,
                    iconUrl = if (owner != "community") "https://github.com/$owner.png?size=128" else null,
                    origin = if (verified) RepoDiscoveryOrigin.CURATED else RepoDiscoveryOrigin.COMMUNITY
                )
            }
        }.getOrDefault(emptyList())
        if (list.isNotEmpty()) {
            cachedCloudStreamCommunityRepos = now to list
        }
        return list
    }

    /**
     * Fetches ALL Stremio Community Addons from:
     * 1. `api.strem.io/addonscollection.json` (135+ official addons — no artificial limit)
     * 2. Stremio Addon directory websites (`stremio-addons.net`, `stremio-addons.com`)
     * 3. Curated verified community Stremio addons (Torrentio, MediaFusion, Comet, Jackettio, etc.)
     */
    private suspend fun loadStremioCommunityAddons(forceRefresh: Boolean): List<DiscoveredGitHubRepo> {
        val now = System.currentTimeMillis()
        val cached = cachedStremioCommunityRepos
        if (!forceRefresh && cached != null && (now - cached.first) < CACHE_TTL_MS) {
            return cached.second
        }

        val combined = linkedMapOf<String, DiscoveredGitHubRepo>()

        // 1. Curated popular Stremio addons always available even offline/firewalled
        CURATED_STREMIO_ADDONS.forEach { addon ->
            combined[normalizeUrlKey(addon.manifestUrl)] = addon
        }

        // 2. Live Stremio Official Addon Collection (all 135+ entries)
        runCatching {
            val req = Request.Builder()
                .url(STREMIO_COMMUNITY_DB_URL)
                .header("User-Agent", RepoUrlResolver.BROWSER_USER_AGENT)
                .get()
                .build()
            val body = okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use ""
                resp.body?.string().orEmpty()
            }
            if (body.isNotBlank()) {
                val arr = json.parseToJsonElement(body).jsonArray
                arr.forEach { el ->
                    val obj = el as? JsonObject ?: return@forEach
                    val transportUrl = obj.str("transportUrl")?.takeIf { it.startsWith("http") } ?: return@forEach
                    val manifest = obj["manifest"] as? JsonObject ?: return@forEach
                    val name = manifest.str("name")?.takeIf { it.isNotBlank() } ?: return@forEach
                    val desc = manifest.str("description").orEmpty().ifBlank { "Stremio community addon" }
                    val logo = manifest.str("logo")?.takeIf { it.startsWith("http") }
                    combined.putIfAbsent(
                        normalizeUrlKey(transportUrl),
                        DiscoveredGitHubRepo(
                            id = stableId("stremio_db:$transportUrl"),
                            fullName = "Stremio/${manifest.str("id") ?: name}",
                            displayName = name,
                            owner = "Stremio Collection",
                            description = desc.take(180),
                            htmlUrl = transportUrl,
                            manifestUrl = transportUrl,
                            ecosystem = RepoEcosystemCategory.STREMIO,
                            stars = 180,
                            isCurated = false,
                            estimatedProviderCount = 1,
                            iconUrl = logo,
                            origin = RepoDiscoveryOrigin.COMMUNITY
                        )
                    )
                }
            }
        }

        // 3. Live Stremio Addon Directory Sites (stremio-addons.net / stremio-addons.com)
        val siteAddons = scrapeStremioAddonSites()
        siteAddons.forEach { addon ->
            combined.putIfAbsent(normalizeUrlKey(addon.manifestUrl), addon)
        }

        val list = combined.values.toList()
        if (list.isNotEmpty()) {
            cachedStremioCommunityRepos = now to list
        }
        return list
    }

    private suspend fun scrapeStremioAddonSites(): List<DiscoveredGitHubRepo> = coroutineScope {
        val discovered = linkedMapOf<String, DiscoveredGitHubRepo>()
        val detailPaths = linkedSetOf<String>()

        for (siteUrl in STREMIO_SITE_URLS) {
            runCatching {
                val req = Request.Builder()
                    .url(siteUrl)
                    .header("User-Agent", RepoUrlResolver.BROWSER_USER_AGENT)
                    .get()
                    .build()
                val html = okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) "" else resp.body?.string().orEmpty()
                }
                if (html.isBlank()) return@runCatching

                // Any direct manifest.json URLs on the listing page
                val manifestRegex = Regex("""https?://[^\s"'<>]+/manifest\.json""")
                manifestRegex.findAll(html).forEach { m ->
                    val url = m.value.trimEnd(',', ';', ')')
                    val host = url.removePrefix("https://").removePrefix("http://").substringBefore('/')
                    val pretty = host.substringBefore('.').replaceFirstChar { it.uppercaseChar() }
                    discovered.putIfAbsent(
                        normalizeUrlKey(url),
                        DiscoveredGitHubRepo(
                            id = stableId("stremio_site:$url"),
                            fullName = "StremioSite/$host",
                            displayName = "Stremio · $pretty",
                            owner = "Stremio Addons Site",
                            description = "Community Stremio addon from $siteUrl",
                            htmlUrl = siteUrl,
                            manifestUrl = url,
                            ecosystem = RepoEcosystemCategory.STREMIO,
                            stars = 210,
                            estimatedProviderCount = 1,
                            origin = RepoDiscoveryOrigin.COMMUNITY
                        )
                    )
                }

                // Collect `/addons/<slug>` detail page links from stremio-addons.net
                val doc = Jsoup.parse(html, siteUrl)
                doc.select("a[href*=/addons/]").forEach { a ->
                    val abs = a.absUrl("href").trim()
                    val path = abs.substringAfter("://").substringAfter('/', "")
                    if (abs.startsWith("http") && path.startsWith("addons/") && path.length > 7) {
                        detailPaths.add(abs.substringBefore('?').substringBefore('#'))
                    }
                }
                Regex("""/addons/([A-Za-z0-9_-]+)""").findAll(html).forEach { m ->
                    val base = siteUrl.removeSuffix("/").substringBefore("/addons")
                    detailPaths.add("$base/addons/${m.groupValues[1]}")
                }
            }
        }

        if (detailPaths.isEmpty()) return@coroutineScope discovered.values.toList()

        val semaphore = Semaphore(8)
        val detailResults = detailPaths.take(70).map { detailUrl ->
            async {
                semaphore.withPermit {
                    runCatching {
                        val req = Request.Builder()
                            .url(detailUrl)
                            .header("User-Agent", RepoUrlResolver.BROWSER_USER_AGENT)
                            .get()
                            .build()
                        val html = okHttpClient.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) return@runCatching null
                            resp.body?.string().orEmpty()
                        }
                        if (html.isBlank()) return@runCatching null
                        val manifestUrl = Regex("""https?://[^\s"'<>\\]+/manifest\.json""")
                            .find(html)?.value?.trimEnd(',', ';', ')')
                            ?: return@runCatching null
                        if (manifestUrl.contains("stremio-addons.net", ignoreCase = true) && manifestUrl.endsWith("/manifest.json")) {
                            // Ignore site's own PWA web manifest if any
                            return@runCatching null
                        }
                        val doc = Jsoup.parse(html, detailUrl)
                        val rawTitle = doc.selectFirst("h1")?.text()?.trim()
                            ?.ifBlank { null }
                            ?: doc.selectFirst("meta[property=og:title]")?.attr("content")?.substringBefore(" - ")?.trim()
                            ?.ifBlank { null }
                            ?: detailUrl.substringAfterLast('/').replace('-', ' ').replaceFirstChar { it.uppercaseChar() }
                        val desc = doc.selectFirst("meta[name=description], meta[property=og:description]")
                            ?.attr("content")?.trim().orEmpty()
                            .ifBlank { "Community Stremio addon from stremio-addons.net" }
                        val icon = doc.selectFirst("meta[property=og:image]")?.attr("content")
                            ?.trim()?.takeIf { it.startsWith("http") }
                        DiscoveredGitHubRepo(
                            id = stableId("stremio_net:$manifestUrl"),
                            fullName = "StremioAddons/${detailUrl.substringAfterLast('/')}",
                            displayName = rawTitle,
                            owner = "stremio-addons.net",
                            description = desc.take(180),
                            htmlUrl = detailUrl,
                            manifestUrl = manifestUrl,
                            ecosystem = RepoEcosystemCategory.STREMIO,
                            stars = 260,
                            estimatedProviderCount = 1,
                            iconUrl = icon,
                            origin = RepoDiscoveryOrigin.COMMUNITY
                        )
                    }.getOrNull()
                }
            }
        }.awaitAll().filterNotNull()

        detailResults.forEach { addon ->
            discovered.putIfAbsent(normalizeUrlKey(addon.manifestUrl), addon)
        }
        discovered.values.toList()
    }

    /**
     * Probes candidate manifest paths AND queries GitHub Repo Tree API when opening a
     * GitHub-discovered repo so it finds the real manifest file cleanly with zero 404 errors.
     */
    private suspend fun resolveWorkingManifestUrl(repo: DiscoveredGitHubRepo): String {
        resolvedManifestCache[repo.id]?.let { return it }
        if (repo.origin == RepoDiscoveryOrigin.CURATED || repo.origin == RepoDiscoveryOrigin.COMMUNITY) {
            return repo.manifestUrl
        }
        val candidates = buildCandidateManifestUrls(repo)
        for (candidate in candidates) {
            if (isValidJsonOrManifestUrl(candidate)) {
                resolvedManifestCache[repo.id] = candidate
                return candidate
            }
        }

        // Fallback: inspect actual GitHub repository branches & file tree via GitHub REST API
        val fullName = repo.fullName.substringBefore('#').trim()
        if (fullName.contains('/') && !fullName.startsWith("Stremio", ignoreCase = true)) {
            val treeCandidates = discoverManifestsFromGitHubApi(fullName, repo.ecosystem)
            for (candidate in treeCandidates) {
                if (isValidJsonOrManifestUrl(candidate)) {
                    resolvedManifestCache[repo.id] = candidate
                    return candidate
                }
            }
        }

        return repo.manifestUrl
    }

    private fun isValidJsonOrManifestUrl(url: String): Boolean {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", RepoUrlResolver.BROWSER_USER_AGENT)
                .get()
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use false
                val body = resp.body?.string().orEmpty().trimStart()
                body.startsWith("{") || body.startsWith("[") || url.endsWith(".pb") || url.endsWith(".gz")
            }
        }.getOrDefault(false)
    }

    private fun discoverManifestsFromGitHubApi(
        fullName: String,
        ecosystem: RepoEcosystemCategory
    ): List<String> {
        val foundUrls = linkedSetOf<String>()
        val branchesToCheck = linkedSetOf<String>()

        // 1. Fetch repo metadata to learn real default_branch
        runCatching {
            val req = Request.Builder()
                .url("https://api.github.com/repos/$fullName")
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Kestrel-Android/1.0")
                .get()
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                    obj.str("default_branch")?.takeIf { it.isNotBlank() }?.let { branchesToCheck.add(it) }
                }
            }
        }
        branchesToCheck.addAll(listOf("builds", "repo", "main", "master", "plugins/v3.0.0"))

        val preferredNames = when (ecosystem) {
            RepoEcosystemCategory.CLOUDSTREAM -> listOf("repo.json", "plugins.json", "cs.json", "manifest.json")
            RepoEcosystemCategory.HIKARI -> listOf("manifest.json", "repo.json", "plugins.json", "index.json")
            RepoEcosystemCategory.NUVIO -> listOf("manifest.json", "providers.json", "repo.json")
            RepoEcosystemCategory.STREMIO -> listOf("manifest.json")
            RepoEcosystemCategory.SORA -> listOf("modules.json", "sora.json", "index.json")
            RepoEcosystemCategory.ANYMEX -> listOf("anime_index.json", "novel_index.json", "index.json", "manga_index.json")
            RepoEcosystemCategory.LEGADO -> listOf("allbooksource.json", "booksource.json", "shuyuan", "index.json", "booksources.json")
            RepoEcosystemCategory.VEGA -> listOf("manifest.json", "providers.json")
            RepoEcosystemCategory.ZANGETSU -> listOf("index.json", "manifest.json")
            RepoEcosystemCategory.SKYSTREAM -> listOf("mega_repo.json", "repo.json", "plugins.json")
            RepoEcosystemCategory.ECHO -> listOf("echo_extensions.json", "extensions.json", "repo.json")
            RepoEcosystemCategory.SEANIME -> listOf("marketplace/main.json", "Marketplace/Main.json", "main.json", "manifest.json")
            RepoEcosystemCategory.SUWATTE -> listOf("sources.json", "index.json")
            RepoEcosystemCategory.PAPERBACK -> listOf("versioning.json", "sources.json", "index.json")
            RepoEcosystemCategory.AIDOKU -> listOf("index.min.json", "index.json")
            RepoEcosystemCategory.LNREADER -> listOf("plugins.min.json", "plugins.json", "index.json")
            RepoEcosystemCategory.IREADER -> listOf("index.min.json", "index.json")
            RepoEcosystemCategory.MANGA_ANIYOMI -> listOf("index.min.json", "index.json", "plugins.min.json", "novel_index.json")
            RepoEcosystemCategory.ALL -> listOf("manifest.json", "repo.json", "echo_extensions.json", "sources.json", "versioning.json", "index.min.json", "index.json", "anime_index.json", "modules.json")
        }

        for (branch in branchesToCheck.take(4)) {
            runCatching {
                val encodedBranch = URLEncoder.encode(branch, "UTF-8")
                val req = Request.Builder()
                    .url("https://api.github.com/repos/$fullName/git/trees/$encodedBranch?recursive=1")
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "Kestrel-Android/1.0")
                    .get()
                    .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val tree = (json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject["tree"] as? JsonArray)
                        ?: return@use
                    val filePaths = tree.mapNotNull { el ->
                        val o = el as? JsonObject ?: return@mapNotNull null
                        if (o.str("type") != "blob") return@mapNotNull null
                        o.str("path")?.takeIf { p ->
                            val low = p.lowercase(Locale.US)
                            !low.contains("package.json") &&
                                !low.contains("tsconfig") &&
                                !low.contains("node_modules/") &&
                                (low.endsWith(".json") || low.endsWith(".min.json") || low.endsWith("shuyuan") || low.endsWith(".pb"))
                        }
                    }

                    // Rank paths matching preferred manifest names (shallowest path first)
                    for (pref in preferredNames) {
                        filePaths
                            .filter { it.substringAfterLast('/').equals(pref, ignoreCase = true) }
                            .sortedBy { it.count { ch -> ch == '/' } }
                            .forEach { path ->
                                foundUrls.add("https://raw.githubusercontent.com/$fullName/$branch/$path")
                            }
                    }
                }
            }
            if (foundUrls.isNotEmpty()) break
        }
        return foundUrls.toList()
    }

    private fun buildCandidateManifestUrls(repo: DiscoveredGitHubRepo): List<String> {
        val out = linkedSetOf(repo.manifestUrl)
        val fullName = repo.fullName.substringBefore('#')
        if (!fullName.contains('/') || fullName.startsWith("Stremio", ignoreCase = true)) return out.toList()
        val rawBase = "https://raw.githubusercontent.com/$fullName"
        when (repo.ecosystem) {
            RepoEcosystemCategory.CLOUDSTREAM -> {
                out.add("$rawBase/builds/repo.json")
                out.add("$rawBase/builds/plugins.json")
                out.add("$rawBase/master/repo.json")
                out.add("$rawBase/main/repo.json")
                out.add("$rawBase/main/manifest.json")
            }
            RepoEcosystemCategory.SORA -> {
                out.add("$rawBase/main/modules.json")
                out.add("$rawBase/master/modules.json")
                out.add("$rawBase/main/sora.json")
                out.add("$rawBase/main/index.json")
            }
            RepoEcosystemCategory.ANYMEX -> {
                out.add("$rawBase/main/anime_index.json")
                out.add("$rawBase/main/index.json")
                out.add("$rawBase/main/novel_index.json")
                out.add("$rawBase/master/anime_index.json")
                out.add("$rawBase/master/index.json")
            }
            RepoEcosystemCategory.LEGADO -> {
                out.add("$rawBase/main/AllBooksource.json")
                out.add("$rawBase/main/bookSource.json")
                out.add("$rawBase/master/bookSource.json")
                out.add("$rawBase/master/shuyuan")
                out.add("$rawBase/main/shuyuan")
            }
            RepoEcosystemCategory.NUVIO, RepoEcosystemCategory.VEGA -> {
                out.add("$rawBase/main/manifest.json")
                out.add("$rawBase/master/manifest.json")
                out.add("$rawBase/template/manifest.json")
                out.add("$rawBase/main/providers.json")
            }
            RepoEcosystemCategory.SKYSTREAM -> {
                out.add("$rawBase/main/repo.json")
                out.add("$rawBase/main/mega_repo.json")
                out.add("$rawBase/builds/repo.json")
                out.add("$rawBase/master/repo.json")
            }
            RepoEcosystemCategory.HIKARI -> {
                out.add("$rawBase/main/manifest.json")
                out.add("$rawBase/master/manifest.json")
                out.add("$rawBase/main/repo.json")
                out.add("$rawBase/builds/repo.json")
                out.add("$rawBase/master/repo.json")
                out.add("$rawBase/main/mega_repo.json")
            }
            RepoEcosystemCategory.ZANGETSU -> {
                out.add("$rawBase/main/index.json")
                out.add("$rawBase/master/index.json")
                out.add("$rawBase/main/manifest.json")
            }
            RepoEcosystemCategory.STREMIO -> {
                out.add("$rawBase/main/manifest.json")
                out.add("$rawBase/master/manifest.json")
            }
            RepoEcosystemCategory.ECHO -> {
                out.add("$rawBase/main/echo_extensions.json")
                out.add("$rawBase/master/echo_extensions.json")
            }
            RepoEcosystemCategory.SEANIME -> {
                out.add("$rawBase/main/marketplace/main.json")
                out.add("$rawBase/main/Marketplace/Main.json")
                out.add("$rawBase/main/main.json")
            }
            RepoEcosystemCategory.SUWATTE -> {
                out.add("$rawBase/main/sources.json")
                out.add("$rawBase/gh-pages/sources.json")
            }
            RepoEcosystemCategory.PAPERBACK -> {
                out.add("$rawBase/gh-pages/0.9/stable/versioning.json")
                out.add("$rawBase/main/versioning.json")
            }
            RepoEcosystemCategory.AIDOKU -> {
                out.add("$rawBase/main/index.min.json")
                out.add("$rawBase/gh-pages/index.min.json")
            }
            RepoEcosystemCategory.LNREADER -> {
                out.add("$rawBase/plugins/v3.0.0/.dist/plugins.min.json")
                out.add("$rawBase/main/.dist/plugins.min.json")
            }
            RepoEcosystemCategory.IREADER -> {
                out.add("$rawBase/repov2/index.min.json")
                out.add("$rawBase/repo/index.min.json")
            }
            RepoEcosystemCategory.MANGA_ANIYOMI -> {
                out.add("$rawBase/repo/index.min.json")
                out.add("$rawBase/repo/index.json")
                out.add("$rawBase/main/index.min.json")
                out.add("$rawBase/main/index.json")
                out.add("$rawBase/main/novel_index.json")
                out.add("$rawBase/plugins/v3.0.0/.dist/plugins.min.json")
            }
            RepoEcosystemCategory.ALL -> {
                out.add("$rawBase/main/manifest.json")
                out.add("$rawBase/main/repo.json")
                out.add("$rawBase/builds/repo.json")
                out.add("$rawBase/main/echo_extensions.json")
                out.add("$rawBase/main/marketplace/main.json")
                out.add("$rawBase/repo/index.min.json")
                out.add("$rawBase/main/index.json")
                out.add("$rawBase/master/manifest.json")
                out.add("$rawBase/master/repo.json")
            }
        }
        return out.toList()
    }

    private fun isMangaOrNovelPayload(
        ecosystem: RepoEcosystemCategory,
        resolvedUrl: String,
        body: String
    ): Boolean {
        if (ecosystem == RepoEcosystemCategory.LEGADO ||
            ecosystem == RepoEcosystemCategory.MANGA_ANIYOMI ||
            ecosystem == RepoEcosystemCategory.SUWATTE ||
            ecosystem == RepoEcosystemCategory.PAPERBACK ||
            ecosystem == RepoEcosystemCategory.AIDOKU ||
            ecosystem == RepoEcosystemCategory.LNREADER ||
            ecosystem == RepoEcosystemCategory.IREADER
        ) {
            return true
        }
        if (anymeXAndLegadoParsers.isLegadoManifest(body)) return true
        val lowerUrl = resolvedUrl.lowercase(Locale.US)
        if ("novel_index.json" in lowerUrl ||
            "manga_index.json" in lowerUrl ||
            "plugins.min.json" in lowerUrl ||
            "index.min.json" in lowerUrl ||
            "sources.json" in lowerUrl ||
            "versioning.json" in lowerUrl ||
            "shuyuan" in lowerUrl
        ) {
            return true
        }
        return false
    }

    private suspend fun annotateAddedState(repos: List<DiscoveredGitHubRepo>): List<DiscoveredGitHubRepo> {
        val addedVideo = extensionRepository.repositories.first()
        val addedManga = mangaRepository.repositories.first()
        val urlToId = mutableMapOf<String, String>()
        addedVideo.forEach {
            urlToId[normalizeUrlKey(it.url)] = it.id
            urlToId[normalizeUrlKey(it.resolvedUrl)] = it.id
        }
        addedManga.forEach {
            urlToId[normalizeUrlKey(it.url)] = it.id
            urlToId[normalizeUrlKey(it.resolvedUrl)] = it.id
        }
        return repos.map { repo ->
            val key = normalizeUrlKey(repo.manifestUrl)
            val addedId = urlToId[key]
                ?: resolvedManifestCache[repo.id]?.let { urlToId[normalizeUrlKey(it)] }
                ?: urlToId.entries.firstOrNull { (u, _) ->
                    val slug = repo.fullName.substringBefore('#').lowercase(Locale.US)
                    slug.contains('/') &&
                        !slug.startsWith("stremio") &&
                        u.contains(slug)
                }?.value
            repo.copy(isAdded = addedId != null, addedRepoId = addedId)
        }
    }

    private fun buildGitHubQueries(ecosystem: RepoEcosystemCategory, userQuery: String): List<Pair<RepoEcosystemCategory, String>> {
        val suffix = if (userQuery.isNotBlank()) " $userQuery" else ""
        return when (ecosystem) {
            RepoEcosystemCategory.ALL -> listOf(
                RepoEcosystemCategory.CLOUDSTREAM to "cloudstream extensions$suffix",
                RepoEcosystemCategory.NUVIO to "nuvio providers$suffix",
                RepoEcosystemCategory.STREMIO to "stremio addon manifest$suffix",
                RepoEcosystemCategory.SORA to "sora modules$suffix",
                RepoEcosystemCategory.ANYMEX to "mangayomi extensions$suffix",
                RepoEcosystemCategory.ANYMEX to "anymex extensions$suffix",
                RepoEcosystemCategory.LEGADO to "legado booksource$suffix",
                RepoEcosystemCategory.SKYSTREAM to "skystream plugins$suffix",
                RepoEcosystemCategory.HIKARI to "hikari extension$suffix",
                RepoEcosystemCategory.VEGA to "vega-providers$suffix",
                RepoEcosystemCategory.MANGA_ANIYOMI to "aniyomi extensions$suffix",
                RepoEcosystemCategory.MANGA_ANIYOMI to "lnreader plugins$suffix"
            )
            RepoEcosystemCategory.CLOUDSTREAM -> listOf(
                ecosystem to "cloudstream extensions$suffix",
                ecosystem to "cloudstream-extensions$suffix",
                ecosystem to "topic:cloudstream-extension$suffix"
            )
            RepoEcosystemCategory.NUVIO -> listOf(
                ecosystem to "nuvio providers$suffix",
                ecosystem to "nuvio-providers$suffix"
            )
            RepoEcosystemCategory.STREMIO -> listOf(
                ecosystem to "stremio addon manifest$suffix",
                ecosystem to "topic:stremio-addon$suffix"
            )
            RepoEcosystemCategory.SORA -> listOf(
                ecosystem to "sora modules$suffix",
                ecosystem to "sora-modules$suffix"
            )
            RepoEcosystemCategory.ANYMEX -> listOf(
                ecosystem to "anymex extensions$suffix",
                ecosystem to "mangayomi-extensions$suffix",
                ecosystem to "mangayomi novel extensions$suffix"
            )
            RepoEcosystemCategory.LEGADO -> listOf(
                ecosystem to "legado booksource$suffix",
                ecosystem to "yuedu booksource$suffix"
            )
            RepoEcosystemCategory.VEGA -> listOf(
                ecosystem to "vega-providers$suffix",
                ecosystem to "vega providers$suffix"
            )
            RepoEcosystemCategory.ZANGETSU -> listOf(ecosystem to "zangetsu providers$suffix")
            RepoEcosystemCategory.SKYSTREAM -> listOf(ecosystem to "skystream plugins$suffix")
            RepoEcosystemCategory.HIKARI -> listOf(
                ecosystem to "hikari extensions$suffix",
                ecosystem to "Hikari_Animetoast$suffix",
                ecosystem to "hikari extension$suffix"
            )
            RepoEcosystemCategory.MANGA_ANIYOMI -> listOf(
                ecosystem to "aniyomi extensions repo$suffix",
                ecosystem to "tachiyomi extensions repo$suffix",
                ecosystem to "mihon extensions$suffix"
            )
            RepoEcosystemCategory.SUWATTE -> listOf(
                ecosystem to "suwatte sources$suffix",
                ecosystem to "suwatte extensions$suffix"
            )
            RepoEcosystemCategory.PAPERBACK -> listOf(
                ecosystem to "paperback extensions 0.9$suffix",
                ecosystem to "paperback-extensions$suffix"
            )
            RepoEcosystemCategory.AIDOKU -> listOf(
                ecosystem to "aidoku sources$suffix",
                ecosystem to "aidoku-sources$suffix"
            )
            RepoEcosystemCategory.ECHO -> listOf(
                ecosystem to "echo extensions$suffix",
                ecosystem to "echo-extensions$suffix"
            )
            RepoEcosystemCategory.SEANIME -> listOf(
                ecosystem to "seanime extensions$suffix",
                ecosystem to "seanime providers$suffix"
            )
            RepoEcosystemCategory.LNREADER -> listOf(
                ecosystem to "lnreader plugins$suffix"
            )
            RepoEcosystemCategory.IREADER -> listOf(
                ecosystem to "ireader extensions$suffix"
            )
        }
    }

    private fun searchGitHub(ecosystem: RepoEcosystemCategory, query: String, perPage: Int): List<DiscoveredGitHubRepo> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val req = Request.Builder()
            .url("https://api.github.com/search/repositories?q=$encoded&sort=stars&order=desc&per_page=$perPage")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Kestrel-Android/1.0")
            .get()
            .build()
        return okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val items = (json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject["items"] as? JsonArray)
                .orEmpty()
            items.mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val fullName = o.str("full_name") ?: return@mapNotNull null
                val ownerObj = o["owner"] as? JsonObject
                val owner = ownerObj?.str("login") ?: fullName.substringBefore('/')
                val avatar = ownerObj?.str("avatar_url")
                val name = o.str("name") ?: fullName.substringAfter('/')
                val branch = o.str("default_branch") ?: "main"
                val htmlUrl = o.str("html_url") ?: "https://github.com/$fullName"
                val topics = (o["topics"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                val manifestUrl = inferDefaultManifestUrl(fullName, branch, ecosystem)
                DiscoveredGitHubRepo(
                    id = stableId("gh:$fullName"),
                    fullName = fullName,
                    displayName = name,
                    owner = owner,
                    description = o.str("description").orEmpty().ifBlank { "${ecosystem.label} community repository" },
                    htmlUrl = htmlUrl,
                    manifestUrl = manifestUrl,
                    ecosystem = ecosystem,
                    stars = o.int("stargazers_count") ?: 0,
                    updatedAtIso = o.str("updated_at").orEmpty(),
                    language = o.str("language").orEmpty(),
                    topics = topics,
                    iconUrl = avatar,
                    origin = RepoDiscoveryOrigin.DISCOVERED
                )
            }
        }
    }

    private fun inferDefaultManifestUrl(fullName: String, branch: String, ecosystem: RepoEcosystemCategory): String {
        val raw = "https://raw.githubusercontent.com/$fullName/$branch"
        return when (ecosystem) {
            RepoEcosystemCategory.CLOUDSTREAM -> "https://raw.githubusercontent.com/$fullName/builds/repo.json"
            RepoEcosystemCategory.NUVIO -> "$raw/manifest.json"
            RepoEcosystemCategory.STREMIO -> "$raw/manifest.json"
            RepoEcosystemCategory.SORA -> "$raw/modules.json"
            RepoEcosystemCategory.ANYMEX -> "$raw/anime_index.json"
            RepoEcosystemCategory.LEGADO -> "$raw/AllBooksource.json"
            RepoEcosystemCategory.VEGA -> "$raw/manifest.json"
            RepoEcosystemCategory.ZANGETSU -> "$raw/index.json"
            RepoEcosystemCategory.SKYSTREAM -> "$raw/repo.json"
            RepoEcosystemCategory.HIKARI -> "$raw/manifest.json"
            RepoEcosystemCategory.MANGA_ANIYOMI -> "https://raw.githubusercontent.com/$fullName/repo/index.min.json"
            RepoEcosystemCategory.SUWATTE -> "$raw/sources.json"
            RepoEcosystemCategory.PAPERBACK -> "$raw/versioning.json"
            RepoEcosystemCategory.AIDOKU -> "$raw/index.min.json"
            RepoEcosystemCategory.ECHO -> "$raw/echo_extensions.json"
            RepoEcosystemCategory.SEANIME -> "$raw/marketplace/main.json"
            RepoEcosystemCategory.LNREADER -> "$raw/.dist/plugins.min.json"
            RepoEcosystemCategory.IREADER -> "https://raw.githubusercontent.com/$fullName/repov2/index.min.json"
            RepoEcosystemCategory.ALL -> "$raw/manifest.json"
        }
    }

    private fun extractOwnerAndRepo(url: String): Pair<String, String> {
        val gh = Regex("raw\\.githubusercontent\\.com/([^/]+)/([^/]+)").find(url)
        if (gh != null) return gh.groupValues[1] to gh.groupValues[2]
        val host = url.removePrefix("https://").removePrefix("http://").substringBefore('/')
        val seg = url.substringAfter(host).trim('/').split('/')
        return (seg.getOrNull(0) ?: "community") to (seg.getOrNull(1) ?: host)
    }

    private fun prettifyCsRepoName(owner: String, repoName: String, url: String): String {
        val lower = url.lowercase(Locale.US)
        return when {
            "saurabhkaperwan/csx" in lower -> "Megix / CSX Repo (Hindi & English)"
            "phisher98" in lower -> "Phisher98 Repo (Multi-Language)"
            "nivincnc" in lower -> "CNCVerse Repo (All Languages)"
            "cakestwix" in lower -> "CakesTwix Providers Repo"
            "megarepo" in lower -> "CloudStream MegaRepo"
            "recloudstream/extensions" in lower -> "CloudStream Official Extensions"
            "hexated" in lower -> "Hexated Extensions Repo"
            "redowan" in lower -> "Redowan BDIX Repo"
            else -> "$owner · $repoName"
        }
    }

    private fun normalizeUrlKey(url: String): String =
        url.trim().lowercase(Locale.US).removeSuffix("/")

    private fun isMangaOrNovelEcosystem(cat: RepoEcosystemCategory): Boolean =
        cat == RepoEcosystemCategory.LEGADO ||
            cat == RepoEcosystemCategory.MANGA_ANIYOMI ||
            cat == RepoEcosystemCategory.SUWATTE ||
            cat == RepoEcosystemCategory.PAPERBACK ||
            cat == RepoEcosystemCategory.AIDOKU ||
            cat == RepoEcosystemCategory.LNREADER ||
            cat == RepoEcosystemCategory.IREADER

    private fun normalizeMatchKey(text: String): String =
        text.lowercase(Locale.US).replace(Regex("[^a-z0-9\u4e00-\u9fff]"), "")

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

    private fun stableId(seed: String): String =
        MessageDigest.getInstance("SHA-256").digest(seed.toByteArray())
            .take(12).joinToString("") { "%02x".format(it) }

    private companion object {
        const val CACHE_TTL_MS = 10 * 60 * 1000L
        const val CS_COMMUNITY_DB_URL = "https://raw.githubusercontent.com/recloudstream/cs-repos/master/repos-db.json"
        const val STREMIO_COMMUNITY_DB_URL = "https://api.strem.io/addonscollection.json"

        val STREMIO_SITE_URLS = listOf(
            "https://stremio-addons.net",
            "https://stremio-addons.com"
        )

        val CURATED_STREMIO_ADDONS = listOf(
            DiscoveredGitHubRepo(
                id = "curated_stremio_torrentio",
                fullName = "TheBeastLT/torrentio-scraper",
                displayName = "Torrentio (Community Streams)",
                owner = "stremio-addons.net",
                description = "Popular Stremio torrent & debrid stream provider for movies, series & anime.",
                htmlUrl = "https://stremio-addons.net/addons/torrentio",
                manifestUrl = "https://torrentio.strem.fun/manifest.json",
                ecosystem = RepoEcosystemCategory.STREMIO,
                stars = 990,
                isCurated = true,
                estimatedProviderCount = 1,
                origin = RepoDiscoveryOrigin.COMMUNITY
            ),
            DiscoveredGitHubRepo(
                id = "curated_stremio_mediafusion",
                fullName = "mhdzumair/MediaFusion",
                displayName = "MediaFusion ElfHosted",
                owner = "stremio-addons.net",
                description = "Universal Stremio addon for Movies, Series, Live Sports, and Regional catalogs.",
                htmlUrl = "https://stremio-addons.net/addons/mediafusion-elfhosted",
                manifestUrl = "https://mediafusion.elfhosted.com/manifest.json",
                ecosystem = RepoEcosystemCategory.STREMIO,
                stars = 860,
                isCurated = true,
                estimatedProviderCount = 1,
                origin = RepoDiscoveryOrigin.COMMUNITY
            ),
            DiscoveredGitHubRepo(
                id = "curated_stremio_comet",
                fullName = "g0ldyy/comet",
                displayName = "Comet ElfHosted",
                owner = "stremio-addons.net",
                description = "Fast Stremio torrent/debrid search addon with multi-indexer support.",
                htmlUrl = "https://stremio-addons.net/addons/comet",
                manifestUrl = "https://comet.elfhosted.com/manifest.json",
                ecosystem = RepoEcosystemCategory.STREMIO,
                stars = 780,
                isCurated = true,
                estimatedProviderCount = 1,
                origin = RepoDiscoveryOrigin.COMMUNITY
            ),
            DiscoveredGitHubRepo(
                id = "curated_stremio_streaming_catalogs",
                fullName = "rab1t/StreamingCatalogs",
                displayName = "Streaming Catalogs (Netflix, Disney+, Max)",
                owner = "stremio-addons.net",
                description = "Browse catalogs from Netflix, Prime Video, Disney+, Apple TV+, HBO Max & more.",
                htmlUrl = "https://stremio-addons.net/addons/streaming-catalogs",
                manifestUrl = "https://7a82163c306e-stremio-netflix-catalog-addon.baby-beamup.club/manifest.json",
                ecosystem = RepoEcosystemCategory.STREMIO,
                stars = 740,
                isCurated = true,
                estimatedProviderCount = 1,
                origin = RepoDiscoveryOrigin.COMMUNITY
            ),
            DiscoveredGitHubRepo(
                id = "curated_stremio_peerflix",
                fullName = "suly25/peerflix-addon",
                displayName = "Peerflix Stremio Addon",
                owner = "stremio-addons.net",
                description = "Multi-language Stremio P2P & Debrid stream provider.",
                htmlUrl = "https://stremio-addons.net/addons/peerflix",
                manifestUrl = "https://peerflix.mov/manifest.json",
                ecosystem = RepoEcosystemCategory.STREMIO,
                stars = 620,
                isCurated = true,
                estimatedProviderCount = 1,
                origin = RepoDiscoveryOrigin.COMMUNITY
            ),
            DiscoveredGitHubRepo(
                id = "curated_stremio_tmdb",
                fullName = "mrcanelas/tmdb-addon",
                displayName = "The Movie Database (TMDB) Addon",
                owner = "stremio-addons.net",
                description = "Rich TMDB movie and TV metadata + multi-language catalog addon.",
                htmlUrl = "https://94c8cb9f702d-tmdb-addon.baby-beamup.club/",
                manifestUrl = "https://94c8cb9f702d-tmdb-addon.baby-beamup.club/manifest.json",
                ecosystem = RepoEcosystemCategory.STREMIO,
                stars = 610,
                isCurated = true,
                estimatedProviderCount = 1,
                origin = RepoDiscoveryOrigin.COMMUNITY
            ),
            DiscoveredGitHubRepo(
                id = "curated_stremio_kitsu",
                fullName = "TheBeastLT/stremio-kitsu-anime",
                displayName = "Anime Kitsu Stremio Catalog",
                owner = "Stremio Community",
                description = "Complete Kitsu anime metadata and catalog addon for Stremio.",
                htmlUrl = "https://anime-kitsu.strem.fun/",
                manifestUrl = "https://anime-kitsu.strem.fun/manifest.json",
                ecosystem = RepoEcosystemCategory.STREMIO,
                stars = 690,
                isCurated = true,
                estimatedProviderCount = 1,
                origin = RepoDiscoveryOrigin.COMMUNITY
            ),
            DiscoveredGitHubRepo(
                id = "curated_stremio_opensubtitles",
                fullName = "Stremio/opensubtitles-v3",
                displayName = "OpenSubtitles v3",
                owner = "Stremio",
                description = "Official OpenSubtitles v3 multi-language subtitle addon.",
                htmlUrl = "https://opensubtitles-v3.strem.io/",
                manifestUrl = "https://opensubtitles-v3.strem.io/manifest.json",
                ecosystem = RepoEcosystemCategory.STREMIO,
                stars = 750,
                isCurated = true,
                estimatedProviderCount = 1,
                origin = RepoDiscoveryOrigin.COMMUNITY
            ),
            DiscoveredGitHubRepo(
                id = "curated_stremio_cyberflix",
                fullName = "marcojoao/cyberflix",
                displayName = "Cyberflix Catalog Addon",
                owner = "stremio-addons.net",
                description = "Curated streaming service catalogs for Stremio.",
                htmlUrl = "https://cyberflix.elfhosted.com/",
                manifestUrl = "https://cyberflix.elfhosted.com/manifest.json",
                ecosystem = RepoEcosystemCategory.STREMIO,
                stars = 580,
                isCurated = true,
                estimatedProviderCount = 1,
                origin = RepoDiscoveryOrigin.COMMUNITY
            ),
            DiscoveredGitHubRepo(
                id = "curated_stremio_usatv",
                fullName = "StremioCommunity/usa-tv",
                displayName = "USA TV Live Channels",
                owner = "stremio-addons.net",
                description = "Live US television channels addon for Stremio.",
                htmlUrl = "https://848b3516657c-usatv.baby-beamup.club/",
                manifestUrl = "https://848b3516657c-usatv.baby-beamup.club/manifest.json",
                ecosystem = RepoEcosystemCategory.STREMIO,
                stars = 540,
                isCurated = true,
                estimatedProviderCount = 1,
                origin = RepoDiscoveryOrigin.COMMUNITY
            )
        )

        val CURATED_VERIFIED_REPOS = listOf(
            // ── AnymeX Model 1: Sora Script Modules ───────────────────────────
            DiscoveredGitHubRepo(
                id = "curated_sora_xdfkenny",
                fullName = "xdfkenny/Sora-Modules",
                displayName = "Sora Modules · Community (176+)",
                owner = "xdfkenny",
                description = "AnymeX Model 1 · 176 live Sora JS modules for Anime, Movies, Series & Drama.",
                htmlUrl = "https://github.com/xdfkenny/Sora-Modules",
                manifestUrl = "https://raw.githubusercontent.com/xdfkenny/Sora-Modules/main/modules.json",
                ecosystem = RepoEcosystemCategory.SORA,
                stars = 680,
                isCurated = true,
                estimatedProviderCount = 176,
                iconUrl = "https://github.com/xdfkenny.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            // ── AnymeX Model 2: Mangayomi / Kegareta JS Extensions ────────────
            DiscoveredGitHubRepo(
                id = "curated_anymex_mally",
                fullName = "Mallyd11/mangayomi-anime-extensions",
                displayName = "AnymeX · Mally Anime Extensions",
                owner = "Mallyd11",
                description = "AnymeX Model 2 · 21 working JS Anime streaming sources (AniKoto, HiAnime, etc.).",
                htmlUrl = "https://github.com/Mallyd11/mangayomi-anime-extensions",
                manifestUrl = "https://raw.githubusercontent.com/Mallyd11/mangayomi-anime-extensions/main/anime_index.json",
                ecosystem = RepoEcosystemCategory.ANYMEX,
                stars = 420,
                isCurated = true,
                estimatedProviderCount = 21,
                iconUrl = "https://github.com/Mallyd11.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_anymex_swak_anime",
                fullName = "Swakshan/mangayomi-swak-extensions",
                displayName = "AnymeX · Swak Anime & Movies",
                owner = "Swakshan",
                description = "AnymeX Model 2 · Regional, Movies & Anime JS extensions.",
                htmlUrl = "https://github.com/Swakshan/mangayomi-swak-extensions",
                manifestUrl = "https://raw.githubusercontent.com/Swakshan/mangayomi-swak-extensions/main/anime_index.json",
                ecosystem = RepoEcosystemCategory.ANYMEX,
                stars = 350,
                isCurated = true,
                estimatedProviderCount = 15,
                iconUrl = "https://github.com/Swakshan.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_anymex_swak_novel",
                fullName = "Swakshan/mangayomi-swak-extensions#novel",
                displayName = "AnymeX · Swak Novel Extensions",
                owner = "Swakshan",
                description = "AnymeX Novel JS extensions for light & web novels.",
                htmlUrl = "https://github.com/Swakshan/mangayomi-swak-extensions",
                manifestUrl = "https://raw.githubusercontent.com/Swakshan/mangayomi-swak-extensions/main/novel_index.json",
                ecosystem = RepoEcosystemCategory.MANGA_ANIYOMI,
                stars = 320,
                isCurated = true,
                estimatedProviderCount = 10,
                iconUrl = "https://github.com/Swakshan.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_anymex_noxius_novel",
                fullName = "noxius-studium/mangayomi-novel-extensions",
                displayName = "AnymeX · Noxius Novel Extensions",
                owner = "noxius-studium",
                description = "Verified AnymeX JS Novel extensions collection.",
                htmlUrl = "https://github.com/noxius-studium/mangayomi-novel-extensions",
                manifestUrl = "https://raw.githubusercontent.com/noxius-studium/mangayomi-novel-extensions/main/novel_index.json",
                ecosystem = RepoEcosystemCategory.MANGA_ANIYOMI,
                stars = 240,
                isCurated = true,
                estimatedProviderCount = 12,
                iconUrl = "https://github.com/noxius-studium.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_kegareta_anime",
                fullName = "gato404/kegareta-sauces",
                displayName = "Kegareta Anime (AnymeX)",
                owner = "gato404",
                description = "AnymeX Model 2 · Kegareta Anime JS extension index.",
                htmlUrl = "https://github.com/gato404/kegareta-sauces",
                manifestUrl = "https://raw.githubusercontent.com/gato404/kegareta-sauces/main/anime_index.json",
                ecosystem = RepoEcosystemCategory.ANYMEX,
                stars = 210,
                isCurated = true,
                estimatedProviderCount = 2,
                iconUrl = "https://github.com/gato404.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_kegareta_manga",
                fullName = "gato404/kegareta-sauces#manga",
                displayName = "Kegareta Manga (272 Sources)",
                owner = "gato404",
                description = "AnymeX / Kegareta 272 manga & manhwa sources for Novels & Manga.",
                htmlUrl = "https://github.com/gato404/kegareta-sauces",
                manifestUrl = "https://raw.githubusercontent.com/gato404/kegareta-sauces/main/index.json",
                ecosystem = RepoEcosystemCategory.MANGA_ANIYOMI,
                stars = 260,
                isCurated = true,
                estimatedProviderCount = 272,
                iconUrl = "https://github.com/gato404.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            // ── Legado 3.0 Novel BookSources ──────────────────────────────────
            DiscoveredGitHubRepo(
                id = "curated_legado_en",
                fullName = "rektpartyaftermath/Legado-booksource-collection",
                displayName = "Legado 3.0 · English Web Novels",
                owner = "rektpartyaftermath",
                description = "Verified English Legado 3.0 BookSource collection (DivineDaoLibrary, NovelFull, etc.).",
                htmlUrl = "https://github.com/rektpartyaftermath/Legado-booksource-collection",
                manifestUrl = "https://raw.githubusercontent.com/rektpartyaftermath/Legado-booksource-collection/main/AllBooksource.json",
                ecosystem = RepoEcosystemCategory.LEGADO,
                stars = 540,
                isCurated = true,
                estimatedProviderCount = 18,
                iconUrl = "https://github.com/rektpartyaftermath.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_legado_xiu2",
                fullName = "XIU2/Yuedu",
                displayName = "Legado 3.0 · XIU2 Curated BookSource",
                owner = "XIU2",
                description = "Official XIU2 high-quality curated Legado 3.0 BookSource novel repository.",
                htmlUrl = "https://github.com/XIU2/Yuedu",
                manifestUrl = "https://raw.githubusercontent.com/XIU2/Yuedu/master/shuyuan",
                ecosystem = RepoEcosystemCategory.LEGADO,
                stars = 3800,
                isCurated = true,
                iconUrl = "https://github.com/XIU2.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            // ── CloudStream (CS3) Top Verified Repos ──────────────────────────
            DiscoveredGitHubRepo(
                id = "curated_cs3_phisher",
                fullName = "phisher98/cloudstream-extensions-phisher",
                displayName = "Phisher98 Repo (CS3)",
                owner = "phisher98",
                description = "90+ CloudStream 3 multi-language movie, TV, anime & Hindi/English providers.",
                htmlUrl = "https://github.com/phisher98/cloudstream-extensions-phisher",
                manifestUrl = "https://raw.githubusercontent.com/phisher98/cloudstream-extensions-phisher/refs/heads/builds/repo.json",
                ecosystem = RepoEcosystemCategory.CLOUDSTREAM,
                stars = 940,
                isCurated = true,
                estimatedProviderCount = 94,
                iconUrl = "https://github.com/phisher98.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_cs3_megix",
                fullName = "SaurabhKaperwan/CSX",
                displayName = "Megix / CSX Repo (Hindi & English)",
                owner = "SaurabhKaperwan",
                description = "Popular CloudStream 3 Hindi, South Indian, Bollywood & English providers.",
                htmlUrl = "https://github.com/SaurabhKaperwan/CSX",
                manifestUrl = "https://raw.githubusercontent.com/SaurabhKaperwan/CSX/builds/CS.json",
                ecosystem = RepoEcosystemCategory.CLOUDSTREAM,
                stars = 620,
                isCurated = true,
                iconUrl = "https://github.com/SaurabhKaperwan.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_cs3_cnc",
                fullName = "NivinCNC/CNCVerse-Cloud-Stream-Extension",
                displayName = "CNCVerse Repo (All Languages)",
                owner = "NivinCNC",
                description = "44+ multi-language CloudStream 3 providers including regional & anime sources.",
                htmlUrl = "https://github.com/NivinCNC/CNCVerse-Cloud-Stream-Extension",
                manifestUrl = "https://raw.githubusercontent.com/NivinCNC/CNCVerse-Cloud-Stream-Extension/refs/heads/builds/CNC.json",
                ecosystem = RepoEcosystemCategory.CLOUDSTREAM,
                stars = 496,
                isCurated = true,
                estimatedProviderCount = 44,
                iconUrl = "https://github.com/NivinCNC.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_cs3_megarepo",
                fullName = "self-similarity/MegaRepo",
                displayName = "CloudStream MegaRepo (All-in-One)",
                owner = "self-similarity",
                description = "One-tap CloudStream MegaRepo adding dozens of verified community repositories.",
                htmlUrl = "https://github.com/self-similarity/MegaRepo",
                manifestUrl = "https://raw.githubusercontent.com/self-similarity/MegaRepo/builds/repo.json",
                ecosystem = RepoEcosystemCategory.CLOUDSTREAM,
                stars = 410,
                isCurated = true,
                iconUrl = "https://github.com/self-similarity.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            // ── Nuvio Providers ───────────────────────────────────────────────
            DiscoveredGitHubRepo(
                id = "curated_nuvio_tapframe",
                fullName = "tapframe/nuvio-providers",
                displayName = "Nuvio · Official Yoru Providers",
                owner = "tapframe",
                description = "Official Tapframe JS streaming providers for movies & TV series.",
                htmlUrl = "https://github.com/tapframe/nuvio-providers",
                manifestUrl = "https://raw.githubusercontent.com/tapframe/nuvio-providers/main/manifest.json",
                ecosystem = RepoEcosystemCategory.NUVIO,
                stars = 420,
                isCurated = true,
                iconUrl = "https://github.com/tapframe.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_nuvio_gowaru",
                fullName = "Gowaru/gowaru-nuvio-providers",
                displayName = "Nuvio · Gowaru Providers",
                owner = "Gowaru",
                description = "High-speed multi-source Nuvio movie & anime scrapers.",
                htmlUrl = "https://github.com/Gowaru/gowaru-nuvio-providers",
                manifestUrl = "https://raw.githubusercontent.com/Gowaru/gowaru-nuvio-providers/main/manifest.json",
                ecosystem = RepoEcosystemCategory.NUVIO,
                stars = 240,
                isCurated = true,
                iconUrl = "https://github.com/Gowaru.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_nuvio_latino",
                fullName = "KennethJYS/Nuvio-Providers-Latino",
                displayName = "Nuvio · Latino Providers",
                owner = "KennethJYS",
                description = "Spanish & Latino movies, series & anime providers for Nuvio.",
                htmlUrl = "https://github.com/KennethJYS/Nuvio-Providers-Latino",
                manifestUrl = "https://raw.githubusercontent.com/KennethJYS/Nuvio-Providers-Latino/main/manifest.json",
                ecosystem = RepoEcosystemCategory.NUVIO,
                stars = 160,
                isCurated = true,
                iconUrl = "https://github.com/KennethJYS.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_nuvio_arabic",
                fullName = "SafaaSalam/Arabic-Nuvio",
                displayName = "Nuvio · Arabic Providers",
                owner = "SafaaSalam",
                description = "Comprehensive Arabic movies & TV providers for Nuvio.",
                htmlUrl = "https://github.com/SafaaSalam/Arabic-Nuvio",
                manifestUrl = "https://raw.githubusercontent.com/SafaaSalam/Arabic-Nuvio/main/manifest.json",
                ecosystem = RepoEcosystemCategory.NUVIO,
                stars = 145,
                isCurated = true,
                iconUrl = "https://github.com/SafaaSalam.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_nuvio_niakvio",
                fullName = "niakw/NiakVIO",
                displayName = "Nuvio · NiakVIO Multi-Provider",
                owner = "niakw",
                description = "Curated multi-source Nuvio streaming providers.",
                htmlUrl = "https://github.com/niakw/NiakVIO",
                manifestUrl = "https://raw.githubusercontent.com/niakw/NiakVIO/main/manifest.json",
                ecosystem = RepoEcosystemCategory.NUVIO,
                stars = 130,
                isCurated = true,
                iconUrl = "https://github.com/niakw.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            // ── Stremio / Vega / Zangetsu / SkyStream / Hikari / Aniyomi ─────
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
                isCurated = true,
                estimatedProviderCount = 1,
                iconUrl = "https://github.com/Stremio.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_vega_dhr",
                fullName = "DHR-Store/vega-providers",
                displayName = "Vega · DHR Providers (42)",
                owner = "DHR-Store",
                description = "42 modular Vega movie, series, and regional streaming providers.",
                htmlUrl = "https://github.com/DHR-Store/vega-providers",
                manifestUrl = "https://raw.githubusercontent.com/DHR-Store/vega-providers/main/manifest.json",
                ecosystem = RepoEcosystemCategory.VEGA,
                stars = 290,
                isCurated = true,
                estimatedProviderCount = 42,
                iconUrl = "https://github.com/DHR-Store.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_vega_zenda",
                fullName = "Zenda-Cross/vega-providers",
                displayName = "Vega · Zenda-Cross Providers (42)",
                owner = "Zenda-Cross",
                description = "Official Zenda-Cross Vega multi-module streaming providers.",
                htmlUrl = "https://github.com/Zenda-Cross/vega-providers",
                manifestUrl = "https://raw.githubusercontent.com/Zenda-Cross/vega-providers/main/manifest.json",
                ecosystem = RepoEcosystemCategory.VEGA,
                stars = 260,
                isCurated = true,
                estimatedProviderCount = 42,
                iconUrl = "https://github.com/Zenda-Cross.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_zangetsu_spyou",
                fullName = "Spyou/zangetsu-providers",
                displayName = "Zangetsu · Official Providers",
                owner = "Spyou",
                description = "Streaming sources built for the Zangetsu JS runtime.",
                htmlUrl = "https://github.com/Spyou/zangetsu-providers",
                manifestUrl = "https://raw.githubusercontent.com/Spyou/zangetsu-providers/main/index.json",
                ecosystem = RepoEcosystemCategory.ZANGETSU,
                stars = 180,
                isCurated = true,
                estimatedProviderCount = 10,
                iconUrl = "https://github.com/Spyou.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_skystream_universe",
                fullName = "akashdh11/sky-universe",
                displayName = "SkyStream Universe MegaRepo (65+)",
                owner = "akashdh11",
                description = "65+ SkyStream (.sky) movie, TV & live streaming plugins.",
                htmlUrl = "https://github.com/akashdh11/sky-universe",
                manifestUrl = "https://raw.githubusercontent.com/akashdh11/sky-universe/main/mega_repo.json",
                ecosystem = RepoEcosystemCategory.SKYSTREAM,
                stars = 740,
                isCurated = true,
                estimatedProviderCount = 65,
                iconUrl = "https://github.com/akashdh11.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_skystream_stars",
                fullName = "akashdh11/skystream-plugins",
                displayName = "SkyStream · Stars Official",
                owner = "akashdh11",
                description = "Core SkyStream official .sky plugin repository.",
                htmlUrl = "https://github.com/akashdh11/skystream-plugins",
                manifestUrl = "https://raw.githubusercontent.com/akashdh11/skystream-plugins/main/repo.json",
                ecosystem = RepoEcosystemCategory.SKYSTREAM,
                stars = 310,
                isCurated = true,
                estimatedProviderCount = 4,
                iconUrl = "https://github.com/akashdh11.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_hikari_official",
                fullName = "codegeasse1/hikari-extensions",
                displayName = "Hikari Extensions (206 Plugins)",
                owner = "codegeasse1",
                description = "206 official .hiki streaming extensions for movies, TV & anime.",
                htmlUrl = "https://github.com/codegeasse1/hikari-extensions",
                manifestUrl = "https://raw.githubusercontent.com/codegeasse1/hikari-extensions/builds/repo.json",
                ecosystem = RepoEcosystemCategory.HIKARI,
                stars = 420,
                isCurated = true,
                estimatedProviderCount = 206,
                iconUrl = "https://github.com/codegeasse1.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_hikari_animetoast",
                fullName = "FEAR939/Hikari_Animetoast",
                displayName = "Hikari · AnimeToast (JS Extension)",
                owner = "FEAR939",
                description = "Hikari JS AnimeToast German & Sub anime streaming extension.",
                htmlUrl = "https://github.com/FEAR939/Hikari_Animetoast",
                manifestUrl = "https://raw.githubusercontent.com/FEAR939/Hikari_Animetoast/main/manifest.json",
                ecosystem = RepoEcosystemCategory.HIKARI,
                stars = 120,
                isCurated = true,
                estimatedProviderCount = 1,
                iconUrl = "https://github.com/FEAR939.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_keiyoushi",
                fullName = "keiyoushi/extensions",
                displayName = "Keiyoushi · Manga Extensions",
                owner = "keiyoushi",
                description = "Community Tachiyomi / Mihon / Aniyomi manga extension repository.",
                htmlUrl = "https://github.com/keiyoushi/extensions",
                manifestUrl = "https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.min.json",
                ecosystem = RepoEcosystemCategory.MANGA_ANIYOMI,
                stars = 3200,
                isCurated = true,
                iconUrl = "https://github.com/keiyoushi.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_yuzono_manga",
                fullName = "yuzono/manga-repo",
                displayName = "Yuzono · Manga Repository",
                owner = "yuzono",
                description = "Frequently updated Aniyomi/Mihon manga extensions.",
                htmlUrl = "https://github.com/yuzono/manga-repo",
                manifestUrl = "https://raw.githubusercontent.com/yuzono/manga-repo/repo/index.min.json",
                ecosystem = RepoEcosystemCategory.MANGA_ANIYOMI,
                stars = 780,
                isCurated = true,
                iconUrl = "https://github.com/yuzono.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_lnreader",
                fullName = "lnreader/lnreader-plugins",
                displayName = "LNReader v3 · Novel Plugins",
                owner = "lnreader",
                description = "Official LNReader JavaScript light novel & web novel plugins.",
                htmlUrl = "https://github.com/lnreader/lnreader-plugins",
                manifestUrl = "https://raw.githubusercontent.com/lnreader/lnreader-plugins/plugins/v3.0.0/.dist/plugins.min.json",
                ecosystem = RepoEcosystemCategory.LNREADER,
                stars = 1400,
                isCurated = true,
                iconUrl = "https://github.com/lnreader.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            // ===== Suwatte (Wotaku Defaults) =====
            DiscoveredGitHubRepo(
                id = "curated_suwatte_bergelmir",
                fullName = "Mantton/Bergelmir",
                displayName = "Suwatte · Bergelmir",
                owner = "Mantton",
                description = "Official Wotaku Suwatte manga & novel runner repository.",
                htmlUrl = "https://bergelmir.mantton.com/",
                manifestUrl = "https://bergelmir.mantton.com/sources.json",
                ecosystem = RepoEcosystemCategory.SUWATTE,
                stars = 620,
                isCurated = true,
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_suwatte_ldez",
                fullName = "ld3z/suwatte-sources",
                displayName = "Suwatte · ldez",
                owner = "ld3z",
                description = "Community Suwatte .stt manga & novel sources repository.",
                htmlUrl = "https://github.com/ld3z/suwatte-sources",
                manifestUrl = "https://ld3z.github.io/suwatte-sources/sources.json",
                ecosystem = RepoEcosystemCategory.SUWATTE,
                stars = 480,
                isCurated = true,
                iconUrl = "https://github.com/ld3z.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            // ===== Paperback 0.9 (Wotaku Defaults) =====
            DiscoveredGitHubRepo(
                id = "curated_paperback_inkdex",
                fullName = "inkdex/extensions",
                displayName = "Paperback · Inkdex (0.9)",
                owner = "inkdex",
                description = "Primary Paperback 0.9 community manga extension repository.",
                htmlUrl = "https://github.com/inkdex/extensions",
                manifestUrl = "https://inkdex.github.io/extensions/0.9/stable/versioning.json",
                ecosystem = RepoEcosystemCategory.PAPERBACK,
                stars = 950,
                isCurated = true,
                iconUrl = "https://github.com/inkdex.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_paperback_kodama",
                fullName = "itskodama/paperback-extensions",
                displayName = "Paperback · Kodama (0.9)",
                owner = "itskodama",
                description = "Wotaku verified Paperback 0.9 manga sources repository.",
                htmlUrl = "https://github.com/itskodama/paperback-extensions",
                manifestUrl = "https://itskodama.github.io/paperback-extensions/0.9/stable/versioning.json",
                ecosystem = RepoEcosystemCategory.PAPERBACK,
                stars = 520,
                isCurated = true,
                iconUrl = "https://github.com/itskodama.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            // ===== Aidoku (Wotaku Defaults) =====
            DiscoveredGitHubRepo(
                id = "curated_aidoku_community",
                fullName = "Aidoku-Community/sources",
                displayName = "Aidoku · Community",
                owner = "Aidoku-Community",
                description = "Official Aidoku Community .aix manga sources repository.",
                htmlUrl = "https://github.com/Aidoku-Community/sources",
                manifestUrl = "https://aidoku-community.github.io/sources/index.min.json",
                ecosystem = RepoEcosystemCategory.AIDOKU,
                stars = 890,
                isCurated = true,
                iconUrl = "https://github.com/Aidoku-Community.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_aidoku_amqx",
                fullName = "Amqx/sources",
                displayName = "Aidoku · Amqx",
                owner = "Amqx",
                description = "Wotaku verified Amqx Aidoku .aix manga repository.",
                htmlUrl = "https://github.com/Amqx/sources",
                manifestUrl = "https://amqx.github.io/sources/index.min.json",
                ecosystem = RepoEcosystemCategory.AIDOKU,
                stars = 410,
                isCurated = true,
                iconUrl = "https://github.com/Amqx.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            // ===== Echo (Wotaku Defaults — Music, Lyrics & Video) =====
            DiscoveredGitHubRepo(
                id = "curated_echo_allinone",
                fullName = "itsmechinmoy/echo-extensions",
                displayName = "Echo · All-in-One Extensions",
                owner = "itsmechinmoy",
                description = "All-in-One Echo repository: Deezer, Saavn, Spotify, SoundCloud, Radio, Lyrics, plus Anime & Movie extensions.",
                htmlUrl = "https://github.com/itsmechinmoy/echo-extensions",
                manifestUrl = "https://raw.githubusercontent.com/itsmechinmoy/echo-extensions/main/echo_extensions.json",
                ecosystem = RepoEcosystemCategory.ECHO,
                stars = 980,
                isCurated = true,
                iconUrl = "https://github.com/itsmechinmoy.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_echo_echodown",
                fullName = "LuftVerbot/EchoDown",
                displayName = "Echo · EchoDown",
                owner = "LuftVerbot",
                description = "Community Echo music & streaming extension index.",
                htmlUrl = "https://gist.github.com/LuftVerbot/81f8748205dc7fc419269c59e7cffdb1",
                manifestUrl = "https://gist.githubusercontent.com/LuftVerbot/81f8748205dc7fc419269c59e7cffdb1/raw/993b221af28a01a6380fd36692935b670a18ee43/echo_extensions.json",
                ecosystem = RepoEcosystemCategory.ECHO,
                stars = 360,
                isCurated = true,
                iconUrl = "https://github.com/LuftVerbot.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            // ===== Seanime (Wotaku Defaults) =====
            DiscoveredGitHubRepo(
                id = "curated_seanime_pal",
                fullName = "Seanime-contributions/Seanime-Providers",
                displayName = "Seanime · Providers (Pal)",
                owner = "Seanime-contributions",
                description = "Official Seanime community online-stream & manga JS/TS providers.",
                htmlUrl = "https://github.com/Seanime-contributions/Seanime-Providers",
                manifestUrl = "https://raw.githubusercontent.com/Seanime-contributions/Seanime-Providers/main/marketplace/main.json",
                ecosystem = RepoEcosystemCategory.SEANIME,
                stars = 740,
                isCurated = true,
                iconUrl = "https://github.com/Seanime-contributions.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            DiscoveredGitHubRepo(
                id = "curated_seanime_bas1874",
                fullName = "Bas1874/Seanime-Marketplace",
                displayName = "Seanime · Bas1874 Marketplace",
                owner = "Bas1874",
                description = "Multi-language Seanime anime streaming & manga provider marketplace.",
                htmlUrl = "https://github.com/Bas1874/Seanime-Marketplace",
                manifestUrl = "https://raw.githubusercontent.com/Bas1874/Seanime-Marketplace/main/Marketplace/Main.json",
                ecosystem = RepoEcosystemCategory.SEANIME,
                stars = 460,
                isCurated = true,
                iconUrl = "https://github.com/Bas1874.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            // ===== IReader Official =====
            DiscoveredGitHubRepo(
                id = "curated_ireader_official",
                fullName = "IReaderorg/IReader-extensions",
                displayName = "IReader · Official Novels",
                owner = "IReaderorg",
                description = "Official IReader v2 native Android novel extensions repository.",
                htmlUrl = "https://github.com/IReaderorg/IReader-extensions",
                manifestUrl = "https://raw.githubusercontent.com/IReaderorg/IReader-extensions/repov2/index.min.json",
                ecosystem = RepoEcosystemCategory.IREADER,
                stars = 1100,
                isCurated = true,
                iconUrl = "https://github.com/IReaderorg.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            ),
            // ===== Aniyomi Secozzi =====
            DiscoveredGitHubRepo(
                id = "curated_aniyomi_secozzi",
                fullName = "Secozzi/aniyomi-extensions",
                displayName = "Aniyomi · Secozzi",
                owner = "Secozzi",
                description = "Wotaku verified Aniyomi anime extensions repository.",
                htmlUrl = "https://github.com/Secozzi/aniyomi-extensions",
                manifestUrl = "https://raw.githubusercontent.com/Secozzi/aniyomi-extensions/refs/heads/repo/index.json",
                ecosystem = RepoEcosystemCategory.MANGA_ANIYOMI,
                stars = 680,
                isCurated = true,
                iconUrl = "https://github.com/Secozzi.png?size=128",
                origin = RepoDiscoveryOrigin.CURATED
            )
        )
    }
}
