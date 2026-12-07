// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player

import android.annotation.SuppressLint
import android.graphics.Color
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.kestrel.domain.model.StreamSource
import com.kestrel.pluginhost.scraper.UniversalAdBlocker
import java.io.ByteArrayInputStream
import java.net.URI

/**
 * Controller bridging Kestrel's native Phone & Android TV HUD controls (Play/Pause, Seek,
 * Speed, D-Pad remote keys) into the embedded ad-blocked Chromium player.
 */
@Stable
class HybridBrowserController {
    internal var webView: WebView? = null

    fun togglePlayPause() {
        evalJs(
            """
            (function() {
                try {
                    var v = document.querySelector('video');
                    if (v) {
                        if (v.paused) { v.muted = false; v.play().catch(function(){}); }
                        else { v.pause(); }
                        return;
                    }
                    if (typeof window.jwplayer === 'function') {
                        var jp = window.jwplayer();
                        if (jp && jp.getState) {
                            if (jp.getState() === 'playing') jp.pause(true); else jp.play(true);
                            return;
                        }
                    }
                    var btn = document.querySelector('.jw-icon-playback, .vjs-play-control, .plyr__control[data-plyr="play"], .play-button, button[aria-label*="play" i]');
                    if (btn) btn.click();
                } catch(e) {}
            })();
            """.trimIndent()
        )
    }

    fun setPlaying(play: Boolean) {
        val action = if (play) "if(v.paused){v.muted=false;v.play().catch(function(){});}" else "if(!v.paused){v.pause();}"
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
    }

    fun seekBySeconds(deltaSeconds: Int) {
        evalJs(
            """
            (function() {
                try {
                    var v = document.querySelector('video');
                    if (v && isFinite(v.duration) && v.duration > 0) {
                        v.currentTime = Math.max(0, Math.min(v.duration - 1, (v.currentTime || 0) + ($deltaSeconds)));
                        return;
                    }
                    if (typeof window.jwplayer === 'function') {
                        var jp = window.jwplayer();
                        if (jp && jp.getPosition && jp.seek) {
                            jp.seek(Math.max(0, (jp.getPosition() || 0) + ($deltaSeconds)));
                        }
                    }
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
                    var v = document.querySelector('video');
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
 * Ad-blocked, popup-killed, hardware-accelerated Hybrid Browser Player for Kestrel (Mobile + Android TV).
 *
 * Used automatically whenever a site uses JS/WASM-encrypted streams, Cloudflare-locked embeds
 * (e.g., GogoAnime megaplay/vidwish, AnimeDekho dgt-player, Blakite Rumble player), or when
 * ExoPlayer cannot play a direct stream.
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
    modifier: Modifier = Modifier
) {
    val latestOnProgress by rememberUpdatedState(onProgressUpdate)
    val latestOnReady by rememberUpdatedState(onReady)
    val latestOnError by rememberUpdatedState(onError)

    var customFullscreenView by remember { mutableStateOf<View?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(playbackSpeed, webViewRef) {
        controller.setPlaybackRate(playbackSpeed)
    }

    DisposableEffect(source.id) {
        onDispose {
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

                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    setBackgroundColor(Color.BLACK)
                    keepScreenOn = true
                    isFocusable = !isTvLayout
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
                                    latestOnProgress(posMs.coerceAtLeast(0L), durMs.coerceAtLeast(0L), playing)
                                    if (playing || durMs > 0L) latestOnReady()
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
                            if (UniversalAdBlocker.isAdOrTrackerUrl(reqUrl)) {
                                return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                            }
                            return null
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val next = request?.url?.toString() ?: return true
                            if (!next.startsWith("http://", true) && !next.startsWith("https://", true)) return true
                            if (UniversalAdBlocker.isAdOrTrackerUrl(next)) return true
                            if (!request.isForMainFrame) return false
                            val nextHost = runCatching { URI(next).host?.removePrefix("www.")?.lowercase() }
                                .getOrNull().orEmpty()
                            val isSameSite = nextHost == initialHost || nextHost.endsWith(".$initialHost")
                            val isKnownPlayer = next.contains("embed", true) ||
                                next.contains("player", true) ||
                                next.contains("stream", true) ||
                                next.contains("megaplay", true) ||
                                next.contains("vidwish", true) ||
                                next.contains("rumble", true)
                            return !(isSameSite || isKnownPlayer)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            view?.evaluateJavascript(CINEMA_BOOTSTRAP_JS, null)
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

private val CINEMA_BOOTSTRAP_JS = """
    (function() {
        if (window.__kestrelCinemaBound) return;
        window.__kestrelCinemaBound = true;
        try {
            window.open = function() { return null; };
            var style = document.createElement('style');
            style.textContent =
                'html, body { background: #000 !important; margin: 0 !important; padding: 0 !important; overflow: hidden !important; width: 100% !important; height: 100% !important; }' +
                'header, footer, nav, aside, .sidebar, #sidebar, .comments, #comments, .ad, .ads, [class*="banner"], [id*="ad-"], [class*="popup"], [class*="modal-ad"] { display: none !important; visibility: hidden !important; }' +
                'video { width: 100vw !important; height: 100vh !important; max-width: 100vw !important; max-height: 100vh !important; object-fit: contain !important; background: #000 !important; }';
            (document.head || document.documentElement).appendChild(style);
        } catch(e) {}

        var expandPlayer = function() {
            try {
                var v = document.querySelector('video');
                if (v) {
                    v.setAttribute('playsinline', 'true');
                    if (v.paused && !window.__kestrelUserPaused) {
                        v.muted = false;
                        v.play().catch(function() {
                            v.muted = true;
                            v.play().catch(function(){});
                        });
                    }
                } else {
                    var ifr = document.querySelector('#dgt-player iframe, #player iframe, .player-wrapper iframe, iframe[src*="megaplay"], iframe[src*="vidwish"], iframe[src*="embed"], iframe[src*="player"], iframe[src*="stream"]');
                    if (ifr) {
                        ifr.style.position = 'fixed';
                        ifr.style.top = '0';
                        ifr.style.left = '0';
                        ifr.style.width = '100vw';
                        ifr.style.height = '100vh';
                        ifr.style.border = '0';
                        ifr.style.zIndex = '2147483640';
                    }
                }
                var playBtns = document.querySelectorAll('.jw-icon-display, .vjs-big-play-button, .plyr__control--overlaid, .art-state, .play-overlay, .play-button, #play-btn');
                for (var i = 0; i < playBtns.length; i++) {
                    if (playBtns[i].offsetParent !== null) {
                        try { playBtns[i].click(); } catch(e) {}
                    }
                }
            } catch(e) {}
        };

        var reportState = function() {
            try {
                var v = document.querySelector('video');
                if (v && window.__kestrelBridge && window.__kestrelBridge.onVideoState) {
                    var pos = Math.round((v.currentTime || 0) * 1000);
                    var dur = isFinite(v.duration) ? Math.round(v.duration * 1000) : 0;
                    window.__kestrelBridge.onVideoState(pos, dur, !v.paused && !v.ended);
                }
            } catch(e) {}
        };

        expandPlayer();
        setInterval(expandPlayer, 1500);
        setInterval(reportState, 1000);
    })();
""".trimIndent()

