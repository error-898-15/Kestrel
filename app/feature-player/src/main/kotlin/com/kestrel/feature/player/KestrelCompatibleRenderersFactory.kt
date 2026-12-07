// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.core.content.FileProvider
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.model.TvDecoderPriority
import java.io.File
import java.util.Locale

enum class DecoderCompatMode {
    STANDARD,
    SOFTWARE_HEVC_FALLBACK,
    RELAXED_CAPABILITIES
}

@OptIn(UnstableApi::class)
object KestrelDecoderCompat {

    fun buildRenderersFactory(
        context: Context,
        mode: DecoderCompatMode,
        tvPriority: TvDecoderPriority = TvDecoderPriority.DEVICE_DEFAULT,
        forceAsyncQueueing: Boolean = false
    ): DefaultRenderersFactory {
        val selector = buildMediaCodecSelector(mode = mode, tvPriority = tvPriority)
        return DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            .setEnableDecoderFallback(true)
            .setMediaCodecSelector(selector)
            .setAllowedVideoJoiningTimeMs(5_000L)
            .apply {
                if (forceAsyncQueueing && mode == DecoderCompatMode.STANDARD && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    forceEnableMediaCodecAsynchronousQueueing()
                }
            }
    }

    fun buildMediaCodecSelector(
        mode: DecoderCompatMode,
        tvPriority: TvDecoderPriority = TvDecoderPriority.DEVICE_DEFAULT
    ): MediaCodecSelector {
        return when (mode) {
            DecoderCompatMode.STANDARD -> when (tvPriority) {
                TvDecoderPriority.DEVICE_DEFAULT -> MediaCodecSelector.DEFAULT
                TvDecoderPriority.HARDWARE_FIRST -> MediaCodecSelector { mimeType, requiresSecure, requiresTunneling ->
                    val codecs = MediaCodecSelector.DEFAULT.getDecoderInfos(
                        mimeType,
                        requiresSecure,
                        requiresTunneling
                    )
                    if (!MimeTypes.isVideo(mimeType)) {
                        codecs
                    } else {
                        sortHardwareFirst(codecs)
                    }
                }
                TvDecoderPriority.SOFTWARE_FALLBACK -> MediaCodecSelector { mimeType, requiresSecure, requiresTunneling ->
                    val codecs = MediaCodecSelector.DEFAULT.getDecoderInfos(
                        mimeType,
                        requiresSecure,
                        requiresTunneling
                    )
                    sortSoftwareFirst(codecs)
                }
            }

            DecoderCompatMode.SOFTWARE_HEVC_FALLBACK -> MediaCodecSelector { mimeType, requiresSecure, requiresTunneling ->
                val direct = MediaCodecSelector.DEFAULT.getDecoderInfos(
                    mimeType,
                    requiresSecure,
                    requiresTunneling
                )
                if (!MimeTypes.isVideo(mimeType)) {
                    return@MediaCodecSelector direct
                }
                val expanded = if (mimeType.equals(MimeTypes.VIDEO_DOLBY_VISION, ignoreCase = true)) {
                    (direct + MediaCodecSelector.DEFAULT.getDecoderInfos(
                        MimeTypes.VIDEO_H265,
                        requiresSecure,
                        requiresTunneling
                    )).distinctBy { it.name }
                } else {
                    direct
                }
                sortSoftwareFirst(expanded)
            }

            DecoderCompatMode.RELAXED_CAPABILITIES -> MediaCodecSelector { mimeType, requiresSecure, requiresTunneling ->
                val direct = MediaCodecSelector.DEFAULT.getDecoderInfos(
                    mimeType,
                    false,
                    false
                )
                if (!MimeTypes.isVideo(mimeType)) {
                    return@MediaCodecSelector direct
                }
                val expanded = when {
                    mimeType.equals(MimeTypes.VIDEO_DOLBY_VISION, ignoreCase = true) -> {
                        (direct + MediaCodecSelector.DEFAULT.getDecoderInfos(MimeTypes.VIDEO_H265, false, false))
                            .distinctBy { it.name }
                    }
                    else -> direct
                }
                val softwareOnly = expanded.filter { isSoftwareCodec(it) }
                if (softwareOnly.isNotEmpty()) {
                    // Prioritize software decoders (c2.android.hevc.decoder / OMX.google.*) exclusively
                    // when hardware HEVC Main10 fails with NO_EXCEEDS_CAPABILITIES.
                    softwareOnly + expanded.filterNot { isSoftwareCodec(it) }
                } else {
                    expanded
                }
            }
        }
    }

