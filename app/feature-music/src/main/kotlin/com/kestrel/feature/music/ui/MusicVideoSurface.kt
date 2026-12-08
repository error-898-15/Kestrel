// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.music.ui

import android.content.Context
import android.graphics.Matrix
import android.graphics.Rect
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.TextureView
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

/**
 * Hardware-accelerated, D-pad-isolated [TextureView] video surface for Kestrel Music.
 *
 * Why [TextureView] instead of default `PlayerView` (`SurfaceView`):
 * - Inside Compose `Dialog` windows (used by [TvMusicPlayerScreen]) and rounded-corner / animated
 *   containers (used by [MusicPlayerSheet]), `SurfaceView` suffers from black-screen z-order holes
 *   behind Compose scrims and broken corner clipping.
 * - [TextureView] composites natively inside Compose with zero black holes on Android TV and Phone,
 *   supports crisp center-crop (TV fullscreen) and aspect-fit (Phone 16:9), never steals TV D-pad
 *   focus, and cleanly detaches via `clearVideoTextureView` on disposal.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun MusicVideoSurface(
    exoPlayer: ExoPlayer,
    centerCrop: Boolean,
    modifier: Modifier = Modifier,
    onFirstFrameRendered: () -> Unit = {}
) {
    val holder = remember { MusicTextureViewHolder() }

    DisposableEffect(exoPlayer, centerCrop) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    val effectiveW = (videoSize.width * videoSize.pixelWidthHeightRatio).toInt()
                        .coerceAtLeast(1)
                    holder.view?.updateVideoSize(effectiveW, videoSize.height, centerCrop)
                }
            }

            override fun onRenderedFirstFrame() {
                onFirstFrameRendered()
            }
        }
        exoPlayer.addListener(listener)
        val currentSize = exoPlayer.videoSize
        if (currentSize.width > 0 && currentSize.height > 0) {
            val effectiveW = (currentSize.width * currentSize.pixelWidthHeightRatio).toInt()
                .coerceAtLeast(1)
            holder.view?.updateVideoSize(effectiveW, currentSize.height, centerCrop)
        }
        onDispose {
            exoPlayer.removeListener(listener)
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            MusicScaledTextureView(ctx, centerCrop).also { tv ->
                holder.view = tv
                holder.attachedPlayer = exoPlayer
                exoPlayer.setVideoTextureView(tv)
                val sz = exoPlayer.videoSize
                if (sz.width > 0 && sz.height > 0) {
                    val effectiveW = (sz.width * sz.pixelWidthHeightRatio).toInt().coerceAtLeast(1)
                    tv.updateVideoSize(effectiveW, sz.height, centerCrop)
                }
            }
        },
        update = { tv ->
            tv.setCenterCrop(centerCrop)
            if (holder.view !== tv || holder.attachedPlayer !== exoPlayer) {
                holder.view = tv
                holder.attachedPlayer = exoPlayer
                exoPlayer.setVideoTextureView(tv)
            }
        },
        onRelease = { tv ->
            val attached = holder.attachedPlayer ?: exoPlayer
            if (holder.view === tv) {
                holder.view = null
                holder.attachedPlayer = null
            }
            runCatching { attached.clearVideoTextureView(tv) }
        }
    )
}

private class MusicTextureViewHolder {
    var view: MusicScaledTextureView? = null
    var attachedPlayer: ExoPlayer? = null
}

private class MusicScaledTextureView(
    context: Context,
    private var centerCrop: Boolean
) : TextureView(context) {

    private var videoWidth: Int = 0
    private var videoHeight: Int = 0

    init {
        isFocusable = false
        isFocusableInTouchMode = false
        isClickable = false
        isLongClickable = false
        isOpaque = false
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    }

    fun setCenterCrop(crop: Boolean) {
        if (centerCrop != crop) {
            centerCrop = crop
            applyScaleTransform(width, height)
        }
    }

    fun updateVideoSize(w: Int, h: Int, crop: Boolean) {
        if (w <= 0 || h <= 0) return
        if (videoWidth == w && videoHeight == h && centerCrop == crop) return
        videoWidth = w
        videoHeight = h
        centerCrop = crop
        applyScaleTransform(width, height)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        applyScaleTransform(w, h)
    }

    private fun applyScaleTransform(viewW: Int, viewH: Int) {
        if (viewW <= 0 || viewH <= 0 || videoWidth <= 0 || videoHeight <= 0) return
        val viewRatio = viewW.toFloat() / viewH.toFloat()
        val videoRatio = videoWidth.toFloat() / videoHeight.toFloat()
        var scaleX = 1f
        var scaleY = 1f
        if (centerCrop) {
            if (videoRatio > viewRatio) {
                scaleX = videoRatio / viewRatio
            } else {
                scaleY = viewRatio / videoRatio
            }
        } else {
            if (videoRatio > viewRatio) {
                scaleY = viewRatio / videoRatio
            } else {
                scaleX = videoRatio / viewRatio
            }
        }
        val matrix = Matrix().apply {
            setScale(scaleX, scaleY, viewW / 2f, viewH / 2f)
        }
        setTransform(matrix)
    }

    override fun onTouchEvent(event: MotionEvent?): Boolean = false
    override fun dispatchTouchEvent(event: MotionEvent?): Boolean = false
    override fun dispatchKeyEvent(event: KeyEvent?): Boolean = false
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean = false
    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean = false
    override fun requestFocus(direction: Int, previouslyFocusedRect: Rect?): Boolean = false
    override fun hasFocusable(): Boolean = false
}
