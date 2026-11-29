// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay

/**
 * Inline trailer preview used behind the hero banners (home carousel and details page).
 *
 * The trailer is played by the official YouTube IFrame player inside a transparent, touch-less
 * WebView that fills [modifier] (cover-cropped like the poster below it), so scrolling and swiping
 * keep working. Nothing is shown until the first frame is really playing: the poster stays visible,
 * then the video fades in. When the video ends, fails (embedding blocked, no network, ...) or
 * [maxPlayMs] is reached, it fades out again and the poster is simply visible as before.
 *
 * @param trailerUrls YouTube links to try in order; the next one is tried when one cannot be played.
 * @param active when false the preview does not start; a running one is paused, or (unless
 *   [keepAliveWhenInactive]) torn down completely.
 * @param muted audio state, can be toggled while playing.
 * @param finished when true nothing is played (the trailer already ran once).
 * @param maxPlayMs stops the preview after this long (0 = play to the end).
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
    onPlayingChanged: (Boolean) -> Unit,
    onFinished: () -> Unit
) {
    val currentOnPlaying by rememberUpdatedState(onPlayingChanged)
    val currentOnFinished by rememberUpdatedState(onFinished)
    val currentActive by rememberUpdatedState(active)
    val currentMuted by rememberUpdatedState(muted)

    var attempt by remember(videoIds) { mutableStateOf(0) }
    var ready by remember(videoIds) { mutableStateOf(false) }
    var playing by remember(videoIds) { mutableStateOf(false) }
    var done by remember(videoIds) { mutableStateOf(false) }

    val videoId = videoIds.getOrNull(attempt)
    val showView = ready && !done && videoId != null && (active || keepAlive)

    // Wait a moment before loading the player so the page / carousel can settle first.
    LaunchedEffect(videoIds, active, keepAlive) {
        if (active) {
            if (!ready) {
                delay(startDelayMs)
                ready = true
            }
        } else if (!keepAlive) {
            ready = false
        }
    }

    LaunchedEffect(showView, playing) { currentOnPlaying(showView && playing) }
    DisposableEffect(Unit) { onDispose { currentOnPlaying(false) } }

    LaunchedEffect(playing, maxPlayMs) {
        if (playing && maxPlayMs > 0L) {
            delay(maxPlayMs)
            done = true
            currentOnFinished()
        }
    }

    if (!showView || videoId == null) return

    key(videoId) {
        val holder = remember { arrayOfNulls<WebView>(1) }
        val bridge = remember {
            TrailerBridge(
                onStateChanged = { state ->
                    when (state) {
                        STATE_PLAYING -> {
                            playing = true
                            if (!currentActive) holder[0]?.evaluateJavascript("pauseV()", null)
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
                    // Embedding blocked / video unavailable: try the next candidate, else give up.
                    playing = false
                    attempt += 1
                }
            )
        }

        val alpha by animateFloatAsState(
            targetValue = if (playing) 1f else 0f,
            animationSpec = tween(durationMillis = 450),
            label = "trailerAlpha"
        )

        AndroidView(
            factory = { ctx -> createTrailerWebView(ctx, videoId, bridge).also { holder[0] = it } },
            modifier = modifier.graphicsLayer { this.alpha = alpha }
        )

        LaunchedEffect(muted, playing) {
            if (playing) holder[0]?.evaluateJavascript("setMuted($currentMuted)", null)
        }
        LaunchedEffect(active) {
            holder[0]?.evaluateJavascript(if (active) "playV()" else "pauseV()", null)
        }
        // Never hang on a black frame: if nothing plays within a while, move on.
        LaunchedEffect(Unit) {
            delay(START_TIMEOUT_MS)
            if (!playing) attempt += 1
        }

        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_PAUSE -> {
                        holder[0]?.evaluateJavascript("pauseV()", null)
                        holder[0]?.onPause()
                    }
                    Lifecycle.Event.ON_RESUME -> {
                        holder[0]?.onResume()
                        if (currentActive) holder[0]?.evaluateJavascript("playV()", null)
                    }
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
        DisposableEffect(Unit) {
            onDispose {
                holder[0]?.releaseTrailerWebView()
                holder[0] = null
                playing = false
            }
        }
    }
}

/** YouTube video id of a watch / embed / short link (or a bare id); null for anything else. */
fun youtubeVideoId(url: String?): String? {
    val v = url?.trim().orEmpty()
    if (v.isEmpty()) return null
    val fromUrl = Regex("(?:v=|youtu\\.be/|embed/|shorts/)([A-Za-z0-9_-]{6,20})").find(v)?.groupValues?.get(1)
    if (fromUrl != null && (v.contains("youtu", ignoreCase = true))) return fromUrl
    return v.takeIf { Regex("^[A-Za-z0-9_-]{6,20}$").matches(it) }
}

