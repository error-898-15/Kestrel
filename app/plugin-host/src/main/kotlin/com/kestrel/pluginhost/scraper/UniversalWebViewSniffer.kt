// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.scraper

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Build
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.URI
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

data class SniffedMediaCandidate(
    val url: String,
    val referer: String,
    val headers: Map<String, String>,
    val isSubtitle: Boolean = false
)

data class WebViewSniffResult(
    val media: List<SniffedMediaCandidate> = emptyList(),
    val subtitles: List<SniffedMediaCandidate> = emptyList(),
    val discoveredIframes: List<String> = emptyList(),
    val finalUrl: String = ""
)

data class RenderedDomResult(
    val finalUrl: String,
    val html: String,
    val cookieHeader: String? = null
)

@Singleton
class UniversalWebViewSniffer @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val webViewMutex = Mutex()

    companion object {
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"

        private val BLOCKED_STATIC_EXTENSIONS = listOf(
            ".woff", ".woff2", ".ttf", ".otf", ".eot",
            ".png", ".jpg", ".jpeg", ".gif", ".webp", ".avif", ".ico", ".bmp", ".svg",
            ".mp3", ".wav", ".ogg"
        )

        private val DIRECT_MEDIA_REGEX = Regex(
            """(?:\.(?:m3u8|mp4|mkv|webm|mpd)|/master\.txt|/playlist\.txt|/index-v1-a1\.txt|/videoplayback\b|/hls/.*\.m3u8|mime=video)""",
            RegexOption.IGNORE_CASE
        )

        private val SUBTITLE_REGEX = Regex(
            """\.(?:vtt|srt|ass)(?:\?|$)""",
            RegexOption.IGNORE_CASE
        )

        private val EMBED_HINT_REGEX = Regex(
            """(?:/embed|/player|streamwish|vidhide|filemoon|filelions|kwik\.|megacloud|vidcloud|rabbitstream|rapid-cloud|dood|ds2play|d000d|streamtape|voe\.sx|as-cdn|zephyrflick|watchx|mixdrop|mp4upload|vidmoly|lulustream|earnvids|vidguard|hubcloud|vcloud|gdflix|trembed=)""",
            RegexOption.IGNORE_CASE
        )

        private val SNIFFER_HOOK_JS = """
            (function() {
              if (window.__kestrelHooked) return;
              window.__kestrelHooked = true;
              function report(url, kind) {
                try {
                  if (!url || typeof url !== 'string') return;
                  var abs = new URL(url, window.location.href).href;
                  if (window.__kestrelSniff && window.__kestrelSniff.onCandidate) {
                    window.__kestrelSniff.onCandidate(abs, kind || 'media', window.location.href);
                  }
                } catch(e) {}
              }
              try {
                var origFetch = window.fetch;
                window.fetch = function(input, init) {
                  try {
                    var u = (typeof input === 'string') ? input : (input && input.url);
                    if (u) report(u, 'net');
                  } catch(e) {}
                  return origFetch.apply(this, arguments);
                };
              } catch(e) {}
              try {
                var origOpen = XMLHttpRequest.prototype.open;
                XMLHttpRequest.prototype.open = function(method, url) {
                  try { if (url) report(url, 'net'); } catch(e) {}
                  return origOpen.apply(this, arguments);
                };
              } catch(e) {}
              try {
                var desc = Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, 'src');
                if (desc && desc.set) {
                  Object.defineProperty(HTMLMediaElement.prototype, 'src', {
                    set: function(v) { report(v, 'video'); return desc.set.call(this, v); },
                    get: function() { return desc.get.call(this); }
                  });
                }
              } catch(e) {}
            })();
        """.trimIndent()

        private val DOM_PROBE_AND_CLICK_JS = """
            (function() {
              function report(url, kind) {
                try {
                  if (!url || typeof url !== 'string') return;
                  if (url.indexOf('blob:') === 0 || url.indexOf('data:') === 0) return;
                  var abs = new URL(url, window.location.href).href;
                  if (window.__kestrelSniff && window.__kestrelSniff.onCandidate) {
                    window.__kestrelSniff.onCandidate(abs, kind, window.location.href);
                  }
                } catch(e) {}
              }
              try {
                document.querySelectorAll('video, video source').forEach(function(el) {
                  var s = el.currentSrc || el.src || el.getAttribute('src');
                  if (s) report(s, 'video');
                });
                document.querySelectorAll('track[src]').forEach(function(el) {
                  report(el.getAttribute('src'), 'sub');
                });
                document.querySelectorAll('iframe').forEach(function(el) {
                  var s = el.src || el.getAttribute('data-src') || el.getAttribute('data-lazy-src');
                  if (s && s !== 'about:blank') report(s, 'iframe');
                });
                if (typeof jwplayer === 'function') {
                  try {
                    var pl = jwplayer().getPlaylist();
                    if (pl && pl.length) {
                      pl.forEach(function(item) {
                        if (item.file) report(item.file, 'video');
                        if (item.sources) item.sources.forEach(function(src) { if (src.file) report(src.file, 'video'); });
                        if (item.tracks) item.tracks.forEach(function(t) { if (t.file) report(t.file, 'sub'); });
                      });
                    }
                  } catch(e) {}
                }
              } catch(e) {}
              try {
                if (!window.__kestrelClickedPlay) {
                  var selectors = [
                    '.vjs-big-play-button', '.jw-icon-display', '.plyr__control--overlaid',
                    '.play-btn', '.btn-play', '#play', '.art-state', 'button[aria-label*="Play" i]',
                    '[class*="play-button" i]', '.server-item', '.link-item', '[data-server]'
                  ];
                  for (var i = 0; i < selectors.length; i++) {
                    var btn = document.querySelector(selectors[i]);
                    if (btn && btn.offsetParent !== null) {
                      window.__kestrelClickedPlay = true;
                      btn.click();
                      break;
                    }
                  }
                }
              } catch(e) {}
            })();
        """.trimIndent()
    }

    fun isWebViewAvailable(): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WebView.getCurrentWebViewPackage() != null
        } else {
            true
        }
    }.getOrDefault(false)

    /**
     * Loads [targetUrl] inside a real ad-blocked headless Android WebView, executes page scripts,
     * auto-clicks common player controls, and intercepts all live `.m3u8` / `.mp4` / `.mpd`
     * network requests together with their exact Chromium headers and cookies.
     */
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun sniffMediaStreams(
        targetUrl: String,
        referer: String? = null,
        customHeaders: Map<String, String> = emptyMap(),
        timeoutMs: Long = 10_500L,
        maxStreams: Int = 3
    ): WebViewSniffResult {
        if (!isWebViewAvailable()) return WebViewSniffResult(finalUrl = targetUrl)

        return withTimeoutOrNull(timeoutMs.coerceIn(4_000L, 16_000L)) {
            webViewMutex.withLock {
                val foundMedia = Collections.synchronizedList(mutableListOf<SniffedMediaCandidate>())
                val foundSubs = Collections.synchronizedList(mutableListOf<SniffedMediaCandidate>())
                val foundIframes = Collections.synchronizedList(mutableListOf<String>())
                val seenMedia = Collections.synchronizedSet(HashSet<String>())
                val seenSubs = Collections.synchronizedSet(HashSet<String>())
                val seenIframes = Collections.synchronizedSet(HashSet<String>())
                val firstStreamReady = CompletableDeferred<Unit>()
                val destroyed = AtomicBoolean(false)

                val ua = customHeaders["User-Agent"]?.takeIf { it.isNotBlank() } ?: DESKTOP_UA
                val initialHost = runCatching { URI(targetUrl).host?.removePrefix("www.")?.lowercase() }.getOrNull().orEmpty()
                var latestUrl = targetUrl

                fun recordIfRelevant(rawUrl: String, kind: String, reqHeaders: Map<String, String>, pageRef: String) {
                    val clean = rawUrl.trim()
                    if (!clean.startsWith("http://", true) && !clean.startsWith("https://", true)) return
                    if (UniversalAdBlocker.isAdOrTrackerUrl(clean)) return

                    val effectiveRef = reqHeaders["Referer"]
                        ?: reqHeaders["referer"]
                        ?: pageRef.takeIf { it.isNotBlank() }
                        ?: targetUrl

                    val mergedHeaders = LinkedHashMap<String, String>()
                    mergedHeaders["User-Agent"] = reqHeaders["User-Agent"] ?: reqHeaders["user-agent"] ?: ua
                    if (effectiveRef.isNotBlank()) {
                        mergedHeaders["Referer"] = effectiveRef
                        runCatching {
                            val u = URI(effectiveRef)
                            mergedHeaders["Origin"] = "${u.scheme}://${u.authority}"
                        }
                    }
                    runCatching {
                        val cookie = CookieManager.getInstance()?.getCookie(clean)
                        if (!cookie.isNullOrBlank()) mergedHeaders["Cookie"] = cookie
                    }

                    if (kind == "sub" || SUBTITLE_REGEX.containsMatchIn(clean)) {
                        if (seenSubs.add(clean)) {
                            foundSubs.add(SniffedMediaCandidate(clean, effectiveRef, mergedHeaders, isSubtitle = true))
                        }
                        return
                    }

                    if (kind == "iframe") {
                        if (seenIframes.add(clean) && !clean.equals(targetUrl, ignoreCase = true)) {
                            foundIframes.add(clean)
                        }
                        return
                    }

                    val looksLikeVideo = kind == "video" ||
                        DIRECT_MEDIA_REGEX.containsMatchIn(clean) ||
                        clean.contains("owocdn.", true) ||
                        clean.contains(".r2.dev/", true) ||
                        clean.contains(".workers.dev/", true) ||
                        clean.contains("hubcdn.", true) ||
                        clean.contains("pixeldrain.com/api/file/", true) ||
                        (clean.contains("/hls/", true) && !clean.endsWith(".ts", true) && !clean.endsWith(".key", true))

                    if (looksLikeVideo &&
                        !clean.endsWith(".ts", true) &&
                        !clean.endsWith(".m4s", true) &&
                        !clean.endsWith(".js", true) &&
                        !clean.endsWith(".css", true) &&
                        !clean.endsWith(".jpg", true) &&
                        !clean.endsWith(".png", true) &&
                        !clean.endsWith(".webp", true)
                    ) {
                        if (seenMedia.add(clean)) {
                            foundMedia.add(SniffedMediaCandidate(clean, effectiveRef, mergedHeaders, isSubtitle = false))
                            if (!firstStreamReady.isCompleted) {
                                firstStreamReady.complete(Unit)
                            }
                        }
                    } else if (EMBED_HINT_REGEX.containsMatchIn(clean) && !clean.equals(targetUrl, ignoreCase = true)) {
                        if (seenIframes.add(clean)) {
                            foundIframes.add(clean)
                        }
                    }
                }

                var webView: WebView? = null
                try {
                    withContext(Dispatchers.Main) {
                        val wv = WebView(context.applicationContext)
                        webView = wv
                        configureHeadlessSettings(wv, ua, blockImages = true)

                        wv.addJavascriptInterface(
                            object {
                                @JavascriptInterface
                                fun onCandidate(url: String?, kind: String?, pageHref: String?) {
                                    if (url.isNullOrBlank()) return
                                    recordIfRelevant(url, kind ?: "net", emptyMap(), pageHref ?: latestUrl)
                                }
                            },
                            "__kestrelSniff"
                        )

                        wv.webChromeClient = object : WebChromeClient() {
                            override fun onJsAlert(v: WebView?, u: String?, m: String?, r: JsResult?): Boolean {
                                r?.cancel(); return true
                            }
                            override fun onJsConfirm(v: WebView?, u: String?, m: String?, r: JsResult?): Boolean {
                                r?.cancel(); return true
                            }
                            override fun onJsPrompt(v: WebView?, u: String?, m: String?, d: String?, r: JsPromptResult?): Boolean {
                                r?.cancel(); return true
                            }
                        }

                        wv.webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                val next = request?.url?.toString() ?: return true
                                if (!next.startsWith("http://", true) && !next.startsWith("https://", true)) return true
                                if (UniversalAdBlocker.isAdOrTrackerUrl(next)) return true
                                val nextHost = runCatching { URI(next).host?.removePrefix("www.")?.lowercase() }.getOrNull().orEmpty()
                                // Allow same-host redirects & known video hosts; block random ad hijack redirects
                                val allowed = nextHost == initialHost ||
                                    nextHost.endsWith(".$initialHost") ||
                                    EMBED_HINT_REGEX.containsMatchIn(next) ||
                                    DIRECT_MEDIA_REGEX.containsMatchIn(next)
                                return !allowed
                            }

                            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                                val reqUrl = request?.url?.toString() ?: return null
                                if (UniversalAdBlocker.isAdOrTrackerUrl(reqUrl)) {
                                    return emptyWebResponse()
                                }
                                val headers = request.requestHeaders ?: emptyMap()
                                recordIfRelevant(reqUrl, "net", headers, latestUrl)

                                val path = runCatching { Uri.parse(reqUrl).path.orEmpty().lowercase() }.getOrDefault("")
                                if (BLOCKED_STATIC_EXTENSIONS.any { path.endsWith(it) }) {
                                    return emptyWebResponse()
                                }
                                return null
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                if (!url.isNullOrBlank()) latestUrl = url
                                runCatching {
                                    view?.evaluateJavascript(SNIFFER_HOOK_JS, null)
                                    view?.evaluateJavascript(DOM_PROBE_AND_CLICK_JS, null)
                                }
                            }

                            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                                destroyed.set(true)
                                return true
                            }
                        }

                        val loadHeaders = LinkedHashMap<String, String>()
                        if (!referer.isNullOrBlank()) loadHeaders["Referer"] = referer
                        customHeaders.forEach { (k, v) ->
                            if (k.isNotBlank() && v.isNotBlank() && !k.equals("User-Agent", ignoreCase = true)) {
                                loadHeaders[k] = v
                            }
                        }
                        wv.loadUrl(targetUrl, loadHeaders)
                    }

                    // Periodic probe loop while waiting for media interception
                    val probeJob = launch(Dispatchers.Main) {
                        delay(1_100L)
                        var ticks = 0
                        while (isActive && !destroyed.get() && foundMedia.size < maxStreams && ticks < 8) {
                            runCatching {
                                webView?.evaluateJavascript(SNIFFER_HOOK_JS, null)
                                webView?.evaluateJavascript(DOM_PROBE_AND_CLICK_JS, null)
                            }
                            delay(1_100L)
                            ticks++
                        }
                    }

                    withTimeoutOrNull((timeoutMs - 1_200L).coerceAtLeast(3_000L)) {
                        firstStreamReady.await()
                        // Brief grace window to collect companion qualities/subtitles
                        delay(650L)
                    }
                    probeJob.cancel()
                    runCatching { CookieManager.getInstance()?.flush() }

                    WebViewSniffResult(
                        media = foundMedia.toList(),
                        subtitles = foundSubs.toList(),
                        discoveredIframes = foundIframes.toList(),
                        finalUrl = latestUrl
                    )
                } finally {
                    destroyWebViewSafely(webView, destroyed)
                }
            }
        } ?: WebViewSniffResult(finalUrl = targetUrl)
    }

    /**
     * Renders a JS-driven SPA or Cloudflare-gated webpage in a headless WebView and returns its
     * fully hydrated HTML DOM + harvested session cookies.
     */
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun renderDomHtml(
        targetUrl: String,
        referer: String? = null,
        customHeaders: Map<String, String> = emptyMap(),
        timeoutMs: Long = 8_500L
    ): RenderedDomResult? {
        if (!isWebViewAvailable()) return null

        return withTimeoutOrNull(timeoutMs.coerceIn(4_000L, 14_000L)) {
            webViewMutex.withLock {
                val pageFinished = CompletableDeferred<Unit>()
                val destroyed = AtomicBoolean(false)
                val ua = customHeaders["User-Agent"]?.takeIf { it.isNotBlank() } ?: DESKTOP_UA
                var latestUrl = targetUrl
                var webView: WebView? = null

                try {
                    withContext(Dispatchers.Main) {
                        val wv = WebView(context.applicationContext)
                        webView = wv
                        configureHeadlessSettings(wv, ua, blockImages = true)

                        wv.webChromeClient = object : WebChromeClient() {
                            override fun onJsAlert(v: WebView?, u: String?, m: String?, r: JsResult?): Boolean {
                                r?.cancel(); return true
                            }
                            override fun onJsConfirm(v: WebView?, u: String?, m: String?, r: JsResult?): Boolean {
                                r?.cancel(); return true
                            }
                        }

                        wv.webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                                val reqUrl = request?.url?.toString() ?: return null
                                if (UniversalAdBlocker.isAdOrTrackerUrl(reqUrl)) return emptyWebResponse()
                                val path = runCatching { Uri.parse(reqUrl).path.orEmpty().lowercase() }.getOrDefault("")
                                if (BLOCKED_STATIC_EXTENSIONS.any { path.endsWith(it) }) return emptyWebResponse()
                                return null
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                if (!url.isNullOrBlank()) latestUrl = url
                                if (!pageFinished.isCompleted) pageFinished.complete(Unit)
                            }

                            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                                destroyed.set(true)
                                if (!pageFinished.isCompleted) pageFinished.complete(Unit)
                                return true
                            }
                        }

                        val loadHeaders = LinkedHashMap<String, String>()
                        if (!referer.isNullOrBlank()) loadHeaders["Referer"] = referer
                        customHeaders.forEach { (k, v) ->
                            if (k.isNotBlank() && v.isNotBlank() && !k.equals("User-Agent", ignoreCase = true)) {
                                loadHeaders[k] = v
                            }
                        }
                        wv.loadUrl(targetUrl, loadHeaders)
                    }

                    withTimeoutOrNull(4_500L) { pageFinished.await() }

                    // Poll up to 3 times for React/Next.js/Vue hydration & Cloudflare challenge resolution
                    var bestHtml = ""
                    repeat(4) { attempt ->
                        if (destroyed.get()) return@repeat
                        delay(if (attempt == 0) 900L else 850L)
                        val snapshot = evaluateDomSnapshot(webView)
                        if (snapshot != null) {
                            val (curUrl, html, cardCount, isChallenge) = snapshot
                            if (curUrl.isNotBlank()) latestUrl = curUrl
                            if (html.length > bestHtml.length) bestHtml = html
                            if (!isChallenge && cardCount >= 6) return@repeat
                        }
                    }

                    runCatching { CookieManager.getInstance()?.flush() }
                    val cookie = runCatching { CookieManager.getInstance()?.getCookie(latestUrl) }.getOrNull()
                    if (bestHtml.isBlank()) null else RenderedDomResult(latestUrl, bestHtml, cookie)
                } finally {
                    destroyWebViewSafely(webView, destroyed)
                }
            }
        }
    }

    private data class DomSnapshot(
        val url: String,
        val html: String,
        val cardCount: Int,
        val isChallenge: Boolean
    )

    private suspend fun evaluateDomSnapshot(webView: WebView?): DomSnapshot? {
        if (webView == null) return null
        val deferred = CompletableDeferred<DomSnapshot?>()
        withContext(Dispatchers.Main) {
            runCatching {
                val js = """
                    (function() {
                      var cards = document.querySelectorAll('article, [class*="card"], [class*="item"], a img').length;
                      var title = (document.title || '').toLowerCase();
                      var isChal = title.indexOf('just a moment') >= 0 || title.indexOf('attention required') >= 0 || title.indexOf('checking your browser') >= 0;
                      return JSON.stringify({
                        url: window.location.href,
                        cards: cards,
                        chal: isChal,
                        html: document.documentElement ? document.documentElement.outerHTML : ''
                      });
                    })();
                """.trimIndent()
                webView.evaluateJavascript(js) { raw ->
                    val parsed = runCatching {
                        if (raw.isNullOrBlank() || raw == "null") return@runCatching null
                        // evaluateJavascript returns a JSON-encoded string literal; unwrap outer quotes cleanly
                        val unwrapped = JSONObject("{\"v\":$raw}").getString("v")
                        val obj = JSONObject(unwrapped)
                        DomSnapshot(
                            url = obj.optString("url"),
                            html = obj.optString("html"),
                            cardCount = obj.optInt("cards"),
                            isChallenge = obj.optBoolean("chal")
                        )
                    }.getOrNull()
                    deferred.complete(parsed)
                }
            }.onFailure { deferred.complete(null) }
        }
        return withTimeoutOrNull(2_000L) { deferred.await() }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureHeadlessSettings(wv: WebView, userAgent: String, blockImages: Boolean) {
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            userAgentString = userAgent
            loadsImagesAutomatically = !blockImages
            blockNetworkImage = blockImages
            allowFileAccess = false
            allowContentAccess = false
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            cacheMode = WebSettings.LOAD_DEFAULT
        }
        runCatching {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            cm.setAcceptThirdPartyCookies(wv, true)
        }
    }

    private fun emptyWebResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

    private suspend fun destroyWebViewSafely(webView: WebView?, destroyed: AtomicBoolean) {
        if (webView == null || !destroyed.compareAndSet(false, true)) return
        withContext(Dispatchers.Main) {
            runCatching {
                webView.stopLoading()
                webView.removeJavascriptInterface("__kestrelSniff")
                webView.webChromeClient = null
                webView.webViewClient = WebViewClient()
                webView.loadUrl("about:blank")
                webView.clearHistory()
                webView.removeAllViews()
                webView.destroy()
            }
        }
    }
}
