// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.ireader

import android.content.Context
import android.content.pm.PackageManager
import com.kestrel.core.di.IoDispatcher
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
import ireader.core.http.KestrelIReaderHttpClients
import ireader.core.prefs.AndroidIReaderPreferenceStore
import ireader.core.source.CatalogSource
import ireader.core.source.Dependencies
import ireader.core.source.HttpSource
import ireader.core.source.Source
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
 * Loads official IReader extension APKs (`IReaderorg/IReader-extensions`) via isolated
 * [PathClassLoader] backed by Kestrel's Ktor/Ksoup `ireader.core.*` runtime shims.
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
        loadedProviders.containsKey(extensionId)

    fun findProvider(extensionId: String, sourceId: String): IReaderNovelProvider? =
        loadedProviders[extensionId]?.firstOrNull { it.sourceId == sourceId }
            ?: loadedProviders.values.flatten().firstOrNull {
                it.sourceId == sourceId || it.extensionId == extensionId
            }
            ?: loadedProviders[extensionId]?.firstOrNull()

    fun unloadExtension(extensionId: String) {
        loadedProviders.remove(extensionId)
    }

    suspend fun loadExtension(metadata: MangaExtensionMetadata): Result<LoadedIReaderExtension> =
        withContext(ioDispatcher) {
            runCatching {
                val apkPath = metadata.localApkPath
                    ?: error("Extension ${metadata.name} has no downloaded APK. Reinstall it from Settings -> Novels & Manga.")
                val apkFile = File(apkPath).takeIf { it.exists() && it.length() > 0L }
                    ?: error("Extension APK missing on disk for ${metadata.name}. Please reinstall.")

                // Android 14+ enforces read-only dynamically loaded DEX/APK files
                apkFile.setWritable(false, false)
                apkFile.setReadOnly()

                val pm = context.packageManager
                @Suppress("DEPRECATION")
                val pkgInfo = pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.GET_META_DATA
                ) ?: error("Unable to read AndroidManifest from ${apkFile.name}")

                val metaData = pkgInfo.applicationInfo?.metaData
                val rawSourceClass = metaData?.getString("source.class")?.trim()
                    ?: metaData?.getString("tachiyomi.extension.class")?.trim()
                    ?: error("${metadata.name} APK is missing source.class metadata.")

                val basePackage = pkgInfo.packageName ?: metadata.packageName
                val classNames = rawSourceClass.split(';')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .map { if (it.startsWith(".")) "$basePackage$it" else it }

                val classLoader = PathClassLoader(apkFile.absolutePath, context.classLoader)
                val prefStore = AndroidIReaderPreferenceStore(context, metadata.packageName)
                val deps = Dependencies(httpClients = httpClients, preferences = prefStore)

                val providers = mutableListOf<IReaderNovelProvider>()
                val descriptors = mutableListOf<MangaSourceDescriptor>()

                for (className in classNames) {
                    val clazz = classLoader.loadClass(className)
                    val instance = instantiateIReaderSource(clazz, deps)
                    if (instance is Source) {
                        val provider = IReaderNovelProvider(
                            source = instance,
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
                }

                if (providers.isEmpty()) {
                    error("No IReader novel sources found inside ${metadata.name} APK.")
                }

                loadedProviders[metadata.id] = providers
                LoadedIReaderExtension(providers = providers, descriptors = descriptors)
            }
        }

    private fun instantiateIReaderSource(clazz: Class<*>, deps: Dependencies): Any {
        val depsCtor = runCatching {
            clazz.getConstructor(Dependencies::class.java).apply { isAccessible = true }
        }.getOrNull()
        if (depsCtor != null) {
            return depsCtor.newInstance(deps)
        }
        val noArgCtor = clazz.getDeclaredConstructor().apply { isAccessible = true }
        return noArgCtor.newInstance()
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
    override val supportsLatest: Boolean = true

    private val catalogSource: CatalogSource? get() = source as? CatalogSource

    override suspend fun getPopular(page: Int): Result<MangaCatalogPage> = withContext(ioDispatcher) {
        runCatching {
            val cat = catalogSource ?: return@runCatching MangaCatalogPage(emptyList(), false)
            val listings = runCatching { cat.getListings() }.getOrDefault(emptyList())
            val popularListing = listings.firstOrNull {
                it.name.contains("popular", ignoreCase = true) ||
                    it.name.contains("hot", ignoreCase = true) ||
                    it.name.contains("top", ignoreCase = true)
            } ?: listings.firstOrNull()
            mapPage(cat.getMangaList(popularListing, page))
        }
    }

    override suspend fun getLatest(page: Int): Result<MangaCatalogPage> = withContext(ioDispatcher) {
        runCatching {
            val cat = catalogSource ?: return@runCatching MangaCatalogPage(emptyList(), false)
            val listings = runCatching { cat.getListings() }.getOrDefault(emptyList())
            val latestListing = listings.firstOrNull {
                it.name.contains("latest", ignoreCase = true) ||
                    it.name.contains("new", ignoreCase = true) ||
                    it.name.contains("recent", ignoreCase = true)
            } ?: listings.firstOrNull()
            mapPage(cat.getMangaList(latestListing, page))
        }
    }

    override suspend fun search(query: String, page: Int): Result<MangaCatalogPage> = withContext(ioDispatcher) {
        runCatching {
            val cat = catalogSource ?: return@runCatching MangaCatalogPage(emptyList(), false)
            val filters = runCatching { cat.getFilters() }.getOrDefault(emptyList())
            val titleFilter = filters.filterIsInstance<Filter.Title>().firstOrNull()
                ?: filters.filterIsInstance<Filter.Text>().firstOrNull()
            val applied = if (titleFilter != null) {
                titleFilter.value = query
                filters
            } else {
                listOf(Filter.Title().apply { value = query })
            }
            mapPage(cat.getMangaList(applied, page))
        }
    }

    override suspend fun getDetails(manga: MangaSummary): Result<MangaDetails> = withContext(ioDispatcher) {
        runCatching {
            val info = MangaInfo(
                key = manga.url,
                title = manga.title,
                cover = manga.coverUrl.orEmpty(),
                author = manga.author.orEmpty()
            )
            val resolved = source.getMangaDetails(info, emptyList())
            val chapters = runCatching { source.getChapterList(info, emptyList()) }
                .getOrDefault(emptyList())
                .mapIndexed { idx, ch ->
                    MangaChapter(
                        id = "$sourceId:${ch.key}",
                        name = ch.name.ifBlank { "Chapter ${idx + 1}" },
                        url = ch.key,
                        chapterNumber = if (ch.number >= 0f) ch.number else (idx + 1).toFloat(),
                        scanlator = ch.scanlator.takeIf { it.isNotBlank() },
                        dateUploadEpochMs = ch.dateUpload
                    )
                }
            val summary = manga.copy(
                title = resolved.title.ifBlank { manga.title },
                coverUrl = resolveUrl(resolved.cover) ?: manga.coverUrl,
                author = resolved.author.takeIf { it.isNotBlank() } ?: manga.author,
                status = mapStatus(resolved.status) ?: manga.status,
                description = resolved.description.takeIf { it.isNotBlank() } ?: manga.description
            )
            MangaDetails(
                summary = summary,
                artist = resolved.artist.takeIf { it.isNotBlank() },
                description = resolved.description.takeIf { it.isNotBlank() } ?: manga.description,
                genres = resolved.genres.filter { it.isNotBlank() },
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
                val chInfo = ChapterInfo(
                    key = chapter.url,
                    name = chapter.name,
                    number = chapter.chapterNumber,
                    dateUpload = chapter.dateUploadEpochMs,
                    scanlator = chapter.scanlator.orEmpty()
                )
                val rawPages = source.getPageList(chInfo, emptyList())
                val httpSource = source as? HttpSource
                val paragraphs = mutableListOf<String>()
                for (p in rawPages) {
                    val resolved = when (p) {
                        is PageUrl -> if (httpSource != null) runCatching { httpSource.getPage(p) }.getOrNull() else null
                        else -> p
                    }
                    if (resolved is Text && resolved.text.isNotBlank()) {
                        paragraphs.addAll(cleanTextToParagraphs(resolved.text))
                    }
                }
                if (paragraphs.isEmpty()) {
                    error("No readable text returned for ${chapter.name}")
                }
                NovelChapterContent(
                    chapterId = chapter.id,
                    chapterTitle = chapter.name,
                    chapterNumberLabel = if (chapter.chapterNumber > 0f) {
                        "Chapter ${chapter.chapterNumber.toInt()}"
                    } else {
                        chapter.name
                    },
                    paragraphs = paragraphs
                )
            }
        }

    private fun mapPage(page: ireader.core.source.model.MangasPageInfo): MangaCatalogPage {
        val items = page.mangas.map { m ->
            MangaSummary(
                id = "$sourceId:${m.key}",
                extensionId = extensionId,
                sourceId = sourceId,
                sourceName = name,
                title = m.title.ifBlank { "Untitled" },
                url = m.key,
                coverUrl = resolveUrl(m.cover),
                author = m.author.takeIf { it.isNotBlank() },
                status = mapStatus(m.status),
                description = m.description.takeIf { it.isNotBlank() }
            )
        }
        return MangaCatalogPage(items = items, hasNextPage = page.hasNextPage)
    }

    private fun resolveUrl(raw: String?): String? {
        val clean = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return when {
            clean.startsWith("http://", ignoreCase = true) ||
                clean.startsWith("https://", ignoreCase = true) -> clean
            clean.startsWith("//") -> "https:$clean"
            clean.startsWith("/") && baseUrl.isNotBlank() -> "${baseUrl.trimEnd('/')}$clean"
            else -> clean
        }
    }

    private fun mapStatus(status: Long): String? = when (status) {
        MangaInfo.ONGOING -> "Ongoing"
        MangaInfo.COMPLETED -> "Completed"
        MangaInfo.LICENSED -> "Licensed"
        MangaInfo.PUBLISHING_FINISHED -> "Publishing Finished"
        MangaInfo.CANCELLED -> "Cancelled"
        MangaInfo.ON_HIATUS -> "On Hiatus"
        else -> null
    }

    private fun cleanTextToParagraphs(raw: String): List<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (!trimmed.contains('<') || !trimmed.contains('>')) {
            return trimmed.split(Regex("\r?\n\\s*\r?\n|\r?\n"))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
        }
        val doc = Jsoup.parse(trimmed)
        doc.select("script, style, iframe, ins").remove()
        doc.select("br").append("\\n")
        val blocks = doc.select("p, h1, h2, h3, h4, blockquote, li")
            .map { it.text().replace("\\n", "\n").trim() }
            .flatMap { it.split('\n').map(String::trim) }
            .filter { it.isNotEmpty() }
        if (blocks.isNotEmpty()) return blocks
        return doc.body().text()
            .replace("\\n", "\n")
            .split(Regex("\r?\n"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }
}
