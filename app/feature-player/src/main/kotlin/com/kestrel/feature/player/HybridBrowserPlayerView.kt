// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.kestrel.domain.model.StreamFormat
import com.kestrel.domain.model.StreamSource
import com.kestrel.pluginhost.scraper.UniversalAdBlocker
import kotlinx.coroutines.delay
import java.io.ByteArrayInputStream
import java.net.URI
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Controller bridging Kestrel's native Phone & Android TV HUD controls (Play/Pause, Seek,
 * Speed, D-Pad remote keys, and real trusted MotionEvent taps) into the embedded ad-blocked
 * Chromium player.
 */
@Stable
class HybridBrowserController {
    internal var webView: WebView? = null

    /**
     * Dispatches a real Android MotionEvent tap at the center of the WebView.
     * Chromium treats this as a genuine user gesture (event.isTrusted === true), which
     * automatically starts click-to-play overlays such as AbyssPlayer (#overlay), HydraX,
     * JWPlayer, Video.js, Plyr, MegaPlay, VidWish, TurboVidHLS, and Rumble on both
     * Android TV (no touchscreen needed) and Phone.
     */
    fun dispatchTrustedCenterTap() {
        val wv = webView ?: return
        wv.post {
            runCatching {
                val w = wv.width
                val h = wv.height
                if (w <= 0 || h <= 0) return@runCatching
                val cx = w * 0.5f
                val cy = h * 0.5f
                val downTime = SystemClock.uptimeMillis()
                val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, cx, cy, 0)
                val up = MotionEvent.obtain(downTime, downTime + 45L, MotionEvent.ACTION_UP, cx, cy, 0)
                wv.dispatchTouchEvent(down)
                wv.dispatchTouchEvent(up)
                down.recycle()
                up.recycle()
            }
        }
    }

    fun togglePlayPause() {
        val wv = webView ?: return
        wv.post {
            runCatching {
                wv.evaluateJavascript(
                    """
                    (function() {
                        try {
                            function findVideo(doc) {
                                if (!doc) return null;
                                var v = doc.querySelector('video');
                                if (v) return v;
                                var frames = doc.querySelectorAll('iframe');
                                for (var i = 0; i < frames.length; i++) {
                                    try {
                                        var inner = findVideo(frames[i].contentDocument);
                                        if (inner) return inner;
                                    } catch(e) {}
                                }
                                return null;
                            }
                            var v = findVideo(document);
                            if (v) {
                                if (v.paused) {
                                    window.__kestrelUserPaused = false;
                                    v.muted = false;
                                    v.play().catch(function(){ v.muted = true; v.play().catch(function(){}); });
                                } else {
                                    window.__kestrelUserPaused = true;
                                    v.pause();
                                }
                                return 'VIDEO_HANDLED';
                            }
                            if (typeof window.jwplayer === 'function') {
                                var jp = window.jwplayer();
                                if (jp && jp.getState) {
                                    if (jp.getState() === 'playing') {
                                        window.__kestrelUserPaused = true;
                                        jp.pause(true);
                                    } else {
                                        window.__kestrelUserPaused = false;
                                        jp.play(true);
                                    }
                                    return 'JW_HANDLED';
                                }
                            }
                            var btn = document.querySelector('#overlay, #playback, .jw-icon-playback, .jw-icon-display, .vjs-play-control, .vjs-big-play-button, .plyr__control[data-plyr="play"], .play-button, button[aria-label*="play" i]');
                            if (btn) {
                                btn.click();
                                return 'BTN_CLICKED';
                            }
                        } catch(e) {}
                        return 'NEED_TAP';
                    })();
                    """.trimIndent()
                ) { result ->
                    if (result == null || result.contains("NEED_TAP") || result.contains("BTN_CLICKED")) {
                        dispatchTrustedCenterTap()
                    }
                }
            }
        }
    }

    fun setPlaying(play: Boolean) {
        val action = if (play) {
            "window.__kestrelUserPaused = false; if(v.paused){v.muted=false;v.play().catch(function(){v.muted=true;v.play().catch(function(){});});}"
        } else {
            "window.__kestrelUserPaused = true; if(!v.paused){v.pause();}"
        }
        evalJs(
            """
            (function() {
                try {
                    var v = document.querySelector('video');
                    if (v) { $action return; }
                    if (typeof window.jwplayer === 'function') {
                        var jp = window.jwplayer();
                        if (jp) { ${if (play) "jp.play(true);" else "jp.pause(true);"} }
                    }
                } catch(e) {}
            })();
            """.trimIndent()
        )
        if (play) {
            dispatchTrustedCenterTap()
        }
    }

    fun seekBySeconds(deltaSeconds: Int) {
        val keyName = if (deltaSeconds >= 0) "ArrowRight" else "ArrowLeft"
        val keyCode = if (deltaSeconds >= 0) 39 else 37
        evalJs(
            """
            (function() {
                try {
                    function findVideo(doc) {
                        if (!doc) return null;
                        var v = doc.querySelector('video');
                        if (v) return v;
                        var frames = doc.querySelectorAll('iframe');
                        for (var i = 0; i < frames.length; i++) {
                            try {
                                var inner = findVideo(frames[i].contentDocument);
                                if (inner) return inner;
                            } catch(e) {}
                        }
                        return null;
                    }
                    var v = findVideo(document);
                    if (v && isFinite(v.duration) && v.duration > 0) {
                        v.currentTime = Math.max(0, Math.min(v.duration - 1, (v.currentTime || 0) + ($deltaSeconds)));
                        return;
                    }
                    if (typeof window.jwplayer === 'function') {
                        var jp = window.jwplayer();
                        if (jp && jp.getPosition && jp.seek) {
                            jp.seek(Math.max(0, (jp.getPosition() || 0) + ($deltaSeconds)));
                            return;
                        }
                    }
                    document.dispatchEvent(new KeyboardEvent('keydown', { key: '$keyName', code: '$keyName', keyCode: $keyCode, which: $keyCode, bubbles: true }));
                } catch(e) {}
            })();
            """.trimIndent()
        )
    }

    fun seekToMs(positionMs: Long) {
        val sec = (positionMs / 1000.0).coerceAtLeast(0.0)
        evalJs(
            """
            (function() {
                try {
                    function findVideo(doc) {
                        if (!doc) return null;
                        var v = doc.querySelector('video');
                        if (v) return v;
                        var frames = doc.querySelectorAll('iframe');
                        for (var i = 0; i < frames.length; i++) {
                            try {
                                var inner = findVideo(frames[i].contentDocument);
                                if (inner) return inner;
                            } catch(e) {}
                        }
                        return null;
                    }
                    var v = findVideo(document);
                    if (v && isFinite(v.duration) && v.duration > 0) {
                        v.currentTime = Math.max(0, Math.min(v.duration - 1, $sec));
                        return;
                    }
                    if (typeof window.jwplayer === 'function') {
                        var jp = window.jwplayer();
                        if (jp && jp.seek) jp.seek($sec);
                    }
                } catch(e) {}
            })();
            """.trimIndent()
        )
    }

    fun setPlaybackRate(rate: Float) {
        val safeRate = rate.coerceIn(0.25f, 3.0f)
        evalJs(
            """
            (function() {
                try {
                    var v = document.querySelector('video');
                    if (v) v.playbackRate = $safeRate;
                } catch(e) {}
            })();
            """.trimIndent()
        )
    }

    fun reload() {
        webView?.post { runCatching { webView?.reload() } }
    }

    private fun evalJs(script: String) {
        val wv = webView ?: return
        wv.post { runCatching { wv.evaluateJavascript(script, null) } }
    }
}