    private fun sortHardwareFirst(codecs: List<MediaCodecInfo>): List<MediaCodecInfo> =
        runCatching {
            codecs.sortedWith(
                compareBy<MediaCodecInfo>(
                    { it.softwareOnly },
                    { !it.hardwareAccelerated },
                    { isSoftwareCodec(it) }
                )
            )
        }.getOrDefault(codecs)

    private fun sortSoftwareFirst(codecs: List<MediaCodecInfo>): List<MediaCodecInfo> =
        runCatching {
            codecs.sortedWith(
                compareBy<MediaCodecInfo>(
                    { !isSoftwareCodec(it) },
                    { !it.softwareOnly },
                    { it.hardwareAccelerated }
                )
            )
        }.getOrDefault(codecs)

    private fun isSoftwareCodec(info: MediaCodecInfo): Boolean {
        if (info.softwareOnly) return true
        val lower = info.name.lowercase(Locale.US)
        return lower.startsWith("c2.android.") ||
            lower.startsWith("omx.google.") ||
            lower.contains(".sw.") ||
            lower.contains("ffmpeg")
    }

    fun isCapabilitiesOrDecoderError(error: PlaybackException): Boolean {
        val codeName = error.errorCodeName
        if (codeName == "ERROR_CODE_DECODER_INIT_FAILED" ||
            codeName == "ERROR_CODE_DECODER_QUERY_FAILED" ||
            codeName == "ERROR_CODE_DECODING_FAILED" ||
            codeName == "ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES" ||
            codeName == "ERROR_CODE_DECODING_FORMAT_UNSUPPORTED"
        ) {
            return true
        }
        var cur: Throwable? = error
        var depth = 0
        while (cur != null && depth < 6) {
            val msg = (cur.message ?: "") + " " + cur.javaClass.simpleName
            if (msg.contains("NO_EXCEEDS_CAPABILITIES", ignoreCase = true) ||
                msg.contains("ExceedsCapabilities", ignoreCase = true) ||
                msg.contains("MediaCodecVideoRenderer", ignoreCase = true) ||
                msg.contains("DecoderInitializationException", ignoreCase = true)
            ) {
                return true
            }
            cur = cur.cause
            depth++
        }
        return false
    }

    fun isLocalSource(rawUrl: String): Boolean {
        return rawUrl.startsWith("/") || rawUrl.startsWith("file:", ignoreCase = true)
    }

    fun normalizePlaybackUri(rawUrl: String): Uri {
        val trimmed = rawUrl.trim()
        return when {
            trimmed.startsWith("/") -> Uri.fromFile(File(trimmed))
            trimmed.startsWith("file://", ignoreCase = true) -> {
                val path = runCatching { Uri.parse(trimmed).path }.getOrNull()
                if (!path.isNullOrBlank()) {
                    Uri.fromFile(File(path))
                } else {
                    Uri.parse(trimmed)
                }
            }
            else -> Uri.parse(trimmed)
        }
    }

    fun openExternalPlayer(
        context: Context,
        source: StreamSource,
        title: String
    ): Boolean {
        val raw = source.url.trim()
        val mime = if (raw.endsWith(".m4a", true) || raw.endsWith(".mp3", true) || raw.endsWith(".opus", true)) {
            "audio/*"
        } else {
            "video/*"
        }
        val uri: Uri = if (isLocalSource(raw)) {
            val file = if (raw.startsWith("file://", true)) {
                File(normalizePlaybackUri(raw).path ?: raw.removePrefix("file://"))
            } else {
                File(raw)
            }
            runCatching {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }.getOrElse {
                normalizePlaybackUri(raw)
            }
        } else {
            Uri.parse(raw)
        }

        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra("title", title)
        }
        return runCatching {
            val chooser = Intent.createChooser(intent, "Open in External Player").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrElse {
            Toast.makeText(context, "No external video player app found", Toast.LENGTH_SHORT).show()
            false
        }
    }
}
