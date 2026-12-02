// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Inline trailer preview used behind the hero banners (home carousel, TV dynamic header, and details page).
 *
 * The trailer is played by the official YouTube IFrame player inside a touch-less, D-pad-isolated
 * WebView that fills [modifier] (cover-cropped like the backdrop behind/above it), so scrolling,
 * swiping, and TV remote D-pad navigation keep working seamlessly.
 *
 * Defensive Android TV hardening:
 * - Verifies WebView availability and catches all instantiation/runtime exceptions so devices
 *   without System WebView (or while WebView is updating) silently keep the static backdrop.
 * - Never forces nested `LAYER_TYPE_HARDWARE` or Compose `graphicsLayer` offscreen FBOs on the
 *   AndroidView (avoiding Mali/Amlogic/PowerVR RenderThread crashes inside LazyColumn).
 * - Uses `AndroidView`'s official `onRelease` lifecycle callback (never manually removing the
 *   WebView from Compose's `AndroidViewHolder` inside a separate `DisposableEffect`).
 * - Blocks all touch, focus, and D-pad KeyEvents so Chromium never steals TV remote focus.
 *
 * @param trailerUrls YouTube links to try in order; the next one is tried when one cannot be played.
 * @param active when false the preview does not start; a running one is paused, or (unless
 *   [keepAliveWhenInactive]) torn down completely.
 * @param muted audio state, can be toggled while playing.
 * @param finished when true nothing is played (the trailer already ran once).
 * @param keepAliveWhenInactive keeps the WebView alive while paused (details page).
 * @param startDelayMs delay before mounting the player.
 * @param maxPlayMs stops the preview after this long (0 = play to the end).
 * @param fadeViewAlpha when true, fades the WebView alpha from 0f->1f once playing (Phone overlay
 *   mode). When false (TV Dynamic Hero mode), the caller fades the static backdrop cover above
 *   this layer from 1f->0f so the WebView stays at full alpha with zero alpha-layer overhead.
 * @param onPlayingChanged true while the video is visible and playing.
 * @param onFinished called once when the video ended or hit [maxPlayMs].
 */
@Composable
fun TrailerVideoLayer(
    trailerUrls: List<String>,
    active: Boolean,
    muted: Boolean,
    modifier: Modifier = Modifier,
    finished: Boolean = false,
    keepAliveWhenInactive: Boolean = false,
    startDelayMs: Long = 700L,
    maxPlayMs: Long = 0L,
    fadeViewAlpha: Boolean = true,
    onPlayingChanged: (Boolean) -> Unit = {},
    onFinished: () -> Unit = {}
) {
    val videoIds = remember(trailerUrls) {
        trailerUrls.mapNotNull { youtubeVideoId(it) }.distinct().take(MAX_CANDIDATES)
    }
    if (videoIds.isEmpty() || finished) return
    TrailerVideoLayerImpl(
        videoIds = videoIds,
        active = active,
        muted = muted,
        modifier = modifier,
        keepAlive = keepAliveWhenInactive,
        startDelayMs = startDelayMs,
        maxPlayMs = maxPlayMs,
        fadeViewAlpha = fadeViewAlpha,
        onPlayingChanged = onPlayingChanged,
        onFinished = onFinished
    )
}

