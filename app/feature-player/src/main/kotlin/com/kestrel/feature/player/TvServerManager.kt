// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player

import android.net.Uri
import android.os.SystemClock
import com.kestrel.domain.model.StreamFormat
import com.kestrel.domain.model.StreamSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

enum class TvServerAction {
    KEEP_PLAYING,
    ENGAGE_SMOOTHNESS_GUARD,
    SWITCH_SERVER
}

@Singleton
class TvServerManager @Inject constructor(
    private val baseOkHttpClient: OkHttpClient
) {
    private data class ServerHealthRecord(
        var smoothnessScore: Int = 78,
        var lastTtffMs: Long = -1L,
        var fatalErrors: Int = 0,
        var lowFpsEvents: Int = 0,
        var quarantinedUntilMs: Long = 0L,
        val recentStallTimestampsMs: ArrayDeque<Long> = ArrayDeque()
    )

    val streamingOkHttpClient: OkHttpClient by lazy {
        val streamDispatcher = Dispatcher().apply {
            maxRequests = 48
            maxRequestsPerHost = 12
        }
        baseOkHttpClient.newBuilder()
            .dispatcher(streamDispatcher)
            .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
            .connectTimeout(18, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val sourceRecords = ConcurrentHashMap<String, ServerHealthRecord>()
    private val hostRecords = ConcurrentHashMap<String, ServerHealthRecord>()
    private val startTimestampsMs = ConcurrentHashMap<String, Long>()
    private val smoothnessGuardedIds = ConcurrentHashMap.newKeySet<String>()

    fun recordPlaybackStart(source: StreamSource) {
        startTimestampsMs[source.id] = SystemClock.elapsedRealtime()
        smoothnessGuardedIds.remove(source.id)
    }

    fun recordFirstFrameRendered(source: StreamSource) {
        val started = startTimestampsMs.remove(source.id) ?: return
        val ttffMs = (SystemClock.elapsedRealtime() - started).coerceAtLeast(1L)
        updateSourceRecord(source) { rec ->
            rec.lastTtffMs = ttffMs
            rec.fatalErrors = 0
            rec.lowFpsEvents = 0
            rec.quarantinedUntilMs = 0L
            rec.recentStallTimestampsMs.clear()
            val bonus = when {
                ttffMs < 2_000L -> 14
                ttffMs < 4_500L -> 8
                ttffMs > 10_000L -> -4
                else -> 4
            }
            rec.smoothnessScore = (rec.smoothnessScore + bonus).coerceIn(15, 100)
        }
        updateHostRecord(source) { rec ->
            rec.lastTtffMs = ttffMs
            rec.smoothnessScore = (rec.smoothnessScore + 6).coerceIn(20, 100)
        }
    }

    fun recordMidPlaybackRebuffer(source: StreamSource): TvServerAction {
        val now = SystemClock.elapsedRealtime()
        var stallCount = 0
        updateSourceRecord(source) { rec ->
            pruneOldStalls(rec, now)
            rec.recentStallTimestampsMs.addLast(now)
            stallCount = rec.recentStallTimestampsMs.size
            rec.smoothnessScore = (rec.smoothnessScore - 6).coerceIn(10, 100)
        }

        val isAdaptive = source.format == StreamFormat.HLS || source.format == StreamFormat.DASH
        return when {
            isAdaptive && stallCount == 3 && smoothnessGuardedIds.add(source.id) -> {
                TvServerAction.ENGAGE_SMOOTHNESS_GUARD
            }
            stallCount >= 5 -> {
                quarantineSourceOnly(source, STALL_QUARANTINE_MS)
                TvServerAction.SWITCH_SERVER
            }
            else -> TvServerAction.KEEP_PLAYING
        }
    }

    fun recordStallTimeout(source: StreamSource, hasReachedReady: Boolean): TvServerAction {
        val isAdaptive = source.format == StreamFormat.HLS || source.format == StreamFormat.DASH
        if (hasReachedReady && isAdaptive && smoothnessGuardedIds.add(source.id)) {
            updateSourceRecord(source) { rec ->
                rec.smoothnessScore = (rec.smoothnessScore - 12).coerceIn(10, 100)
            }
            return TvServerAction.ENGAGE_SMOOTHNESS_GUARD
        }
        quarantineSourceOnly(source, if (hasReachedReady) STALL_QUARANTINE_MS else FATAL_QUARANTINE_MS)
        return TvServerAction.SWITCH_SERVER
    }

    fun recordLowFpsSustained(source: StreamSource, effectiveFps: Float): TvServerAction {
        var events = 0
        updateSourceRecord(source) { rec ->
            rec.lowFpsEvents += 1
            events = rec.lowFpsEvents
            val penalty = if (effectiveFps < 30f) 14 else 8
            rec.smoothnessScore = (rec.smoothnessScore - penalty).coerceIn(10, 100)
        }

        val isAdaptive = source.format == StreamFormat.HLS || source.format == StreamFormat.DASH
        return when {
            isAdaptive && smoothnessGuardedIds.add(source.id) -> TvServerAction.ENGAGE_SMOOTHNESS_GUARD
            events >= 3 -> {
                quarantineSourceOnly(source, STALL_QUARANTINE_MS)
                TvServerAction.SWITCH_SERVER
            }
            else -> TvServerAction.ENGAGE_SMOOTHNESS_GUARD
        }
    }

    fun recordFatalError(source: StreamSource) {
        updateSourceRecord(source) { rec ->
            rec.fatalErrors += 1
            rec.smoothnessScore = (rec.smoothnessScore - 28).coerceIn(0, 100)
            rec.quarantinedUntilMs = SystemClock.elapsedRealtime() + FATAL_QUARANTINE_MS
        }
        // Only apply a mild score penalty to the host so sibling mirrors on the same CDN remain selectable.
        updateHostRecord(source) { rec ->
            rec.smoothnessScore = (rec.smoothnessScore - 6).coerceIn(15, 100)
        }
    }

    fun clearSourceQuarantine(source: StreamSource) {
        sourceRecords[source.id]?.let { rec ->
            synchronized(rec) {
                rec.quarantinedUntilMs = 0L
                rec.recentStallTimestampsMs.clear()
                rec.lowFpsEvents = 0
                rec.fatalErrors = 0
            }
        }
        smoothnessGuardedIds.remove(source.id)
    }

    fun clearAllQuarantines() {
        sourceRecords.values.forEach { rec ->
            synchronized(rec) {
                rec.quarantinedUntilMs = 0L
                rec.recentStallTimestampsMs.clear()
                rec.lowFpsEvents = 0
            }
        }
        smoothnessGuardedIds.clear()
    }

    fun rankSources(sources: List<StreamSource>): List<StreamSource> {
        if (sources.size <= 1) return sources
        val now = SystemClock.elapsedRealtime()
        return sources.sortedByDescending { scoreSource(it, now) }
    }

    fun pickBestBackupSource(
        currentSource: StreamSource,
        allSources: List<StreamSource>,
        excludedIds: Set<String>
    ): StreamSource? {
        val candidates = allSources.filter { it.id != currentSource.id && it.id !in excludedIds }
        if (candidates.isEmpty()) return null
        val now = SystemClock.elapsedRealtime()
        val currentHost = extractHost(currentSource.url)
        return candidates.maxByOrNull { candidate ->
            var score = scoreSource(candidate, now)
            val candHost = extractHost(candidate.url)
            if (currentHost.isNotEmpty() && candHost.isNotEmpty() && candHost != currentHost) {
                score += 18
            }
            score
        }
    }

    fun prewarmBackupServers(
        sources: List<StreamSource>,
        currentSourceId: String,
        scope: CoroutineScope
    ) {
        val hosts = sources
            .asSequence()
            .filter { it.id != currentSourceId }
            .map { extractHost(it.url) }
            .filter { it.isNotBlank() }
            .distinct()
            .take(4)
            .toList()
        if (hosts.isEmpty()) return

        scope.launch(Dispatchers.IO) {
            val dns = streamingOkHttpClient.dns
            hosts.forEach { host ->
                runCatching { dns.lookup(host) }
            }
        }
    }

    private fun scoreSource(source: StreamSource, nowMs: Long): Int {
        val srcRec = sourceRecords[source.id]
        val hostRec = hostRecords[extractHost(source.url)]

        val srcQuarantined = (srcRec?.quarantinedUntilMs ?: 0L) > nowMs
        var score = 0
        if (!srcQuarantined) score += 500

        val baseHealth = ((srcRec?.smoothnessScore ?: 78) * 2 + (hostRec?.smoothnessScore ?: 78)) / 3
        score += baseHealth

        score += when (source.format) {
            StreamFormat.HLS -> 24
            StreamFormat.DASH -> 22
            StreamFormat.MP4 -> 14
            StreamFormat.OTHER -> 6
            StreamFormat.WEB_EMBED -> 2
        }

        val ttff = srcRec?.lastTtffMs ?: hostRec?.lastTtffMs ?: -1L
        if (ttff in 1L..3_000L) score += 18
        score += (source.qualityScore / 120).coerceIn(0, 12)
        return score
    }

    private fun quarantineSourceOnly(source: StreamSource, durationMs: Long) {
        val until = SystemClock.elapsedRealtime() + durationMs
        updateSourceRecord(source) { rec ->
            rec.quarantinedUntilMs = maxOf(rec.quarantinedUntilMs, until)
            rec.smoothnessScore = (rec.smoothnessScore - 18).coerceIn(0, 100)
        }
    }

    private inline fun updateSourceRecord(
        source: StreamSource,
        block: (ServerHealthRecord) -> Unit
    ) {
        val srcRec = sourceRecords.getOrPut(source.id) { ServerHealthRecord() }
        synchronized(srcRec) { block(srcRec) }
    }

    private inline fun updateHostRecord(
        source: StreamSource,
        block: (ServerHealthRecord) -> Unit
    ) {
        val host = extractHost(source.url)
        if (host.isNotEmpty()) {
            val hostRec = hostRecords.getOrPut(host) { ServerHealthRecord() }
            synchronized(hostRec) { block(hostRec) }
        }
    }

    private fun pruneOldStalls(rec: ServerHealthRecord, nowMs: Long) {
        while (rec.recentStallTimestampsMs.isNotEmpty() &&
            nowMs - rec.recentStallTimestampsMs.first() > STALL_WINDOW_MS
        ) {
            rec.recentStallTimestampsMs.removeFirst()
        }
    }

    private fun extractHost(url: String): String =
        runCatching { Uri.parse(url).host.orEmpty().lowercase(Locale.US) }.getOrDefault("")

    companion object {
        private const val STALL_WINDOW_MS = 60_000L
        private const val STALL_QUARANTINE_MS = 45_000L
        private const val FATAL_QUARANTINE_MS = 90_000L
    }
}

