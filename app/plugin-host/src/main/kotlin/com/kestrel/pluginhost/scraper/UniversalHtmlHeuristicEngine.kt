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
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
    private val json: Json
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
            posterSelector = "img, figure img, .post-thumbnail img",
            yearSelector = ".Year, .year, .date, .num-epi, span",
            qualitySelector = ".Qlty, .quality, .typez, .badge"
        ),
        PatternPreset(
            name = "DooPlay / ZetaFlix",
            cardSelector = ".items .item, article.item, .ml-item, .module .content .items article, .owl-item article",
            titleSelector = ".data h3, .data h3 a, .mli-info h2, h2.entry-title, h3, a[title]",
            linkSelector = "a[href]",
            posterSelector = ".poster img, img",
            yearSelector = ".data span, .year, .date",
            qualitySelector = ".quality, .mli-quality, .rating"
        ),
        PatternPreset(
            name = "WordPress Streaming Hub",
            cardSelector = "article.latestPost, .post-cards article, .post-cards .post, .movie-card, .recent-movies article, .grid-container article, article.post, .blog-posts article, .post-item",
            titleSelector = "h2.title, h2.entry-title, h3.entry-title, .post-title, h2, h3, a[title]",
            linkSelector = "a[href]",
            posterSelector = "img, .featured-thumbnail img, .post-thumb img",
            yearSelector = ".post-date, .year, time",
            qualitySelector = ".quality, .badge, .tag, .label"
        ),
        PatternPreset(
            name = "Themesia / AnimeStream",
            cardSelector = ".listupd .bs, .listupd article, .bsx, .uta, .excstf article, .releases article, .anime-card",
            titleSelector = ".tt, .eggtitle, h2[itemprop='headline'], h3, h2, a[title]",
            linkSelector = "a[href]",
            posterSelector = "img, .limit img",
            yearSelector = ".epx, .year, .sb",
            qualitySelector = ".typez, .status, .eggtype"
        ),
        PatternPreset(
            name = "HiAnime / FlixHQ Grid",
            cardSelector = ".film_list-wrap .flw-item, .flw-item, .swiper-slide .item, .film-list .item",
            titleSelector = ".film-name a, .film-name, h3.film-name, h3, h2, a[title]",
            linkSelector = ".film-poster a[href], .film-name a[href], a[href]",
            posterSelector = ".film-poster img, img",
            yearSelector = ".fdi-item, .year",
            qualitySelector = ".tick-item, .tick-quality, .film-poster-quality"
        ),
        PatternPreset(
            name = "GogoAnime / Classic List",
            cardSelector = "ul.items li, .last_episodes .items li, .anime_list_body li, .video-list li",
            titleSelector = "p.name a, .name a, .name, h3, h2, a[title]",
            linkSelector = "a[href]",
            posterSelector = ".img img, img",
            yearSelector = "p.episode, p.released, .year",
            qualitySelector = ".type, .ic-SUB, .ic-DUB"
        ),
        PatternPreset(
            name = "Modern Card Grid",
            cardSelector = ".grid > div, .grid > article, .movies-grid > div, [class*='grid'] > article, [class*='card'], main article, section article, .swiper-slide",
            titleSelector = "h1, h2, h3, h4, .title, [class*='title'], [class*='name'], a[title]",
            linkSelector = "a[href]",
            posterSelector = "img, [data-bg], [style*='background-image']",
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
        "/sitemap", "/cookie", "/advertise", "/#"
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
        "a-z", "az list", "schedule", "random", "all"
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
        "vidhidevip", "movearnpre", "dingtezuni", "mivalyo", "ryderjet"
    )

    private data class FetchedPage(
        val finalUrl: String,
        val statusCode: Int,
        val contentType: String,
        val body: String
    )

    // =========================================================================
    //  HTTP LAYER (GET / POST / JSON / FORM / AUTO-FALLBACK / REDIRECTS)
    // =========================================================================

    private fun fetchUrl(
        rawUrl: String,
        customHeaders: Map<String, String> = emptyMap(),
        referer: String? = null,
        timeoutMs: Long = 14_000L,
        preferDesktopUa: Boolean = false,
        followMetaRefresh: Boolean = true
    ): FetchedPage {
        val normalized = normalizeInputUrl(rawUrl)
        var page = executeGet(normalized, customHeaders, referer, timeoutMs, preferDesktopUa)

        // Retry with desktop UA if mobile UA was blocked or returned an empty/bot-check stub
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

        // Follow <meta http-equiv="refresh"> redirects automatically (up to 2 hops)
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
            .connectTimeout(minOf(timeoutMs, 10_000L), TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .build()

        client.newCall(reqBuilder.build()).execute().use { resp ->
            val contentType = resp.header("Content-Type").orEmpty()
            // Avoid downloading huge binary video blobs into RAM during HTML scraping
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
        timeoutMs: Long = 10_000L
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
        timeoutMs: Long = 12_000L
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

        // Dedicated YouTube fast-path so adding youtube.com / m.youtube.com works immediately
        if (isYouTubeHost(normalizedInput)) {
            return inspectYouTubeSite(normalizedInput, customHeaders)
        }

        var fetched = fetchUrl(normalizedInput, customHeaders)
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
            stripRedirects = true
        )
        if (quickProbe.first.size < 4) {
            val gateUrl = detectLandingGateUrl(doc, fetched.finalUrl)
            if (gateUrl != null && gateUrl != fetched.finalUrl) {
                runCatching {
                    val gateFetched = fetchUrl(gateUrl, customHeaders, referer = fetched.finalUrl)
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
        features.add("Search: ${searchTemplate.removePrefix(originUrl)}")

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

        // If homepage was thin, pull preview items from the first discovered category
        var finalPreview = bestItems
        if (finalPreview.size < 4 && categories.isNotEmpty()) {
            for (cat in categories.take(3)) {
                val catItems = runCatching {
                    val cf = fetchUrl(cat.url, customHeaders, referer = baseUrl, timeoutMs = 9_000L)
                    val cDoc = UniversalAdBlocker.stripAds(cf.body, cf.finalUrl).document
                    extractAnyCatalogItems(
                        cDoc, cf.body, cf.finalUrl, siteId, rawTitle, mediaHint, true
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
            previewItems = finalPreview.take(30),
            blockedAdsCount = blockedCount,
            detectedFeatures = features
        )
    }

    // =========================================================================
    //  CATALOG SCRAPING WITH MULTI-GENRE & MULTI-CATEGORY ROWS
    // =========================================================================

    suspend fun scrapeCatalog(site: UniversalScraperSite, page: Int = 1): List<CatalogRow> {
        if (isYouTubeHost(site.baseUrl)) {
            return scrapeYouTubeCatalog(site, page)
        }

        val targetUrl = buildPagedUrl(site.baseUrl, page)
        val fetched = fetchUrl(targetUrl, site.customHeaders)
        val doc = if (site.adBlockEnabled) {
            UniversalAdBlocker.stripAds(fetched.body, fetched.finalUrl).document
        } else {
            Jsoup.parse(fetched.body, fetched.finalUrl)
        }

        val rows = mutableListOf<CatalogRow>()
        val usedRowTitles = HashSet<String>()

        // 1. On page 1, try extracting real distinct sections directly from the homepage DOM
        if (page == 1) {
            val homepageSections = extractHomepageSections(
                doc = doc,
                baseUrl = fetched.finalUrl,
                site = site
            )
            homepageSections.forEach { row ->
                val norm = row.title.lowercase(Locale.US)
                if (row.items.size >= 3 && usedRowTitles.add(norm)) {
                    rows.add(row)
                }
            }
        }

        // 2. Extract main catalog items using configured selectors + all fallbacks
        var mainItems = extractCards(
            doc, fetched.finalUrl, site.id, site.name, site.mediaTypeHint, site.stripRedirects, site.selectors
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

        if (mainItems.isNotEmpty() && rows.isEmpty()) {
            val latestTitle = "${site.name} · Latest"
            usedRowTitles.add(latestTitle.lowercase(Locale.US))
            rows.add(
                CatalogRow(
                    id = "${site.id}_latest_$page",
                    providerId = site.id,
                    providerName = site.name,
                    title = latestTitle,
                    items = mainItems.take(28),
                    hasNextPage = true
                )
            )
        }

        // 3. Multi-Genre / Multi-Category Row Discovery & Concurrent Scraping!
        //    Works even for sites added before this update because we also inspect `doc` live.
        if (page == 1) {
            val categories = (site.categories + discoverSiteCategories(doc, fetched.finalUrl))
                .distinctBy { it.url.trimEnd('/').lowercase() }
                .filterNot { it.url.trimEnd('/').equals(fetched.finalUrl.trimEnd('/'), ignoreCase = true) }

            val targetExtraRows = (8 - rows.size).coerceIn(0, 7)
            if (targetExtraRows > 0 && categories.isNotEmpty()) {
                val semaphore = Semaphore(4)
                val catRows = coroutineScope {
                    categories.take(targetExtraRows + 2).map { cat ->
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
                        if (rows.size >= 9) break
                    }
                }
            }
        }

        // 4. Smart fallback grouping rows if the site has no navigable categories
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
                                items = list.take(20),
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

    private suspend fun scrapeCategoryRow(
        site: UniversalScraperSite,
        category: UniversalScraperCategory
    ): CatalogRow? {
        return try {
            val fetched = fetchUrl(category.url, site.customHeaders, referer = site.baseUrl, timeoutMs = 7_500L)
            if (fetched.statusCode !in 200..399 || fetched.body.isBlank()) return null
            val doc = if (site.adBlockEnabled) {
                UniversalAdBlocker.stripAds(fetched.body, fetched.finalUrl).document
            } else {
                Jsoup.parse(fetched.body, fetched.finalUrl)
            }
            var items = extractCards(
                doc, fetched.finalUrl, site.id, site.name, site.mediaTypeHint, site.stripRedirects, site.selectors
            )
            if (items.size < 4) {
                val (fallback, _) = extractAnyCatalogItems(
                    doc, fetched.body, fetched.finalUrl, site.id, site.name, site.mediaTypeHint, site.stripRedirects
                )
                if (fallback.size > items.size) items = fallback
            }
            if (items.size < 3) return null

            val taggedItems = items.take(22).map { item ->
                val mergedGenres = (item.genres + category.name).distinct().take(4)
                item.copy(genres = mergedGenres)
            }
            CatalogRow(
                id = "${site.id}_cat_${sha1Short(category.url)}",
                providerId = site.id,
                providerName = site.name,
                title = "${site.name} · ${category.name}",
                items = taggedItems,
                hasNextPage = false
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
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
                miniDoc, baseUrl, site.id, site.name, site.mediaTypeHint, site.stripRedirects, site.selectors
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
                        )
                    )
                    if (candidate.size > sectionItems.size) sectionItems = candidate
                }
            }
            if (sectionItems.size < 3) {
                val fb = extractFallbackAnchorCards(
                    miniDoc, baseUrl, site.id, site.name, site.mediaTypeHint, site.stripRedirects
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
                        items = sectionItems.take(24).map { item ->
                            item.copy(genres = (item.genres + rawHeading).distinct().take(4))
                        },
                        hasNextPage = false
                    )
                )
            }
            if (out.size >= 9) break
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
                "a[href*='/category/'], a[href*='/genre/']"
        )

        val priorityKeywords = listOf(
            "trending", "popular", "latest", "bollywood", "hollywood", "dual audio",
            "hindi", "web series", "series", "tv show", "movies", "anime", "cartoon",
            "south", "k-drama", "kdrama", "4k", "2160p", "1080p", "action", "adventure",
            "comedy", "drama", "horror", "thriller", "sci-fi", "fantasy", "romance",
            "animation", "dubbed", "subbed", "ongoing", "completed", "top rated",
            "netflix", "prime", "disney", "marvel", "documentary"
        )

        data class ScoredCat(val cat: UniversalScraperCategory, val score: Int)
        val scored = mutableListOf<ScoredCat>()

        for (a in navLinks) {
            val rawHref = a.attr("href")
            if (rawHref.isBlank() || rawHref.startsWith("#")) continue
            val resolved = UniversalAdBlocker.resolveAbsoluteUrl(rawHref, baseUrl) ?: continue
            if (UniversalAdBlocker.isAdOrTrackerUrl(resolved)) continue

            val uri = runCatching { URI(resolved) }.getOrNull() ?: continue
            val host = uri.host?.removePrefix("www.")?.lowercase().orEmpty()
            if (baseHost.isNotBlank() && host != baseHost) continue

            val path = uri.path.orEmpty().lowercase()
            if (path.isBlank() || path == "/") continue
            if (listOf("/wp-login", "/wp-admin", "/privacy", "/dmca", "/terms", "/contact", "/about", "/telegram", "/how-to", "/episode/", "/watch/").any { path.contains(it) }) {
                continue
            }

            val label = cleanSectionHeading(a.text().ifBlank { a.attr("title") })
            if (label.length !in 3..30) continue
            val lowerLabel = label.lowercase(Locale.US)
            if (categoryBlacklist.any { lowerLabel == it || lowerLabel.startsWith("$it ") }) continue
            if (Regex("""^\d+$""").matches(lowerLabel)) continue
            if (UniversalAdBlocker.isAdLabel(label)) continue

            val normUrl = resolved.trimEnd('/').lowercase()
            if (!seenUrls.add(normUrl) || !seenNames.add(lowerLabel)) continue

            var score = 10
            if (path.contains("/category/") || path.contains("/genre/") || path.contains("/genres/")) score += 35
            if (priorityKeywords.any { lowerLabel.contains(it) || path.contains(it.replace(" ", "-")) }) score += 50
            if (lowerLabel.split(" ").size <= 3) score += 10
            // Penalize single-item slugs that look like a movie/year title
            if (Regex("""(19\d{2}|20\d{2})""").containsMatchIn(lowerLabel) && !lowerLabel.contains("202")) score -= 30

            scored.add(ScoredCat(UniversalScraperCategory(name = label, url = resolved), score))
        }

        scored.sortedByDescending { it.score }
            .take(12)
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
            val fetched = fetchUrl(searchUrl, site.customHeaders, referer = site.baseUrl)
            val doc = if (site.adBlockEnabled) {
                UniversalAdBlocker.stripAds(fetched.body, fetched.finalUrl).document
            } else {
                Jsoup.parse(fetched.body, fetched.finalUrl)
            }
            var found = extractCards(
                doc, fetched.finalUrl, site.id, site.name, site.mediaTypeHint, site.stripRedirects, site.selectors
            )
            if (found.size < 2) {
                val (any, _) = extractAnyCatalogItems(
                    doc, fetched.body, fetched.finalUrl, site.id, site.name, site.mediaTypeHint, site.stripRedirects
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
        return items.take(36)
    }

    // =========================================================================
    //  DETAILS & MULTI-SEASON EPISODE LOADER
    // =========================================================================

    suspend fun loadDetails(site: UniversalScraperSite, url: String): MediaDetails {
        if (isYouTubeHost(url) || isYouTubeHost(site.baseUrl)) {
            return loadYouTubeDetails(site, url)
        }

        val fetched = fetchUrl(url, site.customHeaders, referer = site.baseUrl)
        val doc = if (site.adBlockEnabled) {
            UniversalAdBlocker.stripAds(fetched.body, fetched.finalUrl).document
        } else {
            Jsoup.parse(fetched.body, fetched.finalUrl)
        }

        val title = cleanText(doc.selectFirst("h1.entry-title, h1.title, .data h1, .film-name, main h1, h1")?.text())
            .ifBlank { cleanText(doc.selectFirst("meta[property='og:title']")?.attr("content")) }
            .ifBlank { doc.title().split(Regex("[|\\-–—]")).firstOrNull()?.trim().orEmpty() }
            .ifBlank { "Untitled" }

        val posterUrl = doc.selectFirst(".poster img, .post-thumbnail img, .thumb img, .wp-post-image, .film-poster img, article img")
            ?.let { resolveImageUrl(it, fetched.finalUrl) }
            ?: doc.selectFirst("meta[property='og:image']")?.attr("content")?.takeIf { it.isNotBlank() }

        val plot = cleanText(doc.selectFirst(site.selectors.plotSelector)?.text())
            .ifBlank { cleanText(doc.selectFirst("meta[property='og:description']")?.attr("content")) }
            .ifBlank { cleanText(doc.selectFirst("meta[name='description']")?.attr("content")) }
            .takeIf { it.isNotBlank() }

        val tags = doc.select(".sgeneros a, .genres a, .cat-links a, a[rel='tag'], .tags a, .genxed a")
            .mapNotNull { cleanText(it.text()).takeIf { t -> t.isNotBlank() && t.length < 32 } }
            .distinct()
            .take(10)

        // Extract ALL episodes across ALL seasons (static DOM + AJAX seasons + episode-pack hubs)
        val rawEpisodes = extractAllEpisodes(site, doc, fetched.body, fetched.finalUrl)
        val episodes = normalizeAndSortEpisodes(rawEpisodes)

        val seasons = episodes
            .mapNotNull { it.season }
            .distinct()
            .sorted()
            .map { s -> SeasonInfo(season = s, name = "Season $s") }

        val recommendations = extractFallbackAnchorCards(
            doc, fetched.finalUrl, site.id, site.name, site.mediaTypeHint, site.stripRedirects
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

        // 1. ToroPlay / Torofilm / AnimeSalt multi-season AJAX triggers:
        //    e.g. <a data-post="1234" data-season="1">Season 1</a> -> POST /wp-admin/admin-ajax.php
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
            val parsed = themesiaLis.mapNotNull { li ->
                parseEpisodeElement(li, pageUrl, site.stripRedirects, defaultSeason = 1)
            }
            collected.addAll(parsed)
        }

        // 4. ToroPlay / Torofilm / AnimeSalt static episode list (ul#episode_by_temp li, .post-lst li)
        val toroLis = doc.select("ul#episode_by_temp li, .episodes-list li, .season-episodes li, .post-lst li:has(a[href*='episode']), article.episodes")
        if (toroLis.isNotEmpty()) {
            toroLis.forEach { el ->
                parseEpisodeElement(el, pageUrl, site.stripRedirects, defaultSeason = null)?.let { collected.add(it) }
            }
        }

        // 5. HiAnime / AniWatch / Zoro / FlixHQ / SFlix AJAX episode list
        if (collected.size < 3) {
            val ajaxId = extractStreamingAjaxShowId(doc, pageUrl)
            if (ajaxId != null) {
                val ajaxEps = fetchModernAjaxEpisodes(site, origin, pageUrl, ajaxId)
                collected.addAll(ajaxEps)
            }
        }

        // 6. Configured + generic episode selectors (reads full container text, NEVER drops empty <a class="lnk-blk">!)
        if (collected.size < 3) {
            val selectors = listOf(
                site.selectors.episodeSelector,
                ".episodios li, .eplister li, .episodes-list li, .ss-list a, .ep-item, .episode-item",
                "a[href*='episode'], a[href*='-ep-'], a[href*='/watch/']"
            ).filter { it.isNotBlank() }

            for (sel in selectors) {
                val foundHere = doc.select(sel).mapNotNull { el ->
                    parseEpisodeElement(el, pageUrl, site.stripRedirects, defaultSeason = null)
                }
                collected.addAll(foundHere)
                if (collected.size >= 6) break
            }
        }

        // 7. BollyFlix / 4KHDHub / MoviesMod / VegaMovies Season & Episode-Pack Hub Links
        if (collected.size < 3) {
            val packEpisodes = extractMirrorHubEpisodes(site, doc, pageUrl)
            collected.addAll(packEpisodes)
        }

        return collected
    }

    private fun extractAjaxSeasonTriggers(doc: Document, rawHtml: String): List<Pair<String, Int>> {
        val triggers = LinkedHashSet<Pair<String, Int>>()

        // Direct DOM attributes: data-post + data-season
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

        // Also check <select id="select-season"> or <button class="choose-season">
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
                    timeoutMs = 9_000L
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
        // HiAnime / FlixHQ URL ends with `-12345`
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
                    timeoutMs = 8_000L
                )
            }.getOrNull() ?: continue
            if (resp.statusCode !in 200..399 || resp.body.length < 30) continue

            val htmlContent = if (resp.body.trim().startsWith("{")) {
                runCatching {
                    json.parseToJsonElement(resp.body).jsonObject["html"]?.jsonPrimitive?.contentOrNull.orEmpty()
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

        // Walk headings + links inside post content to preserve Season context (BollyFlix / 4KHDHub / MoviesMod)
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

            // Detect episode-pack intermediate pages (e.g., fxlinks, episodes.modpro, fastdl, nexdrive)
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

        // Unpack up to 2 episode-pack hub pages concurrently to get real Episode 1..N links!
        if (packHubLinks.isNotEmpty()) {
            val unpacked = coroutineScope {
                packHubLinks.take(2).map { (seasonNum, hubUrl) ->
                    async {
                        withTimeoutOrNull(8_000L) {
                            unpackEpisodeHubPage(site, hubUrl, pageUrl, seasonNum)
                        }.orEmpty()
                    }
                }.awaitAll().flatten()
            }
            if (unpacked.size >= 2) {
                return unpacked
            }
        }

        // Only treat direct mirror buttons as episodes if the page actually looks like a multi-episode series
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
            fetchUrl(hubUrl, site.customHeaders, referer = referer, timeoutMs = 7_500L)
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

        // CRITICAL FIX: Read title/number from the ENTIRE container (<li>/<article>), not just <a> text!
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
            // S01E24 / S1 E24
            Regex("""\bS0?(\d{1,2})\s*[.\-_ ]?\s*E(?:p)?0?(\d{1,4})\b""", RegexOption.IGNORE_CASE).find(src)?.let { m ->
                return m.groupValues[1].toIntOrNull() to m.groupValues[2].toIntOrNull()
            }
            // 1x24 / 2x05 (ToroPlay / AnimeSalt format)
            Regex("""(?:^|[^0-9])(\d{1,2})\s*[xX]\s*0?(\d{1,4})(?:[^0-9]|$)""").find(src)?.let { m ->
                val s = m.groupValues[1].toIntOrNull()
                val e = m.groupValues[2].toIntOrNull()
                if (s != null && s in 1..40 && e != null) return s to e
            }
            // season-2-episode-5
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

        // Filter out quick-jump shortcut buttons ("First S1E1", "Latest Dub S1E24") when real episodes exist
        val isShortcut: (Episode) -> Boolean = { ep ->
            val lower = ep.name.lowercase(Locale.US)
            lower.startsWith("first ") || lower.startsWith("latest ") || lower == "first" || lower == "latest"
        }
        val nonShortcuts = raw.filterNot(isShortcut)
        val working = if (nonShortcuts.size >= 2) nonShortcuts else raw

        // Deduplicate by (season, episodeNumber) when numbered, else by dataUrl; prefer richer title/poster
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

        // Fill missing sequential episode numbers if none were detected, then sort ascending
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
    //  ULTIMATE MULTI-HOST STREAM EXTRACTOR & DEEP RESOLVER
    // =========================================================================

    suspend fun resolveCleanLinks(
        site: UniversalScraperSite,
        targetUrl: String,
        timeoutMs: Long = 28_000L
    ): ResolvedLinks {
        val deadlineMs = System.currentTimeMillis() + timeoutMs.coerceAtLeast(8_000L)

        // Direct YouTube playback via Innertube
        if (isYouTubeHost(targetUrl)) {
            return resolveYouTubeStreams(site, targetUrl)
        }

        val streams = Collections.synchronizedList(mutableListOf<StreamSource>())
        val subtitles = Collections.synchronizedList(mutableListOf<SubtitleTrack>())
        val seenStreamUrls = Collections.synchronizedSet(HashSet<String>())
        val seenSubUrls = Collections.synchronizedSet(HashSet<String>())
        val visitedPages = Collections.synchronizedSet(HashSet<String>())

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

        val queue = ArrayDeque<QueueNode>()
        queue.add(QueueNode(targetUrl, 0, site.baseUrl, site.name))

        val externalEmbedsForCs3 = Collections.synchronizedList(mutableListOf<Pair<String, String>>())

        while (queue.isNotEmpty() && visitedPages.size < 24 && System.currentTimeMillis() < deadlineMs) {
            val current = queue.removeFirst()
            val cleanTarget = if (site.stripRedirects) {
                UniversalAdBlocker.unwrapRedirectUrl(current.url, current.referer).url
            } else {
                UniversalAdBlocker.resolveAbsoluteUrl(current.url, current.referer) ?: current.url
            }

            if (!visitedPages.add(cleanTarget) || UniversalAdBlocker.isAdOrTrackerUrl(cleanTarget)) continue

            // Direct media URL shortcut
            if (isDirectMediaUrl(cleanTarget)) {
                addStream(cleanTarget, current.label, current.referer)
                continue
            }

            // Dedicated YouTube embed inside another website
            if (isYouTubeHost(cleanTarget)) {
                val yt = resolveYouTubeStreams(site, cleanTarget)
                yt.streams.forEach { s ->
                    if (seenStreamUrls.add(s.url)) streams.add(s)
                }
                yt.subtitles.forEach { sub ->
                    if (seenSubUrls.add(sub.url)) subtitles.add(sub)
                }
                continue
            }

            // Dedicated PixelDrain instant API shortcut
            extractPixelDrainId(cleanTarget)?.let { pdId ->
                addStream(
                    url = "https://pixeldrain.com/api/file/$pdId?download",
                    extractorName = "PixelDrain Direct",
                    referer = "https://pixeldrain.com/",
                    qualityHint = inferQuality(current.label) ?: "HD",
                    explicitFormat = StreamFormat.MP4
                )
                continue
            }

            // Dedicated GoFile API extractor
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
                continue
            }

            // Dedicated Dailymotion / Vimeo metadata API extractors
            if (cleanTarget.contains("dailymotion.com", ignoreCase = true) || cleanTarget.contains("dai.ly", ignoreCase = true)) {
                extractDailymotionStreams(cleanTarget).forEach { (u, q) ->
                    addStream(u, "Dailymotion", "https://www.dailymotion.com/", q, StreamFormat.HLS)
                }
                continue
            }
            if (cleanTarget.contains("vimeo.com", ignoreCase = true)) {
                extractVimeoStreams(cleanTarget, current.referer).forEach { (u, q, fmt) ->
                    addStream(u, "Vimeo", "https://player.vimeo.com/", q, fmt)
                }
                continue
            }

            // Remember third-party embed hosts for CloudStream's 100+ built-in extractors too
            if (current.depth >= 1 && !sameHost(cleanTarget, site.baseUrl)) {
                externalEmbedsForCs3.add(cleanTarget to current.referer)
            }

            // Fetch the page
            val remaining = (deadlineMs - System.currentTimeMillis()).coerceAtLeast(3_000L)
            val fetched = runCatching {
                fetchUrl(
                    rawUrl = cleanTarget,
                    customHeaders = site.customHeaders,
                    referer = current.referer,
                    timeoutMs = minOf(10_000L, remaining),
                    preferDesktopUa = current.depth >= 1
                )
            }.getOrNull() ?: continue

            // Check if the response ITSELF is a direct media stream (extensionless MP4/MKV/M3U8!)
            val ct = fetched.contentType.lowercase()
            if (ct.contains("mpegurl") || ct.startsWith("video/") || ct.contains("dash+xml") ||
                fetched.body.trimStart().startsWith("#EXTM3U")
            ) {
                val fmt = when {
                    ct.contains("mpegurl") || fetched.body.trimStart().startsWith("#EXTM3U") -> StreamFormat.HLS
                    ct.contains("dash") -> StreamFormat.DASH
                    else -> StreamFormat.MP4
                }
                addStream(fetched.finalUrl, current.label, current.referer, explicitFormat = fmt)
                continue
            }

            // If finalUrl redirected to a direct media file
            if (isDirectMediaUrl(fetched.finalUrl)) {
                addStream(fetched.finalUrl, current.label, current.referer)
                continue
            }

            val rawBody = fetched.body
            if (rawBody.isBlank()) continue

            // ---- Dedicated Host Extractors on Fetched HTML ----

            // A) FirePlayer / As-CDN / Zephyrflick / WatchX / Crytpo (/video/{hash} -> POST /player/index.php?data={hash}&do=getVideo)
            val fireStreams = tryExtractFirePlayer(fetched.finalUrl, rawBody, site.customHeaders)
            fireStreams.forEach { (u, ref, label) ->
                addStream(u, label, ref, explicitFormat = classifyFormat(u).takeIf { it != StreamFormat.OTHER } ?: StreamFormat.HLS)
            }

            // B) DoodStream / Ds2Play / D000d
            if (rawBody.contains("/pass_md5/", ignoreCase = true)) {
                tryExtractDoodStream(fetched.finalUrl, rawBody, site.customHeaders)?.let { (u, ref) ->
                    addStream(u, "DoodStream", ref, explicitFormat = StreamFormat.MP4)
                }
            }

            // C) StreamTape
            if (fetched.finalUrl.contains("streamtape", true) || rawBody.contains("robotlink", true)) {
                tryExtractStreamTape(fetched.finalUrl, rawBody)?.let { u ->
                    addStream(u, "StreamTape", fetched.finalUrl, explicitFormat = StreamFormat.MP4)
                }
            }

            // D) VOE (voe.sx & mirrors)
            if (rawBody.contains("voe", true) || rawBody.contains("prompt(", true) && rawBody.contains("hls", true)) {
                tryExtractVoe(fetched.finalUrl, rawBody).forEach { u ->
                    addStream(u, "VOE", fetched.finalUrl, explicitFormat = classifyFormat(u))
                }
            }

            // E) OK.ru embedded player
            if (fetched.finalUrl.contains("ok.ru", true) || fetched.finalUrl.contains("odnoklassniki", true)) {
                tryExtractOkRu(rawBody).forEach { (u, q) ->
                    addStream(u, "OK.ru", "https://ok.ru/", q, classifyFormat(u))
                }
            }

            // F) Scan raw HTML + unpacked Packer JS + Base64 + Hex/Unicode escapes for direct M3U8/MP4/MKV/subtitles
            val scanned = scanTextForDirectMediaUrls(
                rawText = rawBody,
                providerId = site.id,
                providerName = site.name,
                extractorName = hostOf(fetched.finalUrl),
                referer = fetched.finalUrl,
                userAgent = site.customHeaders["User-Agent"]?.takeIf { it.isNotBlank() } ?: DESKTOP_UA
            )
            scanned.streams.forEach { s ->
                if (seenStreamUrls.add(s.url)) streams.add(s)
            }
            scanned.subtitles.forEach { sub ->
                if (seenSubUrls.add(sub.url)) subtitles.add(sub)
            }

            // G) Parse DOM for <video>, <track>, <iframe>, DooPlay AJAX options, Themesia mirror selects,
            //    ToroPlay trembed tabs, HubCloud/VCloud/GDFlix/FastDL direct buttons & hidden forms!
            val doc = Jsoup.parse(rawBody, fetched.finalUrl)

            doc.select("video source[src], video[src]").forEach { el ->
                val abs = UniversalAdBlocker.resolveAbsoluteUrl(el.attr("src"), fetched.finalUrl) ?: return@forEach
                addStream(abs, "HTML5 Video", fetched.finalUrl, qualityHint = el.attr("label").ifBlank { el.attr("size") })
            }

            doc.select("track[src]").forEach { el ->
                val abs = UniversalAdBlocker.resolveAbsoluteUrl(el.attr("src"), fetched.finalUrl) ?: return@forEach
                addSubtitle(abs, el.attr("srclang").ifBlank { "en" }, el.attr("label").ifBlank { "Subtitle" })
            }

            if (current.depth < 4) {
                val nextNodes = mutableListOf<QueueNode>()

                fun enqueue(rawUrl: String?, label: String = "") {
                    if (rawUrl.isNullOrBlank()) return
                    val unwrapped = UniversalAdBlocker.unwrapRedirectUrl(rawUrl, fetched.finalUrl).url
                    if (UniversalAdBlocker.isAdOrTrackerUrl(unwrapped)) return
                    if (unwrapped !in visitedPages && queue.none { it.url == unwrapped }) {
                        nextNodes.add(QueueNode(unwrapped, current.depth + 1, fetched.finalUrl, label.ifBlank { hostOf(unwrapped) }))
                    }
                }

                // 1. Iframes (src, data-src, data-lazy-src, data-litespeed-src, base64 src)
                doc.select("iframe").forEach { el ->
                    val rawSrc = el.attr("src")
                        .ifBlank { el.attr("data-src") }
                        .ifBlank { el.attr("data-lazy-src") }
                        .ifBlank { el.attr("data-litespeed-src") }
                    if (rawSrc.isNotBlank()) {
                        val decoded = UniversalAdBlocker.tryDecodeBase64Url(rawSrc) ?: rawSrc
                        enqueue(decoded, hostOf(decoded))
                    }
                    // Inline srcdoc iframe
                    val srcdoc = el.attr("srcdoc")
                    if (srcdoc.isNotBlank()) {
                        val subDoc = Jsoup.parse(srcdoc, fetched.finalUrl)
                        subDoc.select("iframe[src], iframe[data-src]").forEach { inner ->
                            enqueue(inner.attr("src").ifBlank { inner.attr("data-src") })
                        }
                    }
                }

                // 2. ToroPlay / AnimeSalt player tabs & trembed links (div.TPlayerTb, ul.aa-tbs, [id^=options-])
                Regex("""https?://[^\s"'<>]+?[?&]trembed=\d+[^\s"'<>]*""", RegexOption.IGNORE_CASE)
                    .findAll(rawBody.replace("&amp;", "&").replace("\\/", "/"))
                    .forEach { m -> enqueue(m.value, "Player Mirror") }

                // 3. DooPlay AJAX player options (li.dooplay_player_option[data-post][data-nume][data-type])
                val dooOptions = doc.select(".dooplay_player_option[data-post][data-nume], li[data-post][data-nume][data-type]")
                if (dooOptions.isNotEmpty() && current.depth <= 1) {
                    val ajaxUrl = "${originOf(fetched.finalUrl)}/wp-admin/admin-ajax.php"
                    val sem = Semaphore(4)
                    val dooEmbeds = coroutineScope {
                        dooOptions.take(6).map { opt ->
                            async {
                                sem.withPermit {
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
                                            timeoutMs = 7_000L
                                        )
                                        extractEmbedUrlFromAjaxBody(r.body, fetched.finalUrl)
                                    }.getOrNull()
                                }
                            }
                        }.awaitAll().filterNotNull()
                    }
                    dooEmbeds.forEach { embed -> enqueue(embed, hostOf(embed)) }
                }

                // 4. Themesia / AnimeDekho base64 mirror <select> options & server buttons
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
                        } else if (decoded.trim().startsWith("http", ignoreCase = true)) {
                            enqueue(decoded.trim(), label)
                        }
                    } else if (rawVal.startsWith("http", true) || rawVal.startsWith("//")) {
                        enqueue(rawVal, label)
                    }
                }

                // 5. Base64-decoded <iframe ...> hidden inside scripts
                UniversalAdBlocker.extractBase64DecodedStrings(rawBody).forEach { decoded ->
                    if (decoded.contains("<iframe", ignoreCase = true)) {
                        Jsoup.parseBodyFragment(decoded, fetched.finalUrl)
                            .select("iframe[src], iframe[data-src]")
                            .forEach { ifr ->
                                enqueue(ifr.attr("src").ifBlank { ifr.attr("data-src") }, "Decoded Embed")
                            }
                    } else if (decoded.trim().startsWith("http://", true) || decoded.trim().startsWith("https://", true)) {
                        val u = decoded.trim().split(Regex("\\s")).first()
                        if (isDirectMediaUrl(u)) {
                            addStream(u, "Decoded Stream", fetched.finalUrl)
                        } else if (looksLikeEmbedOrMirrorHost(u)) {
                            enqueue(u, hostOf(u))
                        }
                    }
                }

                // 6. JS redirects & timer bypasses (HubCloud, VCloud, FastDL, VOE, BollyFlix shorteners)
                val jsRedirectPatterns = listOf(
                    Regex("""(?:window\.)?location(?:\.href|\.replace)?\s*(?:=|\()\s*['"](https?://[^'"]+)['"]""", RegexOption.IGNORE_CASE),
                    Regex("""var\s+url\s*=\s*['"](https?://[^'"]+)['"]""", RegexOption.IGNORE_CASE),
                    Regex("""["']embed_url["']\s*:\s*["'](https?:\\?/\\?/[^"']+)["']""", RegexOption.IGNORE_CASE)
                )
                for (rx in jsRedirectPatterns) {
                    rx.findAll(rawBody).take(3).forEach { m ->
                        val target = m.groupValues[1].replace("\\/", "/")
                        if (target != fetched.finalUrl && !UniversalAdBlocker.isAdOrTrackerUrl(target)) {
                            if (isDirectMediaUrl(target)) {
                                addStream(target, hostOf(target), fetched.finalUrl)
                            } else {
                                enqueue(target, hostOf(target))
                            }
                        }
                    }
                }

                // 7. HubCloud / VCloud / GDFlix / BollyFlix / 4KHDHub direct & mirror buttons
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
                    } else if (isDirectButton || (isKnownHost && (current.depth == 0 || txt.length in 2..60))) {
                        enqueue(resolved, cleanText(a.text()).ifBlank { hostOf(resolved) }.take(28))
                    }
                }

                // Prioritize known video hosts / direct embeds first, cap fanout to stay fast
                nextNodes
                    .distinctBy { it.url }
                    .sortedByDescending { node ->
                        when {
                            node.url.contains("trembed=", true) -> 100
                            looksLikeEmbedOrMirrorHost(node.url) -> 90
                            node.url.contains("embed", true) || node.url.contains("player", true) -> 80
                            else -> 40
                        }
                    }
                    .take(8)
                    .forEach { queue.addLast(it) }
            }

            // Early exit once we already have strong playable streams and checked initial servers
            if (streams.size >= 4 && current.depth >= 1) break
        }

        // Fallback power-boost: run CloudStream's 100+ built-in host extractors on discovered embed URLs!
        if (streams.size < 2 && externalEmbedsForCs3.isNotEmpty() && System.currentTimeMillis() < deadlineMs) {
            val remaining = (deadlineMs - System.currentTimeMillis()).coerceIn(2_500L, 10_000L)
            withTimeoutOrNull(remaining) {
                coroutineScope {
                    externalEmbedsForCs3.distinctBy { it.first }.take(6).map { (embedUrl, ref) ->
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
                                // Ignore unrecognized hosts
                            }
                        }
                    }.awaitAll()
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

    /**
     * Handles FirePlayer / Crytpo / As-CDN (`as-cdn21.top`, `zephyrflick.top`, `watchx.top`,
     * `rpmhub`, `upns`, `abyss`, etc.) used heavily by AnimeSalt and AnimeDekho.
     */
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
                timeoutMs = 8_000L
            )
        }.getOrNull() ?: return emptyList()

        if (resp.statusCode !in 200..399 || resp.body.isBlank()) return emptyList()
        val out = mutableListOf<Triple<String, String, String>>()
        val label = hostOf(pageUrl)

        runCatching {
            val obj = json.parseToJsonElement(resp.body).jsonObject
            listOf("securedLink", "videoSource", "hls", "file", "url").forEach { key ->
                val v = obj[key]?.jsonPrimitive?.contentOrNull?.replace("\\/", "/")?.trim()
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
            fetchUrl(md5Url, customHeaders, referer = pageUrl, timeoutMs = 7_000L)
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

    private fun extractPixelDrainId(url: String): String? {
        return Regex("""pixeldrain\.(?:com|dev|net)/(?:u|l)/([A-Za-z0-9_-]{6,})""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1)
    }

    private fun extractGoFileId(url: String): String? {
        return Regex("""gofile\.io/d/([A-Za-z0-9_-]{4,})""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1)
    }

    private fun extractGoFileStreams(contentId: String): List<Triple<String, String, String>> {
        return runCatching {
            val accResp = postJson("https://api.gofile.io/accounts", "{}")
            val token = json.parseToJsonElement(accResp.body).jsonObject["data"]?.jsonObject?.get("token")?.jsonPrimitive?.contentOrNull
                ?: return emptyList()
            val contentResp = fetchUrl(
                "https://api.gofile.io/contents/$contentId?wt=4fd6sg89d7s6",
                customHeaders = mapOf("Authorization" to "Bearer $token"),
                timeoutMs = 8_000L
            )
            val data = json.parseToJsonElement(contentResp.body).jsonObject["data"]?.jsonObject ?: return emptyList()
            val children = data["children"]?.jsonObject ?: return emptyList()
            val out = mutableListOf<Triple<String, String, String>>()
            children.values.forEach { childEl ->
                val obj = childEl.jsonObject
                val link = obj["link"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                val name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (Regex("""\.(mp4|mkv|webm|mov|avi)$""", RegexOption.IGNORE_CASE).containsMatchIn(name) ||
                    obj["mimetype"]?.jsonPrimitive?.contentOrNull?.startsWith("video/") == true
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
            val resp = fetchUrl("https://www.dailymotion.com/player/metadata/video/$id", timeoutMs = 8_000L)
            val obj = json.parseToJsonElement(resp.body).jsonObject
            val qualities = obj["qualities"]?.jsonObject ?: return emptyList()
            val out = mutableListOf<Pair<String, String>>()
            qualities.forEach { (qKey, arrEl) ->
                arrEl.jsonArray.forEach { item ->
                    val u = item.jsonObject["url"]?.jsonPrimitive?.contentOrNull
                    if (!u.isNullOrBlank()) {
                        out.add(u to if (qKey == "auto") "Auto" else "${qKey}p")
                    }
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun extractVimeoStreams(url: String, referer: String): List<Triple<String, String, StreamFormat>> {
        val id = Regex("""vimeo\.com/(?:video/)?(\d+)""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1) ?: return emptyList()
        return runCatching {
            val resp = fetchUrl("https://player.vimeo.com/video/$id/config", referer = referer, timeoutMs = 8_000L)
            val files = json.parseToJsonElement(resp.body).jsonObject["request"]?.jsonObject?.get("files")?.jsonObject
                ?: return emptyList()
            val out = mutableListOf<Triple<String, String, StreamFormat>>()
            files["hls"]?.jsonObject?.get("cdns")?.jsonObject?.values?.forEach { cdn ->
                cdn.jsonObject["url"]?.jsonPrimitive?.contentOrNull?.let { u ->
                    out.add(Triple(u, "Auto HLS", StreamFormat.HLS))
                }
            }
            files["progressive"]?.jsonArray?.forEach { p ->
                val po = p.jsonObject
                val u = po["url"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                val q = po["quality"]?.jsonPrimitive?.contentOrNull ?: "HD"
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
                val obj = json.parseToJsonElement(trimmed).jsonObject
                val raw = obj["embed_url"]?.jsonPrimitive?.contentOrNull
                    ?: obj["url"]?.jsonPrimitive?.contentOrNull
                    ?: obj["html"]?.jsonPrimitive?.contentOrNull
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
    //  YOUTUBE FULL ENGINE (CATALOG, MULTI-GENRE, SEARCH, DETAILS, PLAYBACK)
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

    private suspend fun inspectYouTubeSite(
        rawUrl: String,
        customHeaders: Map<String, String>
    ): UniversalScraperInspectResult {
        val originUrl = "https://www.youtube.com"
        val siteId = "uscraper_${sha1Short(originUrl)}"
        val categories = listOf(
            UniversalScraperCategory("Trending", "https://www.youtube.com/feed/trending"),
            UniversalScraperCategory("Music", "https://www.youtube.com/feed/trending?bp=4gINGgt5dG1hX2NoYXJ0cw%3D%3D"),
            UniversalScraperCategory("Gaming", "https://www.youtube.com/feed/trending?bp=4gIcGhpnYW1pbmdfY29ycHVzX21vc3RfcG9wdWxhcg%3D%3D"),
            UniversalScraperCategory("Movies & Trailers", "https://www.youtube.com/feed/trending?bp=4gIKGgh0cmFpbGVycw%3D%3D")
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
        val preview = rows.flatMap { it.items }.distinctBy { it.url }.take(24)
        return UniversalScraperInspectResult(
            site = site.copy(lastItemCount = preview.size),
            previewItems = preview,
            blockedAdsCount = 0,
            detectedFeatures = listOf(
                "YouTube Innertube Engine",
                "Multi-category feeds (${rows.size} rows)",
                "Direct HLS/MP4 stream playback"
            )
        )
    }

    private suspend fun scrapeYouTubeCatalog(site: UniversalScraperSite, page: Int): List<CatalogRow> {
        if (page > 1) return emptyList()
        val feeds = listOf(
            "Trending" to ("FEtrending" to null),
            "Music" to ("FEtrending" to "4gINGgt5dG1hX2NoYXJ0cw%3D%3D"),
            "Gaming" to ("FEtrending" to "4gIcGhpnYW1pbmdfY29ycHVzX21vc3RfcG9wdWxhcg%3D%3D"),
            "Movies & Trailers" to ("FEtrending" to "4gIKGgh0cmFpbGVycw%3D%3D")
        )

        val rows = coroutineScope {
            feeds.map { (title, spec) ->
                async {
                    val (browseId, params) = spec
                    val items = fetchYouTubeBrowseFeed(site, browseId, params, title)
                    if (items.isNotEmpty()) {
                        CatalogRow(
                            id = "${site.id}_yt_${sha1Short(title)}",
                            providerId = site.id,
                            providerName = site.name,
                            title = "${site.name} · $title",
                            items = items.take(24),
                            hasNextPage = false
                        )
                    } else null
                }
            }.awaitAll().filterNotNull()
        }

        if (rows.isNotEmpty()) return rows

        // Secondary fallback: Innertube search for popular trending queries so YouTube NEVER shows 0 items!
        val fallbackQueries = listOf(
            "Trending Movies & Trailers" to "official trailer 2025 2026 4k",
            "Popular Music Videos" to "official music video 2026",
            "Trending Anime & Clips" to "official anime trailer",
            "Gaming Highlights" to "official game trailer 4k"
        )
        return coroutineScope {
            fallbackQueries.map { (rowTitle, q) ->
                async {
                    val items = searchYouTube(site, q)
                    if (items.isNotEmpty()) {
                        CatalogRow(
                            id = "${site.id}_yt_fb_${sha1Short(rowTitle)}",
                            providerId = site.id,
                            providerName = site.name,
                            title = "${site.name} · $rowTitle",
                            items = items.take(20),
                            hasNextPage = false
                        )
                    } else null
                }
            }.awaitAll().filterNotNull()
        }
    }

    private fun fetchYouTubeBrowseFeed(
        site: UniversalScraperSite,
        browseId: String,
        params: String?,
        genreName: String
    ): List<MediaSummary> {
        // 1. Try YouTube Innertube browse JSON API
        val innertubeItems = runCatching {
            val paramsField = if (params != null) {
                val decodedParam = URLDecoder.decode(params, "UTF-8")
                ",\"params\":\"$decodedParam\""
            } else ""
            val payload = """{"context":{"client":{"clientName":"WEB","clientVersion":"2.20250301.00.00","hl":"en","gl":"US"}},"browseId":"$browseId"$paramsField}"""
            val resp = postJson(
                url = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false",
                jsonBody = payload,
                customHeaders = site.customHeaders + mapOf("User-Agent" to DESKTOP_UA),
                referer = "https://www.youtube.com/",
                timeoutMs = 9_000L
            )
            if (resp.statusCode in 200..399 && resp.body.startsWith("{")) {
                parseYouTubeVideosFromJson(json.parseToJsonElement(resp.body), site.id, site.name, genreName)
            } else emptyList()
        }.getOrDefault(emptyList())

        if (innertubeItems.isNotEmpty()) return innertubeItems

        // 2. Fallback: scrape Desktop YouTube HTML and parse ytInitialData
        return runCatching {
            val url = if (params != null) {
                "https://www.youtube.com/feed/trending?bp=$params"
            } else {
                "https://www.youtube.com/feed/trending"
            }
            val resp = fetchUrl(url, site.customHeaders, preferDesktopUa = true, timeoutMs = 9_000L)
            val dataJson = extractYtInitialDataJson(resp.body) ?: return emptyList()
            parseYouTubeVideosFromJson(json.parseToJsonElement(dataJson), site.id, site.name, genreName)
        }.getOrDefault(emptyList())
    }

    private fun searchYouTube(site: UniversalScraperSite, query: String): List<MediaSummary> {
        // 1. Innertube Search API
        val apiItems = runCatching {
            val safeQ = query.replace("\\", "\\\\").replace("\"", "\\\"")
            val payload = """{"context":{"client":{"clientName":"WEB","clientVersion":"2.20250301.00.00","hl":"en","gl":"US"}},"query":"$safeQ"}"""
            val resp = postJson(
                url = "https://www.youtube.com/youtubei/v1/search?prettyPrint=false",
                jsonBody = payload,
                customHeaders = site.customHeaders + mapOf("User-Agent" to DESKTOP_UA),
                referer = "https://www.youtube.com/",
                timeoutMs = 9_000L
            )
            if (resp.statusCode in 200..399 && resp.body.startsWith("{")) {
                parseYouTubeVideosFromJson(json.parseToJsonElement(resp.body), site.id, site.name, "YouTube")
            } else emptyList()
        }.getOrDefault(emptyList())

        if (apiItems.isNotEmpty()) return apiItems

        // 2. Desktop HTML fallback
        return runCatching {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val resp = fetchUrl(
                "https://www.youtube.com/results?search_query=$encoded",
                site.customHeaders,
                preferDesktopUa = true,
                timeoutMs = 9_000L
            )
            val dataJson = extractYtInitialDataJson(resp.body) ?: return emptyList()
            parseYouTubeVideosFromJson(json.parseToJsonElement(dataJson), site.id, site.name, "YouTube")
        }.getOrDefault(emptyList())
    }

    private fun extractYtInitialDataJson(html: String): String? {
        // Desktop format: var ytInitialData = {...};
        val markers = listOf("var ytInitialData = ", "window[\"ytInitialData\"] = ", "ytInitialData = ")
        for (marker in markers) {
            val idx = html.indexOf(marker)
            if (idx < 0) continue
            val start = idx + marker.length
            if (start >= html.length) continue
            if (html[start] == '\'') {
                // Mobile m.youtube.com hex-escaped single-quoted string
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
                el["simpleText"]?.jsonPrimitive?.contentOrNull?.let { return it }
                el["runs"]?.jsonArray?.let { runs ->
                    return runs.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }.joinToString("")
                }
            }
            return ""
        }

        fun walk(el: JsonElement) {
            if (results.size >= 40) return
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
            val vd = json.parseToJsonElement(resp.body).jsonObject["videoDetails"]?.jsonObject
            if (vd != null) {
                vd["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { title = it }
                vd["shortDescription"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { plot = it.take(600) }
                vd["author"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { author = it }
                vd["lengthSeconds"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()?.let { durationMin = (it / 60).coerceAtLeast(1) }
                vd["thumbnail"]?.jsonObject?.get("thumbnails")?.jsonArray?.lastOrNull()
                    ?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull?.let { poster = it }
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
                    timeoutMs = 8_000L
                )
                if (resp.statusCode !in 200..399) return@runCatching
                val root = json.parseToJsonElement(resp.body).jsonObject
                val sd = root["streamingData"]?.jsonObject ?: return@runCatching

                // HLS Manifest (adaptive multi-quality with audio!)
                sd["hlsManifestUrl"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { hls ->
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

                // Muxed progressive MP4 streams (video + audio together)
                sd["formats"]?.jsonArray?.forEach { fEl ->
                    val fo = fEl.jsonObject
                    val streamUrl = fo["url"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                    val mime = fo["mimeType"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (!mime.startsWith("video/", ignoreCase = true)) return@forEach
                    val qLabel = fo["qualityLabel"]?.jsonPrimitive?.contentOrNull
                        ?: fo["height"]?.jsonPrimitive?.intOrNull?.let { "${it}p" }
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

                // Captions
                root["captions"]?.jsonObject
                    ?.get("playerCaptionsTracklistRenderer")?.jsonObject
                    ?.get("captionTracks")?.jsonArray
                    ?.forEach { cEl ->
                        val co = cEl.jsonObject
                        val base = co["baseUrl"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                        val lang = co["languageCode"]?.jsonPrimitive?.contentOrNull ?: "en"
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

                val links = resolveCleanLinks(site, playTarget, 18_000L)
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
    //  CARD / STRUCTURED DATA / SCRIPT EXTRACTION PIPELINE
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
                )
            )
            if (found.size > bestItems.size) {
                bestItems = found
                bestPattern = pat
                method = "Template: ${pat.name}"
            }
        }

        if (bestItems.size < 4) {
            val structured = extractStructuredDataItems(doc, rawHtml, baseUrl, siteId, siteName, mediaHint)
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
            val fallback = extractFallbackAnchorCards(doc, baseUrl, siteId, siteName, mediaHint, true)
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
        stripRedirects: Boolean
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
                )
            )
            if (c.size > best.size) {
                best = c
                label = pat.name
            }
        }
        if (best.size < 4) {
            val sd = extractStructuredDataItems(doc, rawHtml, baseUrl, siteId, siteName, mediaHint)
            if (sd.size > best.size) {
                best = sd
                label = "Structured Data"
            }
        }
        if (best.size < 4) {
            val fb = extractFallbackAnchorCards(doc, baseUrl, siteId, siteName, mediaHint, stripRedirects)
            if (fb.size > best.size) {
                best = fb
                label = "Semantic Heuristic"
            }
        }
        return best to label
    }

    /**
     * Extracts catalog items from JSON-LD (`application/ld+json`), Next.js (`__NEXT_DATA__`),
     * and embedded JSON payloads so modern React/Next/SPA websites NEVER return 0 items.
     */
    private fun extractStructuredDataItems(
        doc: Document,
        rawHtml: String,
        baseUrl: String,
        siteId: String,
        siteName: String,
        mediaHint: MediaType
    ): List<MediaSummary> {
        val items = mutableListOf<MediaSummary>()
        val seen = HashSet<String>()

        fun addCandidate(title: String?, rawUrl: String?, rawPoster: String?) {
            val cleanTitle = cleanText(title)
            val resolvedUrl = rawUrl?.let { UniversalAdBlocker.resolveAbsoluteUrl(it, baseUrl) } ?: return
            if (cleanTitle.length !in 2..160 || isLikelyNavOrNoise(resolvedUrl, cleanTitle, baseUrl)) return
            if (!seen.add(resolvedUrl)) return
            val poster = rawPoster?.let { UniversalAdBlocker.resolveAbsoluteUrl(it, baseUrl) }
            items.add(
                MediaSummary(
                    id = "${siteId}_${sha1Short(resolvedUrl)}",
                    providerId = siteId,
                    providerName = siteName,
                    title = cleanTitle,
                    url = resolvedUrl,
                    type = inferMediaType(cleanTitle, mediaHint),
                    posterUrl = poster,
                    year = inferYear(cleanTitle),
                    qualityLabel = inferQuality(cleanTitle)
                )
            )
        }

        fun walkJson(el: JsonElement) {
            if (items.size >= 40) return
            when (el) {
                is JsonObject -> {
                    val title = (el["title"] as? JsonPrimitive)?.contentOrNull
                        ?: (el["name"] as? JsonPrimitive)?.contentOrNull
                    val link = (el["url"] as? JsonPrimitive)?.contentOrNull
                        ?: (el["href"] as? JsonPrimitive)?.contentOrNull
                        ?: (el["link"] as? JsonPrimitive)?.contentOrNull
                    val imgEl = el["image"] ?: el["poster"] ?: el["thumbnailUrl"] ?: el["thumbnail"] ?: el["cover"]
                    val poster = when (imgEl) {
                        is JsonPrimitive -> imgEl.contentOrNull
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
        selectors: UniversalScraperSelectors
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

            val imgEl = selectors.posterSelector.takeIf { it.isNotBlank() }?.let { card.selectFirst(it) }
                ?: card.selectFirst("img")
            val posterUrl = imgEl?.let { resolveImageUrl(it, baseUrl) }
                ?: resolveBackgroundImageUrl(card, baseUrl)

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
                    posterHeaders = mapOf("Referer" to baseUrl),
                    year = inferYear("$yearText $title $cardText"),
                    qualityLabel = inferQuality("$qualityText $title $cardText")
                )
            )
        }
        return items
    }

    /**
     * Sibling-aware semantic fallback: handles BOTH `<a><img/></a>` AND sibling structures like
     * `<article><figure><img/></figure><h2>Title</h2><a class="lnk-blk" href="..."></a></article>`.
     */
    private fun extractFallbackAnchorCards(
        doc: Document,
        baseUrl: String,
        siteId: String,
        siteName: String,
        mediaHint: MediaType,
        stripRedirects: Boolean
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

            val img = a.selectFirst("img") ?: container.selectFirst("img")
            val posterUrl = img?.let { resolveImageUrl(it, baseUrl) }
                ?: resolveBackgroundImageUrl(container, baseUrl)
                ?: return

            val title = cleanText(container.selectFirst("h1,h2,h3,h4,.entry-title,.title,.tt,.film-name")?.text())
                .ifBlank { cleanText(a.attr("title")) }
                .ifBlank { cleanText(img?.attr("alt")) }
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
                    posterHeaders = mapOf("Referer" to baseUrl),
                    year = inferYear(title),
                    qualityLabel = inferQuality(title)
                )
            )
        }

        // Pass 1: Anchors containing images
        doc.select("main a[href], #content a[href], .content a[href], body a[href]").forEach { a ->
            if (a.closest("header, nav, footer, .menu, .navbar, .sidebar") != null) return@forEach
            if (a.selectFirst("img") != null) {
                processAnchorAndContainer(a, a)
            }
        }

        // Pass 2: Sibling card containers (<article>, <li>, <div class*="card|item|post">)
        if (items.size < 6) {
            doc.select("article, li, [class*='card'], [class*='item'], [class*='post']").forEach { box ->
                if (box.closest("header, nav, footer, .menu, .navbar, .sidebar") != null) return@forEach
                val a = box.selectFirst("a.lnk-blk[href], a[href]") ?: return@forEach
                if (box.selectFirst("img") != null || resolveBackgroundImageUrl(box, baseUrl) != null) {
                    processAnchorAndContainer(a, box)
                }
            }
        }

        return items.take(48)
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
                val sb = StringBuilder("${originUrl.trimEnd('/')}/wp-json/wp/v2/$ep?_embed=1&per_page=20&page=$page")
                if (!searchQuery.isNullOrBlank()) {
                    sb.append("&search=").append(URLEncoder.encode(searchQuery, "UTF-8"))
                }
                val res = fetchUrl(sb.toString(), customHeaders, timeoutMs = 7_500L)
                if (res.statusCode != 200 || !res.contentType.contains("json", ignoreCase = true)) {
                    return@runCatching emptyList()
                }
                val arr = json.parseToJsonElement(res.body).jsonArray
                arr.mapNotNull { el ->
                    val obj = el.jsonObject
                    val link = obj["link"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    val rawTitleHtml = obj["title"]?.jsonObject?.get("rendered")?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    val title = cleanText(Jsoup.parse(rawTitleHtml).text())
                    if (title.isBlank()) return@mapNotNull null
                    val poster = obj["_embedded"]?.jsonObject
                        ?.get("wp:featuredmedia")?.jsonArray
                        ?.firstOrNull()?.jsonObject
                        ?.get("source_url")?.jsonPrimitive?.contentOrNull
                    MediaSummary(
                        id = "${siteId}_${sha1Short(link)}",
                        providerId = siteId,
                        providerName = siteName,
                        title = title,
                        url = link,
                        type = inferMediaType(title, mediaHint),
                        posterUrl = poster,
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
            combined.contains("anime") || combined.contains("cartoon") || combined.contains("donghua") -> MediaType.ANIME
            combined.contains("series") && !combined.contains("movie") -> MediaType.TV_SERIES
            combined.contains("movie") || combined.contains("flix") || combined.contains("hdhub") || combined.contains("film") -> MediaType.MOVIE
            else -> MediaType.MOVIE
        }
    }

    private fun resolveImageUrl(el: Element, baseUrl: String): String? {
        if (!el.tagName().equals("img", ignoreCase = true)) {
            resolveBackgroundImageUrl(el, baseUrl)?.let { return it }
        }
        val srcsetUrl = extractBestSrcsetUrl(el.attr("data-srcset").ifBlank { el.attr("srcset") })
        val pictureSrcset = el.parent()?.takeIf { it.tagName().equals("picture", ignoreCase = true) }
            ?.selectFirst("source[srcset]")?.attr("srcset")?.let { extractBestSrcsetUrl(it) }

        val candidates = listOfNotNull(
            el.attr("data-src").takeIf { it.isNotBlank() },
            el.attr("data-lazy-src").takeIf { it.isNotBlank() },
            el.attr("data-original").takeIf { it.isNotBlank() },
            el.attr("data-cfsrc").takeIf { it.isNotBlank() },
            el.attr("data-url").takeIf { it.isNotBlank() },
            el.attr("data-thumb").takeIf { it.isNotBlank() },
            el.attr("data-bg").takeIf { it.isNotBlank() },
            el.attr("data-background").takeIf { it.isNotBlank() },
            pictureSrcset,
            srcsetUrl,
            el.attr("src").takeIf { it.isNotBlank() }
        )

        for (c in candidates) {
            val trimmed = c.trim()
            val lower = trimmed.lowercase()
            if (lower.startsWith("data:image/svg") ||
                lower.startsWith("data:image/gif") ||
                lower.contains("blank.gif") ||
                lower.contains("loading.gif") ||
                lower.contains("placeholder.") ||
                lower.endsWith("1x1.png")
            ) continue
            val abs = UniversalAdBlocker.resolveAbsoluteUrl(trimmed, baseUrl) ?: continue
            if ((abs.startsWith("http://", true) || abs.startsWith("https://", true)) &&
                !UniversalAdBlocker.isAdOrTrackerUrl(abs)
            ) {
                return abs
            }
        }
        return null
    }

    private fun resolveBackgroundImageUrl(el: Element, baseUrl: String): String? {
        val direct = el.attr("data-bg").ifBlank { el.attr("data-background") }
        if (direct.isNotBlank()) {
            UniversalAdBlocker.resolveAbsoluteUrl(direct, baseUrl)?.let { return it }
        }
        val styled = if (el.hasAttr("style")) el else el.selectFirst("[style*='background-image'], [data-bg]")
        val styleAttr = styled?.attr("style").orEmpty()
        val m = Regex("""url\(\s*['"]?([^'")]+)['"]?\s*\)""", RegexOption.IGNORE_CASE).find(styleAttr)
        val raw = m?.groupValues?.getOrNull(1)?.trim() ?: styled?.attr("data-bg")?.trim()
        if (raw.isNullOrBlank() || raw.startsWith("data:image/svg")) return null
        return UniversalAdBlocker.resolveAbsoluteUrl(raw, baseUrl)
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
        val u = runCatching { URI(url) }.getOrNull() ?: return true
        val b = runCatching { URI(baseUrl) }.getOrNull()
        val path = u.path.orEmpty().lowercase()
        if (path.isEmpty() || path == "/" || (b != null && path == b.path?.lowercase() && u.query == null)) return true
        if (navBlacklist.any { path.contains(it) }) return true
        val lt = title.lowercase()
        return lt in setOf("home", "movies", "series", "anime", "login", "sign in", "next", "previous", "read more", "view all", "see more")
    }

    private fun buildPagedUrl(baseUrl: String, page: Int): String {
        if (page <= 1) return baseUrl
        val trimmed = baseUrl.trimEnd('/')
        return if (trimmed.contains("?")) "$trimmed&paged=$page" else "$trimmed/page/$page/"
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
        if (combined.contains("pixeldrain") || combined.contains("r2.dev") || combined.contains("workers.dev")) {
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