@Composable
private fun TrailerVideoLayerImpl(
    videoIds: List<String>,
    active: Boolean,
    muted: Boolean,
    modifier: Modifier,
    keepAlive: Boolean,
    startDelayMs: Long,
    maxPlayMs: Long,
    fadeViewAlpha: Boolean,
    onPlayingChanged: (Boolean) -> Unit,
    onFinished: () -> Unit
) {
    val currentOnPlaying by rememberUpdatedState(onPlayingChanged)
    val currentOnFinished by rememberUpdatedState(onFinished)
    val currentActive by rememberUpdatedState(active)
    val currentMuted by rememberUpdatedState(muted)

    var attempt by remember(videoIds) { mutableIntStateOf(0) }
    var ready by remember(videoIds) { mutableStateOf(false) }
    var playing by remember(videoIds) { mutableStateOf(false) }
    var done by remember(videoIds) { mutableStateOf(false) }

    val videoId = videoIds.getOrNull(attempt)
    val showView = ready && !done && videoId != null && (active || keepAlive)

    // Wait a moment before loading the player so the page / carousel can settle first.
    LaunchedEffect(videoIds, active, keepAlive, startDelayMs) {
        if (active) {
            if (!ready) {
                if (startDelayMs > 0L) delay(startDelayMs)
                ready = true
            }
        } else if (!keepAlive) {
            ready = false
            playing = false
        }
    }

    LaunchedEffect(showView, playing) { currentOnPlaying(showView && playing) }
    DisposableEffect(Unit) { onDispose { currentOnPlaying(false) } }

    LaunchedEffect(playing, maxPlayMs) {
        if (playing && maxPlayMs > 0L) {
            delay(maxPlayMs)
            done = true
            playing = false
            currentOnFinished()
        }
    }

    if (!showView || videoId == null) return

    key(videoId) {
        val controller = remember { SafeTrailerWebViewController() }
        val bridge = remember {
            TrailerBridge(
                onStateChanged = { state ->
                    if (controller.isReleased) return@TrailerBridge
                    when (state) {
                        STATE_PLAYING -> {
                            playing = true
                            controller.evalJs("setMuted($currentMuted)")
                            if (!currentActive) controller.evalJs("pauseV()")
                        }
                        STATE_ENDED -> {
                            playing = false
                            done = true
                            currentOnFinished()
                        }
                        else -> Unit
                    }
                },
                onPlayerError = {
                    if (controller.isReleased) return@TrailerBridge
                    // Embedding blocked / video unavailable / render gone: try next candidate, else fall back cleanly.
                    playing = false
                    attempt += 1
                }
            )
        }

        val alpha by animateFloatAsState(
            targetValue = if (playing) 1f else 0f,
            animationSpec = tween(durationMillis = 420),
            label = "trailerAlpha"
        )

        AndroidView(
            factory = { ctx ->
                controller.createView(ctx, videoId, bridge)
            },
            update = { view ->
                if (fadeViewAlpha) {
                    view.alpha = alpha
                } else {
                    view.alpha = 1f
                }
            },
            onRelease = { view ->
                playing = false
                controller.release(view)
            },
            modifier = modifier
        )

        LaunchedEffect(muted, playing) {
            if (playing) controller.evalJs("setMuted($currentMuted)")
        }
        LaunchedEffect(active) {
            controller.evalJs(if (active) "playV()" else "pauseV()")
        }
        // Never hang on a black frame: if nothing plays within the start window, try the next candidate.
        LaunchedEffect(videoId) {
            delay(START_TIMEOUT_MS)
            if (!playing) attempt += 1
        }

        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner, controller) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_PAUSE -> controller.onLifecyclePause()
                    Lifecycle.Event.ON_RESUME -> controller.onLifecycleResume(shouldPlay = currentActive)
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
    }
}

/** YouTube video id of a watch / embed / short link (or a bare id); null for anything else. */
fun youtubeVideoId(url: String?): String? {
    val v = url?.trim().orEmpty()
    if (v.isEmpty()) return null
    val fromUrl = Regex("(?:v=|youtu\\.be/|embed/|shorts/)([A-Za-z0-9_-]{6,20})").find(v)?.groupValues?.get(1)
    if (fromUrl != null && v.contains("youtu", ignoreCase = true)) return fromUrl
    return v.takeIf { Regex("^[A-Za-z0-9_-]{6,20}$").matches(it) }
}

private const val MAX_CANDIDATES = 3
private const val START_TIMEOUT_MS = 16_000L
private const val STATE_ENDED = 0
private const val STATE_PLAYING = 1
private const val JS_BRIDGE_NAME = "KestrelTrailer"
private const val EMBED_ORIGIN = "https://www.youtube-nocookie.com"

private val TRANSPARENT_POSTER: Bitmap by lazy {
    Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
}

/**
 * Thread-safe, crash-proof wrapper around the trailer WebView lifecycle.
 * Guarantees that WebView is never touched after release or on devices without WebView support.
 */
private class SafeTrailerWebViewController {
    private val released = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile
    private var webView: WebView? = null

    val isReleased: Boolean get() = released.get()