/**
 * Dual-Core Universal Hybrid Browser Player for Kestrel (Mobile + Android TV):
 *
 * 1. Runs ANY website/embed inside a hardware-accelerated, ad-blocked Chromium engine.
 * 2. Live All-Frame Stream Sniffer: intercepts authenticated `.m3u8` / `.mpd` / `.mp4` streams
 *    decrypted by JS/WASM inside main pages AND nested cross-origin iframes, then emits
 *    [onDirectStreamCaptured] so Kestrel instantly hot-swaps into 100% Native Hardware ExoPlayer!
 * 3. Trusted MotionEvent Auto-Play: dispatches real Android touch events to start click-to-play
 *    overlays (AbyssPlayer #overlay, HydraX, JWPlayer, MegaPlay, VidWish, TurboVidHLS, Rumble)
 *    automatically on Android TV (no touchscreen needed) and Phone.
 * 4. Anti-Ad-Gate Engine: auto-sets unlock cookies / hunts hidden player embeds behind "Skip Ad
 *    To Watch" / Cuty.io walls, and smoothly enables direct touch pass-through if manual
 *    verification is ever required.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HybridBrowserPlayerView(
    source: StreamSource,
    controller: HybridBrowserController,
    isTvLayout: Boolean,
    playbackSpeed: Float,
    onProgressUpdate: (positionMs: Long, durationMs: Long, isPlaying: Boolean) -> Unit,
    onReady: () -> Unit,
    onError: (String) -> Unit,
    onDirectStreamCaptured: (
        streamUrl: String,
        format: StreamFormat,
        headers: Map<String, String>,
        referer: String?
    ) -> Unit = { _, _, _, _ -> },
    onInteractiveGateChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    // Key by source.id so switching servers ALWAYS constructs a clean WebView instance
    // (fixes TV & Phone infinite buffering / stale WebView on server switch).
    key(source.id) {
        val latestOnProgress by rememberUpdatedState(onProgressUpdate)
        val latestOnReady by rememberUpdatedState(onReady)
        val latestOnError by rememberUpdatedState(onError)
        val latestOnDirectCaptured by rememberUpdatedState(onDirectStreamCaptured)
        val latestOnGateChanged by rememberUpdatedState(onInteractiveGateChanged)

        var customFullscreenView by remember { mutableStateOf<View?>(null) }
        var webViewRef by remember { mutableStateOf<WebView?>(null) }
        var hasVideoStarted by remember { mutableStateOf(false) }
        var interactiveGateActive by remember { mutableStateOf(false) }
        val streamUpgradeFired = remember { AtomicBoolean(false) }

        LaunchedEffect(playbackSpeed, webViewRef) {
            controller.setPlaybackRate(playbackSpeed)
        }

        // Anti-hang watchdog + automatic trusted center tap for click-to-play embeds
        // (AbyssPlayer #overlay, HydraX, TurboVidHLS, MegaPlay, VidWish, Rumble).
        LaunchedEffect(source.id) {
            delay(1_300L)
            if (!hasVideoStarted && !interactiveGateActive && !streamUpgradeFired.get()) {
                controller.dispatchTrustedCenterTap()
            }
            delay(1_800L)
            if (!hasVideoStarted && !interactiveGateActive && !streamUpgradeFired.get()) {
                controller.dispatchTrustedCenterTap()
            }
            // Guarantee TV "Connecting to..." overlay and Phone spinner NEVER hang forever
            // even if a slow third-party tracker stalls WebView's onPageFinished callback.
            delay(3_500L)
            latestOnReady()
        }

        DisposableEffect(source.id) {
            onDispose {
                latestOnGateChanged(false)
                controller.webView = null
                val wv = webViewRef
                webViewRef = null
                if (wv != null) {
                    runCatching {
                        wv.stopLoading()
                        wv.onPause()
                        wv.loadUrl("about:blank")
                        wv.removeAllViews()
                        wv.destroy()
                    }
                }
            }
        }

        Box(
            modifier = modifier
                .fillMaxSize()
                .background(androidx.compose.ui.graphics.Color.Black)
        ) {
            AndroidView(
                factory = { ctx ->
                    val ua = source.headers.entries
                        .firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
                        ?.value
                        ?.takeIf { it.isNotBlank() }
                        ?: if (isTvLayout) {
                            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"
                        } else {
                            "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"
                        }

                    val initialHost = runCatching { URI(source.url).host?.removePrefix("www.")?.lowercase() }
                        .getOrNull().orEmpty()

                    fun maybeEmitCapturedStream(
                        rawUrl: String,
                        reqHeaders: Map<String, String> = emptyMap(),
                        pageReferer: String? = null
                    ) {
                        val candidate = rawUrl.trim()
                        if (!candidate.startsWith("http://", true) && !candidate.startsWith("https://", true)) return
                        if (streamUpgradeFired.get()) return
                        val detectedFormat = classifySniffedStreamUrl(candidate) ?: return
                        if (!streamUpgradeFired.compareAndSet(false, true)) return

                        val mergedHeaders = LinkedHashMap<String, String>()
                        mergedHeaders["User-Agent"] = reqHeaders.entries
                            .firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
                            ?.value
                            ?.takeIf { it.isNotBlank() }
                            ?: ua
                        val ref = reqHeaders.entries
                            .firstOrNull { it.key.equals("Referer", ignoreCase = true) }
                            ?.value
                            ?.takeIf { it.isNotBlank() }
                            ?: pageReferer?.takeIf { it.isNotBlank() }
                            ?: source.url
                        mergedHeaders["Referer"] = ref
                        reqHeaders.entries
                            .firstOrNull { it.key.equals("Origin", ignoreCase = true) }
                            ?.value
                            ?.takeIf { it.isNotBlank() }
                            ?.let { mergedHeaders["Origin"] = it }
                        runCatching {
                            CookieManager.getInstance().getCookie(candidate)
                                ?.takeIf { it.isNotBlank() }
                                ?.let { mergedHeaders["Cookie"] = it }
                        }

                        webViewRef?.post {
                            latestOnDirectCaptured(candidate, detectedFormat, mergedHeaders, ref)
                        }
                    }

                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        setBackgroundColor(Color.BLACK)
                        keepScreenOn = true
                        isFocusable = true
                        isFocusableInTouchMode = !isTvLayout

                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            databaseEnabled = true
                            mediaPlaybackRequiresUserGesture = false
                            allowFileAccess = false
                            allowContentAccess = false
                            useWideViewPort = true
                            loadWithOverviewMode = true
                            builtInZoomControls = false
                            displayZoomControls = false
                            setSupportMultipleWindows(false)
                            javaScriptCanOpenWindowsAutomatically = false
                            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            cacheMode = WebSettings.LOAD_DEFAULT
                            userAgentString = ua
                        }

                        runCatching {
                            val cm = CookieManager.getInstance()
                            cm.setAcceptCookie(true)
                            cm.setAcceptThirdPartyCookies(this, true)
                        }

                        addJavascriptInterface(
                            object {
                                @JavascriptInterface
                                fun onVideoState(posMs: Long, durMs: Long, playing: Boolean) {
                                    post {
                                        if (playing || posMs > 500L || durMs > 0L) {
                                            hasVideoStarted = true
                                            if (interactiveGateActive) {
                                                interactiveGateActive = false
                                                latestOnGateChanged(false)
                                            }
                                        }
                                        latestOnProgress(posMs.coerceAtLeast(0L), durMs.coerceAtLeast(0L), playing)
                                        if (playing || durMs > 0L) latestOnReady()
                                    }
                                }

                                @JavascriptInterface
                                fun onStreamUrlFound(url: String) {
                                    if (url.isNotBlank()) {
                                        maybeEmitCapturedStream(url, emptyMap(), source.url)
                                    }
                                }

                                @JavascriptInterface
                                fun onInteractiveGateDetected(isGate: Boolean) {
                                    post {
                                        interactiveGateActive = isGate
                                        latestOnGateChanged(isGate)
                                        if (isGate) {
                                            latestOnReady()
                                        }
                                    }
                                }
                            },
                            "__kestrelBridge"
                        )

                        webChromeClient = object : WebChromeClient() {
                            override fun onJsAlert(v: WebView?, u: String?, m: String?, r: JsResult?): Boolean {
                                r?.cancel(); return true
                            }
                            override fun onJsConfirm(v: WebView?, u: String?, m: String?, r: JsResult?): Boolean {
                                r?.cancel(); return true
                            }
                            override fun onJsPrompt(v: WebView?, u: String?, m: String?, d: String?, r: JsPromptResult?): Boolean {
                                r?.cancel(); return true
                            }
                            override fun onShowCustomView(view: View?, callback: WebChromeClient.CustomViewCallback?) {
                                customFullscreenView = view
                            }
                            override fun onHideCustomView() {
                                customFullscreenView = null
                            }
                        }

                        webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                val reqUrl = request?.url?.toString() ?: return null

                                // Allow verification gate domains ONLY while the user is explicitly
                                // completing an interactive "Skip Ad To Watch" / Cloudflare check.
                                val isGateDomain = isInteractiveUnlockDomain(reqUrl)
                                if (!interactiveGateActive || !isGateDomain) {
                                    if (UniversalAdBlocker.isAdOrTrackerUrl(reqUrl)) {
                                        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                                    }
                                }

                                // ALL-FRAME LIVE STREAM INTERCEPTOR:
                                // Even inside cross-origin iframes (MegaPlay, VidWish, TurboVidHLS,
                                // Vidstream, FileMoon, StreamWish, VidSrc, DoodStream, MixDrop),
                                // Chromium passes every subresource request through here!
                                val reqHeaders = request.requestHeaders ?: emptyMap()
                                maybeEmitCapturedStream(reqUrl, reqHeaders, source.url)
                                return null
                            }

                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val next = request?.url?.toString() ?: return true
                                if (!next.startsWith("http://", true) && !next.startsWith("https://", true)) return true

                                // Permit user-initiated navigation through ad-skip/captcha gates
                                // ONLY when an interactive gate page is currently displayed.
                                if (interactiveGateActive && isInteractiveUnlockDomain(next)) {
                                    return false
                                }
                                if (UniversalAdBlocker.isAdOrTrackerUrl(next)) return true
                                if (!request.isForMainFrame) return false

                                val nextHost = runCatching { URI(next).host?.removePrefix("www.")?.lowercase() }
                                    .getOrNull().orEmpty()
                                val isSameSite = nextHost == initialHost || nextHost.endsWith(".$initialHost")
                                val isKnownPlayer = isKnownVideoPlayerHost(next)
                                // Also allow navigating back from an unlock gate to the site or player
                                return !(isSameSite || isKnownPlayer || interactiveGateActive)
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                view?.evaluateJavascript(UNIVERSAL_PLAYBACK_ENGINE_JS, null)
                                latestOnReady()
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: android.webkit.WebResourceError?
                            ) {
                                if (request?.isForMainFrame == true) {
                                    latestOnError(error?.description?.toString() ?: "Browser player failed to load")
                                }
                            }
                        }

                        val loadHeaders = LinkedHashMap<String, String>()
                        source.referer?.takeIf { it.isNotBlank() }?.let { loadHeaders["Referer"] = it }
                        source.headers.forEach { (k, v) ->
                            if (k.isNotBlank() && v.isNotBlank() && !k.equals("User-Agent", ignoreCase = true)) {
                                loadHeaders[k] = v
                            }
                        }
                        loadUrl(source.url, loadHeaders)
                        webViewRef = this
                        controller.webView = this
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            customFullscreenView?.let { fsView ->
                AndroidView(
                    factory = { fsView },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

private fun isInteractiveUnlockDomain(url: String): Boolean {
    val lower = url.lowercase()
    return lower.contains("cuty.io") ||
        lower.contains("cutty.app") ||
        lower.contains("gplinks") ||
        lower.contains("ouo.io") ||
        lower.contains("ouo.press") ||
        lower.contains("shrinkme") ||
        lower.contains("challenges.cloudflare.com") ||
        lower.contains("turnstile") ||
        lower.contains("hcaptcha") ||
        lower.contains("recaptcha")
}

private fun isKnownVideoPlayerHost(url: String): Boolean {
    val lower = url.lowercase()
    return lower.contains("embed") ||
        lower.contains("player") ||
        lower.contains("stream") ||
        lower.contains("megaplay") ||
        lower.contains("vidwish") ||
        lower.contains("turbovid") ||
        lower.contains("abyss") ||
        lower.contains("hydrax") ||
        lower.contains("short.ink") ||
        lower.contains("rumble") ||
        lower.contains("vidstream") ||
        lower.contains("filemoon") ||
        lower.contains("vidhide") ||
        lower.contains("streamwish") ||
        lower.contains("dood") ||
        lower.contains("mixdrop") ||
        lower.contains("vidsrc") ||
        lower.contains("kwik") ||
        lower.contains("as-cdn") ||
        lower.contains("zephyrflick")
}

/**
 * Classifies an intercepted network URL into a native ExoPlayer [StreamFormat] ONLY if it is
 * a real playable manifest or progressive video file (never ads, thumbnails, segments, or subtitles).
 */
