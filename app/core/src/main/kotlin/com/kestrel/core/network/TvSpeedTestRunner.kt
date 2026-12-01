// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.network

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

data class TvSpeedTestResult(
    val downloadMbps: Double,
    val latencyMs: Long,
    val bytesDownloaded: Long,
    val serverLabel: String
)

/**
 * Lightweight real-time network latency & download throughput probe used by
 * TV Advanced Settings -> Diagnostics -> "Run Speed Test".
 */
@Singleton
class TvSpeedTestRunner @Inject constructor(
    private val okHttpClient: OkHttpClient
) {
    suspend fun runSpeedTest(): Result<TvSpeedTestResult> = withContext(Dispatchers.IO) {
        runCatching {
            // 1. Measure HTTP ping latency
            val pingStart = SystemClock.elapsedRealtime()
            val pingReq = Request.Builder()
                .url("https://www.google.com/generate_204")
                .header("Cache-Control", "no-cache")
                .get()
                .build()
            okHttpClient.newCall(pingReq).execute().use { resp ->
                if (!resp.isSuccessful && resp.code != 204) {
                    error("Ping failed (HTTP ${resp.code})")
                }
            }
            val latencyMs = (SystemClock.elapsedRealtime() - pingStart).coerceAtLeast(1L)

            // 2. Measure download throughput (~4 MB payload from Cloudflare Speed CDN)
            val dlUrl = "https://speed.cloudflare.com/__down?bytes=4000000"
            val dlReq = Request.Builder()
                .url(dlUrl)
                .header("Cache-Control", "no-cache")
                .get()
                .build()
            val dlStart = SystemClock.elapsedRealtime()
            var totalBytes = 0L
            okHttpClient.newCall(dlReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("Download probe failed (HTTP ${resp.code})")
                }
                val stream = resp.body.byteStream()
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    totalBytes += read
                }
            }
            val elapsedMs = (SystemClock.elapsedRealtime() - dlStart).coerceAtLeast(1L)
            val bits = totalBytes.toDouble() * 8.0
            val seconds = elapsedMs.toDouble() / 1000.0
            val mbps = (bits / seconds) / 1_000_000.0

            TvSpeedTestResult(
                downloadMbps = mbps,
                latencyMs = latencyMs,
                bytesDownloaded = totalBytes,
                serverLabel = "Cloudflare Edge"
            )
        }
    }
}