    fun createView(context: Context, videoId: String, bridge: TrailerBridge): View {
        released.set(false)
        if (!isWebViewAvailable()) {
            bridge.fail()
            return createInertFallbackView(context)
        }
        val created = runCatching {
            createTrailerWebView(context, videoId, bridge) {
                // On render process crash, mark released immediately so no further calls touch it.
                released.set(true)
                webView = null
            }
        }.getOrNull()

        if (created == null) {
            bridge.fail()
            return createInertFallbackView(context)
        }
        webView = created
        return created
    }

    fun evalJs(script: String) {
        if (released.get()) return
        val wv = webView ?: return
        mainHandler.post {
            if (released.get() || webView !== wv) return@post
            runCatching { wv.evaluateJavascript(script, null) }
        }
    }

    fun onLifecyclePause() {
        if (released.get()) return
        val wv = webView ?: return
        mainHandler.post {
            if (released.get() || webView !== wv) return@post
            runCatching {
                wv.evaluateJavascript("pauseV()", null)
                wv.onPause()
            }
        }
    }

    fun onLifecycleResume(shouldPlay: Boolean) {
        if (released.get()) return
        val wv = webView ?: return
        mainHandler.post {
            if (released.get() || webView !== wv) return@post
            runCatching {
                wv.onResume()
                if (shouldPlay) wv.evaluateJavascript("playV()", null)
            }
        }
    }

    /**
     * Invoked from Compose's `AndroidView.onRelease` AFTER the view is detached from `AndroidViewHolder`.
     * Never mutates the parent ViewGroup manually.
     */
    fun release(view: View) {
        if (!released.compareAndSet(false, true)) return
        val wv = (view as? WebView) ?: webView
        webView = null
        if (wv == null) return
        runCatching {
            wv.stopLoading()
            wv.onPause()
            wv.visibility = View.GONE
        }
        // PERF: Defer heavy Chromium WebView teardown off the immediate scroll/fling frame
        // so scrolling past the Hero banner never stutters.
        mainHandler.post {
            runCatching {
                wv.removeJavascriptInterface(JS_BRIDGE_NAME)
                wv.webChromeClient = null
                wv.webViewClient = WebViewClient()
                wv.loadUrl("about:blank")
                wv.clearHistory()
                wv.removeAllViews()
                wv.destroy()
            }
        }
    }
}

private fun isWebViewAvailable(): Boolean {
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WebView.getCurrentWebViewPackage() != null
        } else {
            true
        }
    }.getOrDefault(false)
}

private fun createInertFallbackView(context: Context): View = View(context).apply {
    setBackgroundColor(android.graphics.Color.TRANSPARENT)
    isFocusable = false
    isFocusableInTouchMode = false
    isClickable = false
}

/** Receives the player events from JavaScript and hands them to the main thread. */
private class TrailerBridge(
    private val onStateChanged: (Int) -> Unit,
    private val onPlayerError: () -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onState(state: Int) {
        handler.post { runCatching { onStateChanged(state) } }
    }

    @JavascriptInterface
    fun onError(code: Int) {
        handler.post { runCatching { onPlayerError() } }
    }

    fun fail() {
        handler.post { runCatching { onPlayerError() } }
    }
}

/**
 * A WebView that never consumes touches, focus, or TV D-pad KeyEvents, so carousels,
 * LazyColumns, and Android TV remote navigation continue working without interruption.
 */
private class NoTouchWebView(context: Context) : WebView(context) {
    init {
        isFocusable = false
        isFocusableInTouchMode = false
        isClickable = false
        isLongClickable = false
        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
    }