private fun classifySniffedStreamUrl(url: String): StreamFormat? {
    val lower = url.lowercase()
    if (lower.startsWith("blob:") || lower.startsWith("data:")) return null
    if (UniversalAdBlocker.isAdOrTrackerUrl(lower)) return null

    // Never upgrade on individual HLS/DASH media chunks, subtitles, images, fonts, or scripts
    if (Regex("""\.(ts|m4s|vtt|srt|ass|ssa|jpg|jpeg|png|webp|gif|svg|css|js|woff2?|ttf|ico|json)(\?|$)""").containsMatchIn(lower)) {
        return null
    }
    if (Regex("""(how[-_ ]to|promo|trailer|preview|sample|intro[-_]ad|vast|vpaid|preroll|midroll|bumper|sprite|thumb|storyboard|analytics|beacon|ping)""").containsMatchIn(lower)) {
        return null
    }

    // HLS master / variant playlists
    if (Regex("""\.m3u8(\?|$|&)""").containsMatchIn(lower) ||
        Regex("""/(master|playlist|index)\.(m3u8|txt)(\?|$)""").containsMatchIn(lower) ||
        (lower.contains("/hls/") && (lower.contains("master") || lower.contains("index") || lower.contains("playlist")))
    ) {
        return StreamFormat.HLS
    }

    // DASH manifests
    if (Regex("""\.mpd(\?|$|&)""").containsMatchIn(lower)) {
        return StreamFormat.DASH
    }

    // Progressive MP4 / MKV / WebM direct CDN streams
    if (Regex("""\.(mp4|mkv|m4v)(\?|$|&)""").containsMatchIn(lower) &&
        !lower.contains("/ads/") &&
        !lower.contains("doubleclick") &&
        !lower.contains("googlesyndication")
    ) {
        return StreamFormat.MP4
    }

    return null
}

