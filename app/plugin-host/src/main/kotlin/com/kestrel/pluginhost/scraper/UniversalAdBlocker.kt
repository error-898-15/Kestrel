// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.scraper

import android.util.Base64
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

object UniversalAdBlocker {

    private val adDomainKeywords = listOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "googletagmanager.com",
        "google-analytics.com",
        "adsterra",
        "popads",
        "popcash",
        "propellerads",
        "hilltopads",
        "exoclick",
        "juicyads",
        "trafficjunky",
        "admaven",
        "monetag",
        "clickadu",
        "richpush",
        "pushground",
        "mgid.com",
        "taboola.com",
        "outbrain.com",
        "acscdn.com",
        "onclkds.com",
        "onclickalgo.com",
        "a-ads.com",
        "tsyndicate.com",
        "realsrv.com",
        "bet365",
        "1xbet",
        "melbet",
        "parimatch",
        "mostbet",
        "histats.com",
        "yandex.ru/metrika",
        "mc.yandex.ru",
        "sharethis.com",
        "addthis.com",
        "coinhive",
        "smartadserver",
        "pubmatic",
        "rubiconproject",
        "criteo",
        "adnxs.com",
        "openx.net",
        "amzn-adsystem",
        "revcontent.com",
        "adskeeper.com",
        "trafficstars",
        "whos.amung.us",
        "highperformanceformat.com",
        "profitablegate",
        "topcreativeformat",
        "effectivegatecpm",
        "alwingulla",
        "pushame",
        "notifpush",
        "ad-score.com",
        "adspyglass",
        "adtng.com",
        "tsyndicate",
        "bidgear",
        "pubfuture",
        "infolinks",
        "chitika",
        "bidvertiser",
        "shorte.st",
        "adf.ly",
        "bc.vc",
        "ouo.press/ads",
        "disable-devtool"
    )

    private val adPathHints = listOf(
        "/ads/",
        "/adserver",
        "/popunder",
        "/popup-ad",
        "/banner-ad",
        "/sponsor-click",
        "promo=",
        "aff_id=",
        "utm_source=pop",
        "click_id=pop"
    )

    private val redirectParamKeys = listOf(
        "url", "u", "link", "go", "dest", "destination",
        "redirect", "redirect_to", "target", "r", "to",
        "next", "out", "q", "href", "l", "redir"
    )

    private val adTextHints = listOf(
        "bet now",
        "casino",
        "1xbet",
        "claim bonus",
        "download apk fast",
        "vpn recommended",
        "install extension",
        "sponsored",
        "advertisement",
        "telegram channel",
        "join telegram",
        "join our telegram",
        "whatsapp channel",
        "adult games",
        "play now free"
    )

    data class CleanDocumentResult(
        val document: Document,
        val blockedAdsCount: Int
    )

    data class UnwrapResult(
        val url: String,
        val unwrapped: Boolean
    )

    fun isAdOrTrackerUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return true
        val lower = rawUrl.trim().lowercase()
        if (lower.startsWith("javascript:") ||
            lower.startsWith("data:") ||
            lower.startsWith("vbscript:") ||
            lower.startsWith("mailto:") ||
            lower.startsWith("tel:") ||
            lower.startsWith("tg:") ||
            lower.startsWith("whatsapp:") ||
            lower == "#"
        ) {
            return true
        }
        val host = runCatching { URI(lower).host.orEmpty() }.getOrDefault(lower)
        if (adDomainKeywords.any { kw -> host.contains(kw) || lower.contains(kw) }) return true
        if (adPathHints.any { lower.contains(it) }) return true
        return false
    }

    fun isAdLabel(text: String?): Boolean {
        val lower = text?.trim()?.lowercase().orEmpty()
        if (lower.isEmpty()) return false
        return adTextHints.any { lower.contains(it) }
    }

    fun resolveAbsoluteUrl(rawUrl: String, baseUrl: String): String? {
        val trimmed = rawUrl.trim()
            .replace("&amp;", "&")
            .replace("\\/", "/")
        if (trimmed.isEmpty() || trimmed == "#" || trimmed.startsWith("javascript:", ignoreCase = true)) {
            return null
        }
        return runCatching {
            val normalized = when {
                trimmed.startsWith("//") -> "https:$trimmed"
                else -> trimmed
            }
            URI(baseUrl).resolve(normalized).toString()
        }.getOrNull()
    }

    fun fallbackFaviconUrl(rawUrl: String): String? {
        val host = runCatching {
            val normalized = if (rawUrl.startsWith("http://", true) || rawUrl.startsWith("https://", true)) {
                rawUrl
            } else {
                "https://$rawUrl"
            }
            URI(normalized).host?.lowercase()?.trim()
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: return null
        return "https://www.google.com/s2/favicons?sz=128&domain=$host"
    }

    /**
     * Extracts the highest-quality raster (PNG/WebP/JPG) logo/icon URL from a website's HTML.
     * Skips SVG/ICO (since Coil without coil-svg may fail on SVG/broken ICOs) and guarantees
     * a crisp 128px PNG fallback via Google's favicon service.
     */
    fun extractWebsiteLogoUrl(doc: Document, baseUrl: String): String? {
        val host = runCatching { URI(baseUrl).host?.lowercase().orEmpty() }.getOrDefault("")
        if (host.contains("youtube.com") || host == "youtu.be") {
            return "https://www.google.com/s2/favicons?sz=128&domain=youtube.com"
        }

        data class IconCandidate(val url: String, val score: Int)
        val candidates = mutableListOf<IconCandidate>()

        fun consider(raw: String?, baseScore: Int, sizeHint: String = "") {
            if (raw.isNullOrBlank()) return
            val abs = resolveAbsoluteUrl(raw, baseUrl) ?: return
            if (isAdOrTrackerUrl(abs)) return
            val lower = abs.lowercase().substringBefore('?')
            // Skip SVG/ICO/GIF unless no other choice; Coil decodes PNG/WebP/JPG reliably
            if (lower.endsWith(".svg") || lower.endsWith(".gif") || lower.contains("data:image")) return
            val isIco = lower.endsWith(".ico")
            val parsedSize = Regex("""(\d+)\s*[xX]\s*(\d+)""").find(sizeHint)
                ?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            var score = baseScore
            if (parsedSize >= 180) score += 60
            else if (parsedSize >= 120) score += 45
            else if (parsedSize >= 64) score += 25
            else if (parsedSize in 1..32) score -= 25
            if (lower.endsWith(".png") || lower.endsWith(".webp")) score += 20
            if (isIco) score -= 45
            candidates.add(IconCandidate(abs, score))
        }

        doc.select("link[rel*='apple-touch-icon']").forEach { el ->
            consider(el.attr("href"), baseScore = 100, sizeHint = el.attr("sizes"))
        }
        doc.select("link[rel*='icon']").forEach { el ->
            consider(el.attr("href"), baseScore = 75, sizeHint = el.attr("sizes"))
        }
        doc.selectFirst("meta[property='og:logo']")?.attr("content")?.let {
            consider(it, baseScore = 90)
        }
        doc.selectFirst("meta[name='msapplication-TileImage']")?.attr("content")?.let {
            consider(it, baseScore = 85)
        }
        doc.select("header img[class*='logo'], .custom-logo, .site-logo img, .navbar-brand img, .logo img").forEach { img ->
            val src = img.attr("data-src").ifBlank { img.attr("src") }
            consider(src, baseScore = 60)
        }

        val best = candidates
            .filter { it.score >= 55 }
            .maxByOrNull { it.score }
            ?.url

        return best ?: fallbackFaviconUrl(baseUrl)
    }

    fun tryDecodeBase64Url(value: String): String? {
        val decoded = tryDecodeBase64Text(value) ?: return null
        val trimmed = decoded.trim()
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            null
        }
    }

    fun tryDecodeBase64Text(value: String): String? {
        val trimmed = value.trim()
        if (trimmed.length < 8) return null
        if (!Regex("^[A-Za-z0-9+/=_-]+$").matches(trimmed)) return null
        return runCatching {
            var normalized = trimmed.replace('-', '+').replace('_', '/')
            val rem = normalized.length % 4
            if (rem != 0) normalized += "=".repeat(4 - rem)
            val bytes = Base64.decode(normalized, Base64.DEFAULT)
            val decoded = String(bytes, StandardCharsets.UTF_8)
            if (decoded.any { it.code in 0..8 || it.code == 65533 }) null else decoded
        }.getOrNull()
    }

    fun unwrapRedirectUrl(rawUrl: String, baseUrl: String): UnwrapResult {
        var current = resolveAbsoluteUrl(rawUrl, baseUrl) ?: return UnwrapResult(rawUrl, false)
        var unwrapped = false

        repeat(5) {
            val uri = runCatching { URI(current) }.getOrNull() ?: return UnwrapResult(current, unwrapped)
            val query = uri.rawQuery
            var extracted: String? = null

            if (!query.isNullOrBlank()) {
                val params = query.split("&").mapNotNull { pair ->
                    val idx = pair.indexOf('=')
                    if (idx <= 0) null
                    else {
                        val k = runCatching { URLDecoder.decode(pair.substring(0, idx), "UTF-8") }.getOrDefault("")
                        val v = runCatching { URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }.getOrDefault("")
                        k to v
                    }
                }
                for ((k, v) in params) {
                    val lk = k.lowercase()
                    val tv = v.trim()
                    if (tv.isBlank()) continue
                    if (lk in redirectParamKeys) {
                        if (tv.startsWith("http://", ignoreCase = true) || tv.startsWith("https://", ignoreCase = true)) {
                            extracted = tv
                            break
                        }
                        val b64 = tryDecodeBase64Url(tv)
                        if (b64 != null) {
                            extracted = b64
                            break
                        }
                    } else if (tv.startsWith("http://", true) || tv.startsWith("https://", true)) {
                        val lp = uri.path.orEmpty().lowercase()
                        if (lp.contains("redirect") || lp.contains("/go") || lp.contains("/out") || lp.contains("away")) {
                            extracted = tv
                            break
                        }
                    }
                }
            }

            if (extracted != null && extracted != current && !isAdOrTrackerUrl(extracted)) {
                current = extracted
                unwrapped = true
            } else {
                return UnwrapResult(current, unwrapped)
            }
        }
        return UnwrapResult(current, unwrapped)
    }

    /**
     * Strips ad scripts, popups, overlays, and tracker links while PRESERVING:
     * - `<noscript>` fallback `<img>` elements (unwrapped into the DOM so lazy posters survive!)
     * - Structured data `<script>` tags (`application/ld+json`, `__NEXT_DATA__`, `__NUXT__`)
     */
    fun stripAds(html: String, baseUrl: String): CleanDocumentResult {
        val doc = Jsoup.parse(html, baseUrl)
        var blocked = 0

        // Unwrap <noscript> elements that contain real <img> posters before cleaning
        doc.select("noscript").forEach { ns ->
            val inner = ns.html()
            if (inner.contains("<img", ignoreCase = true)) {
                val parsed = Jsoup.parseBodyFragment(inner, baseUrl)
                val img = parsed.selectFirst("img")
                if (img != null) {
                    ns.after(img.outerHtml())
                }
            }
            ns.remove()
        }

        doc.select("script").forEach { el ->
            val type = el.attr("type").lowercase()
            val id = el.attr("id").lowercase()
            val src = el.attr("src")
            val body = el.data().lowercase()

            // Preserve structured metadata scripts (JSON-LD, Next.js, Nuxt)
            val isStructuredData = type.contains("ld+json") ||
                type == "application/json" ||
                id == "__next_data__" ||
                id == "__nuxt_data__"
            if (isStructuredData) return@forEach

            if ((src.isNotBlank() && isAdOrTrackerUrl(src)) ||
                body.contains("popunder") ||
                body.contains("adsterra") ||
                body.contains("propeller") ||
                body.contains("atoptions") ||
                body.contains("disable-devtool") ||
                body.contains("window.open(")
            ) {
                blocked++
            }
            el.remove()
        }

        doc.select("style, ins.adsbygoogle").remove()

        doc.select(
            "[id*='ad-'], [id*='-ad'], [id*='popup'], [id*='popunder'], " +
                "[class*='ad-box'], [class*='adsbox'], [class*='banner-ad'], " +
                "[class*='popunder'], [class*='overlay-ad']"
        ).forEach { el ->
            val cls = "${el.className()} ${el.id()}".lowercase()
            if (!cls.contains("player") &&
                !cls.contains("video") &&
                !cls.contains("episode") &&
                !cls.contains("modal") &&
                !cls.contains("season") &&
                !cls.contains("server")
            ) {
                el.remove()
                blocked++
            }
        }

        doc.select("iframe").forEach { el ->
            val src = el.attr("src")
                .ifBlank { el.attr("data-src") }
                .ifBlank { el.attr("data-lazy-src") }
                .ifBlank { el.attr("data-litespeed-src") }
            if (src.isNotBlank() && isAdOrTrackerUrl(src)) {
                el.remove()
                blocked++
            }
        }

        doc.select("a").forEach { el ->
            el.removeAttr("onmousedown")
            val href = el.attr("href")
            if (href.isNotBlank() && isAdOrTrackerUrl(href)) {
                el.remove()
                blocked++
            }
        }

        return CleanDocumentResult(doc, blocked)
    }

    /**
     * Multi-pass Dean Edwards P.A.C.K.E.R unpacker supporting both single-quoted and double-quoted
     * payloads and nested packed blocks (up to 3 unpacking passes).
     */
    fun unpackPackerJs(source: String): List<String> {
        val out = mutableListOf<String>()
        val singleQuoteRegex = Regex(
            """eval\(function\(p,a,c,k,e,[dr]\)\{[\s\S]*?return\s+p\}\('((?:\\.|[^'\\])*)',\s*(\d+),\s*(\d+),\s*'((?:\\.|[^'\\])*)'\.split\('\|'\)"""
        )
        val doubleQuoteRegex = Regex(
            """eval\(function\(p,a,c,k,e,[dr]\)\{[\s\S]*?return\s+p\}\("((?:\\.|[^"\\])*)",\s*(\d+),\s*(\d+),\s*"((?:\\.|[^"\\]*))"\.split\("\|"\)"""
        )

        fun unpackOnce(input: String): List<String> {
            val found = mutableListOf<String>()
            listOf(singleQuoteRegex, doubleQuoteRegex).forEach { regex ->
                regex.findAll(input).forEach { match ->
                    runCatching {
                        var p = match.groupValues[1]
                            .replace("\\'", "'")
                            .replace("\\\"", "\"")
                            .replace("\\\\", "\\")
                        val a = match.groupValues[2].toInt().coerceIn(2, 62)
                        var c = match.groupValues[3].toInt()
                        val k = match.groupValues[4].split("|")

                        fun encodeBase(num: Int, radix: Int): String {
                            val first = if (num < radix) "" else encodeBase(num / radix, radix)
                            val rem = num % radix
                            val ch = if (rem > 35) (rem + 29).toChar().toString() else rem.toString(36)
                            return first + ch
                        }

                        val dict = HashMap<String, String>(c.coerceAtLeast(16))
                        while (c-- > 0) {
                            val key = encodeBase(c, a)
                            dict[key] = k.getOrNull(c)?.takeIf { it.isNotEmpty() } ?: key
                        }
                        p = Regex("""\b\w+\b""").replace(p) { mr -> dict[mr.value] ?: mr.value }
                        if (p.isNotBlank()) found.add(p)
                    }
                }
            }
            return found
        }

        var frontier = unpackOnce(source)
        var pass = 0
        while (frontier.isNotEmpty() && pass < 3) {
            out.addAll(frontier)
            val next = mutableListOf<String>()
            for (chunk in frontier) {
                if (chunk.contains("eval(function(p,a,c,k,e,")) {
                    next.addAll(unpackOnce(chunk))
                }
            }
            frontier = next
            pass++
        }
        return out
    }

    fun extractBase64DecodedStrings(source: String): List<String> {
        val out = mutableListOf<String>()
        val seen = HashSet<String>()

        fun addDecoded(rawB64: String) {
            if (!seen.add(rawB64)) return
            val decoded = tryDecodeBase64Text(rawB64) ?: return
            if (decoded.isNotBlank()) out.add(decoded)
        }

        // atob("...") / atob('...')
        Regex("""atob\(\s*['"]([A-Za-z0-9+/=_-]{12,})['"]\s*\)""").findAll(source).forEach { m ->
            addDecoded(m.groupValues[1])
        }
        // Base64-encoded http(s):// ("aHR0c...") or <iframe ("PGlmcmFt")
        Regex("""['"]((?:aHR0c|PGlmcmFt)[A-Za-z0-9+/=_-]{12,})['"]""").findAll(source).forEach { m ->
            addDecoded(m.groupValues[1])
        }
        return out
    }

    /**
     * Decodes hex escapes (`\x68\x74\x74\x70`), unicode escapes (`\u0068`),
     * and `String.fromCharCode(...)` sequences commonly used by mobile YouTube and video players.
     */
    fun decodeJsEscapes(source: String): String {
        var result = source
        if (result.contains("\\x")) {
            result = Regex("""\\x([0-9a-fA-F]{2})""").replace(result) { m ->
                m.groupValues[1].toInt(16).toChar().toString()
            }
        }
        if (result.contains("\\u")) {
            result = Regex("""\\u([0-9a-fA-F]{4})""").replace(result) { m ->
                m.groupValues[1].toInt(16).toChar().toString()
            }
        }
        if (result.contains("fromCharCode")) {
            result = Regex("""String\.fromCharCode\(([0-9,\s]+)\)""").replace(result) { m ->
                runCatching {
                    m.groupValues[1].split(",")
                        .mapNotNull { it.trim().toIntOrNull()?.toChar() }
                        .joinToString("")
                }.getOrDefault(m.value)
            }
        }
        return result.replace("\\/", "/").replace("&amp;", "&")
    }
}