    override fun onTouchEvent(event: MotionEvent?): Boolean = false
    override fun dispatchTouchEvent(event: MotionEvent?): Boolean = false
    override fun dispatchKeyEvent(event: KeyEvent?): Boolean = false
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean = false
    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean = false
    override fun requestFocus(direction: Int, previouslyFocusedRect: Rect?): Boolean = false
    override fun hasFocusable(): Boolean = false
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
private fun createTrailerWebView(
    context: Context,
    videoId: String,
    bridge: TrailerBridge,
    onRenderDied: () -> Unit
): WebView {
    val view = NoTouchWebView(context)
    view.setBackgroundColor(android.graphics.Color.BLACK)
    view.isVerticalScrollBarEnabled = false
    view.isHorizontalScrollBarEnabled = false
    view.overScrollMode = View.OVER_SCROLL_NEVER
    view.layoutParams = ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT
    )
    view.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        mediaPlaybackRequiresUserGesture = false
        javaScriptCanOpenWindowsAutomatically = false
        cacheMode = WebSettings.LOAD_DEFAULT
        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        allowFileAccess = false
        allowContentAccess = false
        setSupportZoom(false)
        builtInZoomControls = false
        displayZoomControls = false
        useWideViewPort = true
        loadWithOverviewMode = true
    }
    view.webChromeClient = object : WebChromeClient() {
        // Avoids the grey default "play" poster flashing before the first frame.
        override fun getDefaultVideoPoster(): Bitmap = TRANSPARENT_POSTER
        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean = true
        override fun onJsAlert(v: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
            result?.cancel()
            return true
        }
        override fun onJsConfirm(v: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
            result?.cancel()
            return true
        }
        override fun onJsPrompt(
            v: WebView?,
            url: String?,
            message: String?,
            defaultValue: String?,
            result: JsPromptResult?
        ): Boolean {
            result?.cancel()
            return true
        }
    }
    view.webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            if (request == null || !request.isForMainFrame) return false
            val url = request.url?.toString().orEmpty()
            if (url == "about:blank") return false
            val host = request.url?.host.orEmpty()
            val allowed = host.endsWith("youtube.com") || host.endsWith("youtube-nocookie.com")
            return !allowed
        }

        override fun onReceivedError(
            view: WebView?,
            request: WebResourceRequest?,
            error: WebResourceError?
        ) {
            if (request?.isForMainFrame == true) {
                bridge.fail()
            }
        }

        override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
            onRenderDied()
            bridge.fail()
            return true
        }
    }
    view.addJavascriptInterface(bridge, JS_BRIDGE_NAME)
    val safeId = videoId.filter { it.isLetterOrDigit() || it == '_' || it == '-' }
    view.loadDataWithBaseURL(
        EMBED_ORIGIN,
        PLAYER_HTML.replace("__VIDEO_ID__", safeId),
        "text/html",
        "utf-8",
        null
    )
    return view
}

// 16:9 video centred and scaled to cover the hero area with controls hidden.
private const val PLAYER_HTML = """<!DOCTYPE html>
<html><head>
<meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no">
<style>
html,body{margin:0;padding:0;width:100%;height:100%;background:#000;overflow:hidden}
#wrap{position:absolute;left:50%;top:50%;width:max(100vw,177.78vh);height:max(100vh,56.25vw);transform:translate(-50%,-50%)}
#p,iframe{position:absolute;left:0;top:0;width:100%;height:100%;border:0;pointer-events:none}
</style></head>
<body><div id="wrap"><div id="p"></div></div>
<script>
var player=null;
function setMuted(m){try{if(!player||!player.mute)return;if(m){player.mute();}else{player.unMute();player.setVolume(100);}}catch(e){}}
function playV(){try{if(player&&player.playVideo)player.playVideo();}catch(e){}}
function pauseV(){try{if(player&&player.pauseVideo)player.pauseVideo();}catch(e){}}
function onYouTubeIframeAPIReady(){
  try{
    player=new YT.Player('p',{
      host:'https://www.youtube-nocookie.com',
      videoId:'__VIDEO_ID__',
      playerVars:{autoplay:1,mute:1,controls:0,playsinline:1,rel:0,modestbranding:1,iv_load_policy:3,fs:0,disablekb:1,enablejsapi:1,origin:'https://www.youtube-nocookie.com'},
      events:{
        onReady:function(e){try{e.target.mute();e.target.playVideo();}catch(x){}},
        onStateChange:function(e){try{KestrelTrailer.onState(e.data);}catch(x){}},
        onError:function(e){try{KestrelTrailer.onError(e.data);}catch(x){}}
      }
    });
  }catch(x){try{KestrelTrailer.onError(-2);}catch(y){}}
}
var t=document.createElement('script');t.src='https://www.youtube.com/iframe_api';t.onerror=function(){try{KestrelTrailer.onError(-1);}catch(x){}};
document.head.appendChild(t);
</script></body></html>"""
