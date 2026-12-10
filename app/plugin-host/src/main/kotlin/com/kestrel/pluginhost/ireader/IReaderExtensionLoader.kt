package com.kestrel.pluginhost.ireader

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import com.kestrel.core.di.IoDispatcher
import com.kestrel.core.network.KestrelCookieJar
import com.kestrel.domain.model.MangaCatalogPage
import com.kestrel.domain.model.MangaChapter
import com.kestrel.domain.model.MangaDetails
import com.kestrel.domain.model.MangaExtensionMetadata
import com.kestrel.domain.model.MangaPage
import com.kestrel.domain.model.MangaSourceDescriptor
import com.kestrel.domain.model.MangaSummary
import com.kestrel.domain.model.NovelChapterContent
import com.kestrel.domain.provider.MangaSourceProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import dalvik.system.PathClassLoader
import ireader.core.http.DEFAULT_USER_AGENT
import ireader.core.http.IReaderCloudflareException
import ireader.core.http.KestrelIReaderHttpClients
import ireader.core.prefs.AndroidIReaderPreferenceStore
import ireader.core.source.CatalogSource
import ireader.core.source.Dependencies
import ireader.core.source.HttpSource
import ireader.core.source.Source
import ireader.core.source.SourceHelpers
import ireader.core.source.model.ChapterInfo
import ireader.core.source.model.Filter
import ireader.core.source.model.MangaInfo
import ireader.core.source.model.PageUrl
import ireader.core.source.model.Text
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.jsoup.Jsoup
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class LoadedIReaderExtension(
    val providers: List<IReaderNovelProvider> = emptyList(),
    val descriptors: List<MangaSourceDescriptor> = emptyList()
)

/**
 * Loads official IReader novel extension APKs (`ireader.*`) via [PathClassLoader],
 * instantiating the declared `source.class` (or `tachiyomix.extension.Extension` fallback)
 * with Kestrel's [Dependencies] bridge and exposing each source as an [IReaderNovelProvider].
 */
