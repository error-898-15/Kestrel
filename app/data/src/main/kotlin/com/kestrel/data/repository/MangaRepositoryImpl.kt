// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.repository

import android.content.Context
import com.kestrel.core.di.IoDispatcher
import com.kestrel.data.local.MangaExtensionDao
import com.kestrel.data.local.MangaLibraryDao
import com.kestrel.data.local.MangaLibraryEntity
import com.kestrel.data.local.MangaRepoDao
import com.kestrel.data.local.toDomain
import com.kestrel.data.local.toEntity
import com.kestrel.data.preferences.AppPreferences
import com.kestrel.data.remote.AniyomiRepoParser
import com.kestrel.data.remote.RepoUrlResolver
import com.kestrel.domain.model.DownloadedChapterManifest
import com.kestrel.domain.model.MangaBrowseMode
import com.kestrel.domain.model.MangaCatalogPage
import com.kestrel.domain.model.MangaChapter
import com.kestrel.domain.model.MangaDetails
import com.kestrel.domain.model.MangaExtensionInstallState
import com.kestrel.domain.model.MangaExtensionMetadata
import com.kestrel.domain.model.MangaExtensionTestResult
import com.kestrel.domain.model.MangaPage
import com.kestrel.domain.model.MangaPluginKind
import com.kestrel.domain.model.MangaProgressInfo
import com.kestrel.domain.model.MangaReaderSettings
import com.kestrel.domain.model.MangaRepoConfig
import com.kestrel.domain.model.MangaSectionRow
import com.kestrel.domain.model.MangaSourceDescriptor
import com.kestrel.domain.model.MangaSummary
import com.kestrel.domain.model.NovelChapterContent
import com.kestrel.domain.model.NovelReaderSettings
import com.kestrel.domain.provider.MangaSourceProvider
import com.kestrel.domain.repository.MangaRepository
import com.kestrel.pluginhost.aniyomi.AniyomiExtensionLoader
import com.kestrel.pluginhost.aniyomi.LnReaderAndKotatsuRuntime
import com.kestrel.pluginhost.aniyomi.TsundokuNovelSourceProvider
import com.kestrel.pluginhost.ireader.IReaderExtensionLoader
import com.kestrel.pluginhost.ireader.IReaderNovelProvider
import com.kestrel.pluginhost.seanime.SeanimeRuntimeEngine
import com.kestrel.pluginhost.sourcerepo.SourceRepoHandlerEngine
import com.kestrel.pluginhost.suwatte.SuwattePaperbackAidokuEngine
import com.kestrel.pluginhost.anymex.AnymeXAndLegadoRuntimeBridge
import com.kestrel.pluginhost.anymex.AnymeXMangaNovelAdapter
import com.kestrel.pluginhost.legado.LegadoNovelProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MangaRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mangaRepoDao: MangaRepoDao,
    private val mangaExtensionDao: MangaExtensionDao,
    private val mangaLibraryDao: MangaLibraryDao,
    private val urlResolver: RepoUrlResolver,
    private val repoParser: AniyomiRepoParser,
    private val extensionLoader: AniyomiExtensionLoader,
    private val ireaderExtensionLoader: IReaderExtensionLoader,
    private val lnKotatsuRuntime: LnReaderAndKotatsuRuntime,
    private val anymeXAndLegadoRuntimeBridge: AnymeXAndLegadoRuntimeBridge,
    private val suwattePaperbackAidokuEngine: SuwattePaperbackAidokuEngine,
    private val seanimeRuntimeEngine: SeanimeRuntimeEngine,
    private val sourceRepoHandlerEngine: SourceRepoHandlerEngine,
    private val appPreferences: AppPreferences,
    private val okHttpClient: OkHttpClient,
    private val json: Json,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : MangaRepository {

    private val seedMutex = Mutex()
    private val loadMutex = Mutex()
    private val summaryCache = ConcurrentHashMap<String, MangaSummary>()
    private val anymeXMangaProviders = ConcurrentHashMap<String, MangaSourceProvider>()
    private val scriptNovelProviders = ConcurrentHashMap<String, MangaSourceProvider>()
    private val failedLoadCooldownUntil = ConcurrentHashMap<String, Long>()

    override val repositories: Flow<List<MangaRepoConfig>> =
        mangaRepoDao.observeAll().map { list -> list.map { it.toDomain() } }

    override val extensions: Flow<List<MangaExtensionMetadata>> =
        mangaExtensionDao.observeAll().map { list -> list.map { it.toDomain(json) } }

    override val readerSettings: Flow<MangaReaderSettings> =
        appPreferences.mangaReaderSettings

    override val novelReaderSettings: Flow<NovelReaderSettings> =
        appPreferences.novelReaderSettings

    override val libraryEntries: Flow<List<MangaProgressInfo>> =
        mangaLibraryDao.observeAll().map { list ->
            list.map { entity ->
                val readIds = runCatching {
                    json.decodeFromString<List<String>>(entity.readChapterIdsJson)
                }.getOrDefault(emptyList()).toSet()
                MangaProgressInfo(
                    mangaId = entity.mangaId,
                    extensionId = entity.extensionId,
                    sourceId = entity.sourceId,
                    sourceName = entity.sourceName,
                    title = entity.title,
                    url = entity.url,
                    coverUrl = entity.coverUrl,
                    isFavorite = entity.isFavorite,
                    lastChapterId = entity.lastChapterId,
                    lastChapterName = entity.lastChapterName,
                    lastPageRead = entity.lastPageRead,
                    totalPages = entity.totalPages,
                    readChapterIds = readIds,
                    updatedAtEpochMs = entity.updatedAtEpochMs
                )
            }
        }

    override suspend fun ensureDefaultMangaRepositoriesSeeded() = withContext(ioDispatcher) {
        seedMutex.withLock {
            val existingBefore = mangaRepoDao.observeAll().first()
            existingBefore.forEach { entity ->
                if (entity.url in DefaultMangaRepositories.DEPRECATED_DEAD_URLS ||
                    entity.resolvedUrl in DefaultMangaRepositories.DEPRECATED_DEAD_URLS
                ) {
                    mangaExtensionDao.deleteByRepo(entity.id)
                    mangaRepoDao.deleteById(entity.id)
                }
            }
            val alreadySeeded = appPreferences.getSeededMangaRepoUrls()
            val pending = DefaultMangaRepositories.ALL.filterNot { it in alreadySeeded }
            val existingRepos = mangaRepoDao.observeAll().first()
            val existingUrls = existingRepos
                .flatMap { listOf(it.url, it.resolvedUrl) }
                .toSet()
            if (pending.isNotEmpty()) {
                val semaphore = Semaphore(3)
                coroutineScope {
                    pending.map { repoUrl ->
                        async {
                            semaphore.withPermit {
                                if (repoUrl in existingUrls) {
                                    appPreferences.markMangaRepoSeeded(repoUrl)
                                    return@withPermit
                                }
                                runCatching {
                                    addRepositoryInternal(repoUrl)
                                    appPreferences.markMangaRepoSeeded(repoUrl)
                                }
                            }
                        }
                    }.awaitAll()
                }
            }
            // Auto-upgrade any previously seeded Kotatsu repo that only had the ~12 curated fallback items
            val kotatsuRepo = existingRepos.firstOrNull {
                it.url.contains("kotatsu", ignoreCase = true) ||
                    it.resolvedUrl.contains("kotatsu", ignoreCase = true)
            }
            if (kotatsuRepo != null) {
                val currentCount = mangaExtensionDao.getByRepo(kotatsuRepo.id).size
                if (currentCount < 50) {
                    runCatching { addRepositoryInternal(kotatsuRepo.url) }
                }
            }
            Unit
        }
    }

    override suspend fun ensureInstalledExtensionsLoaded() {
        ensureInstalledExtensionsLoadedInternal()
    }

    override suspend fun restoreDefaultMangaRepositories(): Result<Int> = withContext(ioDispatcher) {
        runCatching {
            appPreferences.clearSeededMangaRepos()
            val existingUrls = mangaRepoDao.observeAll().first()
                .flatMap { listOf(it.url, it.resolvedUrl) }
                .toSet()
            var added = 0
            for (url in DefaultMangaRepositories.ALL) {
                if (url !in existingUrls) {
                    if (runCatching { addRepositoryInternal(url) }.isSuccess) {
                        added++
                        appPreferences.markMangaRepoSeeded(url)
                    }
                } else {
                    appPreferences.markMangaRepoSeeded(url)
                }
            }
            added
        }
    }

    override suspend fun addRepository(rawInput: String): Result<MangaRepoConfig> =
        withContext(ioDispatcher) { runCatching { addRepositoryInternal(rawInput) } }

    private suspend fun addRepositoryInternal(rawInput: String): MangaRepoConfig {
        val trimmed = rawInput.trim()
        val isKotatsu = trimmed.contains("kotatsu", ignoreCase = true)
        val parsed = if (isKotatsu) {
            val bundledSources = lnKotatsuRuntime.listBundledKotatsuSources()
            if (bundledSources.isNotEmpty()) {
                repoParser.buildBundledKotatsuRepo(trimmed, trimmed, bundledSources)
            } else {
                val treeUrl = "https://api.github.com/repos/KotatsuApp/kotatsu-parsers/git/trees/master?recursive=1"
                runCatching {
                    val req = Request.Builder()
                        .url(treeUrl)
                        .header("User-Agent", RepoUrlResolver.BROWSER_USER_AGENT)
                        .header("Accept", "application/vnd.github+json")
                        .build()
                    okHttpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("HTTP ${resp.code}")
                        val bytes = resp.body?.bytes() ?: error("Empty tree response")
                        repoParser.parseBytes(trimmed, treeUrl, bytes)
                    }
                }.getOrElse {
                    repoParser.parseKotatsuFallback(trimmed, treeUrl)
                }
            }
        } else {
            val (resolvedUrl, rawBytes) = urlResolver.fetchBytes(trimmed)
            repoParser.parseBytes(trimmed, resolvedUrl, rawBytes)
        }
        mangaRepoDao.upsert(parsed.repo.toEntity())
        val existingEntities = mangaExtensionDao.getByRepo(parsed.repo.id)
        val existingById = existingEntities.associateBy { it.id }
        val existingByNameAndLang = existingEntities.associateBy {
            "${it.name.lowercase().replace(Regex("[^a-z0-9]"), "")}:${it.lang.lowercase()}"
        }
        val merged = parsed.extensions.map { ext ->
            val old = existingById[ext.id]
                ?: existingByNameAndLang["${ext.name.lowercase().replace(Regex("[^a-z0-9]"), "")}:${ext.lang.lowercase()}"]
            if (old != null) {
                ext.copy(
                    localApkPath = old.localApkPath,
                    isEnabled = old.isEnabled,
                    installState = runCatching { MangaExtensionInstallState.valueOf(old.installState) }
                        .getOrDefault(ext.installState)
                )
            } else {
                ext
            }
        }
        if (isKotatsu && existingEntities.isNotEmpty() && existingEntities.size < merged.size) {
            mangaExtensionDao.deleteByRepo(parsed.repo.id)
        }
        mangaExtensionDao.upsertAll(merged.map { it.toEntity(json) })
        return parsed.repo
    }

    override suspend fun refreshRepository(repoId: String): Result<MangaRepoConfig> =
        withContext(ioDispatcher) {
            val existing = mangaRepoDao.getById(repoId)?.toDomain()
                ?: return@withContext Result.failure(IllegalArgumentException("Repository not found"))
            runCatching {
                addRepositoryInternal(existing.url)
            }.onFailure { err ->
                mangaRepoDao.upsert(
                    existing.copy(
                        isHealthy = false,
                        lastCheckedEpochMs = System.currentTimeMillis(),
                        lastError = err.message ?: "Refresh failed"
                    ).toEntity()
                )
            }
        }

    override suspend fun refreshAllRepositories(): Result<Int> = withContext(ioDispatcher) {
        runCatching {
            val repos = mangaRepoDao.observeAll().first()
            var refreshed = 0
            repos.forEach { repo ->
                if (refreshRepository(repo.id).isSuccess) refreshed++
            }
            refreshed
        }
    }

    override suspend fun removeRepository(repoId: String) = withContext(ioDispatcher) {
        val exts = mangaExtensionDao.getByRepo(repoId)
        exts.forEach {
            extensionLoader.unloadExtension(it.id)
            ireaderExtensionLoader.unloadExtension(it.id)
            lnKotatsuRuntime.unload(it.id)
            suwattePaperbackAidokuEngine.unload(it.id)
            seanimeRuntimeEngine.unloadManga(it.id)
            anymeXMangaProviders.remove(it.id)
            scriptNovelProviders.remove(it.id)
        }
        File(context.filesDir, "manga_extensions/$repoId").deleteRecursively()
        File(context.filesDir, "novel_plugins/$repoId").deleteRecursively()
        File(context.filesDir, "kotatsu_parsers/$repoId").deleteRecursively()
        File(context.filesDir, "ireader_extensions/$repoId").deleteRecursively()
        mangaExtensionDao.deleteByRepo(repoId)
        mangaRepoDao.deleteById(repoId)
    }

    override suspend fun installExtension(extensionId: String): Result<MangaExtensionMetadata> =
        withContext(ioDispatcher) {
            val entity = mangaExtensionDao.getById(extensionId)
                ?: return@withContext Result.failure(IllegalArgumentException("Extension not found"))
            val current = entity.toDomain(json)
            mangaExtensionDao.upsert(
                current.copy(installState = MangaExtensionInstallState.INSTALLING, lastError = null)
                    .toEntity(json)
            )
            runCatching {
                when (current.pluginKind) {
                    MangaPluginKind.LNREADER -> installLnReaderPlugin(current)
                    MangaPluginKind.KOTATSU -> installKotatsuParser(current)
                    MangaPluginKind.ANIYOMI,
                    MangaPluginKind.TSUNDOKU -> installAniyomiApk(current)
                    MangaPluginKind.IREADER -> installIReaderApk(current)
                    MangaPluginKind.ANYMEX_MANGA,
                    MangaPluginKind.ANYMEX_NOVEL,
                    MangaPluginKind.LEGADO,
                    MangaPluginKind.LEGADO_MANGA -> installScriptBasedExtension(current)
                    MangaPluginKind.SUWATTE,
                    MangaPluginKind.SUWATTE_NOVEL,
                    MangaPluginKind.PAPERBACK,
                    MangaPluginKind.PAPERBACK_NOVEL,
                    MangaPluginKind.AIDOKU -> installSuwattePaperbackOrAidoku(current)
                    MangaPluginKind.SEANIME_MANGA -> installSeanimeMangaExtension(current)
                    MangaPluginKind.ECHO_MANGA,
                    MangaPluginKind.ECHO_NOVEL -> installAniyomiApk(current)
                }
            }.onFailure { err ->
                mangaExtensionDao.upsert(
                    current.copy(
                        installState = MangaExtensionInstallState.ERROR,
                        lastError = err.message ?: "Install failed"
                    ).toEntity(json)
                )
            }
        }

    private fun buildDownloadUrlCandidates(rawUrl: String): List<String> {
        val clean = urlResolver.rewriteGitHostUrl(rawUrl.trim()).replace(" ", "%20")
        val list = mutableListOf(clean)
        val rawRegex = Regex("^https?://raw\\.githubusercontent\\.com/([^/]+)/([^/]+)/(?:refs/heads/)?([^/]+)/(.*)$")
        rawRegex.matchEntire(clean)?.let { m ->
            val (owner, repo, branch, path) = m.destructured
            list.add("https://cdn.jsdelivr.net/gh/$owner/$repo@$branch/$path")
        }
        // Fallback for GitHub Pages (`<owner>.github.io/<repo>/<path>`) -> raw + jsDelivr gh-pages
        val ghPagesRegex = Regex("^https?://([^./]+)\\.github\\.io/([^/]+)/(.*)$", RegexOption.IGNORE_CASE)
        ghPagesRegex.matchEntire(clean)?.let { m ->
            val (owner, repo, path) = m.destructured
            list.add("https://raw.githubusercontent.com/$owner/$repo/gh-pages/$path")
            list.add("https://cdn.jsdelivr.net/gh/$owner/$repo@gh-pages/$path")
        }
        return list.distinct()
    }

    private fun downloadBytesWithMirrors(rawUrl: String, label: String): ByteArray {
        val candidates = buildDownloadUrlCandidates(rawUrl)
        var lastErr: Throwable? = null
        for (url in candidates) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", RepoUrlResolver.BROWSER_USER_AGENT)
                    .header("Accept", "*/*")
                    .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code} downloading $label")
                    val bytes = resp.body?.bytes() ?: error("Empty download response for $label")
                    if (bytes.size > 16) return bytes
                    error("Downloaded package is empty for $label")
                }
            } catch (t: Throwable) {
                lastErr = t
            }
        }
        throw lastErr ?: IllegalStateException("Download failed for $label")
    }

    private suspend fun installSuwattePaperbackOrAidoku(current: MangaExtensionMetadata): MangaExtensionMetadata {
        require(current.apkUrl.isNotBlank()) { "No bundle URL provided for ${current.name}" }
        val kindDir = when (current.pluginKind) {
            MangaPluginKind.SUWATTE, MangaPluginKind.SUWATTE_NOVEL -> "suwatte_sources"
            MangaPluginKind.PAPERBACK, MangaPluginKind.PAPERBACK_NOVEL -> "paperback_sources"
            MangaPluginKind.AIDOKU -> "aidoku_sources"
            else -> "manga_sources"
        }
        val fileExt = when (current.pluginKind) {
            MangaPluginKind.SUWATTE, MangaPluginKind.SUWATTE_NOVEL -> "stt"
            MangaPluginKind.PAPERBACK, MangaPluginKind.PAPERBACK_NOVEL -> "js"
            MangaPluginKind.AIDOKU -> "aix"
            else -> "bin"
        }
        val dir = File(context.filesDir, "$kindDir/${current.repoId}").apply { mkdirs() }
        val outFile = File(dir, "${safeHash(current.packageName)}.$fileExt")
        val bytes = downloadBytesWithMirrors(current.apkUrl, current.name)
        if (current.pluginKind == MangaPluginKind.AIDOKU) {
            require(bytes.size > 64 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
                "Downloaded Aidoku package is not a valid .aix archive for ${current.name}"
            }
        } else if (current.pluginKind == MangaPluginKind.PAPERBACK || current.pluginKind == MangaPluginKind.PAPERBACK_NOVEL) {
            val head = bytes.copyOfRange(0, bytes.size.coerceAtMost(256)).decodeToString().trimStart()
            require(!head.startsWith("<!DOCTYPE", true) && !head.startsWith("<html", true)) {
                "Paperback source URL returned HTML instead of JavaScript for ${current.name}"
            }
        }
        outFile.writeBytes(bytes)
        val baseInstalled = current.copy(
            localApkPath = outFile.absolutePath,
            isEnabled = true,
            installState = MangaExtensionInstallState.INSTALLED,
            lastError = null
        )
        val provider = suwattePaperbackAidokuEngine.registerExtension(baseInstalled, outFile)
        val syncedSources = listOf(
            MangaSourceDescriptor(
                id = provider.sourceId,
                name = provider.name,
                lang = provider.lang,
                baseUrl = provider.baseUrl,
                isVideo = false
            )
        )
        val finalExt = baseInstalled.copy(sources = syncedSources)
        mangaExtensionDao.upsert(finalExt.toEntity(json))
        return finalExt
    }

    private suspend fun installSeanimeMangaExtension(current: MangaExtensionMetadata): MangaExtensionMetadata {
        val manifestUrl = current.apkUrl.removePrefix("seanime-manga://").trim()
        require(manifestUrl.startsWith("http://") || manifestUrl.startsWith("https://")) {
            "Invalid Seanime manga manifest URL for ${current.name}"
        }
        val manifestBody = downloadBytesWithMirrors(manifestUrl, current.name).decodeToString()
        val trimmed = manifestBody.trimStart()
        val scriptText = if (trimmed.startsWith("{")) {
            val manifestObj = org.json.JSONObject(manifestBody)
            val inlinePayload = manifestObj.optString("payload")
            if (inlinePayload.isNotBlank()) {
                inlinePayload
            } else {
                val rawPayloadUri = manifestObj.optString("payloadURI").ifBlank {
                    error("Missing payload / payloadURI in Seanime manifest for ${current.name}")
                }
                val payloadUri = if (rawPayloadUri.startsWith("http://", true) || rawPayloadUri.startsWith("https://", true)) {
                    rawPayloadUri
                } else {
                    val baseDir = manifestUrl.substringBefore('?').substringBeforeLast('/')
                    "$baseDir/${rawPayloadUri.trimStart('/')}"
                }
                downloadBytesWithMirrors(payloadUri, current.name).decodeToString()
            }
        } else {
            manifestBody
        }
        require(scriptText.isNotBlank()) { "Empty Seanime manga script for ${current.name}" }
        val dir = File(context.filesDir, "seanime_manga/${current.repoId}").apply { mkdirs() }
        val outFile = File(dir, "${safeHash(current.packageName)}.js").apply { writeText(scriptText) }
        val baseInstalled = current.copy(
            localApkPath = outFile.absolutePath,
            isEnabled = true,
            installState = MangaExtensionInstallState.INSTALLED,
            lastError = null
        )
        val provider = seanimeRuntimeEngine.registerMangaProvider(baseInstalled, outFile)
        val syncedSources = listOf(
            MangaSourceDescriptor(
                id = provider.sourceId,
                name = provider.name,
                lang = provider.lang,
                baseUrl = provider.baseUrl,
                isVideo = false
            )
        )
        val finalExt = baseInstalled.copy(sources = syncedSources)
        mangaExtensionDao.upsert(finalExt.toEntity(json))
        return finalExt
    }

    private suspend fun installLnReaderPlugin(current: MangaExtensionMetadata): MangaExtensionMetadata {
        require(current.apkUrl.isNotBlank()) { "No JS plugin URL for ${current.name}" }
        val dir = File(context.filesDir, "novel_plugins/${current.repoId}").apply { mkdirs() }
        val outFile = File(dir, "${safeHash(current.packageName)}.js")
        val req = Request.Builder()
            .url(current.apkUrl)
            .header("User-Agent", RepoUrlResolver.BROWSER_USER_AGENT)
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code} downloading ${current.name}")
            resp.body?.byteStream()?.use { input ->
                outFile.outputStream().use { output -> input.copyTo(output) }
            } ?: error("Empty JS response for ${current.name}")
        }
        require(outFile.exists() && outFile.length() > 32L) {
            "Downloaded LNReader plugin is empty for ${current.name}"
        }
        val baseInstalled = current.copy(
            localApkPath = outFile.absolutePath,
            isEnabled = true,
            installState = MangaExtensionInstallState.INSTALLED,
            lastError = null
        )
        val registered = lnKotatsuRuntime.registerNovelPlugin(baseInstalled, outFile)
        val syncedSources = listOf(
            MangaSourceDescriptor(
                id = registered.sourceId,
                name = registered.name,
                lang = registered.lang,
                baseUrl = registered.baseUrl,
                isVideo = false
            )
        )
        val installed = baseInstalled.copy(sources = syncedSources)
        mangaExtensionDao.upsert(installed.toEntity(json))
        return installed
    }

    /**
     * AnymeX Manga/Novel scripts and Legado book sources are resolved at load time by
     * `AnymeXAndLegadoRuntimeBridge` (from the local file if present, otherwise the remote URL /
     * embedded BookSource JSON), so installing only marks the extension as installed.
     */
    private suspend fun installScriptBasedExtension(current: MangaExtensionMetadata): MangaExtensionMetadata {
        val outFile = if (current.pluginKind == MangaPluginKind.LEGADO || current.pluginKind == MangaPluginKind.LEGADO_MANGA) {
            val rawJson = current.jarUrl?.takeIf { it.isNotBlank() }
                ?: current.localApkPath?.let { File(it).takeIf(File::exists)?.readText() }
                ?: error("Missing Legado BookSource JSON for ${current.name}")
            val dir = File(context.filesDir, "legado_sources/${current.repoId}").apply { mkdirs() }
            File(dir, "${safeHash(current.packageName)}.json").apply { writeText(rawJson) }
        } else {
            val remoteUrl = current.apkUrl
                .removePrefix("anymex-novel://")
                .removePrefix("anymex-manga://")
            require(remoteUrl.startsWith("http://") || remoteUrl.startsWith("https://")) {
                "Invalid AnymeX script URL for ${current.name}"
            }
            val dir = File(context.filesDir, "anymex_sources/${current.repoId}").apply { mkdirs() }
            val file = File(dir, "${safeHash(current.packageName)}.js")
            val req = Request.Builder()
                .url(remoteUrl)
                .header("User-Agent", RepoUrlResolver.BROWSER_USER_AGENT)
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code} downloading ${current.name}")
                val body = resp.body?.string().orEmpty()
                val trimmed = body.trimStart()
                require(body.isNotBlank()) { "Empty AnymeX script for ${current.name}" }
                require(
                    !trimmed.startsWith("<!DOCTYPE", ignoreCase = true) &&
                        !trimmed.startsWith("<html", ignoreCase = true) &&
                        !trimmed.startsWith("<?xml", ignoreCase = true)
                ) {
                    "Invalid AnymeX script URL for ${current.name}: server returned HTML instead of JavaScript"
                }
                file.writeText(body)
            }
            file
        }
        val installed = current.copy(
            localApkPath = outFile.absolutePath,
            isEnabled = true,
            installState = MangaExtensionInstallState.INSTALLED,
            lastError = null
        )
        val provider = anymeXAndLegadoRuntimeBridge.loadMangaOrNovelExtension(installed).getOrThrow()
        if (installed.isNovelExtension) {
            scriptNovelProviders[installed.id] = provider
        } else {
            anymeXMangaProviders[installed.id] = provider
        }
        val syncedSources = listOf(
            MangaSourceDescriptor(
                id = provider.sourceId,
                name = provider.name,
                lang = provider.lang,
                baseUrl = provider.baseUrl,
                isVideo = false
            )
        )
        val finalExt = installed.copy(sources = syncedSources)
        mangaExtensionDao.upsert(finalExt.toEntity(json))
        return finalExt
    }

    private suspend fun installKotatsuParser(current: MangaExtensionMetadata): MangaExtensionMetadata {
        val dir = File(context.filesDir, "kotatsu_parsers/${current.repoId}").apply { mkdirs() }
        val outFile = File(dir, "${safeHash(current.packageName)}.kotatsu")
        val enumName = current.apkUrl.removePrefix("kotatsu://").takeIf {
            current.apkUrl.startsWith("kotatsu://", ignoreCase = true)
        } ?: current.packageName.substringAfterLast('.').uppercase()
        val domain = current.sources.firstOrNull()?.baseUrl
            ?.removePrefix("https://")?.removePrefix("http://")?.trimEnd('/') ?: ""
        outFile.writeText("// Kotatsu bundled parser\nenumName = \"$enumName\"\nval domain = \"$domain\"\n")
        val baseInstalled = current.copy(
            localApkPath = outFile.absolutePath,
            isEnabled = true,
            installState = MangaExtensionInstallState.INSTALLED,
            lastError = null
        )
        val provider = lnKotatsuRuntime.registerKotatsuParser(baseInstalled, outFile)
        val syncedSources = listOf(
            MangaSourceDescriptor(
                id = provider.sourceId,
                name = provider.name,
                lang = provider.lang,
                baseUrl = provider.baseUrl,
                isVideo = false
            )
        )
        val installed = baseInstalled.copy(sources = syncedSources)
        mangaExtensionDao.upsert(installed.toEntity(json))
        return installed
    }

    private suspend fun installAniyomiApk(current: MangaExtensionMetadata): MangaExtensionMetadata {
        require(current.apkUrl.isNotBlank()) {
            "No APK download URL provided for ${current.name}"
        }
        val dir = File(context.filesDir, "manga_extensions/${current.repoId}").apply { mkdirs() }
        val outFile = File(dir, "${current.packageName}.apk")
        if (outFile.exists()) {
            outFile.setWritable(true, false)
            outFile.delete()
        }
        val req = Request.Builder()
            .url(current.apkUrl)
            .header("User-Agent", RepoUrlResolver.BROWSER_USER_AGENT)
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code} downloading ${current.name} APK")
            resp.body?.byteStream()?.use { input ->
                outFile.outputStream().use { output -> input.copyTo(output) }
            } ?: error("Empty APK response body for ${current.name}")
        }
        require(outFile.exists() && outFile.length() > 64L) {
            "Downloaded APK file is empty for ${current.name}"
        }
        val header = ByteArray(2)
        outFile.inputStream().use { it.read(header) }
        require(header[0] == 'P'.code.toByte() && header[1] == 'K'.code.toByte()) {
            "Downloaded file is not a valid APK archive"
        }
        outFile.setWritable(false, false)
        outFile.setReadOnly()
        val baseInstalled = current.copy(
            localApkPath = outFile.absolutePath,
            isEnabled = true,
            installState = MangaExtensionInstallState.INSTALLED,
            lastError = null
        )
        val loaded = extensionLoader.loadExtension(baseInstalled).getOrThrow()
        val syncedSources = if (loaded.descriptors.isNotEmpty()) {
            loaded.descriptors
        } else {
            providersToDescriptors(loaded.mangaProviders, baseInstalled.sources)
        }
        val installed = baseInstalled.copy(sources = syncedSources)
        mangaExtensionDao.upsert(installed.toEntity(json))
        return installed
    }


    private suspend fun installIReaderApk(current: MangaExtensionMetadata): MangaExtensionMetadata {
        require(current.apkUrl.isNotBlank()) {
            "No APK download URL provided for ${current.name}"
        }
        val dir = File(context.filesDir, "ireader_extensions/${current.repoId}").apply { mkdirs() }
        val outFile = File(dir, "${current.packageName}.apk")
        if (outFile.exists()) {
            outFile.setWritable(true, false)
            outFile.delete()
        }
        val req = Request.Builder()
            .url(current.apkUrl)
            .header("User-Agent", RepoUrlResolver.BROWSER_USER_AGENT)
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code} downloading ${current.name} APK")
            resp.body?.byteStream()?.use { input ->
                outFile.outputStream().use { output -> input.copyTo(output) }
            } ?: error("Empty APK response body for ${current.name}")
        }
        require(outFile.exists() && outFile.length() > 64L) {
            "Downloaded APK file is empty for ${current.name}"
        }
        val header = ByteArray(2)
        outFile.inputStream().use { it.read(header) }
        require(header[0] == 'P'.code.toByte() && header[1] == 'K'.code.toByte()) {
            "Downloaded file is not a valid APK archive"
        }
        outFile.setWritable(false, false)
        outFile.setReadOnly()
        val baseInstalled = current.copy(
            localApkPath = outFile.absolutePath,
            isEnabled = true,
            installState = MangaExtensionInstallState.INSTALLED,
            lastError = null
        )
        val loaded = ireaderExtensionLoader.loadExtension(baseInstalled).getOrThrow()
        val syncedSources = if (loaded.descriptors.isNotEmpty()) {
            loaded.descriptors
        } else {
            providersToDescriptors(loaded.providers, baseInstalled.sources)
        }
        val installed = baseInstalled.copy(sources = syncedSources)
        mangaExtensionDao.upsert(installed.toEntity(json))
        return installed
    }

    override suspend fun installAllInRepo(repoId: String): Result<Int> = withContext(ioDispatcher) {
        runCatching {
            val list = mangaExtensionDao.getByRepo(repoId)
            var count = 0
            for (ext in list) {
                if (ext.installState != MangaExtensionInstallState.INSTALLED.name) {
                    if (installExtension(ext.id).isSuccess) count++
                }
            }
            count
        }
    }

    override suspend fun updateAllExtensions(): Result<Int> = withContext(ioDispatcher) {
        runCatching {
            refreshAllRepositories()
            val installed = mangaExtensionDao.observeAll().first()
                .filter { it.installState == MangaExtensionInstallState.INSTALLED.name }
            var updated = 0
            installed.forEach { ext ->
                if (installExtension(ext.id).isSuccess) updated++
            }
            updated
        }
    }

    override suspend fun uninstallExtension(extensionId: String) = withContext(ioDispatcher) {
        val current = mangaExtensionDao.getById(extensionId)?.toDomain(json) ?: return@withContext
        sourceRepoHandlerEngine.unloadExtension(current)
        current.sources.forEach { src ->
            summaryCache.keys.removeIf { k -> k.startsWith("${src.id}||") }
        }
        summaryCache.keys.removeIf { k -> k.startsWith("${current.packageName}||") || k.startsWith("${extensionId}||") }
        extensionLoader.unloadExtension(extensionId)
        ireaderExtensionLoader.unloadExtension(extensionId)
        lnKotatsuRuntime.unload(extensionId)
        suwattePaperbackAidokuEngine.unload(extensionId)
        seanimeRuntimeEngine.unloadManga(extensionId)
        anymeXMangaProviders.remove(extensionId)
        scriptNovelProviders.remove(extensionId)
        current.localApkPath?.let { path ->
            File(path).apply {
                setWritable(true, false)
                delete()
            }
        }
        mangaExtensionDao.upsert(
            current.copy(
                localApkPath = null,
                isEnabled = false,
                installState = MangaExtensionInstallState.NOT_INSTALLED,
                lastError = null
            ).toEntity(json)
        )
    }

    override suspend fun uninstallAllExtensions(): Result<Int> = withContext(ioDispatcher) {
        runCatching {
            val installed = mangaExtensionDao.observeAll().first()
                .filter { it.installState == MangaExtensionInstallState.INSTALLED.name }
            installed.forEach { uninstallExtension(it.id) }
            installed.size
        }
    }

    override suspend fun testExtension(extensionId: String): MangaExtensionTestResult =
        withContext(ioDispatcher) {
            val ext = mangaExtensionDao.getById(extensionId)?.toDomain(json)
                ?: return@withContext MangaExtensionTestResult(
                    extensionId = extensionId,
                    isReachable = false,
                    statusCode = 0,
                    latencyMs = 0L,
                    checkedUrl = "",
                    error = "Extension not found",
                    summary = "Extension not found"
                )
            val target = ext.sources.firstOrNull { it.baseUrl.isNotBlank() }?.baseUrl ?: ext.apkUrl
            val started = System.currentTimeMillis()
            val isInstalled = ext.installState == MangaExtensionInstallState.INSTALLED
            var tempExtId: String? = null
            var tempFile: File? = null

            try {
                var mangaProvider: MangaSourceProvider? = null
                var suwNovelProvider: SuwattePaperbackAidokuEngine.NovelCapableProvider? = null
                var lnNovelProviderId: String? = null

                if (isInstalled) {
                    ensureInstalledExtensionsLoadedInternal()
                    val firstSrcId = ext.sources.firstOrNull()?.id.orEmpty()
                    mangaProvider = findMangaProvider(ext.id, firstSrcId)
                        ?: findScriptNovelProvider(ext.id, firstSrcId)
                    suwNovelProvider = suwattePaperbackAidokuEngine.findNovelProvider(ext.id, firstSrcId)
                    if (mangaProvider == null && ext.pluginKind == MangaPluginKind.LNREADER) {
                        lnNovelProviderId = lnKotatsuRuntime.getAllNovelSources()
                            .firstOrNull { it.extensionId == ext.id }?.sourceId
                    }
                } else {
                    val probeId = "__test_ext__:${ext.id}"
                    tempExtId = probeId
                    val probeExt = ext.copy(id = probeId)
                    val cacheDir = File(context.cacheDir, "kestrel_ext_test").apply { mkdirs() }
                    when (ext.pluginKind) {
                        MangaPluginKind.SUWATTE, MangaPluginKind.SUWATTE_NOVEL,
                        MangaPluginKind.PAPERBACK, MangaPluginKind.PAPERBACK_NOVEL,
                        MangaPluginKind.AIDOKU -> {
                            val fileExt = when (ext.pluginKind) {
                                MangaPluginKind.AIDOKU -> "aix"
                                MangaPluginKind.SUWATTE, MangaPluginKind.SUWATTE_NOVEL -> "stt"
                                else -> "js"
                            }
                            val f = File(cacheDir, "${safeHash(probeId)}.$fileExt")
                            f.writeBytes(downloadBytesWithMirrors(ext.apkUrl, ext.name))
                            tempFile = f
                            val p = suwattePaperbackAidokuEngine.registerExtension(
                                probeExt.copy(localApkPath = f.absolutePath),
                                f
                            )
                            mangaProvider = p
                            suwNovelProvider = suwattePaperbackAidokuEngine.findNovelProvider(probeId, p.sourceId)
                        }
                        MangaPluginKind.SEANIME_MANGA -> {
                            val manifestUrl = ext.apkUrl.removePrefix("seanime-manga://").trim()
                            val body = downloadBytesWithMirrors(manifestUrl, ext.name).decodeToString()
                            val scriptText = if (body.trimStart().startsWith("{")) {
                                val mo = org.json.JSONObject(body)
                                val inline = mo.optString("payload")
                                if (inline.isNotBlank()) inline else {
                                    val rawUri = mo.optString("payloadURI")
                                    val resolvedUri = if (rawUri.startsWith("http", true)) rawUri
                                    else "${manifestUrl.substringBefore('?').substringBeforeLast('/')}/${rawUri.trimStart('/')}"
                                    downloadBytesWithMirrors(resolvedUri, ext.name).decodeToString()
                                }
                            } else body
                            val f = File(cacheDir, "${safeHash(probeId)}.js").apply { writeText(scriptText) }
                            tempFile = f
                            mangaProvider = seanimeRuntimeEngine.registerMangaProvider(
                                probeExt.copy(localApkPath = f.absolutePath),
                                f
                            )
                        }
                        MangaPluginKind.LNREADER -> {
                            val f = File(cacheDir, "${safeHash(probeId)}.js")
                            f.writeBytes(downloadBytesWithMirrors(ext.apkUrl, ext.name))
                            tempFile = f
                            val reg = lnKotatsuRuntime.registerNovelPlugin(probeExt.copy(localApkPath = f.absolutePath), f)
                            lnNovelProviderId = reg.sourceId
                        }
                        else -> Unit
                    }
                }

                // Live multi-stage test for LNReader Novel plugins
                if (lnNovelProviderId != null) {
                    val novelProv = lnKotatsuRuntime.findNovelSource(tempExtId ?: ext.id, lnNovelProviderId)
                        ?: error("LNReader provider failed to register")
                    val pop = withTimeoutOrNull(22_000L) { novelProv.getPopular(1) }
                    val items = pop?.getOrNull()?.items.orEmpty()
                    val first = items.firstOrNull()
                    val det = first?.let { m -> withTimeoutOrNull(18_000L) { novelProv.loadDetails(m.url) }?.getOrNull() }
                    val chCount = det?.chapters?.size ?: 0
                    val firstCh = det?.chapters?.firstOrNull()
                    val textCount = firstCh?.let { ch ->
                        withTimeoutOrNull(18_000L) { novelProv.loadChapterContent(ch) }?.getOrNull()?.paragraphs?.size ?: 0
                    } ?: 0
                    val elapsed = System.currentTimeMillis() - started
                    val ok = items.isNotEmpty()
                    val summary = "Home: ${if (ok) "✓ ${items.size}" else "✗ 0"} • Chapters: ${if (chCount > 0) "✓ $chCount" else "✗ 0"} • Text: ${if (textCount > 0) "✓ ${textCount}p" else "✗ 0"} • ${elapsed}ms"
                    return@withContext MangaExtensionTestResult(
                        extensionId = extensionId,
                        isReachable = ok,
                        statusCode = if (ok) 200 else 0,
                        latencyMs = elapsed,
                        checkedUrl = target,
                        error = if (!ok) (pop?.exceptionOrNull()?.message ?: "Empty catalog") else null,
                        summary = summary,
                        catalogCount = items.size,
                        chapterCount = chCount,
                        pageCount = textCount
                    )
                }

                // Live multi-stage test for Manga / Suwatte / Paperback / Aidoku / Seanime / Aniyomi / AnymeX / Legado
                if (mangaProvider != null) {
                    val popRes = withTimeoutOrNull(25_000L) { mangaProvider.getPopular(1) }
                    var items = popRes?.getOrNull()?.items.orEmpty()
                    if (items.isEmpty()) {
                        items = withTimeoutOrNull(18_000L) { mangaProvider.getLatest(1) }?.getOrNull()?.items.orEmpty()
                    }
                    val first = items.firstOrNull()
                    var chCount = 0
                    var pageCount = 0
                    var stageErr = popRes?.exceptionOrNull()?.message

                    if (first != null) {
                        val detRes = withTimeoutOrNull(20_000L) { mangaProvider.getDetails(first) }
                        val chapters = detRes?.getOrNull()?.chapters.orEmpty().ifEmpty {
                            withTimeoutOrNull(18_000L) { mangaProvider.getChapters(first) }?.getOrNull().orEmpty()
                        }
                        chCount = chapters.size
                        val firstCh = chapters.firstOrNull()
                        if (firstCh != null) {
                            if (ext.isNovelExtension) {
                                val novelRes = withTimeoutOrNull(20_000L) {
                                    when (val p = mangaProvider) {
                                        is LegadoNovelProvider -> p.loadNovelChapter(firstCh)
                                        is AnymeXMangaNovelAdapter -> p.getNovelChapterContent(firstCh)
                                        is IReaderNovelProvider -> p.loadNovelChapterContent(firstCh)
                                        is TsundokuNovelSourceProvider -> p.loadNovelChapterContent(firstCh)
                                        is SuwattePaperbackAidokuEngine.NovelCapableProvider -> p.loadNovelChapterContent(firstCh)
                                        else -> suwNovelProvider?.loadNovelChapterContent(firstCh)
                                    }
                                }
                                pageCount = novelRes?.getOrNull()?.paragraphs?.size ?: 0
                            } else {
                                pageCount = withTimeoutOrNull(20_000L) {
                                    mangaProvider.getPages(firstCh)
                                }?.getOrNull()?.size ?: 0
                            }
                        }
                    }

                    val elapsed = System.currentTimeMillis() - started
                    val ok = items.isNotEmpty()
                    val unitLabel = if (ext.isNovelExtension) "Text" else "Pages"
                    val summary = "Home: ${if (ok) "✓ ${items.size}" else "✗ 0"} • Chapters: ${if (chCount > 0) "✓ $chCount" else "✗ 0"} • $unitLabel: ${if (pageCount > 0) "✓ $pageCount" else "✗ 0"} • ${elapsed}ms"
                    return@withContext MangaExtensionTestResult(
                        extensionId = extensionId,
                        isReachable = ok,
                        statusCode = if (ok) 200 else 0,
                        latencyMs = elapsed,
                        checkedUrl = target,
                        error = if (!ok) (stageErr ?: "No items returned by source") else null,
                        summary = summary,
                        catalogCount = items.size,
                        chapterCount = chCount,
                        pageCount = pageCount
                    )
                }

                // Fallback HTTP reachability check for uninstalled APK-only extensions (Aniyomi/IReader)
                val req = Request.Builder()
                    .url(target)
                    .head()
                    .header("User-Agent", RepoUrlResolver.BROWSER_USER_AGENT)
                    .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    val elapsed = System.currentTimeMillis() - started
                    val ok = resp.code < 500
                    MangaExtensionTestResult(
                        extensionId = extensionId,
                        isReachable = ok,
                        statusCode = resp.code,
                        latencyMs = elapsed,
                        checkedUrl = target,
                        summary = if (ok) "Reachable • HTTP ${resp.code} • ${elapsed}ms (install for full page test)" else "HTTP ${resp.code} • ${elapsed}ms"
                    )
                }
            } catch (err: Throwable) {
                val elapsed = System.currentTimeMillis() - started
                val msg = err.message?.take(120) ?: err.javaClass.simpleName
                MangaExtensionTestResult(
                    extensionId = extensionId,
                    isReachable = false,
                    statusCode = 0,
                    latencyMs = elapsed,
                    checkedUrl = target,
                    error = msg,
                    summary = "Failed: $msg • ${elapsed}ms"
                )
            } finally {
                tempExtId?.let { tid ->
                    runCatching { suwattePaperbackAidokuEngine.unload(tid) }
                    runCatching { seanimeRuntimeEngine.unloadManga(tid) }
                    runCatching { lnKotatsuRuntime.unload(tid) }
                }
                tempFile?.let { f -> runCatching { f.delete() } }
            }
        }

    private fun allLoadedMangaProviders(): List<MangaSourceProvider> =
        (extensionLoader.getAllProviders() +
            lnKotatsuRuntime.getAllKotatsuProviders() +
            anymeXMangaProviders.values +
            suwattePaperbackAidokuEngine.getAllMangaProviders() +
            seanimeRuntimeEngine.getAllMangaProviders())
            .distinctBy { it.sourceId }

    private fun findMangaProvider(extensionId: String, sourceId: String): MangaSourceProvider? =
        extensionLoader.findProvider(extensionId, sourceId)
            ?: lnKotatsuRuntime.findKotatsuProvider(extensionId, sourceId)
            ?: suwattePaperbackAidokuEngine.findMangaProvider(extensionId, sourceId)
            ?: seanimeRuntimeEngine.findMangaProvider(extensionId, sourceId)
            ?: anymeXMangaProviders[extensionId]
            ?: anymeXMangaProviders.values.firstOrNull { it.sourceId == sourceId || it.extensionId == extensionId }

    private fun findScriptNovelProvider(extensionId: String, sourceId: String): MangaSourceProvider? =
        scriptNovelProviders[extensionId]
            ?: scriptNovelProviders.values.firstOrNull { it.sourceId == sourceId || it.extensionId == extensionId }
            ?: ireaderExtensionLoader.findProvider(extensionId, sourceId)
            ?: extensionLoader.findNovelProvider(extensionId, sourceId)
            ?: suwattePaperbackAidokuEngine.findNovelProvider(extensionId, sourceId)

    override suspend fun browsePopular(sourceId: String?, page: Int): Result<MangaCatalogPage> =
        browseMode(sourceId, page, MangaBrowseMode.POPULAR)

    override suspend fun browseLatest(sourceId: String?, page: Int): Result<MangaCatalogPage> =
        browseMode(sourceId, page, MangaBrowseMode.LATEST)

    private suspend fun browseMode(
        sourceId: String?,
        page: Int,
        mode: MangaBrowseMode
    ): Result<MangaCatalogPage> {
        val loadError = ensureInstalledExtensionsLoadedInternal()
        val providers = allLoadedMangaProviders()
        if (providers.isEmpty()) {
            return loadError ?: Result.success(MangaCatalogPage(emptyList(), false))
        }
        if (sourceId != null) {
            val target = providers.firstOrNull { it.sourceId == sourceId }
                ?: providers.firstOrNull { it.extensionId == sourceId }
                ?: return Result.failure(IllegalStateException("Selected manga provider is not loaded"))
            val res = when (mode) {
                MangaBrowseMode.POPULAR -> target.getPopular(page)
                MangaBrowseMode.LATEST -> target.getLatest(page)
            }
            res.onSuccess { cacheSummaries(it.items) }
            return res
        }
        val semaphore = Semaphore(4)
        val results = coroutineScope {
            providers.map { provider ->
                async {
                    semaphore.withPermit {
                        when (mode) {
                            MangaBrowseMode.POPULAR -> provider.getPopular(page)
                            MangaBrowseMode.LATEST -> provider.getLatest(page)
                        }
                    }
                }
            }.awaitAll()
        }
        val combined = interleaveSuccessful(results)
        cacheSummaries(combined)
        val hasNext = results.any { it.getOrNull()?.hasNextPage == true }
        if (combined.isNotEmpty()) return Result.success(MangaCatalogPage(combined, hasNext))
        val firstFailure = results.firstNotNullOfOrNull { it.exceptionOrNull() }
        return if (firstFailure != null) Result.failure(firstFailure)
        else Result.success(MangaCatalogPage(emptyList(), false))
    }

    override suspend fun searchManga(query: String, sourceId: String?, page: Int): Result<MangaCatalogPage> {
        val loadError = ensureInstalledExtensionsLoadedInternal()
        val allProviders = allLoadedMangaProviders()
        if (allProviders.isEmpty()) {
            return loadError ?: Result.success(MangaCatalogPage(emptyList(), false))
        }
        if (sourceId != null) {
            val target = allProviders.firstOrNull { it.sourceId == sourceId }
                ?: allProviders.firstOrNull { it.extensionId == sourceId }
                ?: return Result.failure(IllegalStateException("Selected manga provider is not loaded"))
            val res = target.search(query, page)
            res.onSuccess { cacheSummaries(it.items) }
            return res
        }
        val semaphore = Semaphore(4)
        val results = coroutineScope {
            allProviders.map { provider ->
                async { semaphore.withPermit { provider.search(query, page) } }
            }.awaitAll()
        }
        val combined = interleaveSuccessful(results)
        cacheSummaries(combined)
        val hasNext = results.any { it.getOrNull()?.hasNextPage == true }
        if (combined.isNotEmpty()) return Result.success(MangaCatalogPage(combined, hasNext))
        val firstFailure = results.firstNotNullOfOrNull { it.exceptionOrNull() }
        return if (firstFailure != null) Result.failure(firstFailure)
        else Result.success(MangaCatalogPage(emptyList(), false))
    }

    override suspend fun loadAllCatalogRows(): Result<List<MangaSectionRow>> {
        val loadError = ensureInstalledExtensionsLoadedInternal()
        val providers = allLoadedMangaProviders()
        if (providers.isEmpty()) {
            return loadError?.exceptionOrNull()?.let { Result.failure(it) }
                ?: Result.success(emptyList())
        }
        val semaphore = Semaphore(4)
        val providerResults = coroutineScope {
            providers.map { provider ->
                async {
                    val pop = semaphore.withPermit { provider.getPopular(1) }
                    val lat = if (provider.supportsLatest) {
                        semaphore.withPermit { provider.getLatest(1) }
                    } else null
                    Triple(provider, pop, lat)
                }
            }.awaitAll()
        }
        val rows = mutableListOf<MangaSectionRow>()
        providerResults.forEach { (provider, pop, lat) ->
            pop.getOrNull()?.takeIf { it.items.isNotEmpty() }?.let { page ->
                cacheSummaries(page.items)
                rows.add(
                    MangaSectionRow(
                        id = "${provider.sourceId}_pop",
                        title = "${provider.name} • Popular",
                        sourceId = provider.sourceId,
                        sourceName = provider.name,
                        browseMode = MangaBrowseMode.POPULAR,
                        items = page.items,
                        hasNextPage = page.hasNextPage
                    )
                )
            }
            lat?.getOrNull()?.takeIf { it.items.isNotEmpty() }?.let { page ->
                cacheSummaries(page.items)
                rows.add(
                    MangaSectionRow(
                        id = "${provider.sourceId}_lat",
                        title = "${provider.name} • Latest",
                        sourceId = provider.sourceId,
                        sourceName = provider.name,
                        browseMode = MangaBrowseMode.LATEST,
                        items = page.items,
                        hasNextPage = page.hasNextPage
                    )
                )
            }
        }
        if (rows.isEmpty()) {
            val firstFailure = providerResults.firstNotNullOfOrNull { (_, pop, lat) ->
                pop.exceptionOrNull() ?: lat?.exceptionOrNull()
            } ?: loadError?.exceptionOrNull()
            if (firstFailure != null) {
                return Result.failure(firstFailure)
            }
        }
        return Result.success(rows)
    }

    override suspend fun loadMangaDetails(
        extensionId: String,
        sourceId: String,
        mangaUrl: String
    ): Result<MangaDetails> {
        ensureInstalledExtensionsLoadedInternal()
        val provider = findMangaProvider(extensionId, sourceId)
            ?: return Result.failure(IllegalStateException("Manga source is not loaded"))
        val seed = summaryCache["${sourceId}||${mangaUrl}"]
            ?: summaryCache["${provider.sourceId}||${mangaUrl}"]
            ?: sourceRepoHandlerEngine.getCachedSummary(sourceId, mangaUrl)
            ?: MangaSummary(
            id = "$sourceId:$mangaUrl",
            extensionId = extensionId,
            sourceId = sourceId,
            sourceName = provider.name,
            title = "",
            url = mangaUrl
        )
        val res = provider.getDetails(seed)
        return res.map { details ->
            val saved = mangaLibraryDao.getById(details.summary.id)
            details.copy(isFavorite = saved?.isFavorite == true)
        }
    }

    override suspend fun loadChapterPages(
        extensionId: String,
        sourceId: String,
        chapter: MangaChapter
    ): Result<List<MangaPage>> {
        ensureInstalledExtensionsLoadedInternal()
        val provider = findMangaProvider(extensionId, sourceId)
            ?: return Result.failure(IllegalStateException("Manga source is not loaded"))
        return provider.getPages(chapter)
    }

    // ==================== NOVELS (LNREADER + LEGADO + IREADER + ANYMEX + TSUNDOKU) ====================

    override suspend fun browseNovelsPopular(sourceId: String?, page: Int): Result<MangaCatalogPage> {
        if (sourceId != null) {
            // Fast path: resolve & load ONLY the selected novel provider instead of all installed extensions.
            val target = resolveNovelTarget(sourceId, null) ?: run {
                val loadErr = ensureInstalledExtensionsLoadedInternal()
                resolveNovelTarget(sourceId, loadErr?.exceptionOrNull())
            }
            if (target != null) {
                return when (target) {
                    is NovelTarget.Ln -> target.source.getPopular(page).onSuccess { p -> cacheSummaries(p.items) }
                    is NovelTarget.Script -> {
                        val pop = target.provider.getPopular(page)
                        if (pop.isFailure) return pop
                        val popItems = pop.getOrNull()?.items.orEmpty()
                        if (popItems.isNotEmpty() || !target.provider.supportsLatest) {
                            pop.onSuccess { p -> cacheSummaries(p.items) }
                        } else {
                            val latest = target.provider.getLatest(page)
                            if (latest.getOrNull()?.items?.isNotEmpty() == true) {
                                latest.onSuccess { p -> cacheSummaries(p.items) }
                            } else {
                                pop
                            }
                        }
                    }
                }
            }
            return Result.failure(
                IllegalStateException("Selected novel plugin is not loaded. Try reinstalling it from Novel Sources.")
            )
        }
        val loadErr = ensureInstalledExtensionsLoadedInternal()
        val lnSources = lnKotatsuRuntime.getAllNovelSources()
        val nativeNovelProviders: List<MangaSourceProvider> =
            scriptNovelProviders.values.toList() +
                ireaderExtensionLoader.getAllProviders() +
                extensionLoader.getAllNovelProviders() +
                suwattePaperbackAidokuEngine.getAllNovelProviders()
        if (lnSources.isEmpty() && nativeNovelProviders.isEmpty()) {
            return loadErr ?: Result.success(MangaCatalogPage(emptyList(), false))
        }
        val semaphore = Semaphore(6)
        val results = coroutineScope {
            val lnTasks = lnSources.map { src ->
                async {
                    semaphore.withPermit {
                        withTimeoutOrNull(24_000L) { src.getPopular(page) }
                            ?: Result.failure(IllegalStateException("${src.name} timed out"))
                    }
                }
            }
            val providerTasks = nativeNovelProviders.map { src ->
                async {
                    semaphore.withPermit {
                        withTimeoutOrNull(24_000L) {
                            val pop = src.getPopular(page)
                            if (pop.isFailure || pop.getOrNull()?.items?.isNotEmpty() == true || !src.supportsLatest) {
                                pop
                            } else {
                                val latest = src.getLatest(page)
                                if (latest.getOrNull()?.items?.isNotEmpty() == true) latest else pop
                            }
                        } ?: Result.failure(IllegalStateException("${src.name} timed out"))
                    }
                }
            }
            (lnTasks + providerTasks).awaitAll()
        }
        val combined = interleaveSuccessful(results)
        cacheSummaries(combined)
        val hasNext = results.any { it.getOrNull()?.hasNextPage == true }
        if (combined.isNotEmpty()) return Result.success(MangaCatalogPage(combined, hasNext))
        val firstErr = results.firstNotNullOfOrNull { it.exceptionOrNull() }
        return if (firstErr != null) Result.failure(firstErr) else Result.success(MangaCatalogPage(emptyList(), false))
    }

    override suspend fun searchNovels(query: String, sourceId: String?, page: Int): Result<MangaCatalogPage> {
        if (sourceId != null) {
            val target = resolveNovelTarget(sourceId, null) ?: run {
                val loadErr = ensureInstalledExtensionsLoadedInternal()
                resolveNovelTarget(sourceId, loadErr?.exceptionOrNull())
            }
            if (target != null) {
                return when (target) {
                    is NovelTarget.Ln -> target.source.search(query, page).onSuccess { p -> cacheSummaries(p.items) }
                    is NovelTarget.Script -> target.provider.search(query, page).onSuccess { p -> cacheSummaries(p.items) }
                }
            }
            return Result.failure(
                IllegalStateException("Selected novel plugin is not loaded. Try reinstalling it from Novel Sources.")
            )
        }
        val loadErr = ensureInstalledExtensionsLoadedInternal()
        val lnSources = lnKotatsuRuntime.getAllNovelSources()
        val nativeNovelProviders: List<MangaSourceProvider> =
            scriptNovelProviders.values.toList() +
                ireaderExtensionLoader.getAllProviders() +
                extensionLoader.getAllNovelProviders() +
                suwattePaperbackAidokuEngine.getAllNovelProviders()
        if (lnSources.isEmpty() && nativeNovelProviders.isEmpty()) {
            return loadErr ?: Result.success(MangaCatalogPage(emptyList(), false))
        }
        val semaphore = Semaphore(6)
        val results = coroutineScope {
            val lnTasks = lnSources.map { src ->
                async {
                    semaphore.withPermit {
                        withTimeoutOrNull(12_000L) { src.search(query, page) }
                            ?: Result.failure(IllegalStateException("${src.name} search timed out"))
                    }
                }
            }
            val providerTasks = nativeNovelProviders.map { src ->
                async {
                    semaphore.withPermit {
                        withTimeoutOrNull(12_000L) { src.search(query, page) }
                            ?: Result.failure(IllegalStateException("${src.name} search timed out"))
                    }
                }
            }
            (lnTasks + providerTasks).awaitAll()
        }
        val combined = interleaveSuccessful(results)
        cacheSummaries(combined)
        val hasNext = results.any { it.getOrNull()?.hasNextPage == true }
        if (combined.isNotEmpty()) return Result.success(MangaCatalogPage(combined, hasNext))
        val firstErr = results.firstNotNullOfOrNull { it.exceptionOrNull() }
        return if (firstErr != null) Result.failure(firstErr) else Result.success(MangaCatalogPage(emptyList(), false))
    }

    private sealed interface NovelTarget {
        data class Ln(val source: com.kestrel.pluginhost.aniyomi.LoadedNovelSource) : NovelTarget
        data class Script(val provider: MangaSourceProvider) : NovelTarget
    }

    private suspend fun resolveNovelTarget(sourceId: String, loadError: Throwable?): NovelTarget? {
        fun matchNow(): NovelTarget? {
            // Pass 1: Match unique extensionId FIRST so providers with duplicate names across engines never collide.
            lnKotatsuRuntime.getAllNovelSources().firstOrNull { it.extensionId == sourceId }
                ?.let { return NovelTarget.Ln(it) }
            scriptNovelProviders[sourceId]?.let { return NovelTarget.Script(it) }
            scriptNovelProviders.values.firstOrNull { it.extensionId == sourceId }
                ?.let { return NovelTarget.Script(it) }
            ireaderExtensionLoader.getAllProviders().firstOrNull { it.extensionId == sourceId }
                ?.let { return NovelTarget.Script(it) }
            extensionLoader.getAllNovelProviders().firstOrNull { it.extensionId == sourceId }
                ?.let { return NovelTarget.Script(it) }
            suwattePaperbackAidokuEngine.getAllNovelProviders().firstOrNull { it.extensionId == sourceId }
                ?.let { return NovelTarget.Script(it) }

            // Pass 2: Match runtime sourceId.
            lnKotatsuRuntime.getAllNovelSources().firstOrNull {
                it.sourceId == sourceId || it.sourceId == "lnreader:$sourceId"
            }?.let { return NovelTarget.Ln(it) }
            scriptNovelProviders.values.firstOrNull { it.sourceId == sourceId }
                ?.let { return NovelTarget.Script(it) }
            ireaderExtensionLoader.getAllProviders().firstOrNull { it.sourceId == sourceId }
                ?.let { return NovelTarget.Script(it) }
            extensionLoader.getAllNovelProviders().firstOrNull { it.sourceId == sourceId }
                ?.let { return NovelTarget.Script(it) }
            suwattePaperbackAidokuEngine.getAllNovelProviders().firstOrNull { it.sourceId == sourceId }
                ?.let { return NovelTarget.Script(it) }
            return null
        }

        matchNow()?.let { return it }

        // On-demand recovery: locate the matching installed novel extension in Room and reload/reinstall its script.
        val matchingExt = mangaExtensionDao.observeAll().first()
            .map { it.toDomain(json) }
            .firstOrNull { ext ->
                ext.isNovelExtension &&
                    ext.installState == MangaExtensionInstallState.INSTALLED &&
                    (ext.id == sourceId || ext.packageName == sourceId || ext.sources.any { it.id == sourceId })
            }
        if (matchingExt != null) {
            runCatching {
                when (matchingExt.pluginKind) {
                    MangaPluginKind.LNREADER -> {
                        val file = matchingExt.localApkPath?.let(::File)?.takeIf { it.exists() && it.length() > 32L }
                        if (file != null) {
                            lnKotatsuRuntime.registerNovelPlugin(matchingExt, file)
                        } else {
                            installLnReaderPlugin(matchingExt)
                        }
                    }
                    MangaPluginKind.IREADER -> {
                        val loaded = ireaderExtensionLoader.loadExtension(matchingExt).getOrNull()
                        if (loaded == null) {
                            installIReaderApk(matchingExt)
                        } else {
                            val synced = if (loaded.descriptors.isNotEmpty()) {
                                loaded.descriptors
                            } else {
                                providersToDescriptors(loaded.providers, matchingExt.sources)
                            }
                            if (synced != matchingExt.sources) {
                                mangaExtensionDao.upsert(matchingExt.copy(sources = synced).toEntity(json))
                            }
                        }
                    }
                    MangaPluginKind.TSUNDOKU -> {
                        val loaded = extensionLoader.loadExtension(matchingExt).getOrNull()
                        if (loaded == null) {
                            installAniyomiApk(matchingExt)
                        }
                    }
                    MangaPluginKind.ANYMEX_NOVEL,
                    MangaPluginKind.LEGADO -> {
                        val loaded = anymeXAndLegadoRuntimeBridge.loadMangaOrNovelExtension(matchingExt).getOrNull()
                        if (loaded != null) {
                            scriptNovelProviders[matchingExt.id] = loaded
                        } else {
                            installScriptBasedExtension(matchingExt)
                        }
                    }
                    MangaPluginKind.SUWATTE_NOVEL,
                    MangaPluginKind.PAPERBACK_NOVEL -> {
                        val file = matchingExt.localApkPath?.let(::File)?.takeIf { it.exists() && it.length() > 32L }
                        if (file != null) {
                            suwattePaperbackAidokuEngine.registerExtension(matchingExt, file)
                        } else {
                            installSuwattePaperbackOrAidoku(matchingExt)
                        }
                    }
                    else -> Unit
                }
            }
            matchNow()?.let { return it }
        }
        return null
    }

    override suspend fun loadNovelDetails(
        extensionId: String,
        sourceId: String,
        novelUrl: String
    ): Result<MangaDetails> {
        ensureInstalledExtensionsLoadedInternal()
        val lnSource = lnKotatsuRuntime.findNovelSource(extensionId, sourceId)
        if (lnSource != null) {
            return lnSource.loadDetails(novelUrl).map { details ->
                val saved = mangaLibraryDao.getById(details.summary.id)
                details.copy(isFavorite = saved?.isFavorite == true)
            }
        }
        val scriptSource = findScriptNovelProvider(extensionId, sourceId)
            ?: return Result.failure(IllegalStateException("Novel source is not loaded"))
        val cached = summaryCache["${sourceId}||${novelUrl}"]
            ?: summaryCache["${scriptSource.sourceId}||${novelUrl}"]
            ?: sourceRepoHandlerEngine.getCachedSummary(sourceId, novelUrl)
            ?: MangaSummary(
            id = "${scriptSource.sourceId}:${novelUrl.hashCode()}",
            extensionId = extensionId,
            sourceId = scriptSource.sourceId,
            sourceName = scriptSource.name,
            title = novelUrl.substringAfterLast('/').ifBlank { scriptSource.name },
            url = novelUrl
        )
        return scriptSource.getDetails(cached).map { details ->
            val saved = mangaLibraryDao.getById(details.summary.id)
            details.copy(isFavorite = saved?.isFavorite == true)
        }
    }

    override suspend fun loadNovelChapterContent(
        extensionId: String,
        sourceId: String,
        chapter: MangaChapter
    ): Result<NovelChapterContent> {
        ensureInstalledExtensionsLoadedInternal()
        val lnSource = lnKotatsuRuntime.findNovelSource(extensionId, sourceId)
        if (lnSource != null) {
            return lnSource.loadChapterContent(chapter)
        }
        val scriptSource = findScriptNovelProvider(extensionId, sourceId)
            ?: return Result.failure(IllegalStateException("Novel source is not loaded"))
        return when (scriptSource) {
            is LegadoNovelProvider -> scriptSource.loadNovelChapter(chapter)
            is AnymeXMangaNovelAdapter -> scriptSource.getNovelChapterContent(chapter)
            is IReaderNovelProvider -> scriptSource.loadNovelChapterContent(chapter)
            is TsundokuNovelSourceProvider -> scriptSource.loadNovelChapterContent(chapter)
            is SuwattePaperbackAidokuEngine.NovelCapableProvider -> scriptSource.loadNovelChapterContent(chapter)
            else -> Result.failure(IllegalStateException("Unsupported novel provider ${scriptSource.name}"))
        }
    }

    // ==================== DOWNLOADS & LIBRARY ====================

    override suspend fun downloadChapter(
        extensionId: String,
        sourceId: String,
        mangaId: String,
        chapter: MangaChapter
    ): Result<Unit> = withContext(ioDispatcher) {
        runCatching {
            val pages = loadChapterPages(extensionId, sourceId, chapter).getOrThrow()
            val dir = chapterDownloadDir(mangaId, chapter.id).apply { mkdirs() }
            val paths = mutableListOf<String>()
            pages.forEachIndexed { idx, page ->
                val file = File(dir, "page_${idx.toString().padStart(4, '0')}.jpg")
                val reqBuilder = Request.Builder().url(page.imageUrl)
                page.headers.forEach { (k, v) -> reqBuilder.header(k, v) }
                okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) error("Failed page $idx (HTTP ${resp.code})")
                    resp.body?.byteStream()?.use { input ->
                        file.outputStream().use { out -> input.copyTo(out) }
                    }
                }
                paths.add(file.absolutePath)
            }
            val manifest = DownloadedChapterManifest(chapter.id, mangaId, paths)
            File(dir, "manifest.json").writeText(json.encodeToString(manifest))
        }
    }

    override suspend fun deleteDownloadedChapter(mangaId: String, chapterId: String) =
        withContext(ioDispatcher) {
            chapterDownloadDir(mangaId, chapterId).deleteRecursively()
            Unit
        }

    override suspend fun getDownloadedChapterIds(mangaId: String): Set<String> =
        withContext(ioDispatcher) {
            val mangaDir = File(context.filesDir, "manga_downloads/${safeHash(mangaId)}")
            if (!mangaDir.exists()) return@withContext emptySet()
            mangaDir.listFiles().orEmpty()
                .mapNotNull { dir ->
                    val manifestFile = File(dir, "manifest.json")
                    if (!manifestFile.exists()) return@mapNotNull null
                    runCatching {
                        json.decodeFromString<DownloadedChapterManifest>(manifestFile.readText()).chapterId
                    }.getOrNull()
                }.toSet()
        }

    private fun chapterDownloadDir(mangaId: String, chapterId: String): File =
        File(context.filesDir, "manga_downloads/${safeHash(mangaId)}/${safeHash(chapterId)}")

    private fun safeHash(input: String): String =
        MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
            .take(12).joinToString("") { "%02x".format(it) }

    override suspend fun toggleFavorite(manga: MangaSummary) = withContext(ioDispatcher) {
        val existing = mangaLibraryDao.getById(manga.id)
        if (existing != null) {
            mangaLibraryDao.upsert(
                existing.copy(isFavorite = !existing.isFavorite, updatedAtEpochMs = System.currentTimeMillis())
            )
        } else {
            mangaLibraryDao.upsert(
                MangaLibraryEntity(
                    mangaId = manga.id,
                    extensionId = manga.extensionId,
                    sourceId = manga.sourceId,
                    sourceName = manga.sourceName,
                    title = manga.title,
                    url = manga.url,
                    coverUrl = manga.coverUrl,
                    isFavorite = true,
                    lastChapterId = null,
                    lastChapterName = null,
                    lastPageRead = 0,
                    totalPages = 0,
                    readChapterIdsJson = "[]",
                    updatedAtEpochMs = System.currentTimeMillis()
                )
            )
        }
    }

    override suspend fun saveChapterProgress(
        manga: MangaSummary,
        chapter: MangaChapter,
        pageIndex: Int,
        totalPages: Int
    ) = withContext(ioDispatcher) {
        val existing = mangaLibraryDao.getById(manga.id)
        val readIds = runCatching {
            json.decodeFromString<List<String>>(existing?.readChapterIdsJson ?: "[]")
        }.getOrDefault(emptyList()).toMutableSet()
        if (totalPages > 0 && pageIndex >= totalPages - 2) {
            readIds.add(chapter.id)
        }
        mangaLibraryDao.upsert(
            MangaLibraryEntity(
                mangaId = manga.id,
                extensionId = manga.extensionId,
                sourceId = manga.sourceId,
                sourceName = manga.sourceName,
                title = manga.title.ifBlank { existing?.title.orEmpty() },
                url = manga.url,
                coverUrl = manga.coverUrl ?: existing?.coverUrl,
                isFavorite = existing?.isFavorite ?: false,
                lastChapterId = chapter.id,
                lastChapterName = chapter.name,
                lastPageRead = pageIndex,
                totalPages = totalPages,
                readChapterIdsJson = json.encodeToString(readIds.toList()),
                updatedAtEpochMs = System.currentTimeMillis()
            )
        )
    }

    override suspend fun updateReaderSettings(transform: (MangaReaderSettings) -> MangaReaderSettings) {
        appPreferences.updateMangaReaderSettings(transform)
    }

    override suspend fun updateNovelReaderSettings(transform: (NovelReaderSettings) -> NovelReaderSettings) {
        appPreferences.updateNovelReaderSettings(transform)
    }

    private fun cacheSummaries(items: List<MangaSummary>) {
        items.forEach { summaryCache["${it.sourceId}||${it.url}"] = it }
        sourceRepoHandlerEngine.cacheSummaries(items)
    }

    private fun interleaveSuccessful(results: List<Result<MangaCatalogPage>>): List<MangaSummary> {
        val lists = results.mapNotNull { it.getOrNull()?.items?.takeIf { list -> list.isNotEmpty() } }
        if (lists.isEmpty()) return emptyList()
        val maxLen = lists.maxOf { it.size }
        val out = ArrayList<MangaSummary>()
        val seen = HashSet<String>()
        for (i in 0 until maxLen) {
            for (l in lists) {
                val item = l.getOrNull(i) ?: continue
                if (seen.add(item.id)) out.add(item)
            }
        }
        return out
    }

    private fun providersToDescriptors(
        providers: List<MangaSourceProvider>,
        existing: List<MangaSourceDescriptor>
    ): List<MangaSourceDescriptor> {
        if (providers.isEmpty()) return existing
        return providers.map { p ->
            MangaSourceDescriptor(
                id = p.sourceId,
                name = p.name,
                lang = p.lang,
                baseUrl = p.baseUrl,
                isVideo = false
            )
        }
    }

    private suspend fun ensureInstalledExtensionsLoadedInternal(): Result<MangaCatalogPage>? =
        loadMutex.withLock {
            val installed = mangaExtensionDao.observeAll().first()
                .map { it.toDomain(json) }
                .filter { it.installState == MangaExtensionInstallState.INSTALLED }
            val now = System.currentTimeMillis()
            var lastError: Throwable? = null
            for (ext in installed) {
                val cooldownUntil = failedLoadCooldownUntil[ext.id] ?: 0L
                if (cooldownUntil > now) continue
                val beforeErr = lastError
                when (ext.pluginKind) {
                    MangaPluginKind.LNREADER -> {
                        if (!lnKotatsuRuntime.isLoaded(ext.id)) {
                            val f = ext.localApkPath?.let(::File)
                            if (f != null && f.exists() && f.length() > 32L) {
                                lnKotatsuRuntime.registerNovelPlugin(ext, f)
                            } else {
                                runCatching { installLnReaderPlugin(ext) }
                                    .onFailure { lastError = it }
                            }
                        }
                    }
                    MangaPluginKind.KOTATSU -> {
                        if (!lnKotatsuRuntime.isLoaded(ext.id)) {
                            val f = ext.localApkPath?.let(::File)?.takeIf { it.exists() }
                            lnKotatsuRuntime.registerKotatsuParser(ext, f)
                        }
                    }
                    MangaPluginKind.ANIYOMI,
                    MangaPluginKind.TSUNDOKU -> {
                        if (!extensionLoader.isExtensionLoaded(ext.id)) {
                            extensionLoader.loadExtension(ext)
                                .onSuccess { loaded ->
                                    val synced = if (loaded.descriptors.isNotEmpty()) {
                                        loaded.descriptors
                                    } else {
                                        providersToDescriptors(
                                            loaded.mangaProviders + loaded.novelProviders,
                                            ext.sources
                                        )
                                    }
                                    if (synced != ext.sources) {
                                        mangaExtensionDao.upsert(ext.copy(sources = synced).toEntity(json))
                                    }
                                }
                                .onFailure { lastError = it }
                        }
                    }
                    MangaPluginKind.IREADER -> {
                        if (!ireaderExtensionLoader.isExtensionLoaded(ext.id)) {
                            ireaderExtensionLoader.loadExtension(ext)
                                .onSuccess { loaded ->
                                    val synced = if (loaded.descriptors.isNotEmpty()) {
                                        loaded.descriptors
                                    } else {
                                        providersToDescriptors(loaded.providers, ext.sources)
                                    }
                                    if (synced != ext.sources) {
                                        mangaExtensionDao.upsert(ext.copy(sources = synced).toEntity(json))
                                    }
                                }
                                .onFailure { lastError = it }
                        }
                    }
                    MangaPluginKind.ANYMEX_MANGA,
                    MangaPluginKind.LEGADO_MANGA -> {
                        if (!anymeXMangaProviders.containsKey(ext.id)) {
                            anymeXAndLegadoRuntimeBridge.loadMangaOrNovelExtension(ext)
                                .onSuccess { loaded ->
                                    anymeXMangaProviders[ext.id] = loaded
                                    val synced = providersToDescriptors(listOf(loaded), ext.sources)
                                    if (synced != ext.sources) {
                                        mangaExtensionDao.upsert(ext.copy(sources = synced).toEntity(json))
                                    }
                                }
                                .onFailure { lastError = it }
                        }
                    }
                    MangaPluginKind.ANYMEX_NOVEL,
                    MangaPluginKind.LEGADO -> {
                        if (!scriptNovelProviders.containsKey(ext.id)) {
                            anymeXAndLegadoRuntimeBridge.loadMangaOrNovelExtension(ext)
                                .onSuccess { loaded ->
                                    scriptNovelProviders[ext.id] = loaded
                                    val synced = providersToDescriptors(listOf(loaded), ext.sources)
                                    if (synced != ext.sources) {
                                        mangaExtensionDao.upsert(ext.copy(sources = synced).toEntity(json))
                                    }
                                }
                                .onFailure { lastError = it }
                        }
                    }
                    MangaPluginKind.SUWATTE,
                    MangaPluginKind.SUWATTE_NOVEL,
                    MangaPluginKind.PAPERBACK,
                    MangaPluginKind.PAPERBACK_NOVEL,
                    MangaPluginKind.AIDOKU -> {
                        val alreadyLoaded = suwattePaperbackAidokuEngine.findMangaProvider(ext.id, ext.packageName) != null ||
                            suwattePaperbackAidokuEngine.findNovelProvider(ext.id, ext.packageName) != null
                        if (!alreadyLoaded) {
                            val f = ext.localApkPath?.let(::File)
                            if (f != null && f.exists() && f.length() > 32L) {
                                runCatching { suwattePaperbackAidokuEngine.registerExtension(ext, f) }
                                    .onFailure { lastError = it }
                            } else {
                                runCatching { installSuwattePaperbackOrAidoku(ext) }
                                    .onFailure { lastError = it }
                            }
                        }
                    }
                    MangaPluginKind.SEANIME_MANGA -> {
                        if (seanimeRuntimeEngine.findMangaProvider(ext.id, ext.packageName) == null) {
                            val f = ext.localApkPath?.let(::File)
                            if (f != null && f.exists() && f.length() > 16L) {
                                runCatching { seanimeRuntimeEngine.registerMangaProvider(ext, f) }
                                    .onFailure { lastError = it }
                            } else {
                                runCatching { installSeanimeMangaExtension(ext) }
                                    .onFailure { lastError = it }
                            }
                        }
                    }
                    MangaPluginKind.ECHO_MANGA,
                    MangaPluginKind.ECHO_NOVEL -> Unit
                }
                if (lastError !== beforeErr) {
                    failedLoadCooldownUntil[ext.id] = System.currentTimeMillis() + 60_000L
                }
            }
            lastError?.let { Result.failure(it) }
        }
}