/**
 * Universal Web Playback Script injected into every Hybrid Browser WebView page:
 * 1. Spies on fetch / XHR / video.src to surface decrypted .m3u8 / .mpd / .mp4 streams instantly.
 * 2. Detects & attempts automatic cookie/DOM bypass of "Skip Ad To Watch" / Cuty.io gates;
 *    if manual verification is still needed, notifies Kestrel to enable interactive touch mode.
 * 3. Expands real <video> and player <iframe> elements cleanly to full viewport WITHOUT hiding
 *    ancestor wrappers (preventing black screens).
 * 4. Removes invisible click-hijack ad shields while preserving & auto-clicking legitimate
 *    player covers (AbyssPlayer #overlay, JWPlayer, Plyr, Video.js, Artplayer, etc.).
 */
private val UNIVERSAL_PLAYBACK_ENGINE_JS = """
    (function() {
        if (window.__kestrelUniversalEngineV2) return;
        window.__kestrelUniversalEngineV2 = true;

        var reportStream = function(u) {
            try {
                if (typeof u === 'string' && /^https?:\/\//i.test(u) && /\.(m3u8|mpd|mp4|mkv)(\?|$|&)/i.test(u)) {
                    if (window.__kestrelBridge && window.__kestrelBridge.onStreamUrlFound) {
                        window.__kestrelBridge.onStreamUrlFound(u);
                    }
                }
            } catch(e) {}
        };

        // 1. Hook fetch() and XMLHttpRequest to capture JS-decrypted stream URLs immediately
        try {
            var origFetch = window.fetch;
            if (typeof origFetch === 'function') {
                window.fetch = function(input, init) {
                    try {
                        var u = (typeof input === 'string') ? input : (input && input.url ? input.url : '');
                        reportStream(u);
                    } catch(e) {}
                    return origFetch.apply(this, arguments);
                };
            }
            var origOpen = XMLHttpRequest.prototype.open;
            XMLHttpRequest.prototype.open = function(method, url) {
                try { reportStream(url); } catch(e) {}
                return origOpen.apply(this, arguments);
            };
        } catch(e) {}

        // 2. Detect "Skip Ad To Watch" / Cuty.io / Cloudflare interactive gates
        var detectAdGate = function() {
            try {
                var txt = (document.body && document.body.innerText ? document.body.innerText : '').toLowerCase();
                var hasVideo = !!document.querySelector('video');
                var hasPlayerIframe = !!document.querySelector('iframe[src*="abyss"], iframe[src*="megaplay"], iframe[src*="vidwish"], iframe[src*="turbovid"], iframe[src*="embed"], iframe[src*="player"], iframe[src*="stream"], iframe[src*="rumble"], iframe[src*="vidsrc"]');
                var isGate = !hasVideo && !hasPlayerIframe && (
                    txt.indexOf('skip ad to watch') !== -1 ||
                    txt.indexOf('skipad via') !== -1 ||
                    txt.indexOf('cuty.io') !== -1 ||
                    txt.indexOf('once you skip this page') !== -1 ||
                    txt.indexOf('verify you are human') !== -1 ||
                    txt.indexOf('checking your browser') !== -1
                );

                if (isGate) {
                    // Attempt silent cookie + localStorage unlock first (once per page)
                    if (!window.__kestrelGateUnlockTried) {
                        window.__kestrelGateUnlockTried = true;
                        try {
                            var exp = '; path=/; max-age=86400';
                            ['ad_skipped=1', 'skip_ad=1', 'ads_disabled=1', 'cuty_skipped=1', 'ad_verified=1', 'skip_ads=1', 'no_ads=1', 'verified_ad=1'].forEach(function(c) {
                                document.cookie = c + exp;
                            });
                            try {
                                localStorage.setItem('ad_skipped', '1');
                                localStorage.setItem('skip_ad', '1');
                                localStorage.setItem('ads_disabled', '1');
                            } catch(e) {}
                        } catch(e) {}
                    }
                    if (window.__kestrelBridge && window.__kestrelBridge.onInteractiveGateDetected) {
                        window.__kestrelBridge.onInteractiveGateDetected(true);
                    }
                    return true;
                } else {
                    if (window.__kestrelBridge && window.__kestrelBridge.onInteractiveGateDetected) {
                        window.__kestrelBridge.onInteractiveGateDetected(false);
                    }
                }
            } catch(e) {}
            return false;
        };

        var isGateNow = detectAdGate();

        // 3. Block popups & inject safe Cinema CSS (ONLY when not on an interactive ad-gate)
        if (!isGateNow) {
            try {
                window.open = function() { return null; };
                var style = document.createElement('style');
                style.textContent =
                    'html, body { background: #000 !important; margin: 0 !important; padding: 0 !important; width: 100% !important; height: 100% !important; overflow: hidden !important; }' +
                    'header, footer, nav, aside, .sidebar, #sidebar, .comments, #comments, .site-header, .site-footer, [id*="ad-banner"], [class*="ad-banner"], [class*="popunder"] { display: none !important; }' +
                    'video { width: 100vw !important; height: 100vh !important; max-width: 100vw !important; max-height: 100vh !important; object-fit: contain !important; background: #000 !important; }';
                (document.head || document.documentElement).appendChild(style);
            } catch(e) {}
        }

        // 4. Expand real video/iframe & trigger legitimate play buttons (never hiding wrappers!)
        var findVideoDeep = function(doc) {
            if (!doc) return null;
            var v = doc.querySelector('video');
            if (v) return v;
            var frames = doc.querySelectorAll('iframe');
            for (var i = 0; i < frames.length; i++) {
                try {
                    var inner = findVideoDeep(frames[i].contentDocument);
                    if (inner) return inner;
                } catch(e) {}
            }
            return null;
        };

        var ensurePlayback = function() {
            try {
                if (detectAdGate()) return;

                var v = findVideoDeep(document);
                if (v) {
                    v.setAttribute('playsinline', 'true');
                    v.setAttribute('webkit-playsinline', 'true');
                    if (v.currentSrc) reportStream(v.currentSrc);
                    if (v.src) reportStream(v.src);
                    if (v.paused && !window.__kestrelUserPaused) {
                        v.muted = false;
                        v.play().catch(function() {
                            v.muted = true;
                            v.play().catch(function(){});
                        });
                    }
                } else {
                    // Promote primary player iframe to fullscreen without touching its parent's visibility
                    var ifr = document.querySelector(
                        '#dgt-player iframe, #player iframe, .player-wrapper iframe, .video-player iframe, ' +
                        'iframe[src*="abyss"], iframe[src*="megaplay"], iframe[src*="vidwish"], iframe[src*="turbovid"], ' +
                        'iframe[src*="embed"], iframe[src*="player"], iframe[src*="stream"], iframe[src*="rumble"], iframe[src*="vidsrc"]'
                    );
                    if (ifr && ifr.getBoundingClientRect().width > 80) {
                        ifr.style.position = 'fixed';
                        ifr.style.top = '0';
                        ifr.style.left = '0';
                        ifr.style.width = '100vw';
                        ifr.style.height = '100vh';
                        ifr.style.border = '0';
                        ifr.style.zIndex = '2147483640';
                        ifr.style.background = '#000';
                    }
                }

                // Auto-click legitimate play buttons including AbyssPlayer/HydraX #overlay
                if (!window.__kestrelUserPaused && (!v || v.paused)) {
                    var playTargets = document.querySelectorAll(
                        '#overlay, .jw-icon-display, .jw-display-icon-container, .vjs-big-play-button, ' +
                        '.plyr__control--overlaid, .art-state, .play-overlay, .play-button, #play-btn, button[aria-label="Play"]'
                    );
                    for (var j = 0; j < playTargets.length; j++) {
                        var el = playTargets[j];
                        if (el && el.offsetWidth > 0 && el.offsetHeight > 0) {
                            try { el.click(); } catch(e) {}
                        }
                    }
                }
            } catch(e) {}
        };

        var reportState = function() {
            try {
                var v = findVideoDeep(document);
                if (v && window.__kestrelBridge && window.__kestrelBridge.onVideoState) {
                    var pos = Math.round((v.currentTime || 0) * 1000);
                    var dur = isFinite(v.duration) ? Math.round(v.duration * 1000) : 0;
                    window.__kestrelBridge.onVideoState(pos, dur, !v.paused && !v.ended);
                } else if (typeof window.jwplayer === 'function') {
                    var jp = window.jwplayer();
                    if (jp && jp.getPosition && jp.getDuration && window.__kestrelBridge && window.__kestrelBridge.onVideoState) {
                        var jpos = Math.round((jp.getPosition() || 0) * 1000);
                        var jdur = Math.round((jp.getDuration() || 0) * 1000);
                        var jstate = jp.getState ? jp.getState() : '';
                        if (jdur > 0 || jstate === 'playing') {
                            window.__kestrelBridge.onVideoState(jpos, jdur, jstate === 'playing');
                        }
                    }
                }
            } catch(e) {}
        };

        ensurePlayback();
        setInterval(ensurePlayback, 1400);
        setInterval(reportState, 900);
    })();
""".trimIndent()

