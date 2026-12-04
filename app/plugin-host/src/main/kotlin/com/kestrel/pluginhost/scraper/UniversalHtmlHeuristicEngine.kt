// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.scraper

import android.webkit.CookieManager
import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.ResolvedLinks
import com.kestrel.domain.model.SeasonInfo
import com.kestrel.domain.model.StreamFormat
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.model.SubtitleTrack
import com.kestrel.domain.model.UniversalScraperCategory
import com.kestrel.domain.model.UniversalScraperInspectResult
import com.kestrel.domain.model.UniversalScraperSelectors
import com.kestrel.domain.model.UniversalScraperSite
import com.kestrel.domain.model.UniversalScraperTestResult
import com.kestrel.pluginhost.cloudstream.CloudStreamMappers
import com.lagradost.cloudstream3.utils.loadExtractor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Collections
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UniversalHtmlHeuristicEngine @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json,
    private val webViewSniffer: UniversalWebViewSniffer
) {

    companion object {
        private const val MOBILE_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }

    private data class PatternPreset(
        val name: String,
        val cardSelector: String,
        val titleSelector: String,
        val linkSelector: String,
        val posterSelector: String,
        val yearSelector: String,
        val qualitySelector: String
    )

    private val knownPatterns = listOf(
        PatternPreset(
            name = "ToroPlay / AnimeSalt",
            cardSelector = "ul.post-lst li, article.post.dfx, .MovieList .TPostMv, .TPost, .post-lst article",
            titleSelector = "h2.entry-title, .Title, .entry-title, h3, h2, a[title]",
            linkSelector = "a.lnk-blk[href], a[href]",
            posterSelector = "img, picture source, figure img, .post-thumbnail img",
            yearSelector = ".Year, .year, .date, .num-epi, span",
            qualitySelector = ".Qlty, .quality, .typez, .badge"
        ),
        PatternPreset(
            name = "DooPlay / ZetaFlix / MKVKing",
            cardSelector = ".items .item, article.item, .ml-item, .module .content .items article, .owl-item article, .gmr-box-content, article.item-infinite, .site-main article",
            titleSelector = ".data h3, .data h3 a, .mli-info h2, h2.entry-title, .item-title, h3, h2, a[title]",
            linkSelector = "a[href]",
            posterSelector = ".poster img, .content-thumbnail img, img, picture source",
            yearSelector = ".data span, .year, .date, .gmr-duration-item",
            qualitySelector = ".quality, .mli-quality, .gmr-quality-item, .rating"
        ),
        PatternPreset(
            name = "WordPress Streaming Hub",
            cardSelector = "article.latestPost, .post-cards article, .post-cards .post, .movie-card, .recent-movies article, .grid-container article, article.post, .blog-posts article, .post-item",
            titleSelector = "h2.title, h2.entry-title, h3.entry-title, .post-title, h2, h3, a[title]",
            linkSelector = "a[href]",
            posterSelector = "img, picture source, .featured-thumbnail img, .post-thumb img",
            yearSelector = ".post-date, .year, time",
            qualitySelector = ".quality, .badge, .tag, .label"
        ),
        PatternPreset(
            name = "Themesia / AnimeStream",
            cardSelector = ".listupd .bs, .listupd article, .bsx, .uta, .excstf article, .releases article, .anime-card",
            titleSelector = ".tt, .eggtitle, h2[itemprop='headline'], h3, h2, a[title]",
            linkSelector = "a[href]",
            posterSelector = "img, picture source, .limit img",
            yearSelector = ".epx, .year, .sb",
            qualitySelector = ".typez, .status, .eggtype"
        ),
        PatternPreset(
            name = "HiAnime / AniRex / FlixHQ Grid",
            cardSelector = ".film_list-wrap .flw-item, .flw-item, .swiper-slide .item, .film-list .item, .anime-list .item, .movie-list .item",
            titleSelector = ".film-name a, .film-name, h3.film-name, .title, h3, h2, a[title]",
            linkSelector = ".film-poster a[href], .film-name a[href], a[href]",
            posterSelector = ".film-poster img, img, picture source",
            yearSelector = ".fdi-item, .year",
            qualitySelector = ".tick-item, .tick-quality, .film-poster-quality"
        ),
        PatternPreset(
            name = "GogoAnime / Classic List",
            cardSelector = "ul.items li, .last_episodes .items li, .anime_list_body li, .video-list li, .episode-wrap",
            titleSelector = "p.name a, .name a, .name, .episode-title a, h3, h2, a[title]",
            linkSelector = "a[href]",
            posterSelector = ".img img, .episode-snapshot img, img, picture source",
            yearSelector = "p.episode, p.released, .year",
            qualitySelector = ".type, .ic-SUB, .ic-DUB"
        ),
        PatternPreset(
            name = "Modern SPA / Tailwind Card Grid",
            cardSelector = ".grid > a, .grid > div, .grid > article, .movies-grid > div, [class*='grid'] > article, [class*='grid'] > a, [class*='card'], main article, section article, .swiper-slide",
            titleSelector = "h1, h2, h3, h4, .title, [class*='title'], [class*='name'], p, a[title]",
            linkSelector = "a[href]",
            posterSelector = "img, picture source, [data-bg], [style*='background']",
            yearSelector = "[class*='year'], time, span",
            qualitySelector = "[class*='quality'], [class*='res'], [class*='badge']"
        )
    )

    private val navBlacklist = listOf(
        "/category/", "/tag/", "/genre/", "/author/", "/page/",
        "/wp-login", "/wp-admin", "/privacy", "/dmca", "/terms",
        "/contact", "/about", "/how-to-download", "/telegram",
        "/disclaimer", "/request", "/faq", "/login", "/register",
        "/signup", "/account", "/profile", "/feed", "/comments",
        "/sitemap", "/cookie", "/advertise", "/#", "/provider/",
        "/network/", "/platform/", "/service/", "/ott/"
    )

    private val categoryBlacklist = listOf(
        "home", "login", "sign in", "sign up", "register", "dmca",
        "privacy", "terms", "contact", "about", "disclaimer", "faq",
        "telegram", "whatsapp", "discord", "twitter", "facebook",
        "instagram", "youtube", "request", "how to", "download app",
        "apk", "vpn", "menu", "search", "close", "next", "prev",
        "previous", "account", "profile", "bookmarks", "history",
        "report", "join", "support", "donate", "shop", "store",
        "advertise", "sitemap", "rss", "feed", "comment", "filter",
        "a-z", "az list", "schedule", "random", "all", "all type",
        "all genres", "all years", "all countries", "all qualities",
        "by index", "order", "select"
    )

    private val directStreamHostHints = listOf(
        "hubcloud", "vcloud", "hubdrive", "gdflix", "filepress", "fastdl",
        "fxlinks", "nexdrive", "gdirect", "pixeldrain", "buzzheavier",
        "gofile", "streamwish", "vidhide", "filemoon", "filelions",
        "lulustream", "earnvids", "vidguard", "streamtape", "dood",
        "ds2play", "d000d", "d0o0d", "voe.sx", "mixdrop", "mp4upload",
        "vidmoly", "streamhub", "vtube", "abyss.to", "as-cdn", "zephyrflick",
        "watchx", "rpmhub", "upns", "p2pplay", "streamp2p", "ok.ru",
        "dailymotion", "vimeo", "sibnet", "sendvid", "uqload", "vidoza",
        "streamsb", "upstream", "wolfstream", "supervideo", "dropload",
        "goodstream", "embedrise", "embedwish", "wishembed", "alions",
        "vidplay", "megacloud", "rapid-cloud", "rabbitstream", "mcloud",
        "hydrax", "fembed", "gcloud", "drive.google", "mega.nz", "mediafire",
        "krakenfiles", "1fichier", "send.cm", "usersdrive", "racaty",
        "kwik", "pahe", "gogo", "embtaku", "s3taku", "awish", "dwish",
        "swish", "strwish", "flaswish", "mwish", "hlswish", "playerwish",
        "cybervynx", "dhtpre", "peytonepre", "vidhideplus", "vidhidepro",
        "vidhidevip", "movearnpre", "dingtezuni", "mivalyo", "ryderjet",
        "vidsrc", "embed.su", "2embed", "autoembed", "multiembed", "superembed",
        "vidlink", "vidbinge", "embedder", "player.", "embed."
    )

    private data class FetchedPage(
        val finalUrl: String,
        val statusCode: Int,
        val contentType: String,
        val body: String
    )

    // =========================================================================
    //  HTTP LAYER + AUTOMATIC CLOUDFLARE / SPA WEBVIEW HYDRATION
    // =========================================================================

    private fun fetchUrl(
        rawUrl: String,
        customHeaders: Map<String, String> = emptyMap(),
        referer: String? = null,
        timeoutMs: Long = 12_000L,
        preferDesktopUa: Boolean = false,
        followMetaRefresh: Boolean = true
    ): FetchedPage {
        val normalized = normalizeInputUrl(rawUrl)
        var page = executeGet(normalized, customHeaders, referer, timeoutMs, preferDesktopUa)

        if (!preferDesktopUa && customHeaders["User-Agent"].isNullOrBlank() &&
            (page.statusCode in listOf(403, 406, 429, 503) || page.body.length < 400)
        ) {
            runCatching {
                val desktopPage = executeGet(normalized, customHeaders, referer, timeoutMs, preferDesktopUa = true)
                if (desktopPage.statusCode in 200..399 && desktopPage.body.length > page.body.length) {
                    page = desktopPage
                }
            }
        }

        if (followMetaRefresh && page.contentType.contains("html", ignoreCase = true) && page.body.length < 120_000) {
            var hops = 0
            while (hops < 2) {
                val metaRedirect = extractMetaRefreshUrl(page.body, page.finalUrl) ?: break
                if (metaRedirect == page.finalUrl || UniversalAdBlocker.isAdOrTrackerUrl(metaRedirect)) break
                val next = runCatching {
                    executeGet(metaRedirect, customHeaders, page.finalUrl, timeoutMs, preferDesktopUa)
                }.getOrNull() ?: break
                page = next
                hops++
            }
        }
        return page
    }

    private fun looksLikeChallengeOrEmptySpa(page: FetchedPage): Boolean {
        if (page.statusCode in listOf(403, 429, 503)) return true
        val lower = page.body.lowercase()
        if (lower.contains("just a moment...") ||
            lower.contains("checking your browser") ||
            lower.contains("cf-browser-verification") ||
            lower.contains("ddos-guard") ||
            lower.contains("turnstile")
        ) {
            return true
        }
        val strippedLen = lower.replace(Regex("<script[\\s\\S]*?</script>"), "")
            .replace(Regex("<style[\\s\\S]*?</style>"), "")
            .replace(Regex("<[^>]+>"), " ")
            .trim()
            .length
        return strippedLen < 220 && (lower.contains("id=\"root\"") || lower.contains("id=\"app\"") || lower.contains("id=\"__next\"") || lower.contains("id=\"__nuxt\""))
    }

    private suspend fun fetchHtmlWithSpaFallback(
        rawUrl: String,
        customHeaders: Map<String, String> = emptyMap(),
        referer: String? = null,
        timeoutMs: Long = 11_000L,
        allowWebViewFallback: Boolean = true
    ): FetchedPage {
        val fetched = runCatching {
            fetchUrl(rawUrl, customHeaders, referer, timeoutMs)
        }.getOrElse {
            FetchedPage(normalizeInputUrl(rawUrl), 0, "text/html", "")
        }

        if (allowWebViewFallback && looksLikeChallengeOrEmptySpa(fetched)) {
            val rendered = webViewSniffer.renderDomHtml(
                targetUrl = fetched.finalUrl.ifBlank { normalizeInputUrl(rawUrl) },
                referer = referer,
                customHeaders = customHeaders,
                timeoutMs = minOf(8_500L, timeoutMs)
            )
            if (rendered != null && rendered.html.length > fetched.body.length) {
                return FetchedPage(
                    finalUrl = rendered.finalUrl,
                    statusCode = 200,
                    contentType = "text/html",
                    body = rendered.html
                )
            }
        }
        return fetched
    }

    private fun executeGet(
        url: String,
        customHeaders: Map<String, String>,
        referer: String?,
        timeoutMs: Long,
        preferDesktopUa: Boolean
    ): FetchedPage {
        val ua = customHeaders["User-Agent"]?.takeIf { it.isNotBlank() }
            ?: if (preferDesktopUa) DESKTOP_UA else MOBILE_UA

        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", ua)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,application/json;q=0.8,*/*;q=0.7")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Upgrade-Insecure-Requests", "1")
            .header("Sec-Fetch-Dest", "document")
            .header("Sec-Fetch-Mode", "navigate")
            .header("Sec-Fetch-Site", if (referer.isNullOrBlank()) "none" else "cross-site")

        if (!referer.isNullOrBlank()) {
            reqBuilder.header("Referer", referer)
        }
        attachWebViewCookiesIfMissing(url, customHeaders, reqBuilder)
        customHeaders.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) reqBuilder.header(k, v)
        }

        val client = okHttpClient.newBuilder()
            .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .connectTimeout(minOf(timeoutMs, 8_000L), TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .build()

        client.newCall(reqBuilder.build()).execute().use { resp ->
            val contentType = resp.header("Content-Type").orEmpty()
            val isBinaryMedia = contentType.startsWith("video/", ignoreCase = true) ||
                contentType.startsWith("audio/", ignoreCase = true) ||
                contentType.contains("octet-stream", ignoreCase = true)
            val bodyStr = if (isBinaryMedia) "" else resp.body?.string().orEmpty()
            return FetchedPage(
                finalUrl = resp.request.url.toString(),
                statusCode = resp.code,
                contentType = contentType,
                body = bodyStr
            )
        }
    }

    private fun postForm(
        url: String,
        fields: Map<String, String>,
        customHeaders: Map<String, String> = emptyMap(),
        referer: String? = null,
        timeoutMs: Long = 9_000L
    ): FetchedPage {
        val formBuilder = FormBody.Builder()
        fields.forEach { (k, v) -> formBuilder.add(k, v) }

        val ua = customHeaders["User-Agent"]?.takeIf { it.isNotBlank() } ?: DESKTOP_UA
        val reqBuilder = Request.Builder()
            .url(url)
            .post(formBuilder.build())
            .header("User-Agent", ua)
            .header("Accept", "*/*")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("X-Requested-With", "XMLHttpRequest")

        if (!referer.isNullOrBlank()) {
            reqBuilder.header("Referer", referer)
            runCatching { reqBuilder.header("Origin", originOf(referer)) }
        }
        attachWebViewCookiesIfMissing(url, customHeaders, reqBuilder)
        customHeaders.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) reqBuilder.header(k, v)
        }

        val client = okHttpClient.newBuilder()
            .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .build()

        client.newCall(reqBuilder.build()).execute().use { resp ->
            return FetchedPage(
                finalUrl = resp.request.url.toString(),
                statusCode = resp.code,
                contentType = resp.header("Content-Type").orEmpty(),
                body = resp.body?.string().orEmpty()
            )
        }
    }

    private fun postJson(
        url: String,
        jsonBody: String,
        customHeaders: Map<String, String> = emptyMap(),
        referer: String? = null,
        timeoutMs: Long = 10_000L
    ): FetchedPage {
        val ua = customHeaders["User-Agent"]?.takeIf { it.isNotBlank() } ?: DESKTOP_UA
        val reqBuilder = Request.Builder()
            .url(url)
            .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
            .header("User-Agent", ua)
            .header("Accept", "application/json, text/plain, */*")
            .header("Content-Type", "application/json")

        if (!referer.isNullOrBlank()) {
            reqBuilder.header("Referer", referer)
            runCatching { reqBuilder.header("Origin", originOf(referer)) }
        }
        customHeaders.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) reqBuilder.header(k, v)
        }

        val client = okHttpClient.newBuilder()
            .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .build()

        client.newCall(reqBuilder.build()).execute().use { resp ->
            return FetchedPage(
                finalUrl = resp.request.url.toString(),
                statusCode = resp.code,
                contentType = resp.header("Content-Type").orEmpty(),
                body = resp.body?.string().orEmpty()
            )
        }
    }

    private fun attachWebViewCookiesIfMissing(
        url: String,
        customHeaders: Map<String, String>,
        reqBuilder: Request.Builder
    ) {
        if (customHeaders.keys.any { it.equals("Cookie", ignoreCase = true) }) return
        runCatching {
            val cookie = CookieManager.getInstance()?.getCookie(url)
            if (!cookie.isNullOrBlank()) {
                reqBuilder.header("Cookie", cookie)
            }
        }
    }

    private fun extractMetaRefreshUrl(html: String, baseUrl: String): String? {
        val m = Regex(
            """<meta[^>]+http-equiv\s*=\s*['"]?refresh['"]?[^>]+content\s*=\s*['"][^'"]*url\s*=\s*([^'"\s>]+)""",
            RegexOption.IGNORE_CASE
        ).find(html) ?: return null
        val raw = m.groupValues[1].trim().trim('\'', '"')
        return UniversalAdBlocker.resolveAbsoluteUrl(raw, baseUrl)
    }

    // =========================================================================
    //  INSPECT & ADD WEBSITE
    // =========================================================================

    suspend fun inspectSite(
        rawUrl: String,
        customHeaders: Map<String, String> = emptyMap()
    ): UniversalScraperInspectResult {
        val normalizedInput = normalizeInputUrl(rawUrl)

        if (isYouTubeHost(normalizedInput)) {
            return inspectYouTubeSite(normalizedInput, customHeaders)
        }

        var fetched = fetchHtmlWithSpaFallback(normalizedInput, customHeaders, timeoutMs = 12_000L)
        var baseUrl = normalizeCatalogBaseUrl(fetched.finalUrl)
        var cleaned = UniversalAdBlocker.stripAds(fetched.body, baseUrl)
        var doc = cleaned.document
        var blockedCount = cleaned.blockedAdsCount
        val features = mutableListOf<String>()

        val quickProbe = extractAnyCatalogItems(
            doc = doc,
            rawHtml = fetched.body,
            baseUrl = baseUrl,
            siteId = "probe",
            siteName = "probe",
            mediaHint = MediaType.MOVIE,
            stripRedirects = true,
            customHeaders = customHeaders
        )

        if (quickProbe.first.size < 4) {
            val gateUrl = detectLandingGateUrl(doc, fetched.finalUrl)
            if (gateUrl != null && gateUrl != fetched.finalUrl) {
                runCatching {
                    val gateFetched = fetchHtmlWithSpaFallback(gateUrl, customHeaders, referer = fetched.finalUrl)
                    if (gateFetched.body.isNotBlank()) {
                        fetched = gateFetched
                        baseUrl = normalizeCatalogBaseUrl(gateFetched.finalUrl)
                        val gateCleaned = UniversalAdBlocker.stripAds(gateFetched.body, baseUrl)
                        doc = gateCleaned.document
                        blockedCount += gateCleaned.blockedAdsCount
                        features.add("Auto-bypassed landing splash gate")
                    }
                }
            }
        }

        // If static HTML still yielded < 4 real media items (e.g. FlixHUB / AniRex / JS SPA), hydrate via WebView!
        val postGateProbe = extractAnyCatalogItems(
            doc, fetched.body, baseUrl, "probe", "probe", MediaType.MOVIE, true, customHeaders
        )
        if (postGateProbe.first.size < 4) {
            val rendered = webViewSniffer.renderDomHtml(baseUrl, customHeaders = customHeaders, timeoutMs = 8_500L)
            if (rendered != null && rendered.html.isNotBlank()) {
                val rCleaned = UniversalAdBlocker.stripAds(rendered.html, rendered.finalUrl)
                val rProbe = extractAnyCatalogItems(
                    rCleaned.document, rendered.html, rendered.finalUrl, "probe", "probe", MediaType.MOVIE, true, customHeaders
                )
                if (rProbe.first.size > postGateProbe.first.size) {
                    fetched = FetchedPage(rendered.finalUrl, 200, "text/html", rendered.html)
                    baseUrl = normalizeCatalogBaseUrl(rendered.finalUrl)
                    doc = rCleaned.document
                    blockedCount += rCleaned.blockedAdsCount
                    features.add("JS SPA WebView Hydration")
                }
            }
        }

        val originUrl = originOf(baseUrl)
        val rawTitle = extractSiteTitle(doc, originUrl)
        val iconUrl = UniversalAdBlocker.extractWebsiteLogoUrl(doc, baseUrl)

        val lowerBody = fetched.body.lowercase()
        val isWordPress = lowerBody.contains("wp-content") ||
            lowerBody.contains("wp-json") ||
            doc.selectFirst("meta[name='generator']")?.attr("content")?.contains("wordpress", ignoreCase = true) == true
        if (isWordPress) features.add("WordPress CMS")
        if (blockedCount > 0) features.add("Stripped $blockedCount ad/popup elements")

        val siteId = "uscraper_${sha1Short(originUrl)}"
        val searchTemplate = detectSearchTemplate(doc, originUrl)
        val paginationTemplate = detectPaginationTemplate(doc, baseUrl).orEmpty()
        features.add("Search: ${searchTemplate.removePrefix(originUrl)}")
        if (paginationTemplate.isNotBlank()) {
            features.add("Pagination: ${paginationTemplate.removePrefix(originUrl)}")
        }

        val mediaHint = inferSiteMediaHint(rawTitle, baseUrl, doc)
        val (bestItems, bestPattern, methodLabel) = extractBestPatternAndItems(
            doc = doc,
            rawHtml = fetched.body,
            baseUrl = baseUrl,
            originUrl = originUrl,
            siteId = siteId,
            siteName = rawTitle,
            mediaHint = mediaHint,
            isWordPress = isWordPress,
            customHeaders = customHeaders
        )
        features.add(methodLabel)

        val categories = discoverSiteCategories(doc, baseUrl)
        if (categories.isNotEmpty()) {
            features.add("Detected ${categories.size} genre/category sections")
        }

        var finalPreview = bestItems
        if (finalPreview.size < 4 && categories.isNotEmpty()) {
            for (cat in categories.take(3)) {
                val catItems = runCatching {
                    val cf = fetchHtmlWithSpaFallback(cat.url, customHeaders, referer = baseUrl, timeoutMs = 8_500L)
                    val cDoc = UniversalAdBlocker.stripAds(cf.body, cf.finalUrl).document
                    extractAnyCatalogItems(
                        cDoc, cf.body, cf.finalUrl, siteId, rawTitle, mediaHint, true, customHeaders
                    ).first
                }.getOrDefault(emptyList())
                if (catItems.size > finalPreview.size) {
                    finalPreview = catItems
                    if (finalPreview.size >= 8) break
                }
            }
        }

        val site = UniversalScraperSite(
            id = siteId,
            name = rawTitle,
            baseUrl = baseUrl,
            searchUrlTemplate = searchTemplate,
            paginationTemplate = paginationTemplate,
            iconUrl = iconUrl,
            engineType = bestPattern?.name ?: methodLabel,
            mediaTypeHint = mediaHint,
            enabled = true,
            adBlockEnabled = true,
            stripRedirects = true,
            useWpJsonFallback = isWordPress,
            customHeaders = customHeaders,
            selectors = UniversalScraperSelectors(
                cardSelector = bestPattern?.cardSelector ?: UniversalScraperSelectors().cardSelector,
                titleSelector = bestPattern?.titleSelector ?: UniversalScraperSelectors().titleSelector,
                linkSelector = bestPattern?.linkSelector ?: UniversalScraperSelectors().linkSelector,
                posterSelector = bestPattern?.posterSelector ?: UniversalScraperSelectors().posterSelector,
                yearSelector = bestPattern?.yearSelector ?: UniversalScraperSelectors().yearSelector,
                qualitySelector = bestPattern?.qualitySelector ?: UniversalScraperSelectors().qualitySelector
            ),
            categories = categories,
            createdAtEpochMs = System.currentTimeMillis(),
            lastTestedEpochMs = System.currentTimeMillis(),
            lastItemCount = finalPreview.size
        )

        return UniversalScraperInspectResult(
            site = site,
            previewItems = finalPreview.take(36),
            blockedAdsCount = blockedCount,
            detectedFeatures = features
        )
    }

    // =========================================================================
    //  DEEP MULTI-PAGE & MULTI-GENRE CATALOG SCRAPING
    // =========================================================================

    suspend fun scrapeCatalog(site: UniversalScraperSite, page: Int = 1): List<CatalogRow> {
        if (isYouTubeHost(site.baseUrl)) {
            return scrapeYouTubeCatalog(site, page)
        }

        val targetUrl = resolvePageUrl(site, page, null)
        var fetched = fetchHtmlWithSpaFallback(targetUrl, site.customHeaders, timeoutMs = 11_000L)
        var doc = if (site.adBlockEnabled) {
            UniversalAdBlocker.stripAds(fetched.body, fetched.finalUrl).document
        } else {
            Jsoup.parse(fetched.body, fetched.finalUrl)
        }

        val rows = mutableListOf<CatalogRow>()
        val usedRowTitles = HashSet<String>()

        // 1. Extract main catalog items on this page
        var mainItems = extractCards(
            doc, fetched.finalUrl, site.id, site.name, site.mediaTypeHint, site.stripRedirects, site.selectors, site.customHeaders
        )
        if (mainItems.size < 6) {
            val (better, _, _) = extractBestPatternAndItems(
                doc = doc,
                rawHtml = fetched.body,
                baseUrl = fetched.finalUrl,
                originUrl = originOf(site.baseUrl),
                siteId = site.id,
                siteName = site.name,
                mediaHint = site.mediaTypeHint,
                isWordPress = site.useWpJsonFallback,
                customHeaders = site.customHeaders,
                page = page
            )
            if (better.size > mainItems.size) mainItems = better
        }

        // SPA / JS-rendered site fallback (e.g. FlixHUB, AniRex, Aniflix) when static HTML gave < 4 items
        if (mainItems.size < 4 && page == 1) {
            val rendered = webViewSniffer.renderDomHtml(fetched.finalUrl, customHeaders = site.customHeaders, timeoutMs = 8_500L)
            if (rendered != null && rendered.html.isNotBlank()) {
                val rDoc = if (site.adBlockEnabled) {
                    UniversalAdBlocker.stripAds(rendered.html, rendered.finalUrl).document
                } else {
                    Jsoup.parse(rendered.html, rendered.finalUrl)
                }
                val (rItems, _, _) = extractBestPatternAndItems(
                    doc = rDoc,
                    rawHtml = rendered.html,
                    baseUrl = rendered.finalUrl,
                    originUrl = originOf(site.baseUrl),
                    siteId = site.id,
                    siteName = site.name,
                    mediaHint = site.mediaTypeHint,
                    isWordPress = site.useWpJsonFallback,
                    customHeaders = site.customHeaders,
                    page = page
                )
                if (rItems.size > mainItems.size) {
                    fetched = FetchedPage(rendered.finalUrl, 200, "text/html", rendered.html)
                    doc = rDoc
                    mainItems = rItems
                }
            }
        }

        val detectedNextUrl = detectNextPageUrl(doc, fetched.finalUrl, page + 1)
        val detectedPagTemplate = site.paginationTemplate.takeIf { it.isNotBlank() }
            ?: detectPaginationTemplate(doc, fetched.finalUrl).orEmpty()

        // 2. UNIVERSAL MULTI-PAGE DEEP HARVEST (Pages 1 -> 2 -> 3)
        //    Because Kestrel Home loads page=1, automatically pulling pages 2 & 3 fills the shelf
        //    with 45-65+ rich titles just like browsing `[1] [2] [3]` on the real website!
        if (page == 1 && mainItems.isNotEmpty() && mainItems.size < 48) {
            val extraPageUrls = buildList {
                if (detectedNextUrl != null) add(detectedNextUrl)
                if (detectedPagTemplate.isNotBlank()) {
                    val p2 = detectedPagTemplate.replace("{page}", "2")
                    val p3 = detectedPagTemplate.replace("{page}", "3")
                    if (p2 !in this && p2 != fetched.finalUrl) add(p2)
                    if (p3 !in this && p3 != fetched.finalUrl) add(p3)
                }
            }.distinct().take(2)

            if (extraPageUrls.isNotEmpty()) {
                val extraItems = coroutineScope {
                    extraPageUrls.map { pUrl ->
                        async {
                            withTimeoutOrNull(6_500L) {
                                scrapeSinglePageItems(site, pUrl, fetched.finalUrl)
                            }.orEmpty()
                        }
                    }.awaitAll().flatten()
                }
                if (extraItems.isNotEmpty()) {
                    val seen = mainItems.mapTo(HashSet()) { it.url }
                    val merged = mainItems.toMutableList()
                    extraItems.forEach { if (seen.add(it.url)) merged.add(it) }
                    mainItems = merged
                }
            }
        }

        // 3. Extract distinct homepage visual sections (Trending / Latest / Popular / Movies / Series...)
        if (page == 1) {
            val homepageSections = extractHomepageSections(doc, fetched.finalUrl, site)
            homepageSections.forEach { row ->
                val norm = row.title.lowercase(Locale.US)
                if (row.items.size >= 3 && usedRowTitles.add(norm)) {
                    rows.add(row)
                }
            }
        }

        // Always put the rich multi-page Latest / Browse row first if no homepage row already covers it
        if (mainItems.isNotEmpty()) {
            val latestTitle = "${site.name} · Latest"
            if (rows.isEmpty() || mainItems.size > (rows.firstOrNull()?.items?.size ?: 0) + 6) {
                if (usedRowTitles.add(latestTitle.lowercase(Locale.US))) {
                    rows.add(
                        0,
                        CatalogRow(
                            id = "${site.id}_latest_$page",
                            providerId = site.id,
                            providerName = site.name,
                            title = latestTitle,
                            items = mainItems.take(60),
                            hasNextPage = detectedNextUrl != null || mainItems.size >= 16
                        )
                    )
                }
            }
        }

        // 4. Multi-Genre / Multi-Category Row Discovery & Concurrent Scraping (up to 10 rows!)
        if (page == 1) {
            val categories = (site.categories + discoverSiteCategories(doc, fetched.finalUrl))
                .distinctBy { it.url.trimEnd('/').lowercase() }
                .filterNot { it.url.trimEnd('/').equals(fetched.finalUrl.trimEnd('/'), ignoreCase = true) }

            val targetExtraRows = (10 - rows.size).coerceIn(0, 9)
            if (targetExtraRows > 0 && categories.isNotEmpty()) {
                val semaphore = Semaphore(5)
                val catRows = coroutineScope {
                    categories.take(targetExtraRows + 3).map { cat ->
                        async {
                            semaphore.withPermit {
                                withTimeoutOrNull(8_000L) {
                                    scrapeCategoryRow(site, cat)
                                }
                            }
                        }
                    }.awaitAll().filterNotNull()
                }
                for (catRow in catRows) {
                    val norm = catRow.title.lowercase(Locale.US)
                    if (catRow.items.size >= 3 && usedRowTitles.add(norm)) {
                        rows.add(catRow)
                        if (rows.size >= 11) break
                    }
                }
            }
        }

        // 5. Smart fallback grouping rows if the site has no navigable categories
        if (rows.size <= 1 && mainItems.size >= 6) {
            val movies = mainItems.filter { it.type == MediaType.MOVIE }
            val series = mainItems.filter { it.type == MediaType.TV_SERIES }
            val anime = mainItems.filter { it.type == MediaType.ANIME || it.type == MediaType.CARTOON }
            val uhd = mainItems.filter {
                val q = "${it.qualityLabel.orEmpty()} ${it.title}".lowercase()
                q.contains("4k") || q.contains("2160") || q.contains("uhd")
            }
            val hindiDual = mainItems.filter {
                val t = "${it.qualityLabel.orEmpty()} ${it.title}".lowercase()
                t.contains("hindi") || t.contains("dual audio") || t.contains("dub")
            }

            fun addGroup(suffix: String, list: List<MediaSummary>) {
                if (list.size >= 3 && list.size < mainItems.size) {
                    val rowTitle = "${site.name} · $suffix"
                    if (usedRowTitles.add(rowTitle.lowercase(Locale.US))) {
                        rows.add(
                            CatalogRow(
                                id = "${site.id}_${sha1Short(suffix)}_$page",
                                providerId = site.id,
                                providerName = site.name,
                                title = rowTitle,
                                items = list.take(36),
                                hasNextPage = false
                            )
                        )
                    }
                }
            }

            addGroup("Movies", movies)
            addGroup("Web Series & TV", series)
            addGroup("Anime & Cartoons", anime)
            addGroup("4K & Ultra HD", uhd)
            addGroup("Hindi & Dual Audio", hindiDual)
        }

        return rows
    }

    private fun scrapeSinglePageItems(
        site: UniversalScraperSite,
        pageUrl: String,
        referer: String
    ): List<MediaSummary> {
        val fetched = runCatching {
            fetchUrl(pageUrl, site.customHeaders, referer = referer, timeoutMs = 6_000L)
        }.getOrNull() ?: return emptyList()
        if (fetched.statusCode !in 200..399 || fetched.body.isBlank()) return emptyList()
        val doc = if (site.adBlockEnabled) {
            UniversalAdBlocker.stripAds(fetched.body, fetched.finalUrl).document
        } else {
            Jsoup.parse(fetched.body, fetched.finalUrl)
        }
        var items = extractCards(
            doc, fetched.finalUrl, site.id, site.name, site.mediaTypeHint, site.stripRedirects, site.selectors, site.customHeaders
        )
        if (items.size < 4) {
            val (fb, _) = extractAnyCatalogItems(
                doc, fetched.body, fetched.finalUrl, site.id, site.name, site.mediaTypeHint, site.stripRedirects, site.customHeaders
            )
            if (fb.size > items.size) items = fb
        }
        return items
    }

    private suspend fun scrapeCategoryRow(
        site: UniversalScraperSite,
        category: UniversalScraperCategory
    ): CatalogRow? {
        return try {
            val fetched = fetchUrl(category.url, site.customHeaders, referer = site.baseUrl, timeoutMs = 7_000L)
            if (fetched.statusCode !in 200..399 || fetched.body.isBlank()) return null
            val doc = if (site.adBlockEnabled) {
                UniversalAdBlocker.stripAds(fetched.body, fetched.finalUrl).document
            } else {
                Jsoup.parse(fetched.body, fetched.finalUrl)
            }
            var items = extractCards(
                doc, fetched.finalUrl, site.id, site.name, site.mediaTypeHint, site.stripRedirects, site.selectors, site.customHeaders
            )
            if (items.size < 4) {
                val (fallback, _) = extractAnyCatalogItems(
                    doc, fetched.body, fetched.finalUrl, site.id, site.name, site.mediaTypeHint, site.stripRedirects, site.customHeaders
                )
                if (fallback.size > items.size) items = fallback
            }
            if (items.size < 3) return null

            // If category page 1 is short (< 16 items) and has a detected page 2 `[1] [2]`, pull page 2 too!
            val nextUrl = detectNextPageUrl(doc, fetched.finalUrl, 2)
            if (items.size < 16 && nextUrl != null) {
                val p2 = runCatching { scrapeSinglePageItems(site, nextUrl, fetched.finalUrl) }.getOrDefault(emptyList())
                if (p2.isNotEmpty()) {
                    val seen = items.mapTo(HashSet()) { it.url }
                    items = items + p2.filter { seen.add(it.url) }
                }
            }

            val taggedItems = items.take(36).map { item ->
                val mergedGenres = (item.genres + category.name).distinct().take(4)
                item.copy(genres = mergedGenres)
            }
            CatalogRow(
                id = "${site.id}_cat_${sha1Short(category.url)}",
                providerId = site.id,
                providerName = site.name,
                title = "${site.name} · ${category.name}",
                items = taggedItems,
                hasNextPage = nextUrl != null
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    // =========================================================================
    //  UNIVERSAL PAGINATION ENGINE ([1] [2] [3]..., ?page=N, /page/N/, rel=next)
    // =========================================================================

    private fun resolvePageUrl(site: UniversalScraperSite, page: Int, doc: Document?): String {
        if (page <= 1) return site.baseUrl
        if (site.paginationTemplate.contains("{page}")) {
            return site.paginationTemplate.replace("{page}", page.toString())
        }
        if (doc != null) {
            detectNextPageUrl(doc, site.baseUrl, page)?.let { return it }
        }
        val trimmed = site.baseUrl.trimEnd('/')
        return when {
            trimmed.contains("page=", ignoreCase = true) ->
                trimmed.replace(Regex("""([?&]page=)\d+""", RegexOption.IGNORE_CASE), "$1$page")
            trimmed.contains("paged=", ignoreCase = true) ->
                trimmed.replace(Regex("""([?&]paged=)\d+""", RegexOption.IGNORE_CASE), "$1$page")
            trimmed.contains("?") -> "$trimmed&page=$page"
            else -> "$trimmed/page/$page/"
        }
    }

    private fun detectNextPageUrl(doc: Document, currentUrl: String, targetPageNum: Int): String? {
        // 1. Explicit semantic rel="next"
        doc.selectFirst("link[rel='next'][href], a[rel='next'][href]")?.attr("href")?.let { href ->
            UniversalAdBlocker.resolveAbsoluteUrl(href, currentUrl)?.let { abs ->
                if (!UniversalAdBlocker.isAdOrTrackerUrl(abs) && abs != currentUrl) return abs
            }
        }

        // 2. Numbered pagination containers like `[1] [2] [3] ... [1,638]` (e.mkvking.fans, WP-PageNavi, Bootstrap, Tailwind)
        val pagContainers = doc.select(
            ".pagination, .wp-pagenavi, .nav-links, .page-numbers, .pager, ul.pages, " +
                "nav[aria-label*='pag' i], [class*='paginat'], .pagenav, .pagination-list"
        )
        val pagLinks = if (pagContainers.isNotEmpty()) {
            pagContainers.select("a[href]")
        } else {
            doc.select("a.next[href], a.nextpostslink[href], a.page-numbers[href], a[href*='/page/'], a[href*='page='], a[href*='paged=']")
        }

        val targetStr = targetPageNum.toString()
        // Pass A: exact match for numbered button [2], [3], etc.
        for (a in pagLinks) {
            val txt = cleanText(a.text())
            if (txt == targetStr) {
                val abs = UniversalAdBlocker.resolveAbsoluteUrl(a.attr("href"), currentUrl) ?: continue
                if (!UniversalAdBlocker.isAdOrTrackerUrl(abs) && abs != currentUrl) return abs
            }
        }

        // Pass B: explicit Next / » / › button
        for (a in pagLinks) {
            val txt = cleanText(a.text()).lowercase()
            val cls = a.className().lowercase()
            val aria = a.attr("aria-label").lowercase()
            val isNext = txt in setOf("next", "next »", "next page", "»", "›", ">", "older", "older posts", "→") ||
                cls.contains("next") ||
                aria.contains("next")
            if (isNext) {
                val abs = UniversalAdBlocker.resolveAbsoluteUrl(a.attr("href"), currentUrl) ?: continue
                if (!UniversalAdBlocker.isAdOrTrackerUrl(abs) && abs != currentUrl) return abs
            }
        }

        // Pass C: any page URL matching `/page/2` or `?page=2` or `&paged=2`
        val pageUrlRegex = Regex("""(?:/page/|[?&](?:page|paged|p)=)$targetPageNum(?:/|&|$)""", RegexOption.IGNORE_CASE)
        for (a in doc.select("a[href]")) {
            val abs = UniversalAdBlocker.resolveAbsoluteUrl(a.attr("href"), currentUrl) ?: continue
            if (pageUrlRegex.containsMatchIn(abs) && !UniversalAdBlocker.isAdOrTrackerUrl(abs) && abs != currentUrl) {
                return abs
            }
        }
        return null
    }

    private fun detectPaginationTemplate(doc: Document, baseUrl: String): String? {
        val page2Url = detectNextPageUrl(doc, baseUrl, 2) ?: return null
        return when {
            Regex("""/page/2(/|\?|$)""", RegexOption.IGNORE_CASE).containsMatchIn(page2Url) ->
                page2Url.replace(Regex("""(/page/)2(/|\?|$)""", RegexOption.IGNORE_CASE), "$1{page}$2")
            Regex("""([?&](?:page|paged|p)=)2(&|$)""", RegexOption.IGNORE_CASE).containsMatchIn(page2Url) ->
                page2Url.replace(Regex("""([?&](?:page|paged|p)=)2(&|$)""", RegexOption.IGNORE_CASE), "$1{page}$2")
            Regex("""/2/?$""").containsMatchIn(page2Url) ->
                page2Url.replace(Regex("""/2(/?)$"""), "/{page}$1")
            else -> null
        }
    }

    private fun extractHomepageSections(
        doc: Document,
        baseUrl: String,
        site: UniversalScraperSite
    ): List<CatalogRow> {
        val out = mutableListOf<CatalogRow>()
        val containers = doc.select(
            "section, .module, .widget, .block_area, .bixbox, .slider-container, " +
                ".movies-list-wrap, .home-section, [class*='section']"
        )
        val seenHeadings = HashSet<String>()

        for (container in containers) {
            if (container.closest("header, nav, footer, .sidebar, aside") != null) continue
            val headingEl = container.selectFirst(
                "> header h2, > header h3, > .section-header h2, > .releases h2, > .releases h3, " +
                    "> .head-main-nav h2, > .widget-title, > .section-title, > .cat-heading, > h2, > h3"
            ) ?: continue
            val rawHeading = cleanSectionHeading(headingEl.text())
            if (rawHeading.length !in 3..46) continue
            if (categoryBlacklist.any { rawHeading.equals(it, ignoreCase = true) }) continue
            if (!seenHeadings.add(rawHeading.lowercase(Locale.US))) continue

            val miniDoc = Jsoup.parseBodyFragment(container.outerHtml(), baseUrl)
            var sectionItems = extractCards(
                miniDoc, baseUrl, site.id, site.name, site.mediaTypeHint, site.stripRedirects, site.selectors, site.customHeaders
            )
            if (sectionItems.size < 3) {
                for (pat in knownPatterns) {
                    val candidate = extractCards(
                        miniDoc, baseUrl, site.id, site.name, site.mediaTypeHint, site.stripRedirects,
                        UniversalScraperSelectors(
                            cardSelector = pat.cardSelector,
                            titleSelector = pat.titleSelector,
                            linkSelector = pat.linkSelector,
                            posterSelector = pat.posterSelector,
                            yearSelector = pat.yearSelector,
                            qualitySelector = pat.qualitySelector
                        ),
                        site.customHeaders
                    )
                    if (candidate.size > sectionItems.size) sectionItems = candidate
                }
            }
            if (sectionItems.size < 3) {
                val fb = extractFallbackAnchorCards(
                    miniDoc, baseUrl, site.id, site.name, site.mediaTypeHint, site.stripRedirects, site.customHeaders
                )
                if (fb.size > sectionItems.size) sectionItems = fb
            }

            if (sectionItems.size >= 3) {
                out.add(
                    CatalogRow(
                        id = "${site.id}_sec_${sha1Short(rawHeading)}",
                        providerId = site.id,
                        providerName = site.name,
                        title = "${site.name} · $rawHeading",
                        items = sectionItems.take(30).map { item ->
                            item.copy(genres = (item.genres + rawHeading).distinct().take(4))
                        },
                        hasNextPage = false
                    )
                )
            }
            if (out.size >= 10) break
        }
        return out
    }

    private fun discoverSiteCategories(doc: Document, baseUrl: String): List<UniversalScraperCategory> {
        val baseHost = runCatching { URI(baseUrl).host?.removePrefix("www.")?.lowercase() }.getOrNull().orEmpty()
        val results = mutableListOf<UniversalScraperCategory>()
        val seenUrls = HashSet<String>()
        val seenNames = HashSet<String>()

        val navLinks = doc.select(
            "nav a[href], header a[href], .menu a[href], .sub-menu a[href], " +
                ".genres a[href], .categories a[href], .genre-list a[href], " +
                ".nav-menu a[href], .main-menu a[href], .cat-item a[href], " +
                ".sidebar a[href*='genre'], .sidebar a[href*='category'], " +
                "a[href*='/category/'], a[href*='/genre/'], a[href*='/genres/']"
        )

        val priorityKeywords = listOf(
            "trending", "popular", "latest", "bollywood", "hollywood", "dual audio",
            "hindi", "web series", "series", "tv show", "movies", "anime", "cartoon",
            "south", "k-drama", "kdrama", "4k", "2160p", "1080p", "action", "adventure",
            "comedy", "drama", "horror", "thriller", "sci-fi", "fantasy", "romance",
            "animation", "dubbed", "subbed", "ongoing", "completed", "top rated",
            "netflix", "prime", "disney", "marvel", "documentary", "crime", "mystery"
        )

        data class ScoredCat(val cat: UniversalScraperCategory, val score: Int)
        val scored = mutableListOf<ScoredCat>()

        fun consider(rawLabel: String, rawHref: String, bonus: Int = 0) {
            if (rawHref.isBlank() || rawHref.startsWith("#")) return
            val resolved = UniversalAdBlocker.resolveAbsoluteUrl(rawHref, baseUrl) ?: return
            if (UniversalAdBlocker.isAdOrTrackerUrl(resolved)) return

            val uri = runCatching { URI(resolved) }.getOrNull() ?: return
            val host = uri.host?.removePrefix("www.")?.lowercase().orEmpty()
            if (baseHost.isNotBlank() && host != baseHost) return

            val path = uri.path.orEmpty().lowercase()
            if ((path.isBlank() || path == "/") && uri.query.isNullOrBlank()) return
            if (listOf("/wp-login", "/wp-admin", "/privacy", "/dmca", "/terms", "/contact", "/about", "/telegram", "/how-to", "/episode/", "/watch/").any { path.contains(it) }) {
                return
            }

            val label = cleanSectionHeading(rawLabel)
            if (label.length !in 3..30) return
            val lowerLabel = label.lowercase(Locale.US)
            if (categoryBlacklist.any { lowerLabel == it || lowerLabel.startsWith("$it ") }) return
            if (Regex("""^\d+$""").matches(lowerLabel)) return
            if (UniversalAdBlocker.isAdLabel(label)) return

            val normUrl = resolved.trimEnd('/').lowercase()
            if (!seenUrls.add(normUrl) || !seenNames.add(lowerLabel)) return

            var score = 10 + bonus
            if (path.contains("/category/") || path.contains("/genre/") || path.contains("/genres/")) score += 35
            if (priorityKeywords.any { lowerLabel.contains(it) || path.contains(it.replace(" ", "-")) }) score += 50
            if (lowerLabel.split(" ").size <= 3) score += 10
            if (Regex("""(19\d{2}|20\d{2})""").containsMatchIn(lowerLabel) && !lowerLabel.contains("202")) score -= 30

            scored.add(ScoredCat(UniversalScraperCategory(name = label, url = resolved), score))
        }

        for (a in navLinks) {
            consider(a.text().ifBlank { a.attr("title") }, a.attr("href"))
        }

        // Also discover genre filter <select> dropdowns (e.g. e.mkvking.fans `All Genres` / `All Type` form!)
        doc.select("select[name*='genre' i], select[id*='genre' i], select[name*='cat' i], select[name*='type' i]").forEach { sel ->
            val form = sel.closest("form")
            val formAction = form?.attr("action")?.takeIf { it.isNotBlank() } ?: originOf(baseUrl)
            val paramName = sel.attr("name").takeIf { it.isNotBlank() } ?: return@forEach
            sel.select("option[value]").take(14).forEach { opt ->
                val v = opt.attr("value").trim()
                val label = cleanSectionHeading(opt.text())
                if (v.isBlank() || v == "0" || v.equals("all", true) || label.isBlank()) return@forEach
                val url = when {
                    v.startsWith("http", true) || v.startsWith("/") -> v
                    else -> {
                        val absAction = UniversalAdBlocker.resolveAbsoluteUrl(formAction, baseUrl) ?: originOf(baseUrl)
                        val sep = if (absAction.contains("?")) "&" else "?"
                        "$absAction$sep$paramName=${URLEncoder.encode(v, "UTF-8")}"
                    }
                }
                consider(label, url, bonus = 15)
            }
        }

        scored.sortedByDescending { it.score }
            .take(15)
            .forEach { results.add(it.cat) }
        return results
    }

    // =========================================================================
    //  SEARCH
    // =========================================================================

    suspend fun search(site: UniversalScraperSite, query: String, page: Int = 1): List<MediaSummary> {
        val q = query.trim()
        if (q.isBlank()) return emptyList()

        if (isYouTubeHost(site.baseUrl)) {
            return searchYouTube(site, q)
        }

        val encoded = URLEncoder.encode(q, "UTF-8")
        val searchUrl = site.searchUrlTemplate.ifBlank { "${originOf(site.baseUrl)}/?s={query}" }
            .replace("{query}", encoded)

        var items = runCatching {
            val fetched = fetchHtmlWithSpaFallback(searchUrl, site.customHeaders, referer = site.baseUrl)
            val doc = if (site.adBlockEnabled) {
                UniversalAdBlocker.stripAds(fetched.body, fetched.finalUrl).document
            } else {
                Jsoup.parse(fetched.body, fetched.finalUrl)
            }
            var found = extractCards(
                doc, fetched.finalUrl, site.id, site.name, site.mediaTypeHint, site.stripRedirects, site.selectors, site.customHeaders
            )
            if (found.size < 2) {
                val (any, _) = extractAnyCatalogItems(
                    doc, fetched.body, fetched.finalUrl, site.id, site.name, site.mediaTypeHint, site.stripRedirects, site.customHeaders
                )
                if (any.size > found.size) found = any
            }
            found
        }.getOrDefault(emptyList())

        if (items.isEmpty() && site.useWpJsonFallback) {
            items = tryWordPressJson(
                originOf(site.baseUrl), site.id, site.name, site.mediaTypeHint, page, q, site.customHeaders
            )
        }
        return items.take(40)
    }

    // =========================================================================
    //  DETAILS & MULTI-SEASON EPISODE LOADER
    // =========================================================================

    suspend fun loadDetails(site: UniversalScraperSite, url: String): MediaDetails {
        if (isYouTubeHost(url) || isYouTubeHost(site.baseUrl)) {
            return loadYouTubeDetails(site, url)
        }

        val fetched = fetchHtmlWithSpaFallback(url, site.customHeaders, referer = site.baseUrl)
        val doc = if (site.adBlockEnabled) {
            UniversalAdBlocker.stripAds(fetched.body, fetched.finalUrl).document
        } else {
            Jsoup.parse(fetched.body, fetched.finalUrl)
        }

        val title = cleanText(doc.selectFirst("h1.entry-title, h1.title, .data h1, .film-name, main h1, h1")?.text())
            .ifBlank { cleanText(doc.selectFirst("meta[property='og:title']")?.attr("content")) }
            .ifBlank { doc.title().split(Regex("[|\\-–—]")).firstOrNull()?.trim().orEmpty() }
            .ifBlank { "Untitled" }

        val posterUrl = doc.selectFirst(".poster img, .post-thumbnail img, .thumb img, .wp-post-image, .film-poster img, .anime-poster img, article img, main img")
            ?.let { resolveImageUrl(it, fetched.finalUrl) }
            ?: doc.selectFirst("meta[property='og:image']")?.attr("content")?.let { UniversalAdBlocker.normalizePosterUrl(it, fetched.finalUrl) }
            ?: doc.selectFirst("meta[name='twitter:image']")?.attr("content")?.let { UniversalAdBlocker.normalizePosterUrl(it, fetched.finalUrl) }
            ?: doc.selectFirst("link[rel='image_src']")?.attr("href")?.let { UniversalAdBlocker.normalizePosterUrl(it, fetched.finalUrl) }

        val plot = cleanText(doc.selectFirst(site.selectors.plotSelector)?.text())
            .ifBlank { cleanText(doc.selectFirst("meta[property='og:description']")?.attr("content")) }
            .ifBlank { cleanText(doc.selectFirst("meta[name='description']")?.attr("content")) }
            .takeIf { it.isNotBlank() }

        val tags = doc.select(".sgeneros a, .genres a, .cat-links a, a[rel='tag'], .tags a, .genxed a")
            .mapNotNull { cleanText(it.text()).takeIf { t -> t.isNotBlank() && t.length < 32 } }
            .distinct()
            .take(10)

        val rawEpisodes = extractAllEpisodes(site, doc, fetched.body, fetched.finalUrl)
        val episodes = normalizeAndSortEpisodes(rawEpisodes)

        val seasons = episodes
            .mapNotNull { it.season }
            .distinct()
            .sorted()
            .map { s -> SeasonInfo(season = s, name = "Season $s") }

        val recommendations = extractFallbackAnchorCards(
            doc, fetched.finalUrl, site.id, site.name, site.mediaTypeHint, site.stripRedirects, site.customHeaders
        ).filter { it.url != fetched.finalUrl }.take(12)

        val inferredType = when {
            episodes.isNotEmpty() -> {
                val base = inferMediaType("$title ${tags.joinToString(" ")}", site.mediaTypeHint)
                if (base == MediaType.MOVIE) MediaType.TV_SERIES else base
            }
            else -> inferMediaType("$title ${tags.joinToString(" ")}", site.mediaTypeHint)
        }

        return MediaDetails(
            id = "${site.id}_${sha1Short(fetched.finalUrl)}",
            providerId = site.id,
            providerName = site.name,
            title = title,
            url = fetched.finalUrl,
            type = inferredType,
            plot = plot,
            posterUrl = posterUrl,
            backdropUrl = posterUrl,
            posterHeaders = buildPosterHeaders(posterUrl, fetched.finalUrl, site.customHeaders),
            year = inferYear(title),
            tags = tags,
            seasons = seasons,
            episodes = episodes.take(300),
            recommendations = recommendations,
            playDataUrl = fetched.finalUrl
        )
    }

    private suspend fun extractAllEpisodes(
        site: UniversalScraperSite,
        doc: Document,
        rawHtml: String,
        pageUrl: String
    ): List<Episode> {
        val collected = mutableListOf<Episode>()
        val origin = originOf(pageUrl)

        // 0. AnimePahe JSON API episode list (/anime/{session} -> /api?m=release&id={session}&sort=episode_asc&page=1)
        if (pageUrl.contains("animepahe", ignoreCase = true) && pageUrl.contains("/anime/", ignoreCase = true)) {
            val session = pageUrl.substringAfter("/anime/").substringBefore('/').substringBefore('?').trim()
            if (session.length >= 10) {
                val paheEps = fetchAnimePaheEpisodes(site, origin, pageUrl, session)
                if (paheEps.isNotEmpty()) return paheEps
            }
        }

        // 1. ToroPlay / Torofilm / AnimeSalt multi-season AJAX triggers
        val seasonTriggers = extractAjaxSeasonTriggers(doc, rawHtml)
        if (seasonTriggers.isNotEmpty()) {
            val sem = Semaphore(4)
            val ajaxEps = coroutineScope {
                seasonTriggers.take(15).map { (postId, seasonNum) ->
                    async {
                        sem.withPermit {
                            fetchWordPressSeasonEpisodes(site, origin, pageUrl, postId, seasonNum)
                        }
                    }
                }.awaitAll().flatten()
            }
            collected.addAll(ajaxEps)
        }

        // 2. DooPlay structured #seasons .se-c blocks
        val dooSeasons = doc.select("#seasons .se-c")
        if (dooSeasons.isNotEmpty()) {
            for (sec in dooSeasons) {
                val sNum = Regex("""\d+""").find(sec.selectFirst(".se-t")?.text().orEmpty())?.value?.toIntOrNull()
                sec.select("ul.episodios li").forEach { li ->
                    parseEpisodeElement(li, pageUrl, site.stripRedirects, defaultSeason = sNum)?.let { collected.add(it) }
                }
            }
        }

        // 3. Themesia / AnimeStream / AnimeDekho .eplister ul li
        val themesiaLis = doc.select(".eplister ul li, .bxcl ul li")
        if (themesiaLis.isNotEmpty()) {
            themesiaLis.mapNotNull { li ->
                parseEpisodeElement(li, pageUrl, site.stripRedirects, defaultSeason = 1)
            }.let { collected.addAll(it) }
        }

        // 4. ToroPlay / Torofilm / AnimeSalt static episode list
        val toroLis = doc.select("ul#episode_by_temp li, .episodes-list li, .season-episodes li, .post-lst li:has(a[href*='episode']), article.episodes")
        if (toroLis.isNotEmpty()) {
            toroLis.forEach { el ->
                parseEpisodeElement(el, pageUrl, site.stripRedirects, defaultSeason = null)?.let { collected.add(it) }
            }
        }

        // 5. HiAnime / AniRex / AniWatch / Zoro / FlixHQ AJAX episode list
        if (collected.size < 3) {
            val ajaxId = extractStreamingAjaxShowId(doc, pageUrl)
            if (ajaxId != null) {
                val ajaxEps = fetchModernAjaxEpisodes(site, origin, pageUrl, ajaxId)
                collected.addAll(ajaxEps)
            }
        }

        // 6. Configured + generic episode selectors (reads full container text)
        if (collected.size < 3) {
            val selectors = listOf(
                site.selectors.episodeSelector,
                ".episodios li, .eplister li, .episodes-list li, .ss-list a, .ep-item, .episode-item",
                "a[href*='episode'], a[href*='-ep-'], a[href*='/watch/'], a[href*='/play/']"
            ).filter { it.isNotBlank() }

            for (sel in selectors) {
                val foundHere = doc.select(sel).mapNotNull { el ->
                    parseEpisodeElement(el, pageUrl, site.stripRedirects, defaultSeason = null)
                }
                collected.addAll(foundHere)
                if (collected.size >= 6) break
            }
        }

        // 7. BollyFlix / 4KHDHub / MKVKing / MoviesMod Season & Episode-Pack Hub Links
        if (collected.size < 3) {
            val packEpisodes = extractMirrorHubEpisodes(site, doc, pageUrl)
            collected.addAll(packEpisodes)
        }

        return collected
    }

    private fun fetchAnimePaheEpisodes(
        site: UniversalScraperSite,
        origin: String,
        pageUrl: String,
        animeSession: String
    ): List<Episode> {
        return runCatching {
            val apiUrl = "${origin.trimEnd('/')}/api?m=release&id=$animeSession&sort=episode_asc&page=1"
            val resp = fetchUrl(apiUrl, site.customHeaders + ("X-Requested-With" to "XMLHttpRequest"), referer = pageUrl, timeoutMs = 8_000L)
            if (resp.statusCode !in 200..399 || !resp.body.trim().startsWith("{")) return emptyList()
            val arr = (json.parseToJsonElement(resp.body) as? JsonObject)?.get("data") as? JsonArray ?: return emptyList()
            arr.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val epSession = (obj["session"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                val epNum = (obj["episode"] as? JsonPrimitive)?.intOrNull
                    ?: (obj["episode"] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toInt()
                val title = (obj["title"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: "Episode ${epNum ?: ""}".trim()
                val snap = (obj["snapshot"] as? JsonPrimitive)?.contentOrNull
                val playUrl = "${origin.trimEnd('/')}/play/$animeSession/$epSession"
                Episode(
                    id = sha1Short(playUrl),
                    name = title,
                    season = 1,
                    episodeNumber = epNum,
                    dataUrl = playUrl,
                    posterUrl = snap
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun extractAjaxSeasonTriggers(doc: Document, rawHtml: String): List<Pair<String, Int>> {
        val triggers = LinkedHashSet<Pair<String, Int>>()

        doc.select("[data-post][data-season], [data-post-id][data-season], .choose-season a, .aa-cnt a[data-season], li.sel-temp a").forEach { el ->
            val postId = el.attr("data-post")
                .ifBlank { el.attr("data-post-id") }
                .ifBlank { el.closest("[data-post]")?.attr("data-post").orEmpty() }
                .trim()
            val seasonStr = el.attr("data-season")
                .ifBlank { Regex("""\d+""").find(el.text())?.value.orEmpty() }
                .trim()
            val seasonNum = seasonStr.toIntOrNull()
            if (postId.isNotBlank() && seasonNum != null && seasonNum in 1..50) {
                triggers.add(postId to seasonNum)
            }
        }

        val fallbackPostId = doc.selectFirst("[data-post]")?.attr("data-post")
            ?: Regex("""["']?post_?id["']?\s*[:=]\s*["']?(\d+)""").find(rawHtml)?.groupValues?.getOrNull(1)
            ?: Regex("""postid-(\d+)""").find(doc.body()?.className().orEmpty())?.groupValues?.getOrNull(1)

        if (triggers.isEmpty() && !fallbackPostId.isNullOrBlank()) {
            doc.select("select[id*='season'] option, .seasons-list [data-season], .season-btn[data-season]").forEach { opt ->
                val s = opt.attr("data-season").ifBlank { opt.attr("value") }.toIntOrNull()
                if (s != null && s in 1..50) {
                    triggers.add(fallbackPostId to s)
                }
            }
        }

        return triggers.sortedBy { it.second }
    }

    private fun fetchWordPressSeasonEpisodes(
        site: UniversalScraperSite,
        origin: String,
        pageUrl: String,
        postId: String,
        seasonNum: Int
    ): List<Episode> {
        val ajaxUrl = "${origin.trimEnd('/')}/wp-admin/admin-ajax.php"
        val actions = listOf("action_select_season", "torofilm_get_episodes", "get_episodes")

        for (action in actions) {
            val html = runCatching {
                val resp = postForm(
                    url = ajaxUrl,
                    fields = mapOf(
                        "action" to action,
                        "season" to seasonNum.toString(),
                        "post" to postId
                    ),
                    customHeaders = site.customHeaders,
                    referer = pageUrl,
                    timeoutMs = 8_000L
                )
                if (resp.statusCode in 200..399 && resp.body.length > 40 && resp.body.trim() != "0") {
                    resp.body
                } else ""
            }.getOrDefault("")

            if (html.isBlank()) continue
            val frag = Jsoup.parseBodyFragment(html, pageUrl)
            val containers = frag.select("li, article, .episode-item, a[href]")
            val parsed = mutableListOf<Episode>()
            val seen = HashSet<String>()
            for (el in containers) {
                val ep = parseEpisodeElement(el, pageUrl, site.stripRedirects, defaultSeason = seasonNum) ?: continue
                if (seen.add(ep.dataUrl)) {
                    parsed.add(ep)
                }
            }
            if (parsed.isNotEmpty()) return parsed
        }
        return emptyList()
    }

    private fun extractStreamingAjaxShowId(doc: Document, pageUrl: String): String? {
        doc.selectFirst("#wrapper[data-id], .detail_page-watch[data-id], [data-movie-id], [data-anime-id]")?.let { el ->
            val id = el.attr("data-id")
                .ifBlank { el.attr("data-movie-id") }
                .ifBlank { el.attr("data-anime-id") }
                .trim()
            if (id.isNotBlank() && id.all { it.isDigit() }) return id
        }
        val slugId = Regex("""-(\d{3,8})(?:/|\?|$)""").find(pageUrl)?.groupValues?.getOrNull(1)
        if (!slugId.isNullOrBlank() && (doc.selectFirst(".ss-list, #episodes-content, .detail_page-watch") != null)) {
            return slugId
        }
        return null
    }

    private fun fetchModernAjaxEpisodes(
        site: UniversalScraperSite,
        origin: String,
        pageUrl: String,
        showId: String
    ): List<Episode> {
        val endpoints = listOf(
            "${origin.trimEnd('/')}/ajax/v2/episode/list/$showId",
            "${origin.trimEnd('/')}/ajax/episode/list/$showId"
        )
        for (epUrl in endpoints) {
            val resp = runCatching {
                fetchUrl(
                    epUrl,
                    site.customHeaders + ("X-Requested-With" to "XMLHttpRequest"),
                    referer = pageUrl,
                    timeoutMs = 7_500L
                )
            }.getOrNull() ?: continue
            if (resp.statusCode !in 200..399 || resp.body.length < 30) continue

            val htmlContent = if (resp.body.trim().startsWith("{")) {
                runCatching {
                    (json.parseToJsonElement(resp.body) as? JsonObject)?.get("html")?.let { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
                }.getOrDefault("")
            } else {
                resp.body
            }
            if (htmlContent.isBlank()) continue

            val frag = Jsoup.parseBodyFragment(htmlContent, origin)
            val eps = frag.select("a.ep-item[href], a.ssl-item[href], a[data-id], a[href]").mapNotNull { a ->
                parseEpisodeElement(a, origin, site.stripRedirects, defaultSeason = 1)
            }
            if (eps.isNotEmpty()) return eps
        }
        return emptyList()
    }

    private suspend fun extractMirrorHubEpisodes(
        site: UniversalScraperSite,
        doc: Document,
        pageUrl: String
    ): List<Episode> {
        val candidates = mutableListOf<Episode>()
        val packHubLinks = mutableListOf<Pair<Int?, String>>()
        val seen = HashSet<String>()

        val contentRoot = doc.selectFirst(".entry-content, .wp-content, .thecontent, main, article") ?: doc.body()
        var currentSeason: Int? = null

        val elements = contentRoot?.select("h1, h2, h3, h4, h5, p, div, a[href]") ?: return emptyList()
        for (el in elements) {
            val tag = el.tagName().lowercase()
            if (tag in setOf("h1", "h2", "h3", "h4", "h5", "p")) {
                val ownText = cleanText(el.ownText().ifBlank { el.text() })
                if (ownText.length in 4..140) {
                    Regex("""\bseason\s*0?(\d{1,2})\b""", RegexOption.IGNORE_CASE).find(ownText)
                        ?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { currentSeason = it }
                }
                continue
            }
            if (tag != "a") continue

            val rawHref = el.attr("href")
            if (rawHref.isBlank()) continue
            val resolved = if (site.stripRedirects) {
                UniversalAdBlocker.unwrapRedirectUrl(rawHref, pageUrl).url
            } else {
                UniversalAdBlocker.resolveAbsoluteUrl(rawHref, pageUrl) ?: continue
            }
            if (UniversalAdBlocker.isAdOrTrackerUrl(resolved) || !seen.add(resolved)) continue

            val label = cleanText(el.text()).ifBlank { cleanText(el.attr("title")) }
            if (label.isBlank() || UniversalAdBlocker.isAdLabel(label)) continue

            val lowerLabel = label.lowercase()
            val lowerUrl = resolved.lowercase()

            val isEpisodePackLink = (lowerLabel.contains("episode") && !Regex("""ep(?:isode)?\s*#?\d+""").containsMatchIn(lowerLabel)) ||
                lowerLabel.contains("single episode") ||
                lowerLabel.contains("g-direct") ||
                lowerLabel.contains("direct links") ||
                lowerUrl.contains("fxlinks") ||
                lowerUrl.contains("episodes.") ||
                lowerUrl.contains("fastdl") ||
                lowerUrl.contains("nexdrive")

            if (isEpisodePackLink && packHubLinks.size < 3) {
                packHubLinks.add(currentSeason to resolved)
            }

            val epHint = Regex(
                """\b(episode\s*\d+|ep\s*\d+|s\d+e\d+|480p|720p|1080p|2160p|4k|season\s*\d+|batch|g-direct|hubcloud|vcloud|gdflix|fastdl|watch|server|mirror)\b""",
                RegexOption.IGNORE_CASE
            )
            if (epHint.containsMatchIn("$label $resolved")) {
                val (sNum, eNum) = extractSeasonAndEpisode(label, resolved, currentSeason)
                val displayName = buildString {
                    if (sNum != null && !label.contains("season", ignoreCase = true) && !label.contains("s$sNum", ignoreCase = true)) {
                        append("S${sNum} · ")
                    }
                    append(label)
                }
                candidates.add(
                    Episode(
                        id = sha1Short(resolved),
                        name = displayName,
                        season = sNum,
                        episodeNumber = eNum,
                        dataUrl = resolved
                    )
                )
            }
        }

        if (packHubLinks.isNotEmpty()) {
            val unpacked = coroutineScope {
                packHubLinks.take(2).map { (seasonNum, hubUrl) ->
                    async {
                        withTimeoutOrNull(7_500L) {
                            unpackEpisodeHubPage(site, hubUrl, pageUrl, seasonNum)
                        }.orEmpty()
                    }
                }.awaitAll().flatten()
            }
            if (unpacked.size >= 2) {
                return unpacked
            }
        }

        val hasNumberedEpisodes = candidates.count { it.episodeNumber != null } >= 2
        return if (hasNumberedEpisodes) candidates else emptyList()
    }

    private fun unpackEpisodeHubPage(
        site: UniversalScraperSite,
        hubUrl: String,
        referer: String,
        defaultSeason: Int?
    ): List<Episode> {
        val fetched = runCatching {
            fetchUrl(hubUrl, site.customHeaders, referer = referer, timeoutMs = 7_000L)
        }.getOrNull() ?: return emptyList()
        if (fetched.statusCode !in 200..399 || fetched.body.isBlank()) return emptyList()

        val doc = UniversalAdBlocker.stripAds(fetched.body, fetched.finalUrl).document
        val out = mutableListOf<Episode>()
        val seen = HashSet<String>()

        doc.select("a[href]").forEach { a ->
            val rawHref = a.attr("href")
            val resolved = UniversalAdBlocker.unwrapRedirectUrl(rawHref, fetched.finalUrl).url
            if (UniversalAdBlocker.isAdOrTrackerUrl(resolved) || !seen.add(resolved)) return@forEach

            val text = cleanText(a.text()).ifBlank { cleanText(a.closest("p, div, li, h3, h4")?.text()) }
            val m = Regex("""\b(?:episode|ep\.?)\s*#?0?(\d{1,3})\b""", RegexOption.IGNORE_CASE).find(text)
                ?: Regex("""\bS0?(\d{1,2})E0?(\d{1,3})\b""", RegexOption.IGNORE_CASE).find(text)
            if (m != null) {
                val (s, e) = extractSeasonAndEpisode(text, resolved, defaultSeason)
                if (e != null) {
                    out.add(
                        Episode(
                            id = sha1Short(resolved),
                            name = text.take(80),
                            season = s ?: defaultSeason ?: 1,
                            episodeNumber = e,
                            dataUrl = resolved
                        )
                    )
                }
            }
        }
        return out
    }

    private fun parseEpisodeElement(
        el: Element,
        baseUrl: String,
        stripRedirects: Boolean,
        defaultSeason: Int?
    ): Episode? {
        val anchor = if (el.tagName().equals("a", ignoreCase = true)) {
            el
        } else {
            el.selectFirst("a.lnk-blk[href], a[href]")
        } ?: return null

        val rawHref = anchor.attr("href")
        if (rawHref.isBlank() || rawHref.startsWith("#")) return null

        val resolved = if (stripRedirects) {
            UniversalAdBlocker.unwrapRedirectUrl(rawHref, baseUrl).url
        } else {
            UniversalAdBlocker.resolveAbsoluteUrl(rawHref, baseUrl) ?: return null
        }
        if (UniversalAdBlocker.isAdOrTrackerUrl(resolved)) return null
        if (resolved.trimEnd('/').equals(baseUrl.trimEnd('/'), ignoreCase = true)) return null

        val container = if (el.tagName().equals("a", ignoreCase = true)) {
            el.closest("li, article, .episode-item, .ep-item") ?: el
        } else {
            el
        }

        val numText = cleanText(
            container.selectFirst(".num-epi, .epl-num, .numerando, .ep-num, .episode-number, [data-number]")
                ?.let { it.attr("data-number").ifBlank { it.text() } }
        )
        val rawTitle = cleanText(
            container.selectFirst(".entry-title, .epl-title, .episodiotitle a, .episodiotitle, .ep-name, h2, h3, h4, .title")
                ?.text()
        ).ifBlank { cleanText(anchor.attr("title")) }
            .ifBlank { cleanText(anchor.text()) }
            .ifBlank { cleanText(container.selectFirst("img")?.attr("alt")) }
            .ifBlank { numText }

        if (UniversalAdBlocker.isAdLabel(rawTitle)) return null

        val combinedForParse = "$numText $rawTitle ${container.attr("data-episode")} ${anchor.attr("data-number")}"
        val (seasonNum, epNum) = extractSeasonAndEpisode(combinedForParse, resolved, defaultSeason)

        val finalName = rawTitle.ifBlank {
            when {
                seasonNum != null && epNum != null -> "Episode $epNum"
                epNum != null -> "Episode $epNum"
                else -> return null
            }
        }

        val thumb = container.selectFirst("img")?.let { resolveImageUrl(it, baseUrl) }

        return Episode(
            id = sha1Short(resolved),
            name = finalName,
            season = seasonNum ?: defaultSeason,
            episodeNumber = epNum,
            dataUrl = resolved,
            posterUrl = thumb
        )
    }

    private fun extractSeasonAndEpisode(
        text: String,
        url: String,
        defaultSeason: Int?
    ): Pair<Int?, Int?> {
        val sources = listOf(text, url)
        for (src in sources) {
            Regex("""\bS0?(\d{1,2})\s*[.\-_ ]?\s*E(?:p)?0?(\d{1,4})\b""", RegexOption.IGNORE_CASE).find(src)?.let { m ->
                return m.groupValues[1].toIntOrNull() to m.groupValues[2].toIntOrNull()
            }
            Regex("""(?:^|[^0-9])(\d{1,2})\s*[xX]\s*0?(\d{1,4})(?:[^0-9]|$)""").find(src)?.let { m ->
                val s = m.groupValues[1].toIntOrNull()
                val e = m.groupValues[2].toIntOrNull()
                if (s != null && s in 1..40 && e != null) return s to e
            }
            Regex("""season[-_ ]?0?(\d{1,2})[-_/ ]+ep(?:isode)?[-_ ]?0?(\d{1,4})""", RegexOption.IGNORE_CASE).find(src)?.let { m ->
                return m.groupValues[1].toIntOrNull() to m.groupValues[2].toIntOrNull()
            }
        }

        val season = Regex("""\bseason[-_ ]?0?(\d{1,2})\b""", RegexOption.IGNORE_CASE).find("$text $url")
            ?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: defaultSeason

        val ep = Regex("""(?:episode|ep\.?)\s*[-_#]?\s*0?(\d{1,4})\b""", RegexOption.IGNORE_CASE).find(text)
            ?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: Regex("""(?:episode|ep)[-_]0?(\d{1,4})(?:[^0-9]|$)""", RegexOption.IGNORE_CASE).find(url)
                ?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: Regex("""^\s*0?(\d{1,4})\s*$""").find(text.trim())?.groupValues?.getOrNull(1)?.toIntOrNull()

        return season to ep
    }

    private fun normalizeAndSortEpisodes(raw: List<Episode>): List<Episode> {
        if (raw.isEmpty()) return emptyList()

        val isShortcut: (Episode) -> Boolean = { ep ->
            val lower = ep.name.lowercase(Locale.US)
            lower.startsWith("first ") || lower.startsWith("latest ") || lower == "first" || lower == "latest"
        }
        val nonShortcuts = raw.filterNot(isShortcut)
        val working = if (nonShortcuts.size >= 2) nonShortcuts else raw

        val byKey = LinkedHashMap<String, Episode>()
        for (ep in working) {
            val key = if (ep.episodeNumber != null) {
                "S${ep.season ?: 1}E${ep.episodeNumber}"
            } else {
                "URL:${ep.dataUrl}"
            }
            val existing = byKey[key]
            if (existing == null) {
                byKey[key] = ep
            } else {
                val existingIsShortcut = isShortcut(existing)
                val newIsShortcut = isShortcut(ep)
                val shouldReplace = (existingIsShortcut && !newIsShortcut) ||
                    (existing.posterUrl == null && ep.posterUrl != null) ||
                    (ep.name.length > existing.name.length && !newIsShortcut)
                if (shouldReplace) {
                    byKey[key] = ep.copy(
                        posterUrl = ep.posterUrl ?: existing.posterUrl,
                        season = ep.season ?: existing.season
                    )
                }
            }
        }

        val list = byKey.values.toList()
        val sorted = list.sortedWith(
            compareBy<Episode>({ it.season ?: 1 }, { it.episodeNumber ?: Int.MAX_VALUE }, { it.name })
        )
        return sorted.mapIndexed { idx, ep ->
            ep.copy(
                season = ep.season ?: 1,
                episodeNumber = ep.episodeNumber ?: (idx + 1)
            )
        }
    }

    // =========================================================================
    //  ULTIMATE PARALLEL STREAM RESOLVER + HEADLESS CHROMIUM WEBVIEW SNIFFER
    // =========================================================================

    suspend fun resolveCleanLinks(
        site: UniversalScraperSite,
        targetUrl: String,
        timeoutMs: Long = 24_000L
    ): ResolvedLinks {
        val safeBudgetMs = (timeoutMs - 1_500L).coerceIn(8_000L, 45_000L)
        val hardDeadlineMs = System.currentTimeMillis() + safeBudgetMs
        // Reserve ~9.5 seconds at the end for Headless Chromium WebView Sniffing if static fails!
        val webViewReserveMs = if (webViewSniffer.isWebViewAvailable() && safeBudgetMs >= 14_000L) 9_500L else 0L
        val staticDeadlineMs = hardDeadlineMs - webViewReserveMs

        if (isYouTubeHost(targetUrl)) {
            return resolveYouTubeStreams(site, targetUrl)
        }

        val streams = Collections.synchronizedList(mutableListOf<StreamSource>())
        val subtitles = Collections.synchronizedList(mutableListOf<SubtitleTrack>())
        val seenStreamUrls = Collections.synchronizedSet(HashSet<String>())
        val seenSubUrls = Collections.synchronizedSet(HashSet<String>())
        val visitedPages = Collections.synchronizedSet(HashSet<String>())
        val externalEmbeds = Collections.synchronizedList(mutableListOf<Pair<String, String>>())

        fun addStream(
            url: String,
            extractorName: String,
            referer: String,
            qualityHint: String? = null,
            explicitFormat: StreamFormat? = null,
            extraHeaders: Map<String, String> = emptyMap()
        ) {
            val clean = url.trim().replace("\\/", "/").replace("&amp;", "&")
            if (clean.isBlank() || UniversalAdBlocker.isAdOrTrackerUrl(clean)) return
            if (!clean.startsWith("http://", true) && !clean.startsWith("https://", true)) return
            if (!seenStreamUrls.add(clean)) return

            val format = explicitFormat ?: classifyFormat(clean)
            val quality = qualityHint?.takeIf { it.isNotBlank() } ?: inferQuality(clean) ?: "Auto"
            val headers = LinkedHashMap<String, String>()
            headers["User-Agent"] = site.customHeaders["User-Agent"]?.takeIf { it.isNotBlank() } ?: DESKTOP_UA
            if (referer.isNotBlank()) {
                headers["Referer"] = referer
                runCatching { headers["Origin"] = originOf(referer) }
            }
            headers.putAll(extraHeaders)

            streams.add(
                StreamSource(
                    id = sha1Short("$clean|$extractorName"),
                    providerId = site.id,
                    providerName = site.name,
                    extractorName = extractorName,
                    url = clean,
                    qualityLabel = quality,
                    qualityScore = scoreStream(clean, quality, format),
                    format = format,
                    headers = headers,
                    referer = referer.takeIf { it.isNotBlank() }
                )
            )
        }

        fun addSubtitle(url: String, lang: String = "en", label: String = "Subtitle", headers: Map<String, String> = emptyMap()) {
            val clean = url.trim().replace("\\/", "/").replace("&amp;", "&")
            if (clean.isBlank() || UniversalAdBlocker.isAdOrTrackerUrl(clean)) return
            if (!seenSubUrls.add(clean)) return
            subtitles.add(SubtitleTrack(url = clean, language = lang, label = label, headers = headers))
        }

        data class QueueNode(val url: String, val depth: Int, val referer: String, val label: String)

        // ---- PHASE 1: ULTRA-FAST PARALLEL WAVE BFS + DEDICATED EXTRACTORS ----
        var currentWave = listOf(QueueNode(targetUrl, 0, site.baseUrl, site.name))
        val waveSem = Semaphore(6)

        for (depth in 0..3) {
            if (currentWave.isEmpty() || System.currentTimeMillis() >= staticDeadlineMs || visitedPages.size >= 22) break
            val nextWaveRaw = Collections.synchronizedList(mutableListOf<QueueNode>())

            coroutineScope {
                currentWave.take(8).map { node ->
                    async {
                        waveSem.withPermit {
                            if (System.currentTimeMillis() >= staticDeadlineMs) return@withPermit
                            val cleanTarget = if (site.stripRedirects) {
                                UniversalAdBlocker.unwrapRedirectUrl(node.url, node.referer).url
                            } else {
                                UniversalAdBlocker.resolveAbsoluteUrl(node.url, node.referer) ?: node.url
                            }
                            if (!visitedPages.add(cleanTarget) || UniversalAdBlocker.isAdOrTrackerUrl(cleanTarget)) return@withPermit

                            // 1. Direct media shortcut
                            if (isDirectMediaUrl(cleanTarget)) {
                                addStream(cleanTarget, node.label, node.referer)
                                return@withPermit
                            }

                            // 2. YouTube embed
                            if (isYouTubeHost(cleanTarget)) {
                                val yt = resolveYouTubeStreams(site, cleanTarget)
                                yt.streams.forEach { s -> if (seenStreamUrls.add(s.url)) streams.add(s) }
                                yt.subtitles.forEach { sub -> if (seenSubUrls.add(sub.url)) subtitles.add(sub) }
                                return@withPermit
                            }

                            // 3. PixelDrain instant API
                            extractPixelDrainId(cleanTarget)?.let { pdId ->
                                addStream(
                                    url = "https://pixeldrain.com/api/file/$pdId?download",
                                    extractorName = "PixelDrain Direct",
                                    referer = "https://pixeldrain.com/",
                                    qualityHint = inferQuality(node.label) ?: "HD",
                                    explicitFormat = StreamFormat.MP4
                                )
                                return@withPermit
                            }

                            // 4. GoFile API
                            extractGoFileId(cleanTarget)?.let { gfId ->
                                extractGoFileStreams(gfId).forEach { (u, cookie, q) ->
                                    addStream(
                                        url = u,
                                        extractorName = "GoFile Direct",
                                        referer = "https://gofile.io/",
                                        qualityHint = q,
                                        explicitFormat = StreamFormat.MP4,
                                        extraHeaders = mapOf("Cookie" to cookie)
                                    )
                                }
                                return@withPermit
                            }

                            // 5. Dailymotion / Vimeo
                            if (cleanTarget.contains("dailymotion.com", true) || cleanTarget.contains("dai.ly", true)) {
                                extractDailymotionStreams(cleanTarget).forEach { (u, q) ->
                                    addStream(u, "Dailymotion", "https://www.dailymotion.com/", q, StreamFormat.HLS)
                                }
                                return@withPermit
                            }
                            if (cleanTarget.contains("vimeo.com", true)) {
                                extractVimeoStreams(cleanTarget, node.referer).forEach { (u, q, fmt) ->
                                    addStream(u, "Vimeo", "https://player.vimeo.com/", q, fmt)
                                }
                                return@withPermit
                            }

                            if (depth >= 1 && !sameHost(cleanTarget, site.baseUrl)) {
                                externalEmbeds.add(cleanTarget to node.referer)
                            }

                            val rem = (staticDeadlineMs - System.currentTimeMillis()).coerceIn(2_500L, 6_500L)
                            val fetched = runCatching {
                                fetchUrl(
                                    rawUrl = cleanTarget,
                                    customHeaders = site.customHeaders,
                                    referer = node.referer,
                                    timeoutMs = rem,
                                    preferDesktopUa = depth >= 1
                                )
                            }.getOrNull() ?: return@withPermit

                            val ct = fetched.contentType.lowercase()
                            if (ct.contains("mpegurl") || ct.startsWith("video/") || ct.contains("dash+xml") ||
                                fetched.body.trimStart().startsWith("#EXTM3U")
                            ) {
                                val fmt = when {
                                    ct.contains("mpegurl") || fetched.body.trimStart().startsWith("#EXTM3U") -> StreamFormat.HLS
                                    ct.contains("dash") -> StreamFormat.DASH
                                    else -> StreamFormat.MP4
                                }
                                addStream(fetched.finalUrl, node.label, node.referer, explicitFormat = fmt)
                                return@withPermit
                            }

                            if (isDirectMediaUrl(fetched.finalUrl)) {
                                addStream(fetched.finalUrl, node.label, node.referer)
                                return@withPermit
                            }

                            val rawBody = fetched.body
                            if (rawBody.isBlank()) return@withPermit

                            // Dedicated host extractors on fetched HTML
                            tryExtractFirePlayer(fetched.finalUrl, rawBody, site.customHeaders).forEach { (u, ref, lbl) ->
                                addStream(u, lbl, ref, explicitFormat = classifyFormat(u).takeIf { it != StreamFormat.OTHER } ?: StreamFormat.HLS)
                            }
                            if (fetched.finalUrl.contains("kwik.", true) || rawBody.contains("owocdn", true)) {
                                tryExtractKwikStream(fetched.finalUrl, rawBody).forEach { u ->
                                    addStream(u, "Kwik ${inferQuality(node.label).orEmpty()}".trim(), fetched.finalUrl, inferQuality(node.label), StreamFormat.HLS)
                                }
                            }
                            if (rawBody.contains("/pass_md5/", true)) {
                                tryExtractDoodStream(fetched.finalUrl, rawBody, site.customHeaders)?.let { (u, ref) ->
                                    addStream(u, "DoodStream", ref, explicitFormat = StreamFormat.MP4)
                                }
                            }
                            if (fetched.finalUrl.contains("streamtape", true) || rawBody.contains("robotlink", true)) {
                                tryExtractStreamTape(fetched.finalUrl, rawBody)?.let { u ->
                                    addStream(u, "StreamTape", fetched.finalUrl, explicitFormat = StreamFormat.MP4)
                                }
                            }
                            if (rawBody.contains("voe", true) || (rawBody.contains("prompt(", true) && rawBody.contains("hls", true))) {
                                tryExtractVoe(fetched.finalUrl, rawBody).forEach { u ->
                                    addStream(u, "VOE", fetched.finalUrl, explicitFormat = classifyFormat(u))
                                }
                            }
                            if (fetched.finalUrl.contains("ok.ru", true) || fetched.finalUrl.contains("odnoklassniki", true)) {
                                tryExtractOkRu(rawBody).forEach { (u, q) ->
                                    addStream(u, "OK.ru", "https://ok.ru/", q, classifyFormat(u))
                                }
                            }

                            // Scan raw HTML + unpacked Packer JS + Base64 + JS escapes
                            val scanned = scanTextForDirectMediaUrls(
                                rawText = rawBody,
                                providerId = site.id,
                                providerName = site.name,
                                extractorName = node.label.ifBlank { hostOf(fetched.finalUrl) },
                                referer = fetched.finalUrl,
                                userAgent = site.customHeaders["User-Agent"]?.takeIf { it.isNotBlank() } ?: DESKTOP_UA
                            )
                            scanned.streams.forEach { s -> if (seenStreamUrls.add(s.url)) streams.add(s) }
                            scanned.subtitles.forEach { sub -> if (seenSubUrls.add(sub.url)) subtitles.add(sub) }

                            val doc = Jsoup.parse(rawBody, fetched.finalUrl)
                            doc.select("video source[src], video[src]").forEach { el ->
                                val abs = UniversalAdBlocker.resolveAbsoluteUrl(el.attr("src"), fetched.finalUrl) ?: return@forEach
                                addStream(abs, "HTML5 Video", fetched.finalUrl, qualityHint = el.attr("label").ifBlank { el.attr("size") })
                            }
                            doc.select("track[src]").forEach { el ->
                                val abs = UniversalAdBlocker.resolveAbsoluteUrl(el.attr("src"), fetched.finalUrl) ?: return@forEach
                                addSubtitle(abs, el.attr("srclang").ifBlank { "en" }, el.attr("label").ifBlank { "Subtitle" })
                            }

                            if (depth < 3) {
                                fun enqueue(rawUrl: String?, lbl: String = "") {
                                    if (rawUrl.isNullOrBlank()) return
                                    val unwrapped = UniversalAdBlocker.unwrapRedirectUrl(rawUrl, fetched.finalUrl).url
                                    if (UniversalAdBlocker.isAdOrTrackerUrl(unwrapped)) return
                                    if (unwrapped !in visitedPages) {
                                        nextWaveRaw.add(QueueNode(unwrapped, depth + 1, fetched.finalUrl, lbl.ifBlank { hostOf(unwrapped) }))
                                    }
                                }

                                // A) AnimePahe resolution selector buttons (#resolutionMenu button[data-src])
                                doc.select("#resolutionMenu button[data-src], button[data-src*='kwik'], [data-src*='kwik.']").forEach { btn ->
                                    val src = btn.attr("data-src").trim()
                                    val res = btn.attr("data-resolution").takeIf { it.isNotBlank() }?.let { "${it}p" }.orEmpty()
                                    val audio = btn.attr("data-audio").takeIf { it.isNotBlank() }?.uppercase().orEmpty()
                                    enqueue(src, listOf("Kwik", res, audio).filter { it.isNotBlank() }.joinToString(" "))
                                }

                                // B) HiAnime / AniRex / Zoro AJAX episode servers -> sources
                                if (depth == 0) {
                                    val epId = Regex("""[?&]ep=(\d+)""").find(fetched.finalUrl)?.groupValues?.getOrNull(1)
                                        ?: doc.selectFirst("[data-episode-id], .ep-item.active[data-id]")
                                            ?.let { it.attr("data-episode-id").ifBlank { it.attr("data-id") } }
                                    if (!epId.isNullOrBlank()) {
                                        resolveModernAjaxEpisodeServers(site, originOf(fetched.finalUrl), fetched.finalUrl, epId)
                                            .forEach { (embedUrl, srvName) -> enqueue(embedUrl, srvName) }
                                    }
                                }

                                // C) Iframes (src, data-src, data-lazy-src, srcdoc)
                                doc.select("iframe").forEach { el ->
                                    val rawSrc = el.attr("src")
                                        .ifBlank { el.attr("data-src") }
                                        .ifBlank { el.attr("data-lazy-src") }
                                        .ifBlank { el.attr("data-litespeed-src") }
                                    if (rawSrc.isNotBlank()) {
                                        val decoded = UniversalAdBlocker.tryDecodeBase64Url(rawSrc) ?: rawSrc
                                        enqueue(decoded, hostOf(decoded))
                                    }
                                    val srcdoc = el.attr("srcdoc")
                                    if (srcdoc.isNotBlank()) {
                                        Jsoup.parse(srcdoc, fetched.finalUrl).select("iframe[src], iframe[data-src]").forEach { inner ->
                                            enqueue(inner.attr("src").ifBlank { inner.attr("data-src") })
                                        }
                                    }
                                }

                                // D) ToroPlay / AnimeSalt trembed mirrors
                                Regex("""https?://[^\s"'<>]+?[?&]trembed=\d+[^\s"'<>]*""", RegexOption.IGNORE_CASE)
                                    .findAll(rawBody.replace("&amp;", "&").replace("\\/", "/"))
                                    .forEach { m -> enqueue(m.value, "Player Mirror") }

                                // E) DooPlay AJAX player options
                                val dooOptions = doc.select(".dooplay_player_option[data-post][data-nume], li[data-post][data-nume][data-type]")
                                if (dooOptions.isNotEmpty() && depth <= 1) {
                                    val ajaxUrl = "${originOf(fetched.finalUrl)}/wp-admin/admin-ajax.php"
                                    dooOptions.take(5).forEach { opt ->
                                        runCatching {
                                            val r = postForm(
                                                url = ajaxUrl,
                                                fields = mapOf(
                                                    "action" to "doo_player_ajax",
                                                    "post" to opt.attr("data-post"),
                                                    "nume" to opt.attr("data-nume"),
                                                    "type" to opt.attr("data-type").ifBlank { "movie" }
                                                ),
                                                customHeaders = site.customHeaders,
                                                referer = fetched.finalUrl,
                                                timeoutMs = 5_500L
                                            )
                                            extractEmbedUrlFromAjaxBody(r.body, fetched.finalUrl)?.let { embed ->
                                                enqueue(embed, hostOf(embed))
                                            }
                                        }
                                    }
                                }

                                // F) Themesia base64 mirror <select> & data-* attributes
                                doc.select("select.mirror option[value], select#mirror option[value], [data-embed], [data-video], [data-iframe], [data-player], [data-server-url]").forEach { el ->
                                    val rawVal = el.attr("data-embed")
                                        .ifBlank { el.attr("data-video") }
                                        .ifBlank { el.attr("data-iframe") }
                                        .ifBlank { el.attr("data-player") }
                                        .ifBlank { el.attr("data-server-url") }
                                        .ifBlank { el.attr("value") }
                                        .trim()
                                    if (rawVal.length < 6) return@forEach
                                    val label = cleanText(el.text()).ifBlank { "Mirror" }
                                    val decoded = UniversalAdBlocker.tryDecodeBase64Text(rawVal)
                                    if (decoded != null) {
                                        val iframeSrc = Jsoup.parseBodyFragment(decoded, fetched.finalUrl)
                                            .selectFirst("iframe")?.let { it.attr("src").ifBlank { it.attr("data-src") } }
                                        if (!iframeSrc.isNullOrBlank()) {
                                            enqueue(iframeSrc, label)
                                        } else if (decoded.trim().startsWith("http", true)) {
                                            enqueue(decoded.trim(), label)
                                        }
                                    } else if (rawVal.startsWith("http", true) || rawVal.startsWith("//")) {
                                        enqueue(rawVal, label)
                                    }
                                }

                                // G) Base64-decoded <iframe ...> inside scripts
                                UniversalAdBlocker.extractBase64DecodedStrings(rawBody).forEach { decoded ->
                                    if (decoded.contains("<iframe", true)) {
                                        Jsoup.parseBodyFragment(decoded, fetched.finalUrl)
                                            .select("iframe[src], iframe[data-src]")
                                            .forEach { ifr -> enqueue(ifr.attr("src").ifBlank { ifr.attr("data-src") }, "Decoded Embed") }
                                    } else if (decoded.trim().startsWith("http://", true) || decoded.trim().startsWith("https://", true)) {
                                        val u = decoded.trim().split(Regex("\\s")).first()
                                        if (isDirectMediaUrl(u)) addStream(u, "Decoded Stream", fetched.finalUrl)
                                        else if (looksLikeEmbedOrMirrorHost(u)) enqueue(u, hostOf(u))
                                    }
                                }

                                // H) JS redirects & embed_url JSON fields
                                listOf(
                                    Regex("""(?:window\.)?location(?:\.href|\.replace)?\s*(?:=|\()\s*['"](https?://[^'"]+)['"]""", RegexOption.IGNORE_CASE),
                                    Regex("""var\s+url\s*=\s*['"](https?://[^'"]+)['"]""", RegexOption.IGNORE_CASE),
                                    Regex("""["']embed_url["']\s*:\s*["'](https?:\\?/\\?/[^"']+)["']""", RegexOption.IGNORE_CASE)
                                ).forEach { rx ->
                                    rx.findAll(rawBody).take(3).forEach { m ->
                                        val target = m.groupValues[1].replace("\\/", "/")
                                        if (target != fetched.finalUrl && !UniversalAdBlocker.isAdOrTrackerUrl(target)) {
                                            if (isDirectMediaUrl(target)) addStream(target, hostOf(target), fetched.finalUrl)
                                            else enqueue(target, hostOf(target))
                                        }
                                    }
                                }

                                // I) HubCloud / VCloud / GDFlix / MKVKing / BollyFlix / 4KHDHub buttons
                                doc.select("a[href]").forEach { a ->
                                    val rawHref = a.attr("href")
                                    if (rawHref.isBlank() || rawHref.startsWith("#")) return@forEach
                                    val resolved = UniversalAdBlocker.unwrapRedirectUrl(rawHref, fetched.finalUrl).url
                                    if (UniversalAdBlocker.isAdOrTrackerUrl(resolved)) return@forEach
                                    val txt = cleanText(a.text()).lowercase()

                                    val isDirectButton = txt.contains("fsl") ||
                                        txt.contains("pixelserver") ||
                                        txt.contains("pixeldrain") ||
                                        txt.contains("10gbps") ||
                                        txt.contains("instant download") ||
                                        txt.contains("direct download") ||
                                        txt.contains("direct link") ||
                                        txt.contains("fast cloud") ||
                                        txt.contains("cloud resume") ||
                                        txt.contains("generate direct") ||
                                        txt.contains("download file") ||
                                        txt.contains("zipdisk") ||
                                        txt.contains("g-direct") ||
                                        txt.contains("watch online") ||
                                        txt == "watch" ||
                                        txt.contains("server 1") ||
                                        txt.contains("server 2")

                                    val isKnownHost = looksLikeEmbedOrMirrorHost(resolved)

                                    if (isDirectMediaUrl(resolved) ||
                                        resolved.contains("r2.dev", true) ||
                                        resolved.contains("workers.dev", true) ||
                                        resolved.contains("googleusercontent.com", true) ||
                                        resolved.contains("hubcdn", true) ||
                                        resolved.contains("fsl.", true)
                                    ) {
                                        addStream(
                                            url = resolved,
                                            extractorName = cleanText(a.text()).ifBlank { hostOf(resolved) }.take(28),
                                            referer = fetched.finalUrl,
                                            qualityHint = inferQuality("$txt $resolved")
                                        )
                                    } else if (isDirectButton || (isKnownHost && (depth == 0 || txt.length in 2..60))) {
                                        enqueue(resolved, cleanText(a.text()).ifBlank { hostOf(resolved) }.take(28))
                                    }
                                }
                            }
                        }
                    }
                }.awaitAll()
            }

            if (streams.size >= 3) break

            currentWave = nextWaveRaw
                .distinctBy { it.url }
                .filter { it.url !in visitedPages }
                .sortedByDescending { node ->
                    when {
                        node.url.contains("kwik.", true) -> 110
                        node.url.contains("trembed=", true) -> 100
                        looksLikeEmbedOrMirrorHost(node.url) -> 90
                        node.url.contains("embed", true) || node.url.contains("player", true) -> 80
                        else -> 40
                    }
                }
                .take(8)
        }

        // ---- PHASE 1B: CLOUDSTREAM 100+ BUILT-IN EXTRACTORS IN PARALLEL ----
        if (streams.size < 2 && externalEmbeds.isNotEmpty() && System.currentTimeMillis() < staticDeadlineMs + 1_500L) {
            val csBudget = ((staticDeadlineMs + 1_500L) - System.currentTimeMillis()).coerceIn(2_000L, 5_500L)
            withTimeoutOrNull(csBudget) {
                coroutineScope {
                    externalEmbeds.distinctBy { it.first }.take(6).map { (embedUrl, ref) ->
                        async {
                            try {
                                loadExtractor(
                                    url = embedUrl,
                                    referer = ref,
                                    subtitleCallback = { sub ->
                                        val mapped = CloudStreamMappers.mapSubtitleFile(sub)
                                        if (seenSubUrls.add(mapped.url)) subtitles.add(mapped)
                                    },
                                    callback = { link ->
                                        val mapped = CloudStreamMappers.mapExtractorLink(link, site.id, site.name)
                                        if (!UniversalAdBlocker.isAdOrTrackerUrl(mapped.url) && seenStreamUrls.add(mapped.url)) {
                                            streams.add(mapped)
                                        }
                                    }
                                )
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (_: Throwable) {
                                // Ignore unsupported host
                            }
                        }
                    }.awaitAll()
                }
            }
        }

        // ---- PHASE 2: HEADLESS CHROMIUM WEBVIEW LIVE STREAM SNIFFER ----
        // Automatically activates whenever static + CloudStream found 0 streams!
        // Executes real JS, solves Cloudflare/turnstile/obfuscated players, auto-clicks play,
        // and captures the exact `.m3u8`/`.mp4`/`.mpd` network request + Chromium headers & cookies!
        if (streams.isEmpty() && webViewSniffer.isWebViewAvailable() && System.currentTimeMillis() < hardDeadlineMs - 2_500L) {
            val sniffTargets = buildList {
                // Prioritize discovered player embed iframes first (faster to play than full wrapper page!)
                externalEmbeds.distinctBy { it.first }
                    .sortedByDescending { (u, _) -> if (looksLikeEmbedOrMirrorHost(u)) 100 else 50 }
                    .take(1)
                    .forEach { add(it) }
                add(targetUrl to site.baseUrl)
            }.distinctBy { it.first }

            for ((sniffUrl, sniffRef) in sniffTargets) {
                val remainingMs = hardDeadlineMs - System.currentTimeMillis()
                if (remainingMs < 3_000L || streams.isNotEmpty()) break

                val sniffBudget = minOf(remainingMs - 400L, if (sniffTargets.size > 1) 6_000L else 9_000L)
                val sniffResult = webViewSniffer.sniffMediaStreams(
                    targetUrl = sniffUrl,
                    referer = sniffRef,
                    customHeaders = site.customHeaders,
                    timeoutMs = sniffBudget
                )
                sniffResult.media.forEach { cand ->
                    addStream(
                        url = cand.url,
                        extractorName = "WebView · ${hostOf(cand.url)}",
                        referer = cand.referer,
                        explicitFormat = classifyFormat(cand.url).takeIf { it != StreamFormat.OTHER } ?: StreamFormat.HLS,
                        extraHeaders = cand.headers
                    )
                }
                sniffResult.subtitles.forEach { sub ->
                    addSubtitle(sub.url, "en", "Subtitle", sub.headers)
                }

                // If main watch page only revealed a nested player iframe inside Chromium, sniff that iframe too!
                if (streams.isEmpty() && sniffResult.discoveredIframes.isNotEmpty()) {
                    val nestedIframe = sniffResult.discoveredIframes.firstOrNull {
                        !UniversalAdBlocker.isAdOrTrackerUrl(it) && it != sniffUrl
                    }
                    val leftMs = hardDeadlineMs - System.currentTimeMillis()
                    if (nestedIframe != null && leftMs >= 3_500L) {
                        val innerSniff = webViewSniffer.sniffMediaStreams(
                            targetUrl = nestedIframe,
                            referer = sniffResult.finalUrl.ifBlank { sniffUrl },
                            customHeaders = site.customHeaders,
                            timeoutMs = leftMs - 400L
                        )
                        innerSniff.media.forEach { cand ->
                            addStream(
                                url = cand.url,
                                extractorName = "WebView · ${hostOf(cand.url)}",
                                referer = cand.referer,
                                explicitFormat = classifyFormat(cand.url).takeIf { it != StreamFormat.OTHER } ?: StreamFormat.HLS,
                                extraHeaders = cand.headers
                            )
                        }
                        innerSniff.subtitles.forEach { sub ->
                            addSubtitle(sub.url, "en", "Subtitle", sub.headers)
                        }
                    }
                }
            }
        }

        val sorted = streams
            .distinctBy { it.url }
            .sortedByDescending { it.qualityScore }
            .take(30)

        return ResolvedLinks(
            streams = sorted,
            subtitles = subtitles.distinctBy { it.url }
        )
    }

    // =========================================================================
    //  DEDICATED HOST EXTRACTOR HELPERS
    // =========================================================================

    private fun tryExtractKwikStream(pageUrl: String, rawHtml: String): List<String> {
        val out = mutableListOf<String>()
        val unpacked = UniversalAdBlocker.unpackPackerJs(rawHtml)
        val rx = Regex("""https?://[^\s"'<>\\`]+?\.m3u8(?:\?[^\s"'<>\\`]*)?""", RegexOption.IGNORE_CASE)
        for (chunk in listOf(rawHtml) + unpacked) {
            rx.findAll(chunk.replace("\\/", "/")).forEach { m -> out.add(m.value) }
        }
        return out.distinct()
    }

    private fun resolveModernAjaxEpisodeServers(
        site: UniversalScraperSite,
        origin: String,
        referer: String,
        episodeId: String
    ): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        val endpoints = listOf(
            "${origin.trimEnd('/')}/ajax/v2/episode/servers?episodeId=$episodeId",
            "${origin.trimEnd('/')}/ajax/episode/servers?episodeId=$episodeId"
        )
        for (srvUrl in endpoints) {
            val resp = runCatching {
                fetchUrl(srvUrl, site.customHeaders + ("X-Requested-With" to "XMLHttpRequest"), referer = referer, timeoutMs = 5_000L)
            }.getOrNull() ?: continue
            if (resp.statusCode !in 200..399 || resp.body.length < 20) continue
            val html = if (resp.body.trim().startsWith("{")) {
                runCatching {
                    (json.parseToJsonElement(resp.body) as? JsonObject)?.get("html")?.let { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
                }.getOrDefault("")
            } else resp.body
            if (html.isBlank()) continue

            val frag = Jsoup.parseBodyFragment(html, origin)
            val serverItems = frag.select(".server-item[data-id], a[data-id]")
            for (srv in serverItems.take(4)) {
                val sid = srv.attr("data-id").trim()
                if (sid.isBlank()) continue
                val srvLabel = cleanText(srv.text()).ifBlank { "Server" }
                val srcEndpoint = if (srvUrl.contains("/v2/")) {
                    "${origin.trimEnd('/')}/ajax/v2/episode/sources?id=$sid"
                } else {
                    "${origin.trimEnd('/')}/ajax/episode/sources?id=$sid"
                }
                runCatching {
                    val srcResp = fetchUrl(srcEndpoint, site.customHeaders + ("X-Requested-With" to "XMLHttpRequest"), referer = referer, timeoutMs = 4_500L)
                    val link = (json.parseToJsonElement(srcResp.body) as? JsonObject)?.get("link")?.let { (it as? JsonPrimitive)?.contentOrNull }
                    if (!link.isNullOrBlank() && link.startsWith("http", true)) {
                        out.add(link to srvLabel)
                    }
                }
            }
            if (out.isNotEmpty()) break
        }
        return out
    }

    private fun tryExtractFirePlayer(
        pageUrl: String,
        rawHtml: String,
        customHeaders: Map<String, String>
    ): List<Triple<String, String, String>> {
        val hash = Regex("""FirePlayer\(\s*['"]([a-fA-F0-9]{16,64})['"]""").find(rawHtml)?.groupValues?.getOrNull(1)
            ?: Regex("""/video/([a-fA-F0-9]{16,64})(?:[/?#]|$)""").find(pageUrl)?.groupValues?.getOrNull(1)
            ?: Regex("""player/index\.php\?data=([a-fA-F0-9]{16,64})""").find(rawHtml)?.groupValues?.getOrNull(1)
            ?: return emptyList()

        val origin = runCatching { originOf(pageUrl) }.getOrNull() ?: return emptyList()
        val apiUrl = "$origin/player/index.php?data=$hash&do=getVideo"

        val resp = runCatching {
            postForm(
                url = apiUrl,
                fields = mapOf("hash" to hash, "r" to origin),
                customHeaders = customHeaders,
                referer = pageUrl,
                timeoutMs = 6_500L
            )
        }.getOrNull() ?: return emptyList()

        if (resp.statusCode !in 200..399 || resp.body.isBlank()) return emptyList()
        val out = mutableListOf<Triple<String, String, String>>()
        val label = hostOf(pageUrl)

        runCatching {
            val obj = json.parseToJsonElement(resp.body) as? JsonObject ?: return@runCatching
            listOf("securedLink", "videoSource", "hls", "file", "url").forEach { key ->
                val v = (obj[key] as? JsonPrimitive)?.contentOrNull?.replace("\\/", "/")?.trim()
                if (!v.isNullOrBlank() && (v.startsWith("http://", true) || v.startsWith("https://", true))) {
                    out.add(Triple(v, pageUrl, label))
                }
            }
        }
        return out
    }

    private fun tryExtractDoodStream(
        pageUrl: String,
        rawHtml: String,
        customHeaders: Map<String, String>
    ): Pair<String, String>? {
        val md5Path = Regex("""(/pass_md5/[^'"]+)""").find(rawHtml)?.groupValues?.getOrNull(1) ?: return null
        val token = Regex("""\?token=([^&'"]+)""").find(rawHtml)?.groupValues?.getOrNull(1)
            ?: md5Path.substringAfterLast('/')
        val origin = runCatching { originOf(pageUrl) }.getOrNull() ?: return null
        val md5Url = "$origin$md5Path"
        val res = runCatching {
            fetchUrl(md5Url, customHeaders, referer = pageUrl, timeoutMs = 6_000L)
        }.getOrNull() ?: return null
        val baseStream = res.body.trim()
        if (!baseStream.startsWith("http", ignoreCase = true)) return null
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        val rand = (1..10).map { chars.random() }.joinToString("")
        val expiry = System.currentTimeMillis()
        return "$baseStream$rand?token=$token&expiry=$expiry" to "$origin/"
    }

    private fun tryExtractStreamTape(pageUrl: String, rawHtml: String): String? {
        val m = Regex("""document\.getElementById\(['"](?:robotlink|ideoolink)['"]\)\.innerHTML\s*=\s*['"]([^'"]+)['"]\s*\+\s*\(['"]([^'"]+)['"]\)\.substring\((\d+)\)""")
            .find(rawHtml) ?: return null
        val part1 = m.groupValues[1]
        val part2 = m.groupValues[2]
        val cut = m.groupValues[3].toIntOrNull() ?: 0
        if (cut >= part2.length) return null
        val combined = "$part1${part2.substring(cut)}"
        val full = when {
            combined.startsWith("//") -> "https:$combined"
            combined.startsWith("http", true) -> combined
            else -> "https://$combined"
        }
        return "$full&stream=1"
    }

    private fun tryExtractVoe(pageUrl: String, rawHtml: String): List<String> {
        val out = mutableListOf<String>()
        Regex("""['"]hls['"]\s*:\s*['"]([^'"]+)['"]""", RegexOption.IGNORE_CASE).findAll(rawHtml).forEach { m ->
            val v = m.groupValues[1].trim()
            if (v.startsWith("http", true)) out.add(v)
            else UniversalAdBlocker.tryDecodeBase64Url(v)?.let { out.add(it) }
        }
        Regex("""['"]mp4['"]\s*:\s*['"]([^'"]+)['"]""", RegexOption.IGNORE_CASE).findAll(rawHtml).forEach { m ->
            val v = m.groupValues[1].trim()
            if (v.startsWith("http", true)) out.add(v)
            else UniversalAdBlocker.tryDecodeBase64Url(v)?.let { out.add(it) }
        }
        return out.distinct()
    }

    private fun tryExtractOkRu(rawHtml: String): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        val decoded = rawHtml.replace("&quot;", "\"").replace("\\u0026", "&").replace("\\/", "/")
        Regex("""["']hlsManifestUrl["']\s*:\s*["'](https?://[^"']+)["']""").find(decoded)
            ?.groupValues?.getOrNull(1)?.let { out.add(it to "Auto HLS") }
        Regex("""["']name["']\s*:\s*["'](full|hd|sd|low|lowest|mobile)["'][^}]*["']url["']\s*:\s*["'](https?://[^"']+)["']""")
            .findAll(decoded).forEach { m ->
                val q = when (m.groupValues[1].lowercase()) {
                    "full" -> "1080p"
                    "hd" -> "720p"
                    "sd" -> "480p"
                    else -> "360p"
                }
                out.add(m.groupValues[2] to q)
            }
        return out
    }

    private fun extractPixelDrainId(url: String): String? =
        Regex("""pixeldrain\.(?:com|dev|net)/(?:u|l)/([A-Za-z0-9_-]{6,})""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1)

    private fun extractGoFileId(url: String): String? =
        Regex("""gofile\.io/d/([A-Za-z0-9_-]{4,})""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1)

    private fun extractGoFileStreams(contentId: String): List<Triple<String, String, String>> {
        return runCatching {
            val accResp = postJson("https://api.gofile.io/accounts", "{}")
            val token = (json.parseToJsonElement(accResp.body) as? JsonObject)
                ?.get("data")?.let { (it as? JsonObject)?.get("token") }
                ?.let { (it as? JsonPrimitive)?.contentOrNull } ?: return emptyList()
            val contentResp = fetchUrl(
                "https://api.gofile.io/contents/$contentId?wt=4fd6sg89d7s6",
                customHeaders = mapOf("Authorization" to "Bearer $token"),
                timeoutMs = 7_000L
            )
            val children = (json.parseToJsonElement(contentResp.body) as? JsonObject)
                ?.get("data")?.let { (it as? JsonObject)?.get("children") as? JsonObject } ?: return emptyList()
            val out = mutableListOf<Triple<String, String, String>>()
            children.values.forEach { childEl ->
                val obj = childEl as? JsonObject ?: return@forEach
                val link = (obj["link"] as? JsonPrimitive)?.contentOrNull ?: return@forEach
                val name = (obj["name"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                if (Regex("""\.(mp4|mkv|webm|mov|avi)$""", RegexOption.IGNORE_CASE).containsMatchIn(name) ||
                    (obj["mimetype"] as? JsonPrimitive)?.contentOrNull?.startsWith("video/") == true
                ) {
                    out.add(Triple(link, "accountToken=$token", inferQuality(name) ?: "HD"))
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun extractDailymotionStreams(url: String): List<Pair<String, String>> {
        val id = Regex("""(?:dailymotion\.com/(?:video|embed/video)/|dai\.ly/)([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1) ?: return emptyList()
        return runCatching {
            val resp = fetchUrl("https://www.dailymotion.com/player/metadata/video/$id", timeoutMs = 7_000L)
            val qualities = (json.parseToJsonElement(resp.body) as? JsonObject)?.get("qualities") as? JsonObject ?: return emptyList()
            val out = mutableListOf<Pair<String, String>>()
            qualities.forEach { (qKey, arrEl) ->
                (arrEl as? JsonArray)?.forEach { item ->
                    val u = (item as? JsonObject)?.get("url")?.let { (it as? JsonPrimitive)?.contentOrNull }
                    if (!u.isNullOrBlank()) out.add(u to if (qKey == "auto") "Auto" else "${qKey}p")
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun extractVimeoStreams(url: String, referer: String): List<Triple<String, String, StreamFormat>> {
        val id = Regex("""vimeo\.com/(?:video/)?(\d+)""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1) ?: return emptyList()
        return runCatching {
            val resp = fetchUrl("https://player.vimeo.com/video/$id/config", referer = referer, timeoutMs = 7_000L)
            val files = (json.parseToJsonElement(resp.body) as? JsonObject)
                ?.get("request")?.let { (it as? JsonObject)?.get("files") as? JsonObject } ?: return emptyList()
            val out = mutableListOf<Triple<String, String, StreamFormat>>()
            ((files["hls"] as? JsonObject)?.get("cdns") as? JsonObject)?.values?.forEach { cdn ->
                (cdn as? JsonObject)?.get("url")?.let { (it as? JsonPrimitive)?.contentOrNull }?.let { u ->
                    out.add(Triple(u, "Auto HLS", StreamFormat.HLS))
                }
            }
            (files["progressive"] as? JsonArray)?.forEach { p ->
                val po = p as? JsonObject ?: return@forEach
                val u = (po["url"] as? JsonPrimitive)?.contentOrNull ?: return@forEach
                val q = (po["quality"] as? JsonPrimitive)?.contentOrNull ?: "HD"
                out.add(Triple(u, q, StreamFormat.MP4))
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun extractEmbedUrlFromAjaxBody(body: String, baseUrl: String): String? {
        val trimmed = body.trim()
        if (trimmed.isBlank() || trimmed == "0") return null
        if (trimmed.startsWith("{")) {
            runCatching {
                val obj = json.parseToJsonElement(trimmed) as? JsonObject ?: return@runCatching
                val raw = (obj["embed_url"] as? JsonPrimitive)?.contentOrNull
                    ?: (obj["url"] as? JsonPrimitive)?.contentOrNull
                    ?: (obj["html"] as? JsonPrimitive)?.contentOrNull
                if (!raw.isNullOrBlank()) {
                    if (raw.contains("<iframe", ignoreCase = true)) {
                        return Jsoup.parseBodyFragment(raw, baseUrl).selectFirst("iframe")
                            ?.let { it.attr("src").ifBlank { it.attr("data-src") } }
                            ?.let { UniversalAdBlocker.resolveAbsoluteUrl(it, baseUrl) }
                    }
                    return UniversalAdBlocker.resolveAbsoluteUrl(raw, baseUrl)
                }
            }
        }
        val doc = Jsoup.parseBodyFragment(trimmed, baseUrl)
        return doc.selectFirst("iframe")?.let { it.attr("src").ifBlank { it.attr("data-src") } }
            ?.let { UniversalAdBlocker.resolveAbsoluteUrl(it, baseUrl) }
    }

    // =========================================================================
    //  YOUTUBE 10-GENRE ENGINE (LOCALIZED + GLOBAL MULTI-GENRE + PLAYBACK)
    // =========================================================================

    private fun isYouTubeHost(url: String): Boolean {
        val host = runCatching { URI(normalizeInputUrl(url)).host?.lowercase().orEmpty() }.getOrDefault("")
        return host == "youtu.be" || host == "youtube.com" || host.endsWith(".youtube.com")
    }

    private fun extractYouTubeVideoId(url: String): String? {
        val patterns = listOf(
            Regex("""(?:v=|/v/|/embed/|/shorts/|youtu\.be/)([A-Za-z0-9_-]{11})"""),
            Regex("""watch\?[^#]*v=([A-Za-z0-9_-]{11})""")
        )
        for (rx in patterns) {
            rx.find(url)?.groupValues?.getOrNull(1)?.let { return it }
        }
        return null
    }

    private fun currentRegionCode(): String =
        Locale.getDefault().country.uppercase(Locale.US).takeIf { it.length == 2 } ?: "US"

    private suspend fun inspectYouTubeSite(
        rawUrl: String,
        customHeaders: Map<String, String>
    ): UniversalScraperInspectResult {
        val originUrl = "https://www.youtube.com"
        val siteId = "uscraper_${sha1Short(originUrl)}"
        val categories = listOf(
            UniversalScraperCategory("Trending Now", "https://www.youtube.com/feed/trending"),
            UniversalScraperCategory("Music", "https://www.youtube.com/channel/UC-9-kyTW8ZkZNDHQJ6FgpwQ"),
            UniversalScraperCategory("Gaming", "https://www.youtube.com/gaming"),
            UniversalScraperCategory("Movies & Trailers", "https://www.youtube.com/feed/storefront"),
            UniversalScraperCategory("News & Live", "https://www.youtube.com/channel/UCYfdidRxbB8Qhf0Nx7ioOYw"),
            UniversalScraperCategory("Anime & Animation", "https://www.youtube.com/results?search_query=anime"),
            UniversalScraperCategory("Shorts & Viral", "https://www.youtube.com/shorts"),
            UniversalScraperCategory("Sports", "https://www.youtube.com/channel/UCEgdi0XIXXZ-qJOFPf4JSKw"),
            UniversalScraperCategory("Tech & Reviews", "https://www.youtube.com/results?search_query=tech+review"),
            UniversalScraperCategory("Comedy", "https://www.youtube.com/results?search_query=comedy")
        )
        val site = UniversalScraperSite(
            id = siteId,
            name = "YouTube",
            baseUrl = originUrl,
            searchUrlTemplate = "https://www.youtube.com/results?search_query={query}",
            iconUrl = "https://www.google.com/s2/favicons?sz=128&domain=youtube.com",
            engineType = "YouTube Innertube",
            language = "en",
            mediaTypeHint = MediaType.OTHER,
            enabled = true,
            adBlockEnabled = true,
            stripRedirects = true,
            useWpJsonFallback = false,
            customHeaders = customHeaders,
            categories = categories,
            createdAtEpochMs = System.currentTimeMillis(),
            lastTestedEpochMs = System.currentTimeMillis()
        )
        val rows = scrapeYouTubeCatalog(site, 1)
        val preview = rows.flatMap { it.items }.distinctBy { it.url }.take(36)
        return UniversalScraperInspectResult(
            site = site.copy(lastItemCount = preview.size),
            previewItems = preview,
            blockedAdsCount = 0,
            detectedFeatures = listOf(
                "YouTube Innertube 10-Genre Engine",
                "Loaded ${rows.size} genre rows (${preview.size}+ videos)",
                "Direct HLS/MP4 adaptive playback"
            )
        )
    }

    private data class YouTubeGenreSpec(
        val title: String,
        val browseId: String?,
        val params: String?,
        val fallbackQuery: String
    )

    private suspend fun scrapeYouTubeCatalog(site: UniversalScraperSite, page: Int): List<CatalogRow> {
        if (page > 1) return emptyList()
        val region = currentRegionCode()

        // 10 distinct rich YouTube genres — EVERY row has BOTH Innertube Browse AND resilient Search fallback
        // so YouTube ALWAYS populates 8–10 rich shelves (never just 1 genre!).
        val genres = listOf(
            YouTubeGenreSpec("Trending Now", "FEwhat_to_watch", null, "trending viral video today 2026"),
            YouTubeGenreSpec("Music", "UC-9-kyTW8ZkZNDHQJ6FgpwQ", null, "official music video hit songs 2026"),
            YouTubeGenreSpec("Gaming", "FEtrending", "4gIcGhpnYW1pbmdfY29ycHVzX21vc3RfcG9wdWxhcg%3D%3D", "gaming gameplay trailer 4k 2026"),
            YouTubeGenreSpec("Movies & Trailers", "FEtrending", "4gIKGgh0cmFpbGVycw%3D%3D", "official movie trailer 2026 4k"),
            YouTubeGenreSpec("News & Live", "UCYfdidRxbB8Qhf0Nx7ioOYw", null, "breaking news today live"),
            YouTubeGenreSpec("Anime & Animation", null, null, "official anime episode trailer 2026"),
            YouTubeGenreSpec("Shorts & Viral", null, null, "viral shorts funny trending 2026"),
            YouTubeGenreSpec("Sports", "UCEgdi0XIXXZ-qJOFPf4JSKw", null, "sports highlights cricket football 2026"),
            YouTubeGenreSpec("Tech & Reviews", null, null, "smartphone tech review 2026 4k"),
            YouTubeGenreSpec("Comedy & Entertainment", null, null, "standup comedy funny video 2026")
        )

        val sem = Semaphore(5)
        return coroutineScope {
            genres.map { spec ->
                async {
                    sem.withPermit {
                        withTimeoutOrNull(8_000L) {
                            var items = if (spec.browseId != null) {
                                fetchYouTubeBrowseFeed(site, spec.browseId, spec.params, spec.title, region)
                            } else {
                                emptyList()
                            }
                            if (items.size < 6) {
                                val searched = searchYouTube(site, spec.fallbackQuery, spec.title, region)
                                if (searched.size > items.size) items = searched
                            }
                            if (items.isNotEmpty()) {
                                CatalogRow(
                                    id = "${site.id}_yt_${sha1Short(spec.title)}",
                                    providerId = site.id,
                                    providerName = site.name,
                                    title = "${site.name} · ${spec.title}",
                                    items = items.take(28),
                                    hasNextPage = false
                                )
                            } else null
                        }
                    }
                }
            }.awaitAll().filterNotNull()
        }
    }

    private fun fetchYouTubeBrowseFeed(
        site: UniversalScraperSite,
        browseId: String,
        params: String?,
        genreName: String,
        region: String
    ): List<MediaSummary> {
        return runCatching {
            val paramsField = if (params != null) {
                val decodedParam = URLDecoder.decode(params, "UTF-8")
                ",\"params\":\"$decodedParam\""
            } else ""
            val payload = """{"context":{"client":{"clientName":"WEB","clientVersion":"2.20250301.00.00","hl":"en","gl":"$region"}},"browseId":"$browseId"$paramsField}"""
            val resp = postJson(
                url = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false",
                jsonBody = payload,
                customHeaders = site.customHeaders + mapOf("User-Agent" to DESKTOP_UA),
                referer = "https://www.youtube.com/",
                timeoutMs = 7_500L
            )
            if (resp.statusCode in 200..399 && resp.body.startsWith("{")) {
                parseYouTubeVideosFromJson(json.parseToJsonElement(resp.body), site.id, site.name, genreName)
            } else emptyList()
        }.getOrDefault(emptyList())
    }

    private fun searchYouTube(
        site: UniversalScraperSite,
        query: String,
        genreName: String = "YouTube",
        region: String = currentRegionCode()
    ): List<MediaSummary> {
        val apiItems = runCatching {
            val safeQ = query.replace("\\", "\\\\").replace("\"", "\\\"")
            val payload = """{"context":{"client":{"clientName":"WEB","clientVersion":"2.20250301.00.00","hl":"en","gl":"$region"}},"query":"$safeQ"}"""
            val resp = postJson(
                url = "https://www.youtube.com/youtubei/v1/search?prettyPrint=false",
                jsonBody = payload,
                customHeaders = site.customHeaders + mapOf("User-Agent" to DESKTOP_UA),
                referer = "https://www.youtube.com/",
                timeoutMs = 7_500L
            )
            if (resp.statusCode in 200..399 && resp.body.startsWith("{")) {
                parseYouTubeVideosFromJson(json.parseToJsonElement(resp.body), site.id, site.name, genreName)
            } else emptyList()
        }.getOrDefault(emptyList())

        if (apiItems.isNotEmpty()) return apiItems

        return runCatching {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val resp = fetchUrl(
                "https://www.youtube.com/results?search_query=$encoded",
                site.customHeaders,
                preferDesktopUa = true,
                timeoutMs = 7_500L
            )
            val dataJson = extractYtInitialDataJson(resp.body) ?: return emptyList()
            parseYouTubeVideosFromJson(json.parseToJsonElement(dataJson), site.id, site.name, genreName)
        }.getOrDefault(emptyList())
    }

    private fun extractYtInitialDataJson(html: String): String? {
        val markers = listOf("var ytInitialData = ", "window[\"ytInitialData\"] = ", "ytInitialData = ")
        for (marker in markers) {
            val idx = html.indexOf(marker)
            if (idx < 0) continue
            val start = idx + marker.length
            if (start >= html.length) continue
            if (html[start] == '\'') {
                val end = html.indexOf("';", start + 1)
                if (end > start) {
                    return UniversalAdBlocker.decodeJsEscapes(html.substring(start + 1, end))
                }
            } else if (html[start] == '{') {
                val extracted = extractBalancedJsonObject(html, start)
                if (extracted != null) return extracted
            }
        }
        return null
    }

    private fun parseYouTubeVideosFromJson(
        root: JsonElement,
        siteId: String,
        siteName: String,
        genre: String
    ): List<MediaSummary> {
        val results = mutableListOf<MediaSummary>()
        val seenIds = HashSet<String>()

        fun extractText(el: JsonElement?): String {
            if (el == null) return ""
            if (el is JsonPrimitive) return el.contentOrNull.orEmpty()
            if (el is JsonObject) {
                (el["simpleText"] as? JsonPrimitive)?.contentOrNull?.let { return it }
                (el["runs"] as? JsonArray)?.let { runs ->
                    return runs.mapNotNull { (it as? JsonObject)?.get("text")?.let { t -> (t as? JsonPrimitive)?.contentOrNull } }.joinToString("")
                }
            }
            return ""
        }

        fun walk(el: JsonElement) {
            if (results.size >= 36) return
            when (el) {
                is JsonObject -> {
                    val videoId = (el["videoId"] as? JsonPrimitive)?.contentOrNull
                    val titleText = extractText(el["title"]).ifBlank { extractText(el["headline"]) }
                    if (videoId != null && videoId.length == 11 && titleText.isNotBlank() && seenIds.add(videoId)) {
                        val thumb = (((el["thumbnail"] as? JsonObject)?.get("thumbnails") as? JsonArray)?.lastOrNull()
                            as? JsonObject)?.get("url")?.let { (it as? JsonPrimitive)?.contentOrNull }
                            ?.let { if (it.startsWith("//")) "https:$it" else it }
                            ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
                        val watchUrl = "https://www.youtube.com/watch?v=$videoId"
                        results.add(
                            MediaSummary(
                                id = "${siteId}_$videoId",
                                providerId = siteId,
                                providerName = siteName,
                                title = cleanText(titleText),
                                url = watchUrl,
                                type = MediaType.OTHER,
                                posterUrl = thumb,
                                backdropUrl = "https://i.ytimg.com/vi/$videoId/maxresdefault.jpg",
                                qualityLabel = "HD",
                                genres = listOf(genre)
                            )
                        )
                    }
                    el.values.forEach { walk(it) }
                }
                is JsonArray -> el.forEach { walk(it) }
                else -> Unit
            }
        }

        walk(root)
        return results
    }

    private fun loadYouTubeDetails(site: UniversalScraperSite, url: String): MediaDetails {
        val videoId = extractYouTubeVideoId(url)
            ?: return MediaDetails(
                id = "${site.id}_${sha1Short(url)}",
                providerId = site.id,
                providerName = site.name,
                title = "YouTube Video",
                url = url,
                type = MediaType.OTHER,
                playDataUrl = url
            )

        val watchUrl = "https://www.youtube.com/watch?v=$videoId"
        var title = "YouTube Video"
        var plot: String? = null
        var author: String? = null
        var durationMin: Int? = null
        var poster = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
        val backdrop = "https://i.ytimg.com/vi/$videoId/maxresdefault.jpg"

        runCatching {
            val payload = """{"context":{"client":{"clientName":"ANDROID_VR","clientVersion":"1.60.19","androidSdkVersion":32,"hl":"en","gl":"US"}},"videoId":"$videoId"}"""
            val resp = postJson("https://www.youtube.com/youtubei/v1/player?prettyPrint=false", payload, timeoutMs = 8_000L)
            val vd = (json.parseToJsonElement(resp.body) as? JsonObject)?.get("videoDetails") as? JsonObject
            if (vd != null) {
                (vd["title"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { title = it }
                (vd["shortDescription"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { plot = it.take(600) }
                (vd["author"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { author = it }
                (vd["lengthSeconds"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()?.let { durationMin = (it / 60).coerceAtLeast(1) }
                (((vd["thumbnail"] as? JsonObject)?.get("thumbnails") as? JsonArray)?.lastOrNull() as? JsonObject)
                    ?.get("url")?.let { (it as? JsonPrimitive)?.contentOrNull }?.let { poster = it }
            }
        }

        return MediaDetails(
            id = "${site.id}_$videoId",
            providerId = site.id,
            providerName = site.name,
            title = title,
            url = watchUrl,
            type = MediaType.OTHER,
            plot = plot,
            posterUrl = poster,
            backdropUrl = backdrop,
            director = author,
            durationMinutes = durationMin,
            tags = listOfNotNull("YouTube", author),
            playDataUrl = watchUrl
        )
    }

    private fun resolveYouTubeStreams(site: UniversalScraperSite, url: String): ResolvedLinks {
        val videoId = extractYouTubeVideoId(url) ?: return ResolvedLinks()
        val streams = mutableListOf<StreamSource>()
        val subtitles = mutableListOf<SubtitleTrack>()
        val seen = HashSet<String>()

        data class ClientProfile(val name: String, val body: String, val ua: String)
        val clients = listOf(
            ClientProfile(
                name = "YouTube VR",
                body = """{"context":{"client":{"clientName":"ANDROID_VR","clientVersion":"1.60.19","deviceMake":"Oculus","deviceModel":"Quest 3","androidSdkVersion":32,"osName":"Android","osVersion":"12L","hl":"en","gl":"US"}},"videoId":"$videoId","contentCheckOk":true,"racyCheckOk":true}""",
                ua = "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
            ),
            ClientProfile(
                name = "YouTube iOS",
                body = """{"context":{"client":{"clientName":"IOS","clientVersion":"20.10.4","deviceMake":"Apple","deviceModel":"iPhone16,2","osName":"iOS","osVersion":"18.3.2.22D82","hl":"en","gl":"US"}},"videoId":"$videoId","contentCheckOk":true,"racyCheckOk":true}""",
                ua = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"
            ),
            ClientProfile(
                name = "YouTube Android",
                body = """{"context":{"client":{"clientName":"ANDROID","clientVersion":"20.10.38","androidSdkVersion":34,"hl":"en","gl":"US"}},"videoId":"$videoId","contentCheckOk":true,"racyCheckOk":true}""",
                ua = "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip"
            )
        )

        for (profile in clients) {
            runCatching {
                val resp = postJson(
                    url = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
                    jsonBody = profile.body,
                    customHeaders = mapOf("User-Agent" to profile.ua),
                    timeoutMs = 7_500L
                )
                if (resp.statusCode !in 200..399) return@runCatching
                val root = json.parseToJsonElement(resp.body) as? JsonObject ?: return@runCatching
                val sd = root["streamingData"] as? JsonObject ?: return@runCatching

                (sd["hlsManifestUrl"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { hls ->
                    if (seen.add(hls)) {
                        streams.add(
                            StreamSource(
                                id = sha1Short(hls),
                                providerId = site.id,
                                providerName = site.name,
                                extractorName = "${profile.name} HLS",
                                url = hls,
                                qualityLabel = "Auto (HLS)",
                                qualityScore = 390,
                                format = StreamFormat.HLS,
                                headers = mapOf("User-Agent" to profile.ua)
                            )
                        )
                    }
                }

                (sd["formats"] as? JsonArray)?.forEach { fEl ->
                    val fo = fEl as? JsonObject ?: return@forEach
                    val streamUrl = (fo["url"] as? JsonPrimitive)?.contentOrNull ?: return@forEach
                    val mime = (fo["mimeType"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                    if (!mime.startsWith("video/", ignoreCase = true)) return@forEach
                    val qLabel = (fo["qualityLabel"] as? JsonPrimitive)?.contentOrNull
                        ?: (fo["height"] as? JsonPrimitive)?.intOrNull?.let { "${it}p" }
                        ?: "HD"
                    if (seen.add(streamUrl)) {
                        streams.add(
                            StreamSource(
                                id = sha1Short(streamUrl),
                                providerId = site.id,
                                providerName = site.name,
                                extractorName = profile.name,
                                url = streamUrl,
                                qualityLabel = qLabel,
                                qualityScore = scoreStream(streamUrl, qLabel, StreamFormat.MP4),
                                format = StreamFormat.MP4,
                                headers = mapOf("User-Agent" to profile.ua)
                            )
                        )
                    }
                }

                (((root["captions"] as? JsonObject)
                    ?.get("playerCaptionsTracklistRenderer") as? JsonObject)
                    ?.get("captionTracks") as? JsonArray)
                    ?.forEach { cEl ->
                        val co = cEl as? JsonObject ?: return@forEach
                        val base = (co["baseUrl"] as? JsonPrimitive)?.contentOrNull ?: return@forEach
                        val lang = (co["languageCode"] as? JsonPrimitive)?.contentOrNull ?: "en"
                        val vttUrl = if (base.contains("fmt=")) base else "$base&fmt=vtt"
                        subtitles.add(SubtitleTrack(url = vttUrl, language = lang, label = lang.uppercase()))
                    }
            }
            if (streams.isNotEmpty()) break
        }

        return ResolvedLinks(
            streams = streams.sortedByDescending { it.qualityScore },
            subtitles = subtitles.distinctBy { it.url }
        )
    }

    // =========================================================================
    //  DIAGNOSTIC TEST
    // =========================================================================

    suspend fun runDiagnosticTest(site: UniversalScraperSite): UniversalScraperTestResult {
        val start = System.currentTimeMillis()
        val notes = mutableListOf<String>()
        return runCatching {
            val rows = scrapeCatalog(site, 1)
            val allItems = rows.flatMap { it.items }.distinctBy { it.url }
            notes.add("Catalog extracted ${allItems.size} item(s) across ${rows.size} row(s).")

            val first = allItems.firstOrNull()
            var searchCount = 0
            var detailsOk = false
            var streamsCount = 0
            var sampleStreamUrl: String? = null

            if (first != null) {
                val query = first.title.split(" ").filter { it.length > 2 }.take(2).joinToString(" ")
                    .ifBlank { first.title.take(12) }
                val searchRes = search(site, query, 1)
                searchCount = searchRes.size
                notes.add("Search for \"$query\" matched $searchCount item(s).")

                val details = loadDetails(site, first.url)
                detailsOk = details.title.isNotBlank()
                if (details.episodes.isNotEmpty()) {
                    notes.add("Details loaded ${details.episodes.size} episode(s) across ${details.seasons.size.coerceAtLeast(1)} season(s).")
                }
                val playTarget = details.episodes.firstOrNull()?.dataUrl ?: details.playDataUrl ?: first.url

                val links = resolveCleanLinks(site, playTarget, 20_000L)
                streamsCount = links.streams.size
                sampleStreamUrl = links.streams.firstOrNull()?.url
                notes.add("Clean stream extractor found $streamsCount stream(s).")
            }

            UniversalScraperTestResult(
                ok = allItems.isNotEmpty(),
                catalogCount = allItems.size,
                searchCount = searchCount,
                detailsOk = detailsOk,
                streamsCount = streamsCount,
                blockedAdsCount = 0,
                sampleTitle = first?.title,
                sampleStreamUrl = sampleStreamUrl,
                durationMs = System.currentTimeMillis() - start,
                notes = notes
            )
        }.getOrElse { err ->
            if (err is CancellationException) throw err
            UniversalScraperTestResult(
                ok = false,
                durationMs = System.currentTimeMillis() - start,
                notes = listOf(err.message ?: "Diagnostic test failed")
            )
        }
    }

    // =========================================================================
    //  CARD / STRUCTURED DATA / POSTER / SCRIPT EXTRACTION PIPELINE
    // =========================================================================

    private fun extractBestPatternAndItems(
        doc: Document,
        rawHtml: String,
        baseUrl: String,
        originUrl: String,
        siteId: String,
        siteName: String,
        mediaHint: MediaType,
        isWordPress: Boolean,
        customHeaders: Map<String, String>,
        page: Int = 1
    ): Triple<List<MediaSummary>, PatternPreset?, String> {
        var bestPattern: PatternPreset? = null
        var bestItems = emptyList<MediaSummary>()
        var method = "Universal Heuristic"

        for (pat in knownPatterns) {
            val found = extractCards(
                doc = doc,
                baseUrl = baseUrl,
                siteId = siteId,
                siteName = siteName,
                mediaHint = mediaHint,
                stripRedirects = true,
                selectors = UniversalScraperSelectors(
                    cardSelector = pat.cardSelector,
                    titleSelector = pat.titleSelector,
                    linkSelector = pat.linkSelector,
                    posterSelector = pat.posterSelector,
                    yearSelector = pat.yearSelector,
                    qualitySelector = pat.qualitySelector
                ),
                customHeaders = customHeaders
            )
            if (found.size > bestItems.size) {
                bestItems = found
                bestPattern = pat
                method = "Template: ${pat.name}"
            }
        }

        if (bestItems.size < 4) {
            val structured = extractStructuredDataItems(doc, rawHtml, baseUrl, siteId, siteName, mediaHint, customHeaders)
            if (structured.size > bestItems.size) {
                bestItems = structured
                method = "Structured JSON-LD / Hydration"
            }
        }

        if (bestItems.size < 4 && isWordPress) {
            val wpItems = tryWordPressJson(originUrl, siteId, siteName, mediaHint, page, null, customHeaders)
            if (wpItems.size > bestItems.size) {
                bestItems = wpItems
                method = "WP-JSON REST Catalog"
            }
        }

        if (bestItems.size < 4) {
            val fallback = extractFallbackAnchorCards(doc, baseUrl, siteId, siteName, mediaHint, true, customHeaders)
            if (fallback.size > bestItems.size) {
                bestItems = fallback
                method = "Semantic Poster-Link Heuristic"
            }
        }

        return Triple(bestItems, bestPattern, method)
    }

    private fun extractAnyCatalogItems(
        doc: Document,
        rawHtml: String,
        baseUrl: String,
        siteId: String,
        siteName: String,
        mediaHint: MediaType,
        stripRedirects: Boolean,
        customHeaders: Map<String, String>
    ): Pair<List<MediaSummary>, String> {
        var best = emptyList<MediaSummary>()
        var label = "Universal Heuristic"

        for (pat in knownPatterns) {
            val c = extractCards(
                doc, baseUrl, siteId, siteName, mediaHint, stripRedirects,
                UniversalScraperSelectors(
                    cardSelector = pat.cardSelector,
                    titleSelector = pat.titleSelector,
                    linkSelector = pat.linkSelector,
                    posterSelector = pat.posterSelector,
                    yearSelector = pat.yearSelector,
                    qualitySelector = pat.qualitySelector
                ),
                customHeaders
            )
            if (c.size > best.size) {
                best = c
                label = pat.name
            }
        }
        if (best.size < 4) {
            val sd = extractStructuredDataItems(doc, rawHtml, baseUrl, siteId, siteName, mediaHint, customHeaders)
            if (sd.size > best.size) {
                best = sd
                label = "Structured Data"
            }
        }
        if (best.size < 4) {
            val fb = extractFallbackAnchorCards(doc, baseUrl, siteId, siteName, mediaHint, stripRedirects, customHeaders)
            if (fb.size > best.size) {
                best = fb
                label = "Semantic Heuristic"
            }
        }
        return best to label
    }

    private fun extractStructuredDataItems(
        doc: Document,
        rawHtml: String,
        baseUrl: String,
        siteId: String,
        siteName: String,
        mediaHint: MediaType,
        customHeaders: Map<String, String>
    ): List<MediaSummary> {
        val items = mutableListOf<MediaSummary>()
        val seen = HashSet<String>()

        fun addCandidate(title: String?, rawUrl: String?, rawPoster: String?) {
            val cleanTitle = cleanText(title)
            val resolvedUrl = rawUrl?.let { UniversalAdBlocker.resolveAbsoluteUrl(it, baseUrl) } ?: return
            if (cleanTitle.length !in 2..160 || isLikelyNavOrNoise(resolvedUrl, cleanTitle, baseUrl)) return
            if (!seen.add(resolvedUrl)) return
            val poster = rawPoster?.let { UniversalAdBlocker.normalizePosterUrl(it, baseUrl) }
            items.add(
                MediaSummary(
                    id = "${siteId}_${sha1Short(resolvedUrl)}",
                    providerId = siteId,
                    providerName = siteName,
                    title = cleanTitle,
                    url = resolvedUrl,
                    type = inferMediaType(cleanTitle, mediaHint),
                    posterUrl = poster,
                    posterHeaders = buildPosterHeaders(poster, baseUrl, customHeaders),
                    year = inferYear(cleanTitle),
                    qualityLabel = inferQuality(cleanTitle)
                )
            )
        }

        fun walkJson(el: JsonElement) {
            if (items.size >= 48) return
            when (el) {
                is JsonObject -> {
                    val title = (el["title"] as? JsonPrimitive)?.contentOrNull
                        ?: (el["name"] as? JsonPrimitive)?.contentOrNull
                    val link = (el["url"] as? JsonPrimitive)?.contentOrNull
                        ?: (el["href"] as? JsonPrimitive)?.contentOrNull
                        ?: (el["link"] as? JsonPrimitive)?.contentOrNull
                    val imgEl = el["image"] ?: el["poster"] ?: el["poster_path"] ?: el["thumbnailUrl"] ?: el["thumbnail"] ?: el["cover"]
                    val poster = when (imgEl) {
                        is JsonPrimitive -> imgEl.contentOrNull?.let { p ->
                            if (p.startsWith("/") && p.endsWith(".jpg") && p.length < 40) "https://image.tmdb.org/t/p/w500$p" else p
                        }
                        is JsonObject -> (imgEl["url"] as? JsonPrimitive)?.contentOrNull
                        is JsonArray -> imgEl.firstOrNull()?.let { first ->
                            when (first) {
                                is JsonPrimitive -> first.contentOrNull
                                is JsonObject -> (first["url"] as? JsonPrimitive)?.contentOrNull
                                else -> null
                            }
                        }
                        else -> null
                    }
                    if (!title.isNullOrBlank() && !link.isNullOrBlank() && !poster.isNullOrBlank()) {
                        addCandidate(title, link, poster)
                    }
                    el.values.forEach { walkJson(it) }
                }
                is JsonArray -> el.forEach { walkJson(it) }
                else -> Unit
            }
        }

        doc.select("script[type='application/ld+json'], script#__NEXT_DATA__, script#__NUXT_DATA__").forEach { script ->
            val data = script.data().trim()
            if (data.startsWith("{") || data.startsWith("[")) {
                runCatching { walkJson(json.parseToJsonElement(data)) }
            }
        }

        return items
    }

    private fun scanTextForDirectMediaUrls(
        rawText: String,
        providerId: String,
        providerName: String,
        extractorName: String,
        referer: String,
        userAgent: String
    ): ResolvedLinks {
        val streams = mutableListOf<StreamSource>()
        val subtitles = mutableListOf<SubtitleTrack>()
        val seen = HashSet<String>()

        val chunks = buildList {
            add(rawText)
            if (rawText.contains("\\x") || rawText.contains("\\u") || rawText.contains("fromCharCode")) {
                add(UniversalAdBlocker.decodeJsEscapes(rawText))
            }
            addAll(UniversalAdBlocker.unpackPackerJs(rawText))
            addAll(UniversalAdBlocker.extractBase64DecodedStrings(rawText))
        }

        val mediaRegex = Regex(
            """https?://[^\s"'<>\\`]+?(?:\.(?:m3u8|mp4|mkv|webm|mpd)|/master\.txt|/playlist\.txt|/index-v1-a1\.txt)(?:\?[^\s"'<>\\`]*)?""",
            RegexOption.IGNORE_CASE
        )
        val fileJsonRegex = Regex(
            """["']?(?:file|src|source|hls|hls2|hls3|hls4|videoSource|securedLink|streamUrl|stream_url|m3u8|mp4|url)["']?\s*[:=]\s*["'](https?://[^"']+)["']""",
            RegexOption.IGNORE_CASE
        )
        val subRegex = Regex(
            """https?://[^\s"'<>\\`]+?\.(?:vtt|srt|ass)(?:\?[^\s"'<>\\`]*)?""",
            RegexOption.IGNORE_CASE
        )

        val headers = LinkedHashMap<String, String>().apply {
            put("User-Agent", userAgent)
            if (referer.isNotBlank()) {
                put("Referer", referer)
                runCatching { put("Origin", originOf(referer)) }
            }
        }

        fun recordStream(url: String) {
            val clean = url.trim().replace("\\/", "/").replace("&amp;", "&")
            if (UniversalAdBlocker.isAdOrTrackerUrl(clean) || !seen.add(clean)) return
            val format = if (clean.contains(".txt", true) && (clean.contains("master", true) || clean.contains("index", true) || clean.contains("hls", true))) {
                StreamFormat.HLS
            } else {
                classifyFormat(clean)
            }
            val q = inferQuality(clean) ?: "Auto"
            streams.add(
                StreamSource(
                    id = sha1Short(clean),
                    providerId = providerId,
                    providerName = providerName,
                    extractorName = extractorName,
                    url = clean,
                    qualityLabel = q,
                    qualityScore = scoreStream(clean, q, format),
                    format = format,
                    headers = headers,
                    referer = referer
                )
            )
        }

        for (raw in chunks) {
            val chunk = raw.replace("\\/", "/")
            mediaRegex.findAll(chunk).forEach { m -> recordStream(m.value) }
            fileJsonRegex.findAll(chunk).forEach { m ->
                val url = m.groupValues[1]
                if (isDirectMediaUrl(url) ||
                    url.contains("m3u8", ignoreCase = true) ||
                    url.contains("/hls/", ignoreCase = true) ||
                    url.contains("/master", ignoreCase = true) ||
                    url.contains("mime=video", ignoreCase = true)
                ) {
                    recordStream(url)
                }
            }
            subRegex.findAll(chunk).forEach { m ->
                val url = m.value
                if (!UniversalAdBlocker.isAdOrTrackerUrl(url) && seen.add(url)) {
                    subtitles.add(SubtitleTrack(url = url, language = "en", label = "Subtitle", headers = headers))
                }
            }
        }
        return ResolvedLinks(streams = streams, subtitles = subtitles)
    }

    private fun extractCards(
        doc: Document,
        baseUrl: String,
        siteId: String,
        siteName: String,
        mediaHint: MediaType,
        stripRedirects: Boolean,
        selectors: UniversalScraperSelectors,
        customHeaders: Map<String, String>
    ): List<MediaSummary> {
        val cardSel = selectors.cardSelector.trim()
        if (cardSel.isEmpty()) return emptyList()

        val items = mutableListOf<MediaSummary>()
        val seen = HashSet<String>()

        doc.select(cardSel).forEach { card ->
            if (card.closest("header, nav, footer, .menu, .navbar") != null) return@forEach

            val rawHref = selectors.linkSelector.takeIf { it.isNotBlank() }
                ?.let { card.selectFirst(it)?.attr("href") }
                ?.takeIf { it.isNotBlank() }
                ?: card.selectFirst("a.lnk-blk[href]")?.attr("href")?.takeIf { it.isNotBlank() }
                ?: card.selectFirst("a[href]")?.attr("href")?.takeIf { it.isNotBlank() }
                ?: card.takeIf { it.tagName() == "a" }?.attr("href")?.takeIf { it.isNotBlank() }
                ?: return@forEach

            val resolved = if (stripRedirects) {
                UniversalAdBlocker.unwrapRedirectUrl(rawHref, baseUrl).url
            } else {
                UniversalAdBlocker.resolveAbsoluteUrl(rawHref, baseUrl) ?: return@forEach
            }
            if (!seen.add(resolved)) return@forEach

            val title = selectors.titleSelector.takeIf { it.isNotBlank() }
                ?.let { cleanText(card.selectFirst(it)?.text()) }
                ?.takeIf { it.isNotBlank() }
                ?: cleanText(card.selectFirst("a[title]")?.attr("title")).takeIf { it.isNotBlank() }
                ?: cleanText(card.selectFirst("img")?.attr("alt")).takeIf { it.isNotBlank() }
                ?: cleanText(card.selectFirst("h1,h2,h3,h4")?.text()).takeIf { it.isNotBlank() }
                ?: cleanText(card.selectFirst("a[href]")?.text())

            if (isLikelyNavOrNoise(resolved, title, baseUrl)) return@forEach

            // Bulletproof multi-pass poster lookup inside card (handles lazy-load, <picture>, Next.js, CSS bg, parent)
            val posterUrl = findBestPosterInContainer(card, selectors.posterSelector, baseUrl)

            val cardText = cleanText(card.text())
            val yearText = selectors.yearSelector.takeIf { it.isNotBlank() }?.let { cleanText(card.select(it).text()) }.orEmpty()
            val qualityText = selectors.qualitySelector.takeIf { it.isNotBlank() }?.let { cleanText(card.select(it).text()) }.orEmpty()

            items.add(
                MediaSummary(
                    id = "${siteId}_${sha1Short(resolved)}",
                    providerId = siteId,
                    providerName = siteName,
                    title = title,
                    url = resolved,
                    type = inferMediaType("$title $cardText", mediaHint),
                    posterUrl = posterUrl,
                    posterHeaders = buildPosterHeaders(posterUrl, baseUrl, customHeaders),
                    year = inferYear("$yearText $title $cardText"),
                    qualityLabel = inferQuality("$qualityText $title $cardText")
                )
            )
        }
        return items
    }

    private fun extractFallbackAnchorCards(
        doc: Document,
        baseUrl: String,
        siteId: String,
        siteName: String,
        mediaHint: MediaType,
        stripRedirects: Boolean,
        customHeaders: Map<String, String>
    ): List<MediaSummary> {
        val items = mutableListOf<MediaSummary>()
        val seen = HashSet<String>()

        fun processAnchorAndContainer(a: Element, container: Element) {
            val rawHref = a.attr("href").takeIf { it.isNotBlank() } ?: return
            val resolved = if (stripRedirects) {
                UniversalAdBlocker.unwrapRedirectUrl(rawHref, baseUrl).url
            } else {
                UniversalAdBlocker.resolveAbsoluteUrl(rawHref, baseUrl) ?: return
            }
            if (!seen.add(resolved)) return

            val posterUrl = findBestPosterInContainer(container, "", baseUrl) ?: return

            val title = cleanText(container.selectFirst("h1,h2,h3,h4,.entry-title,.title,.tt,.film-name")?.text())
                .ifBlank { cleanText(a.attr("title")) }
                .ifBlank { cleanText(container.selectFirst("img")?.attr("alt")) }
                .ifBlank { cleanText(a.text()) }

            if (isLikelyNavOrNoise(resolved, title, baseUrl)) return

            items.add(
                MediaSummary(
                    id = "${siteId}_${sha1Short(resolved)}",
                    providerId = siteId,
                    providerName = siteName,
                    title = title,
                    url = resolved,
                    type = inferMediaType(title, mediaHint),
                    posterUrl = posterUrl,
                    posterHeaders = buildPosterHeaders(posterUrl, baseUrl, customHeaders),
                    year = inferYear(title),
                    qualityLabel = inferQuality(title)
                )
            )
        }

        doc.select("main a[href], #content a[href], .content a[href], body a[href]").forEach { a ->
            if (a.closest("header, nav, footer, .menu, .navbar, .sidebar") != null) return@forEach
            if (a.selectFirst("img") != null) {
                processAnchorAndContainer(a, a)
            }
        }

        if (items.size < 6) {
            doc.select("article, li, [class*='card'], [class*='item'], [class*='post']").forEach { box ->
                if (box.closest("header, nav, footer, .menu, .navbar, .sidebar") != null) return@forEach
                val a = box.selectFirst("a.lnk-blk[href], a[href]") ?: return@forEach
                if (findBestPosterInContainer(box, "", baseUrl) != null) {
                    processAnchorAndContainer(a, box)
                }
            }
        }

        return items.take(60)
    }

    private fun tryWordPressJson(
        originUrl: String,
        siteId: String,
        siteName: String,
        mediaHint: MediaType,
        page: Int,
        searchQuery: String?,
        customHeaders: Map<String, String>
    ): List<MediaSummary> {
        val endpoints = listOf("posts", "movies", "tvshows", "anime", "series")
        for (ep in endpoints) {
            val found = runCatching {
                val sb = StringBuilder("${originUrl.trimEnd('/')}/wp-json/wp/v2/$ep?_embed=1&per_page=24&page=$page")
                if (!searchQuery.isNullOrBlank()) {
                    sb.append("&search=").append(URLEncoder.encode(searchQuery, "UTF-8"))
                }
                val res = fetchUrl(sb.toString(), customHeaders, timeoutMs = 7_500L)
                if (res.statusCode != 200 || !res.contentType.contains("json", ignoreCase = true)) {
                    return@runCatching emptyList()
                }
                val arr = json.parseToJsonElement(res.body) as? JsonArray ?: return@runCatching emptyList()
                arr.mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    val link = (obj["link"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                    val rawTitleHtml = (obj["title"] as? JsonObject)?.get("rendered")?.let { (it as? JsonPrimitive)?.contentOrNull } ?: return@mapNotNull null
                    val title = cleanText(Jsoup.parse(rawTitleHtml).text())
                    if (title.isBlank()) return@mapNotNull null
                    val poster = (((obj["_embedded"] as? JsonObject)
                        ?.get("wp:featuredmedia") as? JsonArray)
                        ?.firstOrNull() as? JsonObject)
                        ?.get("source_url")?.let { (it as? JsonPrimitive)?.contentOrNull }
                        ?.let { UniversalAdBlocker.normalizePosterUrl(it, originUrl) }
                    MediaSummary(
                        id = "${siteId}_${sha1Short(link)}",
                        providerId = siteId,
                        providerName = siteName,
                        title = title,
                        url = link,
                        type = inferMediaType(title, mediaHint),
                        posterUrl = poster,
                        posterHeaders = buildPosterHeaders(poster, originUrl, customHeaders),
                        year = inferYear(title),
                        qualityLabel = inferQuality(title)
                    )
                }
            }.getOrDefault(emptyList())
            if (found.isNotEmpty()) return found
        }
        return emptyList()
    }

    // =========================================================================
    //  BULLETPROOF POSTER RESOLUTION & SMART IMAGE HEADERS
    // =========================================================================

    private fun findBestPosterInContainer(
        container: Element,
        posterSelector: String,
        baseUrl: String
    ): String? {
        if (posterSelector.isNotBlank()) {
            runCatching {
                container.select(posterSelector).forEach { el ->
                    resolveImageUrl(el, baseUrl)?.let { return it }
                }
            }
        }
        // Scan all <img> elements in container (preferring first real non-SVG non-placeholder image)
        container.select("img").forEach { img ->
            resolveImageUrl(img, baseUrl)?.let { return it }
        }
        // Scan <picture><source>
        container.select("picture source[srcset], picture source[data-srcset]").forEach { src ->
            val best = extractBestSrcsetUrl(src.attr("data-srcset").ifBlank { src.attr("srcset") })
            if (!best.isNullOrBlank()) {
                UniversalAdBlocker.normalizePosterUrl(best, baseUrl)?.let { return it }
            }
        }
        // Scan CSS background-image / data-bg / data-poster / data-image
        resolveBackgroundImageUrl(container, baseUrl)?.let { return it }

        // If container itself is an <a> with no nested img, inspect its immediate parent box
        if (container.tagName().equals("a", ignoreCase = true)) {
            val parent = container.parent()
            if (parent != null && parent.select("a[href]").size <= 3) {
                parent.selectFirst("img")?.let { resolveImageUrl(it, baseUrl) }?.let { return it }
                resolveBackgroundImageUrl(parent, baseUrl)?.let { return it }
            }
        }
        return null
    }

    private fun resolveImageUrl(el: Element, baseUrl: String): String? {
        if (!el.tagName().equals("img", ignoreCase = true) && !el.tagName().equals("source", ignoreCase = true)) {
            resolveBackgroundImageUrl(el, baseUrl)?.let { return it }
        }

        val srcsetUrl = extractBestSrcsetUrl(el.attr("data-srcset").ifBlank { el.attr("srcset") })
        val pictureSrcset = el.parent()?.takeIf { it.tagName().equals("picture", ignoreCase = true) }
            ?.selectFirst("source[srcset], source[data-srcset]")
            ?.let { extractBestSrcsetUrl(it.attr("data-srcset").ifBlank { it.attr("srcset") }) }

        val candidates = listOfNotNull(
            el.attr("data-src").takeIf { it.isNotBlank() },
            el.attr("data-lazy-src").takeIf { it.isNotBlank() },
            el.attr("data-lazy").takeIf { it.isNotBlank() },
            el.attr("data-original").takeIf { it.isNotBlank() },
            el.attr("data-src-retina").takeIf { it.isNotBlank() },
            el.attr("data-cfsrc").takeIf { it.isNotBlank() },
            el.attr("data-img").takeIf { it.isNotBlank() },
            el.attr("data-image").takeIf { it.isNotBlank() },
            el.attr("data-poster").takeIf { it.isNotBlank() },
            el.attr("data-cover").takeIf { it.isNotBlank() },
            el.attr("data-thumb").takeIf { it.isNotBlank() },
            el.attr("data-url").takeIf { it.isNotBlank() },
            el.attr("data-echo").takeIf { it.isNotBlank() },
            el.attr("data-ll-src").takeIf { it.isNotBlank() },
            el.attr("data-b-src").takeIf { it.isNotBlank() },
            el.attr("lazy-src").takeIf { it.isNotBlank() },
            el.attr("data-bg").takeIf { it.isNotBlank() },
            el.attr("data-background").takeIf { it.isNotBlank() },
            pictureSrcset,
            srcsetUrl,
            el.attr("src").takeIf { it.isNotBlank() }
        )

        for (c in candidates) {
            val normalized = UniversalAdBlocker.normalizePosterUrl(c, baseUrl) ?: continue
            return normalized
        }
        return null
    }

    private fun resolveBackgroundImageUrl(el: Element, baseUrl: String): String? {
        val directAttrs = listOf("data-bg", "data-background", "data-background-image", "data-poster", "data-image", "poster")
        for (attr in directAttrs) {
            val v = el.attr(attr).trim()
            if (v.isNotBlank()) {
                UniversalAdBlocker.normalizePosterUrl(v, baseUrl)?.let { return it }
            }
        }
        val styled = if (el.attr("style").contains("url(", ignoreCase = true)) {
            el
        } else {
            el.selectFirst("[style*='url('], [data-bg], [data-background], [data-poster]")
        } ?: return null

        val styleAttr = styled.attr("style")
        val m = Regex("""url\(\s*['"]?([^'")]+)['"]?\s*\)""", RegexOption.IGNORE_CASE).find(styleAttr)
        val raw = m?.groupValues?.getOrNull(1)?.trim()
            ?: styled.attr("data-bg").ifBlank { styled.attr("data-background") }.ifBlank { styled.attr("data-poster") }.trim()
        if (raw.isBlank()) return null
        return UniversalAdBlocker.normalizePosterUrl(raw, baseUrl)
    }

    /**
     * Builds reliable headers for Coil image loading:
     * - Always includes Chrome User-Agent + image Accept header (fixes Cloudflare/CDN 403 blank posters!)
     * - Sends Referer ONLY when poster shares the site's root domain or is a hotlink-checked host
     *   (avoids cross-origin Referer 403 blocks on AniList / TMDB / MAL / external CDNs!)
     * - Attaches live WebView Cookie if available for the poster's host
     */
    private fun buildPosterHeaders(
        posterUrl: String?,
        pageBaseUrl: String,
        customHeaders: Map<String, String>
    ): Map<String, String> {
        if (posterUrl.isNullOrBlank()) return emptyMap()
        val headers = LinkedHashMap<String, String>()
        headers["User-Agent"] = customHeaders["User-Agent"]?.takeIf { it.isNotBlank() } ?: DESKTOP_UA
        headers["Accept"] = "image/webp,image/apng,image/jpeg,image/png,image/*,*/*;q=0.8"

        val posterHost = hostOf(posterUrl).lowercase()
        val pageHost = hostOf(pageBaseUrl).lowercase()
        val sameRoot = posterHost == pageHost ||
            posterHost.endsWith(".$pageHost") ||
            pageHost.endsWith(".$posterHost") ||
            rootDomainOf(posterHost) == rootDomainOf(pageHost)

        val needsReferer = sameRoot ||
            posterHost.contains("animepahe") ||
            posterHost.contains("kwik") ||
            posterHost.contains("gogocdn") ||
            posterHost.contains("aniflix") ||
            posterHost.contains("anirex") ||
            posterHost.contains("bollyflix") ||
            posterHost.contains("animesalt")

        if (needsReferer) {
            headers["Referer"] = originOf(pageBaseUrl) + "/"
        }

        runCatching {
            val cookie = CookieManager.getInstance()?.getCookie(posterUrl)
            if (!cookie.isNullOrBlank()) headers["Cookie"] = cookie
        }
        return headers
    }

    private fun rootDomainOf(host: String): String {
        val parts = host.split('.').filter { it.isNotBlank() }
        return if (parts.size >= 2) "${parts[parts.size - 2]}.${parts.last()}" else host
    }

    // =========================================================================
    //  UTILITIES & HEURISTIC HELPERS
    // =========================================================================

    private fun detectLandingGateUrl(doc: Document, currentUrl: String): String? {
        for (el in doc.select("a[href], a[onclick], button[onclick]")) {
            val text = cleanText(el.text()).lowercase()
            val href = el.attr("href")
            val onclick = el.attr("onclick")
            val isGateText = text.contains("view full site") ||
                text.contains("enter site") ||
                text.contains("visit homepage") ||
                text.contains("visit old homepage") ||
                text.contains("go to homepage") ||
                text.contains("continue to site") ||
                text == "home" ||
                text == "enter"
            val isGateHref = Regex("""\?re=[a-z0-9_-]+""", RegexOption.IGNORE_CASE).containsMatchIn(href) ||
                Regex("""/home/?$""", RegexOption.IGNORE_CASE).containsMatchIn(href)
            if (isGateText || isGateHref) {
                if (href.isNotBlank() && href != "#") {
                    UniversalAdBlocker.resolveAbsoluteUrl(href, currentUrl)?.let { return it }
                }
                val m = Regex("""location\.href\s*=\s*['"]([^'"]+)['"]""", RegexOption.IGNORE_CASE).find(onclick)
                val target = m?.groupValues?.getOrNull(1)
                if (!target.isNullOrBlank()) {
                    UniversalAdBlocker.resolveAbsoluteUrl(target, currentUrl)?.let { return it }
                }
            }
        }
        return null
    }

    private fun detectSearchTemplate(doc: Document, originUrl: String): String {
        val form = doc.selectFirst("form[role='search'], form[action*='search'], form:has(input[name='s']), form:has(input[type='search'])")
        if (form != null) {
            val action = form.attr("action").ifBlank { "/" }
            val inputName = form.selectFirst("input[name='s'], input[name='q'], input[name='keyword'], input[type='search'], input[type='text']")
                ?.attr("name")
                ?.ifBlank { "s" } ?: "s"
            val abs = UniversalAdBlocker.resolveAbsoluteUrl(action, originUrl)
            if (abs != null) {
                val u = URI(abs)
                return "${u.scheme}://${u.authority}${u.path.ifBlank { "/" }}?$inputName={query}"
            }
        }
        return "${originUrl.trimEnd('/')}/?s={query}"
    }

    private fun extractSiteTitle(doc: Document, originUrl: String): String {
        val ogSite = doc.selectFirst("meta[property='og:site_name']")?.attr("content")?.trim()
        if (!ogSite.isNullOrBlank() && ogSite.length <= 36) return ogSite
        val titleHead = doc.title().split(Regex("[|\\-–—:]")).firstOrNull()?.trim()
        if (!titleHead.isNullOrBlank() && titleHead.length <= 36) return titleHead
        return runCatching {
            URI(originUrl).host.removePrefix("www.").substringBefore('.')
                .replaceFirstChar { it.uppercaseChar() }
        }.getOrDefault("Custom Site")
    }

    private fun inferSiteMediaHint(title: String, baseUrl: String, doc: Document): MediaType {
        val combined = "$title $baseUrl ${doc.selectFirst("meta[name='description']")?.attr("content").orEmpty()}".lowercase()
        return when {
            combined.contains("anime") || combined.contains("cartoon") || combined.contains("donghua") || combined.contains("anirex") || combined.contains("aniflix") -> MediaType.ANIME
            combined.contains("series") && !combined.contains("movie") -> MediaType.TV_SERIES
            combined.contains("movie") || combined.contains("flix") || combined.contains("hdhub") || combined.contains("film") || combined.contains("mkv") -> MediaType.MOVIE
            else -> MediaType.MOVIE
        }
    }

    private fun extractBestSrcsetUrl(srcset: String): String? {
        if (srcset.isBlank()) return null
        val entries = srcset.split(",").mapNotNull { part ->
            val tokens = part.trim().split(Regex("\\s+"))
            val url = tokens.firstOrNull()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val weight = tokens.getOrNull(1)?.let { Regex("""\d+""").find(it)?.value?.toIntOrNull() } ?: 0
            url to weight
        }
        return entries.maxByOrNull { it.second }?.first
    }

    private fun extractBalancedJsonObject(source: String, startIndex: Int): String? {
        var depth = 0
        var inString = false
        var escaped = false
        for (i in startIndex until source.length) {
            val ch = source[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
            } else {
                when (ch) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) return source.substring(startIndex, i + 1)
                    }
                }
            }
        }
        return null
    }

    private fun isDirectMediaUrl(url: String): Boolean =
        Regex("""\.(?:m3u8|mp4|mkv|webm|mpd)(?:\?|$)""", RegexOption.IGNORE_CASE).containsMatchIn(url)

    private fun looksLikeEmbedOrMirrorHost(url: String): Boolean {
        val lower = url.lowercase()
        return directStreamHostHints.any { lower.contains(it) } ||
            lower.contains("/embed") ||
            lower.contains("/player") ||
            lower.contains("trembed=")
    }

    private fun isLikelyNavOrNoise(url: String, title: String, baseUrl: String): Boolean {
        if (title.length < 2 || title.length > 180) return true
        if (UniversalAdBlocker.isAdOrTrackerUrl(url) || UniversalAdBlocker.isAdLabel(title)) return true
        if (UniversalAdBlocker.isStreamingBrandFilterCard(url, title)) return true
        val u = runCatching { URI(url) }.getOrNull() ?: return true
        val b = runCatching { URI(baseUrl) }.getOrNull()
        val path = u.path.orEmpty().lowercase()
        if (path.isEmpty() || path == "/" || (b != null && path == b.path?.lowercase() && u.query == null)) return true
        if (navBlacklist.any { path.contains(it) }) return true
        val lt = title.lowercase()
        return lt in setOf("home", "movies", "series", "anime", "login", "sign in", "next", "previous", "read more", "view all", "see more", "trailer", "watch")
    }

    private fun cleanSectionHeading(raw: String?): String =
        (raw ?: "")
            .replace(Regex("""\b(view all|see all|more|show more)\b""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim(':', '-', '·', '•', '»', '›', '>')

    private fun cleanText(raw: String?): String =
        (raw ?: "")
            .replace(Regex("\\s+"), " ")
            .replace(Regex("^Download\\s+", RegexOption.IGNORE_CASE), "")
            .trim()

    private fun inferYear(text: String): Int? =
        Regex("""\b(19\d{2}|20[0-3]\d)\b""").find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()

    private fun inferQuality(text: String): String? =
        Regex("""\b(2160p|4K|UHD|1080p|720p|480p|360p|HDRip|WEB-DL|WEBRip|BluRay|HEVC|10bit|Dual Audio|Hindi|Sub|Dub)\b""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.getOrNull(1)

    private fun inferMediaType(text: String, fallback: MediaType): MediaType {
        val lower = text.lowercase()
        return when {
            lower.contains("anime") || lower.contains("donghua") || lower.contains("subbed") || lower.contains("dubbed") -> MediaType.ANIME
            lower.contains("season") || lower.contains("series") || lower.contains("s01") || lower.contains("tv show") || lower.contains("episode") -> MediaType.TV_SERIES
            lower.contains("movie") || lower.contains("film") || lower.contains("bluray") -> MediaType.MOVIE
            else -> fallback
        }
    }

    private fun classifyFormat(url: String): StreamFormat {
        val lower = url.lowercase()
        return when {
            lower.contains(".m3u8") || lower.contains("m3u8") -> StreamFormat.HLS
            lower.contains(".mpd") -> StreamFormat.DASH
            Regex("""\.(mp4|mkv|webm)(\?|$)""", RegexOption.IGNORE_CASE).containsMatchIn(lower) -> StreamFormat.MP4
            else -> StreamFormat.OTHER
        }
    }

    private fun scoreStream(url: String, label: String, format: StreamFormat): Int {
        var score = when (format) {
            StreamFormat.HLS -> 320
            StreamFormat.MP4 -> 300
            StreamFormat.DASH -> 270
            StreamFormat.OTHER -> 140
        }
        val combined = "$url $label".lowercase()
        score += when {
            combined.contains("2160") || combined.contains("4k") -> 90
            combined.contains("1080") -> 75
            combined.contains("720") -> 55
            combined.contains("480") -> 35
            combined.contains("360") -> 15
            else -> 20
        }
        if (combined.contains("pixeldrain") || combined.contains("r2.dev") || combined.contains("workers.dev") || combined.contains("owocdn")) {
            score += 25
        }
        return score
    }

    private fun normalizeInputUrl(rawUrl: String): String {
        val t = rawUrl.trim()
        return if (t.startsWith("http://", true) || t.startsWith("https://", true)) t else "https://$t"
    }

    private fun normalizeCatalogBaseUrl(rawUrl: String): String {
        val u = URI(rawUrl)
        return URI(u.scheme, u.authority, u.path, u.query, null).toString()
    }

    private fun originOf(rawUrl: String): String {
        val u = URI(normalizeInputUrl(rawUrl))
        return "${u.scheme}://${u.authority}"
    }

    private fun hostOf(rawUrl: String): String =
        runCatching { URI(normalizeInputUrl(rawUrl)).host.removePrefix("www.") }.getOrDefault("Stream")

    private fun sameHost(urlA: String, urlB: String): Boolean =
        hostOf(urlA).equals(hostOf(urlB), ignoreCase = true)

    private fun sha1Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(12)
    }
}