@Singleton
class IReaderExtensionLoader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private val httpClients by lazy { KestrelIReaderHttpClients(okHttpClient) }
    private val loadedProviders = ConcurrentHashMap<String, List<IReaderNovelProvider>>()

    fun getAllProviders(): List<IReaderNovelProvider> =
        loadedProviders.values.flatten()

    fun isExtensionLoaded(extensionId: String): Boolean =
        loadedProviders[extensionId]?.isNotEmpty() == true

    fun findProvider(extensionId: String, sourceId: String): IReaderNovelProvider? =
        loadedProviders[extensionId]?.firstOrNull { it.sourceId == sourceId }
            ?: loadedProviders.values.flatten().firstOrNull { it.sourceId == sourceId }
            ?: loadedProviders[extensionId]?.firstOrNull()

    fun unloadExtension(extensionId: String) {
        loadedProviders.remove(extensionId)
    }

    suspend fun loadExtension(metadata: MangaExtensionMetadata): Result<LoadedIReaderExtension> =
        withContext(ioDispatcher) {
            runCatching {
                val apkPath = metadata.localApkPath
                    ?: error("IReader extension ${metadata.name} has no downloaded APK. Reinstall it from Settings.")
                val apkFile = File(apkPath).takeIf { it.exists() && it.length() > 0L }
                    ?: error("IReader extension APK missing on disk for ${metadata.name}. Please reinstall.")

                // Android 14+ requires dynamically loaded DEX/APK files to be read-only
                apkFile.setWritable(false, false)
                apkFile.setReadOnly()

                val pm = context.packageManager
                @Suppress("DEPRECATION")
                val pkgInfo = pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.GET_META_DATA or PackageManager.GET_ACTIVITIES
                ) ?: error("Unable to read AndroidManifest from ${apkFile.name}")

                val metaData = pkgInfo.applicationInfo?.metaData
                val rawClassAttr = metaData?.getString("source.class")
                    ?: metaData?.getString("ireader.source.class")
                    ?: metaData?.getString("tachiyomi.extension.class")

                val basePackage = pkgInfo.packageName ?: metadata.packageName
                val classNames = buildList {
                    if (!rawClassAttr.isNullOrBlank()) {
                        rawClassAttr.split(';')
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .forEach { raw ->
                                add(if (raw.startsWith(".")) "$basePackage$raw" else raw)
                            }
                    }
                    // IReader repov2 APKs also expose `tachiyomix.extension.Extension` as a concrete subclass.
                    add("tachiyomix.extension.Extension")
                }.distinct()

                val classLoader = PathClassLoader(apkFile.absolutePath, context.classLoader)
                val deps = Dependencies(
                    httpClients = httpClients,
                    preferences = AndroidIReaderPreferenceStore(context, "ireader_${metadata.packageName}")
                )

                val providers = mutableListOf<IReaderNovelProvider>()
                val descriptors = mutableListOf<MangaSourceDescriptor>()
                var lastLoadError: Throwable? = null

                for (className in classNames) {
                    val clazz = try {
                        classLoader.loadClass(className)
                    } catch (t: Throwable) {
                        lastLoadError = t
                        continue
                    }
                    val instance = try {
                        instantiateSource(clazz, deps)
                    } catch (t: Throwable) {
                        lastLoadError = t
                        continue
                    } ?: continue

                    val sources = when (instance) {
                        is Source -> listOf(instance)
                        else -> {
                            @Suppress("UNCHECKED_CAST")
                            runCatching { clazz.getMethod("createSources").invoke(instance) as? List<Source> }
                                .getOrNull().orEmpty()
                        }
                    }
                    for (src in sources) {
                        val provider = IReaderNovelProvider(
                            source = src,
                            extensionId = metadata.id,
                            fallbackName = metadata.name,
                            fallbackLang = metadata.lang,
                            ioDispatcher = ioDispatcher
                        )
                        providers.add(provider)
                        descriptors.add(
                            MangaSourceDescriptor(
                                id = provider.sourceId,
                                name = provider.name,
                                lang = provider.lang,
                                baseUrl = provider.baseUrl,
                                isVideo = false
                            )
                        )
                    }
                    if (providers.isNotEmpty()) break
                }

                if (providers.isEmpty()) {
                    val detail = lastLoadError?.let { err ->
                        val rootCause = err.cause?.message ?: err.suppressed.firstOrNull()?.message
                        if (!rootCause.isNullOrBlank()) "${err.message} ($rootCause)" else err.message
                    } ?: "No IReader Source classes found inside ${metadata.name} APK."
                    error(detail)
                }

                loadedProviders[metadata.id] = providers
                LoadedIReaderExtension(providers = providers, descriptors = descriptors)
            }
        }

    private fun instantiateSource(clazz: Class<*>, deps: Dependencies): Any? {
        runCatching {
            return clazz.getDeclaredConstructor(Dependencies::class.java)
                .apply { isAccessible = true }
                .newInstance(deps)
        }
        runCatching {
            val ctor = clazz.declaredConstructors.firstOrNull { c ->
                c.parameterTypes.size == 1 && c.parameterTypes[0].name == Dependencies::class.java.name
            }
            if (ctor != null) {
                ctor.isAccessible = true
                return ctor.newInstance(deps)
            }
        }
        return runCatching {
            clazz.getDeclaredConstructor()
                .apply { isAccessible = true }
                .newInstance()
        }.getOrNull()
    }
}