private const val MAX_CANDIDATES = 3
private const val START_TIMEOUT_MS = 15_000L
private const val STATE_ENDED = 0
private const val STATE_PLAYING = 1

/** Receives the player events from JavaScript and hands them to the main thread. */
private class TrailerBridge(
    private val onStateChanged: (Int) -> Unit,
    private val onPlayerError: () -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onState(state: Int) {
        handler.post { onStateChanged(state) }
    }

    @JavascriptInterface
    fun onError(code: Int) {
        handler.post { onPlayerError() }
    }

    fun fail() {
        handler.post { onPlayerError() }
    }
}

/** A WebView that never consumes touches, so the carousel / list underneath keeps scrolling. */
private class NoTouchWebView(context: Context) : WebView(context) {
    override fun onTouchEvent(event: MotionEvent?): Boolean = false
    override fun dispatchTouchEvent(event: MotionEvent?): Boolean = false
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
private fun createTrailerWebView(context: Context, videoId: String, bridge: TrailerBridge): WebView {
    val view = NoTouchWebView(context)
    view.setBackgroundColor(android.graphics.Color.BLACK)
    view.isVerticalScrollBarEnabled = false
    view.isHorizontalScrollBarEnabled = false
    view.overScrollMode = android.view.View.OVER_SCROLL_NEVER
    view.isFocusable = false
    view.isFocusableInTouchMode = false
    view.setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
    view.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        mediaPlaybackRequiresUserGesture = false
        cacheMode = WebSettings.LOAD_DEFAULT
        allowFileAccess = false
        allowContentAccess = false
        setSupportZoom(false)
        builtInZoomControls = false
        displayZoomControls = false
    }
    view.webChromeClient = object : WebChromeClient() {
        // Avoids the grey default "play" poster flashing before the first frame.
        override fun getDefaultVideoPoster(): Bitmap =
            Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    }
    view.webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            if (request == null || !request.isForMainFrame) return false
            val host = request.url?.host.orEmpty()
            val allowed = host.endsWith("youtube.com") || host.endsWith("youtube-nocookie.com")
            return !allowed
        }

        override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
            bridge.fail()
            return true
        }
    }
    view.addJavascriptInterface(bridge, JS_BRIDGE_NAME)
    val safeId = videoId.filter { it.isLetterOrDigit() || it == '_' || it == '-' }
    view.loadDataWithBaseURL(
        "https://www.youtube.com",
        PLAYER_HTML.replace("__VIDEO_ID__", safeId),
        "text/html",
        "utf-8",
        null
    )
    return view
}

private fun WebView.releaseTrailerWebView() {
    try {
        stopLoading()
        loadUrl("about:blank")
        removeJavascriptInterface(JS_BRIDGE_NAME)
        (parent as? ViewGroup)?.removeView(this)
        destroy()
    } catch (_: Throwable) {
        // already released
    }
}

private const val JS_BRIDGE_NAME = "KestrelTrailer"

// 16:9 video centred and scaled to cover the (usually portrait) hero area, controls hidden.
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
  player=new YT.Player('p',{
    videoId:'__VIDEO_ID__',
    playerVars:{autoplay:1,mute:1,controls:0,playsinline:1,rel:0,modestbranding:1,iv_load_policy:3,fs:0,disablekb:1,enablejsapi:1,origin:'https://www.youtube.com'},
    events:{
      onReady:function(e){try{e.target.mute();e.target.playVideo();}catch(x){}},
      onStateChange:function(e){try{KestrelTrailer.onState(e.data);}catch(x){}},
      onError:function(e){try{KestrelTrailer.onError(e.data);}catch(x){}}
    }
  });
}
var t=document.createElement('script');t.src='https://www.youtube.com/iframe_api';t.onerror=function(){try{KestrelTrailer.onError(-1);}catch(x){}};
document.head.appendChild(t);
</script></body></html>"""
