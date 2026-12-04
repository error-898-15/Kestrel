// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.scraper

import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.ResolvedLinks
import com.kestrel.domain.model.StreamFormat
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.model.SubtitleTrack
import com.kestrel.domain.model.UniversalScraperInspectResult
import com.kestrel.domain.model.UniversalScraperSelectors
import com.kestrel.domain.model.UniversalScraperSite
import com.kestrel.domain.model.UniversalScraperTestResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UniversalHtmlHeuristicEngine @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json
) {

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
            name = "DooPlay / ToroPlay",
            cardSelector = ".items .item, article.item, .TPost, .MovieList .TPostMv, .ml-item",
            titleSelector = ".data h3, .Title, h2.entry-title, h3, .mli-info h2, a[title]",
            linkSelector = "a[href]",
            posterSelector = "img",
            yearSelector = ".data span, .Year, .year, .date",
            qualitySelector = ".quality, .Qlty, .mli-quality"
        ),
        PatternPreset(
            name = "WordPress Streaming Hub",
            cardSelector = "article.latestPost, .post-cards article, .post-cards .post, article.post, .blog-posts article",
            titleSelector = "h2.title, h2.entry-title, h3.entry-title, .post-title, h2, h3, a[title]",
            linkSelector = "a[href]",
            posterSelector = "img",
            yearSelector = ".post-date, .year, time",
            qualitySelector = ".quality, .badge, .tag"
        ),
        PatternPreset(
            name = "Anime Grid / ListUpd",
            cardSelector = ".listupd .bs, .bsx, .uta, .anime-card, .film_list-wrap .flw-item, .swiper-slide article",
            titleSelector = ".tt, .eggtitle, .film-name a, h3, h2, a[title]",
            linkSelector = "a[href]",
            posterSelector = "img",
            yearSelector = ".epx, .year, .fdi-item",
            qualitySelector = ".typez, .status, .tick-item"
        ),
        PatternPreset(
            name = "Modern Card Grid",
            cardSelector = ".grid > div, .grid > article, .movies-grid > div, main article, section article",
            titleSelector = "h1, h2, h3, h4, .title, [class*='title'], a[title]",
            linkSelector = "a[href]",
            posterSelector = "img",
            yearSelector = "[class*='year'], time, span",
            qualitySelector = "[class*='quality'], [class*='res']"
        )
    )

    private val navBlacklist = listOf(
        "/category/", "/tag/", "/genre/", "/author/", "/page/",
        "/wp-login", "/wp-admin", "/privacy", "/dmca", "/terms",
        "/contact", "/about", "/how-to-download", "/telegram", "/#"
    )

    private data class FetchedPage(
        val finalUrl: String,
        val statusCode: Int,
        val contentType: String,
        val body: String
    )

    private fun fetchUrl(
        rawUrl: String,
        customHeaders: Map<String, String> = emptyMap(),
        referer: String? = null,
        timeoutMs: Long = 14_000L
    ): FetchedPage {
        val normalized = if (rawUrl.startsWith("http://", true) || rawUrl.startsWith("https://", true)) {
            rawUrl.trim()
        } else {
            "https://${rawUrl.trim()}"
        }

        val reqBuilder = Request.Builder()
            .url(normalized)
            .header(
                "User-Agent",
                customHeaders["User-Agent"]
                    ?: "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Mobile Safari/537.36"
            )
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,application/json;q=0.8,*/*;q=0.7")
            .header("Accept-Language", "en-US,en;q=0.9")

        if (!referer.isNullOrBlank()) {
            reqBuilder.header("Referer", referer)
        }
        customHeaders.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) reqBuilder.header(k, v)
        }

        val client = okHttpClient.newBuilder()
            .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .build()

        client.newCall(reqBuilder.build()).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            return FetchedPage(
                finalUrl = resp.request.url.toString(),
                statusCode = resp.code,
                contentType = resp.header("Content-Type").orEmpty(),
                body = bodyStr
            )
        }
    }

    fun inspectSite(
        rawUrl: String,
        customHeaders: Map<String, String> = emptyMap()
    ): UniversalScraperInspectResult {
        var fetched = fetchUrl(rawUrl, customHeaders)
        var baseUrl = normalizeCatalogBaseUrl(fetched.finalUrl)
        var cleaned = UniversalAdBlocker.stripAds(fetched.body, baseUrl)
        var doc = cleaned.document
        var blockedCount = cleaned.blockedAdsCount
        val features = mutableListOf<String>()

        val probeFallback = extractFallbackAnchorCards(doc, baseUrl, "probe", "probe", MediaType.MOVIE, true)
        if (probeFallback.size < 4) {
            val gateUrl = detectLandingGateUrl(doc, fetched.finalUrl)
            if (gateUrl != null && gateUrl != fetched.finalUrl) {
                runCatching {
                    val gateFetched = fetchUrl(gateUrl, customHeaders, referer = fetched.finalUrl)
                    fetched = gateFetched
                    baseUrl = normalizeCatalogBaseUrl(gateFetched.finalUrl)
                    val gateCleaned = UniversalAdBlocker.stripAds(gateFetched.body, baseUrl)
                    doc = gateCleaned.document
                    blockedCount += gateCleaned.blockedAdsCount
                    features.add("Auto-bypassed landing splash gate")
                }
            }
        }

        val originUrl = originOf(baseUrl)
        val rawTitle = doc.selectFirst("meta[property='og:site_name']")?.attr("content")?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: doc.title().split(Regex("[|\\-–—]")).firstOrNull()?.trim()?.takeIf { it.isNotBlank() }
            ?: runCatching { URI(originUrl).host.removePrefix("www.") }.getOrDefault("Custom Site")

        val lowerBody = fetched.body.lowercase()
        val isWordPress = lowerBody.contains("wp-content") ||
            lowerBody.contains("wp-json") ||
            doc.selectFirst("meta[name='generator']")?.attr("content")?.contains("wordpress", ignoreCase = true) == true
        if (isWordPress) features.add("WordPress CMS")
        if (blockedCount > 0) features.add("Stripped $blockedCount ad/popup elements")

        val siteId = "uscraper_${sha1Short(originUrl)}"
        val searchTemplate = detectSearchTemplate(doc, originUrl)
        features.add("Search: ${searchTemplate.removePrefix(originUrl)}")

        val mediaHint = inferMediaType("$rawTitle $baseUrl", MediaType.MOVIE)
        var bestPattern = knownPatterns.first()
        var bestItems = emptyList<MediaSummary>()

        for (pat in knownPatterns) {
            val found = extractCards(
                doc = doc,
                baseUrl = baseUrl,
                siteId = siteId,
                siteName = rawTitle,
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
            }
        }

        if (bestItems.size < 4 && isWordPress) {
            val wpItems = tryWordPressJson(originUrl, siteId, rawTitle, mediaHint, 1, null, customHeaders)
            if (wpItems.size > bestItems.size) {
                bestItems = wpItems
                features.add("WP-JSON REST Catalog")
            }
        }

        if (bestItems.size < 4) {
            val fallback = extractFallbackAnchorCards(doc, baseUrl, siteId, rawTitle, mediaHint, true)
            if (fallback.size > bestItems.size) {
                bestItems = fallback
                features.add("Semantic Poster-Link Heuristic")
            }
        } else {
            features.add("Template: ${bestPattern.name}")
        }

        val site = UniversalScraperSite(
            id = siteId,
            name = rawTitle,
            baseUrl = baseUrl,
            searchUrlTemplate = searchTemplate,
            engineType = if (bestItems.isNotEmpty()) bestPattern.name else "Universal Heuristic",
            mediaTypeHint = mediaHint,
            enabled = true,
            adBlockEnabled = true,
            stripRedirects = true,
            useWpJsonFallback = isWordPress,
            customHeaders = customHeaders,
            selectors = UniversalScraperSelectors(
                cardSelector = bestPattern.cardSelector,
                titleSelector = bestPattern.titleSelector,
                linkSelector = bestPattern.linkSelector,
                posterSelector = bestPattern.posterSelector,
                yearSelector = bestPattern.yearSelector,
                qualitySelector = bestPattern.qualitySelector
            ),
            createdAtEpochMs = System.currentTimeMillis(),
            lastTestedEpochMs = System.currentTimeMillis(),
            lastItemCount = bestItems.size
        )

        return UniversalScraperInspectResult(
            site = site,
            previewItems = bestItems.take(24),
            blockedAdsCount = blockedCount,
            detectedFeatures = features
        )
    }

    fun scrapeCatalog(site: UniversalScraperSite, page: Int = 1): List<CatalogRow> {
        val targetUrl = if (page <= 1) site.baseUrl else "${site.baseUrl.trimEnd('/')}/page/$page/"
        val fetched = fetchUrl(targetUrl, site.customHeaders)
        val doc = if (site.adBlockEnabled) {
            UniversalAdBlocker.stripAds(fetched.body, fetched.finalUrl).document
        } else {
            Jsoup.parse(fetched.body, fetched.finalUrl)
        }

        var items = extractCards(
            doc, fetched.finalUrl, site.id, site.name, site.mediaTypeHint, site.stripRedirects, site.selectors
        )

        if (items.size < 4) {
            for (pat in knownPatterns) {
                val candidate = extractCards(
                    doc, fetched.finalUrl, site.id, site.name, site.mediaTypeHint, site.stripRedirects,
                    UniversalScraperSelectors(
                        cardSelector = pat.cardSelector,
                        titleSelector = pat.titleSelector,
                        linkSelector = pat.linkSelector,
                        posterSelector = pat.posterSelector,
                        yearSelector = pat.yearSelector,
                        qualitySelector = pat.qualitySelector
                    )
                )
                if (candidate.size > items.size) items = candidate
            }
        }

        if (items.size < 4 && site.useWpJsonFallback) {
            val wpItems = tryWordPressJson(
                originOf(site.baseUrl), site.id, site.name, site.mediaTypeHint, page, null, site.customHeaders
            )
            if (wpItems.size > items.size) items = wpItems
        }

        if (items.size < 4) {
            val fallback = extractFallbackAnchorCards(
                doc, fetched.finalUrl, site.id, site.name, site.mediaTypeHint, site.stripRedirects
            )
            if (fallback.size > items.size) items = fallback
        }

        if (items.isEmpty()) return emptyList()

        val rows = mutableListOf(
            CatalogRow(
                id = "${site.id}_latest_$page",
                providerId = site.id,
                providerName = site.name,
                title = "${site.name} · Latest",
                items = items.take(24),
                hasNextPage = true
            )
        )

        val seriesOrAnime = items.filter { it.type == MediaType.ANIME || it.type == MediaType.TV_SERIES }
        val movies = items.filter { it.type == MediaType.MOVIE }
        if (seriesOrAnime.size >= 4 && movies.size >= 4) {
            rows.add(
                CatalogRow(
                    id = "${site.id}_series_$page",
                    providerId = site.id,
                    providerName = site.name,
                    title = "${site.name} · Series & Anime",
                    items = seriesOrAnime.take(18),
                    hasNextPage = false
                )
            )
        }
        return rows
    }

    fun search(site: UniversalScraperSite, query: String, page: Int = 1): List<MediaSummary> {
        val q = query.trim()
        if (q.isBlank()) return emptyList()
        val encoded = URLEncoder.encode(q, "UTF-8")
        val searchUrl = site.searchUrlTemplate.ifBlank { "${originOf(site.baseUrl)}/?s={query}" }
            .replace("{query}", encoded)

        var items = runCatching {
            val fetched = fetchUrl(searchUrl, site.customHeaders)
            val doc = if (site.adBlockEnabled) {
                UniversalAdBlocker.stripAds(fetched.body, fetched.finalUrl).document
            } else {
                Jsoup.parse(fetched.body, fetched.finalUrl)
            }
            var found = extractCards(
                doc, fetched.finalUrl, site.id, site.name, site.mediaTypeHint, site.stripRedirects, site.selectors
            )
            if (found.isEmpty()) {
                for (pat in knownPatterns) {
                    val c = extractCards(
                        doc, fetched.finalUrl, site.id, site.name, site.mediaTypeHint, site.stripRedirects,
                        UniversalScraperSelectors(
                            cardSelector = pat.cardSelector,
                            titleSelector = pat.titleSelector,
                            linkSelector = pat.linkSelector,
                            posterSelector = pat.posterSelector,
                            yearSelector = pat.yearSelector,
                            qualitySelector = pat.qualitySelector
                        )
                    )
                    if (c.size > found.size) found = c
                }
            }
            if (found.isEmpty()) {
                found = extractFallbackAnchorCards(
                    doc, fetched.finalUrl, site.id, site.name, site.mediaTypeHint, site.stripRedirects
                )
            }
            found
        }.getOrDefault(emptyList())

        if (items.isEmpty() && site.useWpJsonFallback) {
            items = tryWordPressJson(
                originOf(site.baseUrl), site.id, site.name, site.mediaTypeHint, page, q, site.customHeaders
            )
        }
        return items.take(30)
    }

    fun loadDetails(site: UniversalScraperSite, url: String): MediaDetails {
        val fetched = fetchUrl(url, site.customHeaders, referer = site.baseUrl)
        val doc = if (site.adBlockEnabled) {
            UniversalAdBlocker.stripAds(fetched.body, fetched.finalUrl).document
        } else {
            Jsoup.parse(fetched.body, fetched.finalUrl)
        }

        val title = cleanText(doc.selectFirst("h1.entry-title, h1.title, .data h1, main h1, h1")?.text())
            .ifBlank { cleanText(doc.selectFirst("meta[property='og:title']")?.attr("content")) }
            .ifBlank { doc.title().split(Regex("[|\\-–—]")).firstOrNull()?.trim().orEmpty() }
            .ifBlank { "Untitled" }

        val posterUrl = doc.selectFirst("meta[property='og:image']")?.attr("content")?.takeIf { it.isNotBlank() }
            ?: doc.selectFirst(".poster img, .thumb img, .wp-post-image, article img")
                ?.let { resolveImageUrl(it, fetched.finalUrl) }

        val plot = cleanText(doc.selectFirst(site.selectors.plotSelector)?.text())
            .ifBlank { cleanText(doc.selectFirst("meta[property='og:description']")?.attr("content")) }
            .ifBlank { cleanText(doc.selectFirst("meta[name='description']")?.attr("content")) }
            .takeIf { it.isNotBlank() }

        val tags = doc.select(".sgeneros a, .genres a, .cat-links a, a[rel='tag'], .tags a")
            .mapNotNull { cleanText(it.text()).takeIf { t -> t.isNotBlank() && t.length < 32 } }
            .distinct()
            .take(8)

        val episodes = mutableListOf<Episode>()
        val seenUrls = HashSet<String>()
        val epSelectors = listOf(
            site.selectors.episodeSelector,
            ".episodios li a, .eplister li a, .episodes-list a, .season-episodes a",
            "a[href*='episode'], a[href*='-ep-'], a[href*='/watch/']",
            ".entry-content a[href], .wp-content a[href], main a[href]"
        ).filter { it.isNotBlank() }

        for (sel in epSelectors) {
            val isBroad = sel.contains(".entry-content") || sel.contains("main a")
            doc.select(sel).forEach { el ->
                val rawHref = el.attr("href")
                if (rawHref.isBlank()) return@forEach
                val resolved = if (site.stripRedirects) {
                    UniversalAdBlocker.unwrapRedirectUrl(rawHref, fetched.finalUrl).url
                } else {
                    UniversalAdBlocker.resolveAbsoluteUrl(rawHref, fetched.finalUrl) ?: return@forEach
                }
                if (UniversalAdBlocker.isAdOrTrackerUrl(resolved) || !seenUrls.add(resolved)) return@forEach

                val label = cleanText(el.text()).ifBlank { cleanText(el.attr("title")) }
                if (label.length < 2 || UniversalAdBlocker.isAdLabel(label)) return@forEach

                if (isBroad) {
                    val hintRegex = Regex(
                        """\b(episode|ep\s*\d+|s\d+e\d+|480p|720p|1080p|2160p|4k|watch|stream|server|mirror|download|gdrive|hubcloud|hubdrive|filepress|gdflix|vcloud|streamtape|dood|filemoon|vidhide|streamwish)\b""",
                        RegexOption.IGNORE_CASE
                    )
                    if (!hintRegex.containsMatchIn("$label $resolved")) return@forEach
                }

                val epMatch = Regex("""(?:ep(?:isode)?\s*#?(\d+)|e(\d+))""", RegexOption.IGNORE_CASE).find(label)
                val seasonMatch = Regex("""s(?:eason)?\s*(\d+)""", RegexOption.IGNORE_CASE).find(label)
                val epNum = epMatch?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }?.toIntOrNull()
                    ?: (episodes.size + 1)

                episodes.add(
                    Episode(
                        id = sha1Short(resolved),
                        name = label,
                        season = seasonMatch?.groupValues?.getOrNull(1)?.toIntOrNull(),
                        episodeNumber = epNum,
                        dataUrl = resolved
                    )
                )
            }
            if (episodes.size >= 4 && !isBroad) break
        }

        val recommendations = extractFallbackAnchorCards(
            doc, fetched.finalUrl, site.id, site.name, site.mediaTypeHint, site.stripRedirects
        ).filter { it.url != fetched.finalUrl }.take(12)

        return MediaDetails(
            id = "${site.id}_${sha1Short(fetched.finalUrl)}",
            providerId = site.id,
            providerName = site.name,
            title = title,
            url = fetched.finalUrl,
            type = inferMediaType("$title ${tags.joinToString(" ")}", site.mediaTypeHint),
            plot = plot,
            posterUrl = posterUrl,
            backdropUrl = posterUrl,
            year = inferYear(title),
            tags = tags,
            episodes = episodes.take(120),
            recommendations = recommendations,
            playDataUrl = fetched.finalUrl
        )
    }

    fun resolveCleanLinks(site: UniversalScraperSite, targetUrl: String, timeoutMs: Long = 20_000L): ResolvedLinks {
        val streams = mutableListOf<StreamSource>()
        val subtitles = mutableListOf<SubtitleTrack>()
        val seenUrls = HashSet<String>()

        data class QueueNode(val url: String, val depth: Int, val referer: String, val label: String)

        val queue = ArrayDeque<QueueNode>()
        queue.add(QueueNode(targetUrl, 0, site.baseUrl, site.name))
        val visited = HashSet<String>()

        while (queue.isNotEmpty() && visited.size < 6) {
            val current = queue.removeFirst()
            val cleanTarget = if (site.stripRedirects) {
                UniversalAdBlocker.unwrapRedirectUrl(current.url, current.referer).url
            } else {
                UniversalAdBlocker.resolveAbsoluteUrl(current.url, current.referer) ?: current.url
            }

            if (!visited.add(cleanTarget) || UniversalAdBlocker.isAdOrTrackerUrl(cleanTarget)) continue

            if (Regex("""\.(m3u8|mp4|mkv|webm|mpd)(\?|$)""", RegexOption.IGNORE_CASE).containsMatchIn(cleanTarget)) {
                if (seenUrls.add(cleanTarget)) {
                    val format = classifyFormat(cleanTarget)
                    val q = inferQuality(cleanTarget) ?: "Auto"
                    streams.add(
                        StreamSource(
                            id = sha1Short(cleanTarget),
                            providerId = site.id,
                            providerName = site.name,
                            extractorName = current.label,
                            url = cleanTarget,
                            qualityLabel = q,
                            qualityScore = scoreStream(cleanTarget, q, format),
                            format = format,
                            headers = mapOf("Referer" to current.referer),
                            referer = current.referer
                        )
                    )
                }
                continue
            }

            val fetched = runCatching {
                fetchUrl(cleanTarget, site.customHeaders, referer = current.referer, timeoutMs = timeoutMs.coerceAtMost(12_000L))
            }.getOrNull() ?: continue

            val rawScan = scanTextForDirectMediaUrls(
                rawText = fetched.body,
                providerId = site.id,
                providerName = site.name,
                extractorName = if (current.depth == 0) "${site.name} Direct" else hostOf(fetched.finalUrl),
                referer = fetched.finalUrl
            )
            rawScan.streams.forEach { s -> if (seenUrls.add(s.url)) streams.add(s) }
            rawScan.subtitles.forEach { sub -> if (seenUrls.add(sub.url)) subtitles.add(sub) }

            // Follow meta-refresh or JS location redirects inside mirror wrappers
            val metaMatch = Regex("""<meta[^>]+http-equiv=["']refresh["'][^>]+content=["'][^"']*url=([^"'\s>]+)""", RegexOption.IGNORE_CASE)
                .find(fetched.body)?.groupValues?.getOrNull(1)
            val jsMatch = Regex("""(?:window\.)?location(?:\.href)?\s*=\s*["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(fetched.body)?.groupValues?.getOrNull(1)
            val interstitialRedirect = metaMatch ?: jsMatch
            if (interstitialRedirect != null && current.depth < 2) {
                val absRedirect = UniversalAdBlocker.unwrapRedirectUrl(interstitialRedirect, fetched.finalUrl).url
                if (!UniversalAdBlocker.isAdOrTrackerUrl(absRedirect) && absRedirect !in visited) {
                    queue.add(QueueNode(absRedirect, current.depth + 1, fetched.finalUrl, hostOf(absRedirect)))
                }
            }

            val doc = if (site.adBlockEnabled) {
                UniversalAdBlocker.stripAds(fetched.body, fetched.finalUrl).document
            } else {
                Jsoup.parse(fetched.body, fetched.finalUrl)
            }

            doc.select("video source[src], video[src]").forEach { el ->
                val src = el.attr("src")
                val abs = UniversalAdBlocker.resolveAbsoluteUrl(src, fetched.finalUrl) ?: return@forEach
                if (!UniversalAdBlocker.isAdOrTrackerUrl(abs) && seenUrls.add(abs)) {
                    val format = classifyFormat(abs)
                    val q = el.attr("label").ifBlank { inferQuality(abs) ?: "Auto" }
                    streams.add(
                        StreamSource(
                            id = sha1Short(abs),
                            providerId = site.id,
                            providerName = site.name,
                            extractorName = "HTML5 Video",
                            url = abs,
                            qualityLabel = q,
                            qualityScore = scoreStream(abs, q, format),
                            format = format,
                            headers = mapOf("Referer" to fetched.finalUrl),
                            referer = fetched.finalUrl
                        )
                    )
                }
            }

            doc.select("track[src]").forEach { el ->
                val abs = UniversalAdBlocker.resolveAbsoluteUrl(el.attr("src"), fetched.finalUrl) ?: return@forEach
                if (!UniversalAdBlocker.isAdOrTrackerUrl(abs) && seenUrls.add(abs)) {
                    subtitles.add(
                        SubtitleTrack(
                            url = abs,
                            language = el.attr("srclang").ifBlank { "en" },
                            label = el.attr("label").ifBlank { "Subtitle" }
                        )
                    )
                }
            }

            doc.select("iframe").forEach { el ->
                val rawSrc = el.attr("src")
                    .ifBlank { el.attr("data-src") }
                    .ifBlank { el.attr("data-lazy-src") }
                if (rawSrc.isBlank()) return@forEach
                val abs = UniversalAdBlocker.unwrapRedirectUrl(rawSrc, fetched.finalUrl).url
                if (UniversalAdBlocker.isAdOrTrackerUrl(abs)) return@forEach
                if (current.depth < 2 && abs !in visited) {
                    queue.add(QueueNode(abs, current.depth + 1, fetched.finalUrl, hostOf(abs)))
                }
            }
        }

        val sorted = streams.sortedByDescending { it.qualityScore }.take(30)
        return ResolvedLinks(
            streams = sorted,
            subtitles = subtitles.distinctBy { it.url }
        )
    }

    fun runDiagnosticTest(site: UniversalScraperSite): UniversalScraperTestResult {
        val start = System.currentTimeMillis()
        val notes = mutableListOf<String>()
        return runCatching {
            val rows = scrapeCatalog(site, 1)
            val allItems = rows.flatMap { it.items }
            notes.add("Catalog extracted ${allItems.size} item(s).")

            val first = allItems.firstOrNull()
            var searchCount = 0
            var detailsOk = false
            var streamsCount = 0
            var sampleStreamUrl: String? = null

            if (first != null) {
                val query = first.title.split(" ").take(2).joinToString(" ")
                val searchRes = search(site, query, 1)
                searchCount = searchRes.size
                notes.add("Search for \"$query\" matched $searchCount item(s).")

                val details = loadDetails(site, first.url)
                detailsOk = details.title.isNotBlank()
                val playTarget = details.episodes.firstOrNull()?.dataUrl ?: details.playDataUrl ?: first.url

                val links = resolveCleanLinks(site, playTarget, 15_000L)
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
            UniversalScraperTestResult(
                ok = false,
                durationMs = System.currentTimeMillis() - start,
                notes = listOf(err.message ?: "Diagnostic test failed")
            )
        }
    }

    private fun scanTextForDirectMediaUrls(
        rawText: String,
        providerId: String,
        providerName: String,
        extractorName: String,
        referer: String
    ): ResolvedLinks {
        val streams = mutableListOf<StreamSource>()
        val subtitles = mutableListOf<SubtitleTrack>()
        val seen = HashSet<String>()

        val chunks = buildList {
            add(rawText)
            addAll(UniversalAdBlocker.unpackPackerJs(rawText))
            addAll(UniversalAdBlocker.extractBase64DecodedStrings(rawText))
        }

        val mediaRegex = Regex("""https?://[^\s"'<>\\`]+?\.(?:m3u8|mp4|mkv|webm|mpd)(?:\?[^\s"'<>\\`]*)?""", RegexOption.IGNORE_CASE)
        val fileJsonRegex = Regex("""(?:file|src|url)\s*[:=]\s*["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE)
        val subRegex = Regex("""https?://[^\s"'<>\\`]+?\.(?:vtt|srt)(?:\?[^\s"'<>\\`]*)?""", RegexOption.IGNORE_CASE)

        for (raw in chunks) {
            val chunk = raw.replace("\\/", "/")
            mediaRegex.findAll(chunk).forEach { m ->
                val url = m.value
                if (!UniversalAdBlocker.isAdOrTrackerUrl(url) && seen.add(url)) {
                    val format = classifyFormat(url)
                    val q = inferQuality(url) ?: "Auto"
                    streams.add(
                        StreamSource(
                            id = sha1Short(url),
                            providerId = providerId,
                            providerName = providerName,
                            extractorName = extractorName,
                            url = url,
                            qualityLabel = q,
                            qualityScore = scoreStream(url, q, format),
                            format = format,
                            headers = mapOf("Referer" to referer),
                            referer = referer
                        )
                    )
                }
            }
            fileJsonRegex.findAll(chunk).forEach { m ->
                val url = m.groupValues[1]
                if (Regex("""\.(m3u8|mp4|mkv|webm|mpd)""", RegexOption.IGNORE_CASE).containsMatchIn(url) &&
                    !UniversalAdBlocker.isAdOrTrackerUrl(url) &&
                    seen.add(url)
                ) {
                    val format = classifyFormat(url)
                    val q = inferQuality(url) ?: "Auto"
                    streams.add(
                        StreamSource(
                            id = sha1Short(url),
                            providerId = providerId,
                            providerName = providerName,
                            extractorName = extractorName,
                            url = url,
                            qualityLabel = q,
                            qualityScore = scoreStream(url, q, format),
                            format = format,
                            headers = mapOf("Referer" to referer),
                            referer = referer
                        )
                    )
                }
            }
            subRegex.findAll(chunk).forEach { m ->
                val url = m.value
                if (!UniversalAdBlocker.isAdOrTrackerUrl(url) && seen.add(url)) {
                    subtitles.add(SubtitleTrack(url = url, language = "en", label = "Subtitle"))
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
            val rawHref = selectors.linkSelector.takeIf { it.isNotBlank() }
                ?.let { card.selectFirst(it)?.attr("href") }
                ?.takeIf { it.isNotBlank() }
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
        stripRedirects: Boolean
    ): List<MediaSummary> {
        val items = mutableListOf<MediaSummary>()
        val seen = HashSet<String>()

        doc.select("main a[href], #content a[href], .content a[href], body a[href]").forEach { a ->
            if (a.closest("header, nav, footer, .menu, .navbar, .sidebar") != null) return@forEach
            val img = a.selectFirst("img") ?: return@forEach
            val rawHref = a.attr("href").takeIf { it.isNotBlank() } ?: return@forEach

            val resolved = if (stripRedirects) {
                UniversalAdBlocker.unwrapRedirectUrl(rawHref, baseUrl).url
            } else {
                UniversalAdBlocker.resolveAbsoluteUrl(rawHref, baseUrl) ?: return@forEach
            }
            if (!seen.add(resolved)) return@forEach

            val title = cleanText(a.attr("title"))
                .ifBlank { cleanText(img.attr("alt")) }
                .ifBlank { cleanText(a.selectFirst("h2,h3,h4,.title,span")?.text()) }
                .ifBlank { cleanText(a.text()) }

            if (isLikelyNavOrNoise(resolved, title, baseUrl)) return@forEach
            val posterUrl = resolveImageUrl(img, baseUrl) ?: return@forEach

            items.add(
                MediaSummary(
                    id = "${siteId}_${sha1Short(resolved)}",
                    providerId = siteId,
                    providerName = siteName,
                    title = title,
                    url = resolved,
                    type = inferMediaType(title, mediaHint),
                    posterUrl = posterUrl,
                    year = inferYear(title),
                    qualityLabel = inferQuality(title)
                )
            )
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
        return runCatching {
            val sb = StringBuilder("${originUrl.trimEnd('/')}/wp-json/wp/v2/posts?_embed=1&per_page=20&page=$page")
            if (!searchQuery.isNullOrBlank()) {
                sb.append("&search=").append(URLEncoder.encode(searchQuery, "UTF-8"))
            }
            val res = fetchUrl(sb.toString(), customHeaders, timeoutMs = 8_000L)
            if (res.statusCode != 200 || !res.contentType.contains("json", ignoreCase = true)) {
                return emptyList()
            }
            val arr = json.parseToJsonElement(res.body).jsonArray
            arr.mapNotNull { el ->
                val obj = el.jsonObject
                val link = obj["link"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val rawTitleHtml = obj["title"]?.jsonObject?.get("rendered")?.jsonPrimitive?.content ?: return@mapNotNull null
                val title = cleanText(Jsoup.parse(rawTitleHtml).text())
                if (title.isBlank()) return@mapNotNull null
                val poster = obj["_embedded"]?.jsonObject
                    ?.get("wp:featuredmedia")?.jsonArray
                    ?.firstOrNull()?.jsonObject
                    ?.get("source_url")?.jsonPrimitive?.content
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
    }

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
            val inputName = form.selectFirst("input[name='s'], input[type='search'], input[type='text']")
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

    private fun resolveImageUrl(img: Element, baseUrl: String): String? {
        val candidates = listOf(
            img.attr("data-src"),
            img.attr("data-lazy-src"),
            img.attr("data-original"),
            img.attr("data-cfsrc"),
            img.attr("src"),
            img.attr("srcset").split(",").firstOrNull()?.trim()?.split(" ")?.firstOrNull().orEmpty()
        )
        for (c in candidates) {
            val trimmed = c.trim()
            if (trimmed.isBlank() || trimmed.startsWith("data:image/svg") || trimmed.startsWith("data:image/gif")) continue
            val abs = UniversalAdBlocker.resolveAbsoluteUrl(trimmed, baseUrl) ?: continue
            if ((abs.startsWith("http://", true) || abs.startsWith("https://", true)) &&
                !UniversalAdBlocker.isAdOrTrackerUrl(abs)
            ) {
                return abs
            }
        }
        return null
    }

    private fun isLikelyNavOrNoise(url: String, title: String, baseUrl: String): Boolean {
        if (title.length < 2 || title.length > 180) return true
        if (UniversalAdBlocker.isAdOrTrackerUrl(url) || UniversalAdBlocker.isAdLabel(title)) return true
        val u = runCatching { URI(url) }.getOrNull() ?: return true
        val b = runCatching { URI(baseUrl) }.getOrNull()
        val path = u.path.orEmpty().lowercase()
        if ((path.isEmpty() || path == "/" || (b != null && path == b.path?.lowercase() && u.query == null))) return true
        if (navBlacklist.any { path.contains(it) }) return true
        val lt = title.lowercase()
        return lt in setOf("home", "movies", "series", "anime", "login", "sign in", "next", "previous", "read more")
    }

    private fun cleanText(raw: String?): String =
        (raw ?: "").replace(Regex("\\s+"), " ").replace(Regex("^Download\\s+", RegexOption.IGNORE_CASE), "").trim()

    private fun inferYear(text: String): Int? =
        Regex("""\b(19\d{2}|20[0-3]\d)\b""").find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()

    private fun inferQuality(text: String): String? =
        Regex("""\b(2160p|4K|UHD|1080p|720p|480p|360p|HDRip|WEB-DL|WEBRip|BluRay|HEVC|10bit|Dual Audio|Hindi|Sub|Dub)\b""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.getOrNull(1)

    private fun inferMediaType(text: String, fallback: MediaType): MediaType {
        val lower = text.lowercase()
        return when {
            lower.contains("anime") || lower.contains("subbed") || lower.contains("dubbed") || lower.contains("episode") -> MediaType.ANIME
            lower.contains("season") || lower.contains("series") || lower.contains("s01") || lower.contains("tv show") -> MediaType.TV_SERIES
            lower.contains("movie") || lower.contains("film") || lower.contains("bluray") -> MediaType.MOVIE
            else -> fallback
        }
    }

    private fun classifyFormat(url: String): StreamFormat {
        val lower = url.lowercase()
        return when {
            lower.contains(".m3u8") -> StreamFormat.HLS
            lower.contains(".mpd") -> StreamFormat.DASH
            Regex("""\.(mp4|mkv|webm)(\?|$)""", RegexOption.IGNORE_CASE).containsMatchIn(lower) -> StreamFormat.MP4
            else -> StreamFormat.OTHER
        }
    }

    private fun scoreStream(url: String, label: String, format: StreamFormat): Int {
        var score = when (format) {
            StreamFormat.HLS -> 300
            StreamFormat.MP4 -> 280
            StreamFormat.DASH -> 260
            StreamFormat.OTHER -> 120
        }
        val combined = "$url $label".lowercase()
        score += when {
            combined.contains("2160") || combined.contains("4k") -> 90
            combined.contains("1080") -> 70
            combined.contains("720") -> 50
            combined.contains("480") -> 30
            else -> 0
        }
        return score
    }

    private fun normalizeCatalogBaseUrl(rawUrl: String): String {
        val u = URI(rawUrl)
        return URI(u.scheme, u.authority, u.path, u.query, null).toString()
    }

    private fun originOf(rawUrl: String): String {
        val u = URI(rawUrl)
        return "${u.scheme}://${u.authority}"
    }

    private fun hostOf(rawUrl: String): String =
        runCatching { URI(rawUrl).host.removePrefix("www.") }.getOrDefault("Stream")

    private fun sha1Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(12)
    }
}