class IReaderNovelProvider(
    private val source: Source,
    override val extensionId: String,
    fallbackName: String,
    fallbackLang: String,
    private val ioDispatcher: CoroutineDispatcher
) : MangaSourceProvider {

    override val sourceId: String = "ireader:${source.id}"
    override val name: String = source.name.ifBlank { fallbackName }
    override val lang: String = source.lang.ifBlank { fallbackLang }
    override val baseUrl: String = (source as? HttpSource)?.baseUrl.orEmpty()
    override val supportsLatest: Boolean = (source as? CatalogSource)?.supportsLatest() == true

    private val mangaInfoCache = ConcurrentHashMap<String, MangaInfo>()
    private val chapterInfoCache = ConcurrentHashMap<String, ChapterInfo>()

    override suspend fun getPopular(page: Int): Result<MangaCatalogPage> = withContext(ioDispatcher) {
        runCatching {
            val catalog = source as? CatalogSource
                ?: error("$name does not implement IReader CatalogSource")
            val listings = runCatching { catalog.getListings() }.getOrDefault(emptyList())
            val preferredListing = listings.firstOrNull {
                it.name.contains("popular", ignoreCase = true) ||
                    it.name.contains("hot", ignoreCase = true) ||
                    it.name.contains("trending", ignoreCase = true)
            } ?: listings.firstOrNull()

            fun isFatalNetworkFailure(t: Throwable?): Boolean {
                if (t == null) return false
                if (t is IReaderCloudflareException) return true
                val msg = t.message.orEmpty().lowercase()
                return t is java.net.SocketTimeoutException ||
                    t is java.net.UnknownHostException ||
                    t is java.net.ConnectException ||
                    "captcha" in msg ||
                    "cloudflare" in msg ||
                    "webview" in msg ||
                    "failed to connect" in msg ||
                    "unable to resolve host" in msg ||
                    "timed out" in msg ||
                    "timeout" in msg
            }

            var lastErr: Throwable? = null
            var result = runCatching { catalog.getMangaList(sort = preferredListing, page = page) }
                .onFailure { lastErr = it; Log.w(TAG, "IReader getPopular($name, listing=${preferredListing?.name}) failed", it) }
                .getOrNull()

            // Fail fast on unreachable/timed-out sites instead of sequentially retrying 5+ listings.
            if (result == null && isFatalNetworkFailure(lastErr)) {
                throw lastErr!!
            }

            if (result == null || result.mangas.isEmpty()) {
                for (alt in listings.filter { it != preferredListing }.take(2)) {
                    val altRes = runCatching { catalog.getMangaList(sort = alt, page = page) }
                        .onFailure { lastErr = it }
                        .getOrNull()
                    if (altRes != null && altRes.mangas.isNotEmpty()) {
                        result = altRes
                        break
                    }
                    if (altRes == null && isFatalNetworkFailure(lastErr)) {
                        throw lastErr!!
                    }
                }
            }

            if (result == null || result.mangas.isEmpty()) {
                val nullListingRes = runCatching { catalog.getMangaList(sort = null, page = page) }
                    .onFailure { lastErr = it }
                    .getOrNull()
                if (nullListingRes != null && nullListingRes.mangas.isNotEmpty()) {
                    result = nullListingRes
                }
            }

            if ((result == null || result.mangas.isEmpty()) && !isFatalNetworkFailure(lastErr)) {
                val filters = runCatching { catalog.getFilters() }.getOrDefault(emptyList())
                val sortFilter = filters.filterIsInstance<Filter.Sort>().firstOrNull()
                if (sortFilter != null && sortFilter.options.isNotEmpty()) {
                    sortFilter.value = Filter.Sort.Selection(index = 0, ascending = false)
                    val sortRes = runCatching { catalog.getMangaList(filters = filters, page = page) }
                        .onFailure { lastErr = it }
                        .getOrNull()
                    if (sortRes != null && sortRes.mangas.isNotEmpty()) {
                        result = sortRes
                    }
                }
            }

            if (result == null) {
                throw lastErr ?: IllegalStateException("Failed to fetch titles from $name")
            }

            MangaCatalogPage(
                items = result.mangas.map { it.toSummary() }.distinctBy { it.url },
                hasNextPage = result.hasNextPage
            )
        }
    }

    override suspend fun getLatest(page: Int): Result<MangaCatalogPage> = withContext(ioDispatcher) {
        runCatching {
            val catalog = source as? CatalogSource
                ?: error("$name does not implement IReader CatalogSource")
            val listings = runCatching { catalog.getListings() }.getOrDefault(emptyList())
            val latestListing = listings.firstOrNull {
                it.name.contains("latest", ignoreCase = true) ||
                    it.name.contains("new", ignoreCase = true) ||
                    it.name.contains("update", ignoreCase = true) ||
                    it.name.contains("recent", ignoreCase = true)
            } ?: listings.lastOrNull()

            val result = runCatching { catalog.getMangaList(sort = latestListing, page = page) }
                .getOrNull()
                ?.takeIf { it.mangas.isNotEmpty() }
                ?: return@runCatching getPopular(page).getOrThrow()

            MangaCatalogPage(
                items = result.mangas.map { it.toSummary() }.distinctBy { it.url },
                hasNextPage = result.hasNextPage
            )
        }
    }

    override suspend fun search(query: String, page: Int): Result<MangaCatalogPage> = withContext(ioDispatcher) {
        runCatching {
            val catalog = source as? CatalogSource
                ?: error("$name does not implement IReader CatalogSource")
            val filters = runCatching { catalog.getFilters() }.getOrDefault(emptyList()).toMutableList()
            val titleFilter = filters.filterIsInstance<Filter.Title>().firstOrNull()
            if (titleFilter != null) {
                titleFilter.value = query.trim()
            } else {
                val created = Filter.Title().apply { value = query.trim() }
                filters.add(0, created)
            }
            val result = catalog.getMangaList(filters = filters, page = page)
            MangaCatalogPage(
                items = result.mangas.map { it.toSummary() }.distinctBy { it.url },
                hasNextPage = result.hasNextPage
            )
        }
    }

    override suspend fun getDetails(manga: MangaSummary): Result<MangaDetails> = withContext(ioDispatcher) {
        runCatching {
            val seed = mangaInfoCache[manga.url] ?: MangaInfo(
                key = manga.url,
                title = manga.title,
                cover = manga.coverUrl.orEmpty(),
                author = manga.author.orEmpty(),
                description = manga.description.orEmpty()
            )
            val detailed = runCatching { source.getMangaDetails(seed, emptyList()) }.getOrDefault(seed)
            val rawChapters = runCatching { source.getChapterList(detailed.copy(key = seed.key), emptyList()) }
                .getOrDefault(emptyList())

            val chapters = rawChapters.mapIndexed { idx, ch ->
                val chKey = resolveUrlSafe(ch.key)
                val chId = "${sourceId}:${chKey.hashCode()}"
                chapterInfoCache[chId] = ch.copy(key = chKey)
                chapterInfoCache[chKey] = ch.copy(key = chKey)
                chapterInfoCache[ch.key] = ch
                MangaChapter(
                    id = chId,
                    name = ch.name.ifBlank { "Chapter ${idx + 1}" },
                    url = chKey,
                    chapterNumber = if (ch.number >= 0f) ch.number else (idx + 1).toFloat(),
                    scanlator = ch.scanlator.takeIf { it.isNotBlank() },
                    dateUploadEpochMs = ch.dateUpload
                )
            }

            val resolvedCover = resolveCoverUrl(detailed.cover.ifBlank { manga.coverUrl.orEmpty() })
            val coverHeaders = buildCoverHeaders(resolvedCover)
            val summary = manga.copy(
                title = detailed.title.ifBlank { manga.title },
                coverUrl = resolvedCover ?: manga.coverUrl,
                coverHeaders = coverHeaders.ifEmpty { manga.coverHeaders },
                author = detailed.author.takeIf { it.isNotBlank() } ?: manga.author,
                status = mapIReaderStatus(detailed.status) ?: manga.status,
                description = detailed.description.takeIf { it.isNotBlank() } ?: manga.description
            )
            MangaDetails(
                summary = summary,
                description = detailed.description.ifBlank { manga.description.orEmpty() },
                genres = detailed.genres.filter { it.isNotBlank() }.distinct(),
                chapters = chapters
            )
        }
    }

    override suspend fun getChapters(manga: MangaSummary): Result<List<MangaChapter>> =
        getDetails(manga).map { it.chapters }

    override suspend fun getPages(chapter: MangaChapter): Result<List<MangaPage>> =
        Result.success(emptyList())

    suspend fun loadNovelChapterContent(chapter: MangaChapter): Result<NovelChapterContent> =
        withContext(ioDispatcher) {
            runCatching {
                val info = chapterInfoCache[chapter.id]
                    ?: chapterInfoCache[chapter.url]
                    ?: ChapterInfo(
                        key = chapter.url,
                        name = chapter.name,
                        number = chapter.chapterNumber
                    )
                val pages = source.getPageList(info, emptyList())
                val paragraphs = mutableListOf<String>()
                for (page in pages) {
                    val raw = when (page) {
                        is Text -> page.text
                        is PageUrl -> {
                            val httpSource = source as? HttpSource
                            val completed = httpSource?.let { runCatching { it.getPage(page) }.getOrNull() }
                            (completed as? Text)?.text.orEmpty()
                        }
                        else -> ""
                    }
                    if (raw.isBlank()) continue
                    if (raw.contains("<p", ignoreCase = true) ||
                        raw.contains("<br", ignoreCase = true) ||
                        raw.contains("<div", ignoreCase = true)
                    ) {
                        val doc = Jsoup.parseBodyFragment(raw)
                        doc.select("script, style, iframe, noscript").remove()
                        doc.select("br").after("\n")
                        val extracted = doc.select("p")
                            .flatMap { it.wholeText().split(Regex("\\r?\\n+")) }
                            .map { it.trim() }
                            .filter { it.length > 1 }
                            .ifEmpty {
                                doc.body().wholeText().split(Regex("\\r?\\n+"))
                                    .map { it.trim() }
                                    .filter { it.length > 1 }
                            }
                        paragraphs.addAll(extracted)
                    } else {
                        raw.split(Regex("\\r?\\n+"))
                            .map { it.trim() }
                            .filter { it.isNotBlank() }
                            .forEach { paragraphs.add(it) }
                    }
                }

                val heading = chapter.name.trim().ifBlank { "Chapter" }
                val numberMatch = Regex("""Chapter\s+\d+(?:\.\d+)?""", RegexOption.IGNORE_CASE).find(heading)
                val numberLabel = numberMatch?.value ?: if (chapter.chapterNumber > 0f) {
                    "Chapter ${chapter.chapterNumber.toInt()}"
                } else {
                    "Chapter"
                }
                val cleanTitle = heading
                    .replace(Regex("""^Chapter\s+\d+(?:\.\d+)?\s*[:\-–—]?\s*""", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .ifBlank { heading }

                NovelChapterContent(
                    chapterId = chapter.id,
                    chapterTitle = cleanTitle,
                    chapterNumberLabel = numberLabel,
                    paragraphs = paragraphs.ifEmpty {
                        listOf("No readable text paragraphs were returned by $name for this chapter.")
                    }
                )
            }
        }

    private fun MangaInfo.toSummary(): MangaSummary {
        val resolvedKey = resolveUrlSafe(key)
        val cached = copy(key = resolvedKey)
        mangaInfoCache[resolvedKey] = cached
        mangaInfoCache[key] = cached
        val resolvedCover = resolveCoverUrl(cover)
        val headers = buildCoverHeaders(resolvedCover)
        return MangaSummary(
            id = "${sourceId}:${resolvedKey.hashCode()}",
            extensionId = extensionId,
            sourceId = sourceId,
            sourceName = name,
            title = title.trim().ifBlank { "Untitled" },
            url = resolvedKey,
            coverUrl = resolvedCover,
            coverHeaders = headers,
            author = author.takeIf { it.isNotBlank() },
            status = mapIReaderStatus(status),
            description = description.takeIf { it.isNotBlank() },
            rating = 4.6
        )
    }

    private fun resolveUrlSafe(raw: String): String {
        val clean = raw.trim()
        if (clean.isBlank()) return clean
        return if (clean.startsWith("http://", ignoreCase = true) || clean.startsWith("https://", ignoreCase = true)) {
            clean
        } else if (baseUrl.isNotBlank()) {
            SourceHelpers.buildAbsoluteUrl(baseUrl, clean)
        } else {
            clean
        }
    }

    private fun resolveCoverUrl(raw: String): String? {
        val clean = raw.trim()
        if (clean.isBlank() || clean.startsWith("data:image/svg", ignoreCase = true)) return null
        val resolved = resolveUrlSafe(clean)
        return if (resolved.startsWith("http://", ignoreCase = true)) {
            "https://${resolved.removePrefix("http://")}"
        } else {
            resolved
        }
    }

    private fun buildCoverHeaders(coverUrl: String?): Map<String, String> {
        val target = coverUrl?.takeIf { it.isNotBlank() } ?: baseUrl
        val effectiveUa = KestrelCookieJar.getEffectiveUserAgent(target)
        val out = linkedMapOf("User-Agent" to effectiveUa)
        if (!coverUrl.isNullOrBlank()) {
            val fromSource = runCatching { source.getCoverRequest(coverUrl).second }.getOrDefault(emptyMap())
            fromSource.forEach { (k, v) ->
                if (!k.equals("Origin", ignoreCase = true) && v.isNotBlank()) {
                    out[k] = if (k.equals("User-Agent", ignoreCase = true)) {
                        KestrelCookieJar.getUserAgentForHost(target) ?: v
                    } else {
                        v
                    }
                }
            }
        }
        if (baseUrl.isNotBlank() && out.keys.none { it.equals("Referer", ignoreCase = true) }) {
            out["Referer"] = "${baseUrl.trimEnd('/')}/"
        }
        return out
    }

    private fun mapIReaderStatus(status: Long): String? = when (status) {
        MangaInfo.ONGOING -> "Ongoing"
        MangaInfo.COMPLETED -> "Completed"
        MangaInfo.LICENSED -> "Licensed"
        MangaInfo.PUBLISHING_FINISHED -> "Publishing Finished"
        MangaInfo.CANCELLED -> "Cancelled"
        MangaInfo.ON_HIATUS -> "On Hiatus"
        else -> null
    }

    private companion object {
        private const val TAG = "IReaderExtensionLoader"
    }
}
