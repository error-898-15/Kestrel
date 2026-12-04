// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.network

import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.Source
import okio.buffer

/**
 * Transparently fixes obfuscated/disguised HLS playlists and MPEG-TS video segments used by
 * modern anime & movie CDNs (e.g., MegaVid, MegaCloud, VidPlay, AniWaves, GogoAnime, HiAnime):
 *
 * 1. Disguised `#EXTM3U` playlists served with `.txt`/`.jpg`/`.png`/`.html`/extensionless URLs
 *    and misleading `text/plain` or `image/...` Content-Types -> rewritten to `application/vnd.apple.mpegurl`.
 * 2. Disguised MPEG-TS chunks served with fake `.jpg`/`.png`/`.html`/`.ico`/`.css`/`.js` extensions
 *    and/or fake leading PNG/GIF/JPEG/BMP header bytes prepended before the MPEG-TS `0x47` sync byte
 *    -> skips the exact fake header offset (verified by a strict 3-packet `0x47` sync triad at
 *    `offset`, `offset + 188`, `offset + 376`) and sets `Content-Type: video/mp2t`.
 *
 * Completely zero-overhead for normal JSON/HTML/MP4/video responses and never alters genuine images.
 */
object DisguisedHlsMediaInterceptor : Interceptor {

    private const val TS_SYNC_BYTE: Byte = 0x47
    private const val TS_PACKET_SIZE = 188
    private const val MAX_PREFIX_SCAN = 1024
    private const val PEEK_BYTES = 2048L

    private val HLS_MIME = "application/vnd.apple.mpegurl".toMediaType()
    private val TS_MIME = "video/mp2t".toMediaType()

    private val DISGUISED_EXT_HINT = Regex(
        """\.(jpg|jpeg|png|gif|webp|bmp|ico|html|htm|css|js|txt|woff|woff2|svg|bin|dat|ts|m4s)(\?|$)""",
        RegexOption.IGNORE_CASE
    )

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)

        if (!response.isSuccessful) return response
        val body = response.body ?: return response
        if (body.contentLength() == 0L) return response

        val rawContentType = response.header("Content-Type").orEmpty().lowercase()
        // Already standard video/audio/HLS/DASH -> pass straight through untouched
        if (rawContentType.startsWith("video/") ||
            rawContentType.startsWith("audio/") ||
            rawContentType.contains("mpegurl") ||
            rawContentType.contains("dash+xml") ||
            rawContentType.contains("application/json")
        ) {
            return response
        }

        val urlStr = request.url.toString()
        val mightBeDisguisedMedia =
            rawContentType.isBlank() ||
            rawContentType.startsWith("image/") ||
            rawContentType.startsWith("text/") ||
            rawContentType.contains("octet-stream") ||
            rawContentType.contains("javascript") ||
            DISGUISED_EXT_HINT.containsMatchIn(urlStr)

        if (!mightBeDisguisedMedia) return response

        return try {
            val source = body.source()
            // Request up to PEEK_BYTES without consuming the underlying stream
            source.request(PEEK_BYTES)
            val buffered = source.buffer
            val available = minOf(buffered.size, PEEK_BYTES).toInt()
            if (available < 7) return response

            val sample = buffered.clone().readByteArray(available.toLong())

            // Case 1: Disguised HLS playlist (#EXTM3U)
            if (startsWithExtM3u(sample)) {
                return response.newBuilder()
                    .header("Content-Type", "application/vnd.apple.mpegurl")
                    .body(source.asResponseBody(HLS_MIME, body.contentLength()))
                    .build()
            }

            // Case 2: Disguised MPEG-TS segment (pure or with prepended fake PNG/GIF/JPEG header)
            val tsOffset = findVerifiedTsSyncOffset(sample)
            if (tsOffset >= 0) {
                if (tsOffset > 0) {
                    source.skip(tsOffset.toLong())
                }
                val origLen = body.contentLength()
                val adjustedLen = if (origLen > tsOffset) origLen - tsOffset else -1L
                val builder = response.newBuilder()
                    .header("Content-Type", "video/mp2t")
                if (adjustedLen >= 0L) {
                    builder.header("Content-Length", adjustedLen.toString())
                } else {
                    builder.removeHeader("Content-Length")
                }
                val wrappedSource: BufferedSource = PassThroughSource(source).buffer()
                return builder
                    .body(wrappedSource.asResponseBody(TS_MIME, adjustedLen))
                    .build()
            }

            response
        } catch (e: Throwable) {
            response
        }
    }

    private fun startsWithExtM3u(bytes: ByteArray): Boolean {
        var i = 0
        // Skip optional UTF-8 BOM or leading whitespace
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            i = 3
        }
        while (i < bytes.size && (bytes[i] == 0x20.toByte() || bytes[i] == 0x09.toByte() || bytes[i] == 0x0A.toByte() || bytes[i] == 0x0D.toByte())) {
            i++
        }
        if (i + 7 > bytes.size) return false
        return bytes[i] == '#'.code.toByte() &&
            bytes[i + 1] == 'E'.code.toByte() &&
            bytes[i + 2] == 'X'.code.toByte() &&
            bytes[i + 3] == 'T'.code.toByte() &&
            bytes[i + 4] == 'M'.code.toByte() &&
            bytes[i + 5] == '3'.code.toByte() &&
            bytes[i + 6] == 'U'.code.toByte()
    }

    /**
     * Finds the byte offset of a genuine MPEG-TS stream by verifying 3 consecutive 188-byte sync
     * bytes (`0x47` at `off`, `off + 188`, `off + 376`). False positive rate on normal files is
     * < 1 in 16 million.
     */
    private fun findVerifiedTsSyncOffset(bytes: ByteArray): Int {
        val maxOff = minOf(MAX_PREFIX_SCAN, bytes.size - (TS_PACKET_SIZE * 2) - 1)
        if (maxOff < 0) return -1
        for (off in 0..maxOff) {
            if (bytes[off] == TS_SYNC_BYTE &&
                bytes[off + TS_PACKET_SIZE] == TS_SYNC_BYTE &&
                bytes[off + TS_PACKET_SIZE * 2] == TS_SYNC_BYTE
            ) {
                return off
            }
        }
        return -1
    }

    private class PassThroughSource(delegate: Source) : ForwardingSource(delegate) {
        override fun read(sink: Buffer, byteCount: Long): Long = super.read(sink, byteCount)
    }
}
