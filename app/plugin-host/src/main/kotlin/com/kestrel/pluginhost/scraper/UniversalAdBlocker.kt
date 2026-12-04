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
        "whos.amung.us"
    )

    private val adPathHints = listOf(
        "/ads/",
        "/adserver",
        "/popunder",
        "/popup",
        "/banner",
        "/sponsor",
        "promo=",
        "aff_id=",
        "utm_source=pop"
    )

    private val redirectParamKeys = listOf(
        "url", "u", "link", "go", "dest", "destination",
        "redirect", "redirect_to", "target", "r", "to", "next", "out", "q", "href"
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
        "join telegram"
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
            lower.startsWith("tg:") ||
            lower == "#"
        ) {
            return true
        }
        if (adDomainKeywords.any { lower.contains(it) }) return true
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
        if (trimmed.isEmpty() || trimmed == "#") return null
        return runCatching {
            val normalized = if (trimmed.startsWith("//")) "https:$trimmed" else trimmed
            URI(baseUrl).resolve(normalized).toString()
        }.getOrNull()
    }

    fun tryDecodeBase64Url(value: String): String? {
        val trimmed = value.trim()
        if (trimmed.length < 8) return null
        if (!Regex("^[A-Za-z0-9+/=_-]+$").matches(trimmed)) return null
        return runCatching {
            val normalized = trimmed.replace('-', '+').replace('_', '/')
            val bytes = Base64.decode(normalized, Base64.DEFAULT)
            val decoded = String(bytes, StandardCharsets.UTF_8).trim()
            if (decoded.startsWith("http://", ignoreCase = true) ||
                decoded.startsWith("https://", ignoreCase = true)
            ) {
                decoded
            } else {
                null
            }
        }.getOrNull()
    }

    fun unwrapRedirectUrl(rawUrl: String, baseUrl: String): UnwrapResult {
        var current = resolveAbsoluteUrl(rawUrl, baseUrl) ?: return UnwrapResult(rawUrl, false)
        var unwrapped = false

        repeat(3) {
            val uri = runCatching { URI(current) }.getOrNull() ?: return UnwrapResult(current, unwrapped)
            val query = uri.rawQuery ?: return UnwrapResult(current, unwrapped)
            val params = query.split("&").mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) null
                else {
                    val k = runCatching { URLDecoder.decode(pair.substring(0, idx), "UTF-8") }.getOrDefault("")
                    val v = runCatching { URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }.getOrDefault("")
                    k to v
                }
            }
            var extracted: String? = null
            for ((k, v) in params) {
                if (k.lowercase() !in redirectParamKeys) continue
                val tv = v.trim()
                if (tv.startsWith("http://", ignoreCase = true) || tv.startsWith("https://", ignoreCase = true)) {
                    extracted = tv
                    break
                }
                val b64 = tryDecodeBase64Url(tv)
                if (b64 != null) {
                    extracted = b64
                    break
                }
            }
            if (extracted != null && !isAdOrTrackerUrl(extracted)) {
                current = extracted
                unwrapped = true
            } else {
                return UnwrapResult(current, unwrapped)
            }
        }
        return UnwrapResult(current, unwrapped)
    }

    fun stripAds(html: String, baseUrl: String): CleanDocumentResult {
        val doc = Jsoup.parse(html, baseUrl)
        var blocked = 0

        doc.select("script").forEach { el ->
            val src = el.attr("src")
            val body = el.data().lowercase()
            if ((src.isNotBlank() && isAdOrTrackerUrl(src)) ||
                body.contains("popunder") ||
                body.contains("adsterra") ||
                body.contains("propeller") ||
                body.contains("atoptions") ||
                body.contains("window.open(")
            ) {
                blocked++
            }
            el.remove()
        }

        doc.select("noscript, style, ins.adsbygoogle").remove()

        doc.select(
            "[id*='ad-'], [id*='-ad'], [id*='popup'], [id*='popunder'], " +
                "[class*='ad-box'], [class*='adsbox'], [class*='banner-ad'], " +
                "[class*='popup'], [class*='overlay-ad'], [class*='telegram']"
        ).forEach { el ->
            val cls = el.className().lowercase()
            if (!cls.contains("player") && !cls.contains("video") && !cls.contains("episode")) {
                el.remove()
                blocked++
            }
        }

        doc.select("iframe").forEach { el ->
            val src = el.attr("src").ifBlank { el.attr("data-src") }
            if (src.isBlank() || isAdOrTrackerUrl(src)) {
                el.remove()
                blocked++
            }
        }

        doc.select("a").forEach { el ->
            el.removeAttr("onclick")
            el.removeAttr("onmousedown")
            val href = el.attr("href")
            if (href.isNotBlank() && isAdOrTrackerUrl(href)) {
                el.remove()
                blocked++
            }
        }

        return CleanDocumentResult(doc, blocked)
    }

    fun unpackPackerJs(source: String): List<String> {
        val out = mutableListOf<String>()
        val regex = Regex(
            """eval\(function\(p,a,c,k,e,[dr]\)\{[\s\S]*?return\s+p\}\('((?:\\'|[^'])*)',\s*(\d+),\s*(\d+),\s*'((?:\\'|[^'])*)'\.split\('\|'\)"""
        )
        regex.findAll(source).forEach { match ->
            runCatching {
                var p = match.groupValues[1].replace("\\'", "'").replace("\\\\", "\\")
                val a = match.groupValues[2].toInt()
                var c = match.groupValues[3].toInt()
                val k = match.groupValues[4].split("|")

                fun encodeBase(num: Int, radix: Int): String {
                    val first = if (num < radix) "" else encodeBase(num / radix, radix)
                    val rem = num % radix
                    val ch = if (rem > 35) (rem + 29).toChar().toString() else rem.toString(36)
                    return first + ch
                }

                val dict = HashMap<String, String>()
                while (c-- > 0) {
                    val key = encodeBase(c, a)
                    dict[key] = k.getOrNull(c)?.takeIf { it.isNotEmpty() } ?: key
                }
                p = Regex("""\b\w+\b""").replace(p) { mr -> dict[mr.value] ?: mr.value }
                out.add(p)
            }
        }
        return out
    }

    fun extractBase64DecodedStrings(source: String): List<String> {
        val out = mutableListOf<String>()
        val regex = Regex("""atob\(\s*['"]([A-Za-z0-9+/=_-]{12,})['"]\s*\)""")
        regex.findAll(source).forEach { match ->
            runCatching {
                val decoded = String(Base64.decode(match.groupValues[1], Base64.DEFAULT), StandardCharsets.UTF_8)
                if (decoded.isNotBlank()) out.add(decoded)
            }
        }
        return out
    }
}
