@file:Suppress("unused")

package eu.kanade.tachiyomi.source.online

import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.isNovelSource
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import rx.Observable
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.get
import java.net.URI
import java.security.MessageDigest

abstract class HttpSource : CatalogueSource {

    protected val network: NetworkHelper by lazy { Injekt.get() }

    abstract val baseUrl: String

    open fun getHomeUrl(): String = baseUrl

    open val versionId: Int = 1

    override val id: Long by lazy {
        val key = "${name.lowercase()}/$lang/$versionId"
        val bytes = MessageDigest.getInstance("MD5").digest(key.toByteArray())
        (0..7).map { bytes[it].toLong() and 0xff shl 8 * (7 - it) }
            .reduce(Long::or) and Long.MAX_VALUE
    }

    val headers: Headers by lazy { headersBuilder().build() }

    open val client: OkHttpClient
        get() = network.client

    protected open fun headersBuilder(): Headers.Builder = Headers.Builder().apply {
        add(
            "User-Agent",
            "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        )
    }

    override fun toString(): String = "$name (${lang.uppercase()})"

    private fun isOverridden(methodName: String, vararg params: Class<*>): Boolean {
        return runCatching {
            val method = javaClass.getMethod(methodName, *params)
            method.declaringClass != HttpSource::class.java
        }.getOrDefault(false)
    }

    private fun isProtectedOverridden(methodName: String, vararg params: Class<*>): Boolean {
        var cls: Class<*>? = javaClass
        while (cls != null && cls != HttpSource::class.java) {
            val found = runCatching { cls!!.getDeclaredMethod(methodName, *params) }.isSuccess
            if (found) return true
            cls = cls.superclass
        }
        return false
    }

    // --- tachiyomix 1.5/1.6 suspend contract (bridges legacy 1.4 RxJava sources cleanly) ---

    override suspend fun getPopularManga(page: Int): MangasPage = withContext(Dispatchers.IO) {
        if (!isProtectedOverridden("popularMangaRequest", Int::class.javaPrimitiveType!!) &&
            isOverridden("fetchPopularManga", Int::class.javaPrimitiveType!!)
        ) {
            @Suppress("DEPRECATION")
            return@withContext fetchPopularManga(page).toBlocking().first()
        }
        val req = popularMangaRequest(page)
        val resp = client.newCall(req).awaitSuccess()
        popularMangaParse(resp)
    }

    override suspend fun getLatestUpdates(page: Int): MangasPage = withContext(Dispatchers.IO) {
        if (!isProtectedOverridden("latestUpdatesRequest", Int::class.javaPrimitiveType!!) &&
            isOverridden("fetchLatestUpdates", Int::class.javaPrimitiveType!!)
        ) {
            @Suppress("DEPRECATION")
            return@withContext fetchLatestUpdates(page).toBlocking().first()
        }
        val req = latestUpdatesRequest(page)
        val resp = client.newCall(req).awaitSuccess()
        latestUpdatesParse(resp)
    }

    override suspend fun getSearchManga(page: Int, query: String, filters: FilterList): MangasPage =
        withContext(Dispatchers.IO) {
            if (!isProtectedOverridden(
                    "searchMangaRequest",
                    Int::class.javaPrimitiveType!!,
                    String::class.java,
                    FilterList::class.java
                ) &&
                isOverridden(
                    "fetchSearchManga",
                    Int::class.javaPrimitiveType!!,
                    String::class.java,
                    FilterList::class.java
                )
            ) {
                @Suppress("DEPRECATION")
                return@withContext fetchSearchManga(page, query, filters).toBlocking().first()
            }
            val req = searchMangaRequest(page, query, filters)
            val resp = client.newCall(req).awaitSuccess()
            searchMangaParse(resp)
        }

    open suspend fun getMangaDetails(manga: SManga): SManga = withContext(Dispatchers.IO) {
        if (!isOverridden("mangaDetailsRequest", SManga::class.java) &&
            !isProtectedOverridden("mangaDetailsParse", Response::class.java) &&
            isOverridden("fetchMangaDetails", SManga::class.java)
        ) {
            @Suppress("DEPRECATION")
            return@withContext fetchMangaDetails(manga).toBlocking().first().also { parsed ->
                if (parsed.url.isBlank()) parsed.url = manga.url
                if (parsed.title.isBlank()) parsed.title = manga.title
                if (parsed.thumbnail_url.isNullOrBlank()) parsed.thumbnail_url = manga.thumbnail_url
                parsed.initialized = true
            }
        }
        val resp = client.newCall(mangaDetailsRequest(manga)).awaitSuccess()
        mangaDetailsParse(resp).also { parsed ->
            if (parsed.url.isBlank()) parsed.url = manga.url
            if (parsed.title.isBlank()) parsed.title = manga.title
            if (parsed.thumbnail_url.isNullOrBlank()) parsed.thumbnail_url = manga.thumbnail_url
            parsed.initialized = true
        }
    }

    open suspend fun getChapterList(manga: SManga): List<SChapter> = withContext(Dispatchers.IO) {
        if (!isOverridden("chapterListRequest", SManga::class.java) &&
            !isProtectedOverridden("chapterListParse", Response::class.java) &&
            isOverridden("fetchChapterList", SManga::class.java)
        ) {
            @Suppress("DEPRECATION")
            return@withContext fetchChapterList(manga).toBlocking().first()
        }
        val resp = client.newCall(chapterListRequest(manga)).awaitSuccess()
        chapterListParse(resp)
    }

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate = withContext(Dispatchers.IO) {
        val resolvedManga = if (fetchDetails) {
            runCatching { getMangaDetails(manga) }.getOrElse { manga }
        } else {
            manga
        }
        val resolvedChapters = if (fetchChapters) {
            getChapterList(resolvedManga)
        } else {
            chapters
        }
        SMangaUpdate(resolvedManga, resolvedChapters)
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> = withContext(Dispatchers.IO) {
        if (isNovelSource()) {
            return@withContext listOf(Page(0, chapter.url))
        }
        if (!isOverridden("pageListRequest", SChapter::class.java) &&
            !isProtectedOverridden("pageListParse", Response::class.java) &&
            isOverridden("fetchPageList", SChapter::class.java)
        ) {
            @Suppress("DEPRECATION")
            return@withContext fetchPageList(chapter).toBlocking().first()
        }
        val resp = client.newCall(pageListRequest(chapter)).awaitSuccess()
        pageListParse(resp)
    }

    override suspend fun fetchPageText(page: Page): String = withContext(Dispatchers.IO) {
        val existing = page.text
        if (!existing.isNullOrBlank()) return@withContext existing
        if (!isNovelSource()) {
            throw UnsupportedOperationException("Not a novel source")
        }
        val req = pageTextRequest(page)
        val resp = client.newCall(req).awaitSuccess()
        pageTextParse(resp)
    }

    open fun pageTextRequest(page: Page): Request = GET(resolveUrl(page.url), headers)

    protected open fun pageTextParse(response: Response): String =
        response.use { it.body?.string().orEmpty() }

    open suspend fun getImageUrl(page: Page): String = withContext(Dispatchers.IO) {
        if (isNovelSource()) return@withContext ""
        val existing = page.imageUrl
        if (!existing.isNullOrBlank()) return@withContext existing
        val req = imageUrlRequest(page)
        val resp = client.newCall(req).awaitSuccess()
        imageUrlParse(resp)
    }

    protected open fun imageRequest(page: Page): Request {
        val url = if (isNovelSource()) "" else page.imageUrl!!
        return GET(url, headers)
    }

    fun resolveImageRequest(page: Page): Request = imageRequest(page)

    // --- Legacy 1.4/1.5 hooks (kept open so older APKs link & run cleanly) ---

    open fun fetchPopularManga(page: Int): Observable<MangasPage> =
        Observable.fromCallable { kotlinx.coroutines.runBlocking { getPopularManga(page) } }

    open fun fetchLatestUpdates(page: Int): Observable<MangasPage> =
        Observable.fromCallable { kotlinx.coroutines.runBlocking { getLatestUpdates(page) } }

    open fun fetchSearchManga(page: Int, query: String, filters: FilterList): Observable<MangasPage> =
        Observable.fromCallable { kotlinx.coroutines.runBlocking { getSearchManga(page, query, filters) } }

    open fun fetchMangaDetails(manga: SManga): Observable<SManga> =
        Observable.fromCallable { kotlinx.coroutines.runBlocking { getMangaDetails(manga) } }

    open fun fetchChapterList(manga: SManga): Observable<List<SChapter>> =
        Observable.fromCallable { kotlinx.coroutines.runBlocking { getChapterList(manga) } }

    open fun fetchPageList(chapter: SChapter): Observable<List<Page>> =
        Observable.fromCallable { kotlinx.coroutines.runBlocking { getPageList(chapter) } }

    protected open fun popularMangaRequest(page: Int): Request =
        throw UnsupportedOperationException("popularMangaRequest not implemented")

    protected open fun popularMangaParse(response: Response): MangasPage =
        throw UnsupportedOperationException("popularMangaParse not implemented")

    protected open fun latestUpdatesRequest(page: Int): Request =
        throw UnsupportedOperationException("latestUpdatesRequest not implemented")

    protected open fun latestUpdatesParse(response: Response): MangasPage =
        throw UnsupportedOperationException("latestUpdatesParse not implemented")

    protected open fun searchMangaRequest(page: Int, query: String, filters: FilterList): Request =
        throw UnsupportedOperationException("searchMangaRequest not implemented")

    protected open fun searchMangaParse(response: Response): MangasPage =
        throw UnsupportedOperationException("searchMangaParse not implemented")

    open fun mangaDetailsRequest(manga: SManga): Request = GET(resolveUrl(manga.url), headers)

    protected open fun mangaDetailsParse(response: Response): SManga =
        throw UnsupportedOperationException("mangaDetailsParse not implemented")

    open fun chapterListRequest(manga: SManga): Request = GET(resolveUrl(manga.url), headers)

    protected open fun chapterListParse(response: Response): List<SChapter> =
        throw UnsupportedOperationException("chapterListParse not implemented")

    open fun pageListRequest(chapter: SChapter): Request = GET(resolveUrl(chapter.url), headers)

    protected open fun pageListParse(response: Response): List<Page> =
        throw UnsupportedOperationException("pageListParse not implemented")

    open fun imageUrlRequest(page: Page): Request = GET(resolveUrl(page.url), headers)

    protected open fun imageUrlParse(response: Response): String =
        throw UnsupportedOperationException("imageUrlParse not implemented")

    private fun resolveUrl(raw: String): String = when {
        raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true) -> raw
        raw.startsWith("//") -> "https:$raw"
        else -> baseUrl + raw
    }

    fun SChapter.setUrlWithoutDomain(url: String) {
        this.url = getUrlWithoutDomain(url)
    }

    fun SManga.setUrlWithoutDomain(url: String) {
        this.url = getUrlWithoutDomain(url)
    }

    private fun getUrlWithoutDomain(orig: String): String {
        return try {
            val uri = URI(orig.replace(" ", "%20"))
            var out = uri.path ?: ""
            uri.query?.let { out += "?$it" }
            uri.fragment?.let { out += "#$it" }
            out
        } catch (_: Exception) {
            orig
        }
    }

    open fun getMangaUrl(manga: SManga): String = resolveUrl(manga.url)

    open fun getChapterUrl(chapter: SChapter): String = resolveUrl(chapter.url)
}
