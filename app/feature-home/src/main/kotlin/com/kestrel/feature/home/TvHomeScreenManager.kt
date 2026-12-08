// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.home

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.kestrel.core.designsystem.KestrelImageLoading
import com.kestrel.core.designsystem.TvDisplayPerformanceController
import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.LibraryEntry
import com.kestrel.domain.model.MediaSummary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Stable
class TvHomeScreenManager(
    context: Context,
    private val scope: CoroutineScope,
    private val onRequestHeroDetails: () -> ((MediaSummary) -> Unit)
) {
    private val appContext = context.applicationContext
    private val lowRamTv = TvDisplayPerformanceController.isLowRamTv(appContext)

    var focusedMedia by mutableStateOf<MediaSummary?>(null)
        private set

    var settledHeroMedia by mutableStateOf<MediaSummary?>(null)
        private set

    var focusedRemainingMs by mutableStateOf<Long?>(null)
        private set

    internal var focusedServiceBrand by mutableStateOf<TvServiceBrand?>(null)
        private set

    var userLockedHero by mutableStateOf(false)
        private set

    var spotlightIndex by mutableIntStateOf(0)
        private set

    var isRapidScrolling by mutableStateOf(false)
        private set

    private var lastFocusUptimeMs = 0L
    private var lastRowId: String? = null
    private var lastRowIndex = -1
    private var heroSettleJob: Job? = null
    private var rapidScrollResetJob: Job? = null
    private var prefetchJob: Job? = null

    fun onMediaFocused(
        item: MediaSummary,
        remainingMs: Long? = null,
        rowId: String? = null,
        rowItems: List<MediaSummary>? = null,
        itemIndex: Int = -1,
        isLandscape: Boolean = false
    ) {
        val now = SystemClock.uptimeMillis()
        val deltaMs = now - lastFocusUptimeMs
        lastFocusUptimeMs = now

        val sameItem = focusedMedia?.id == item.id &&
            focusedMedia?.providerId == item.providerId &&
            focusedServiceBrand == null
        if (sameItem && focusedRemainingMs == remainingMs) {
            return
        }

        val rapid = deltaMs in 1L until RAPID_SCROLL_THRESHOLD_MS
        userLockedHero = true
        focusedServiceBrand = null
        focusedMedia = item
        focusedRemainingMs = remainingMs

        val direction = if (rowId != null && rowId == lastRowId && lastRowIndex >= 0 && itemIndex >= 0) {
            if (itemIndex >= lastRowIndex) 1 else -1
        } else {
            1
        }
        lastRowId = rowId
        lastRowIndex = itemIndex

        if (rapid) {
            isRapidScrolling = true
            rapidScrollResetJob?.cancel()
            rapidScrollResetJob = scope.launch {
                delay(RAPID_SCROLL_COOLDOWN_MS)
                isRapidScrolling = false
            }
            heroSettleJob?.cancel()
            heroSettleJob = scope.launch {
                delay(HERO_RAPID_SETTLE_MS)
                settledHeroMedia = item
                onRequestHeroDetails().invoke(item)
                if (rowItems != null && itemIndex >= 0) {
                    scheduleDirectionalPrefetch(rowItems, itemIndex, direction, isLandscape)
                }
            }
        } else {
            isRapidScrolling = false
            rapidScrollResetJob?.cancel()
            // PERF: Debounce settledHeroMedia by 220ms so holding/tapping D-pad across TV catalog
            // rows never triggers full-screen hero backdrop decode storms mid-scroll.
            heroSettleJob?.cancel()
            heroSettleJob = scope.launch {
                delay(220L)
                settledHeroMedia = item
                if (rowItems != null && itemIndex >= 0) {
                    scheduleDirectionalPrefetch(rowItems, itemIndex, direction, isLandscape)
                }
                delay((HERO_SINGLE_TAP_ENRICH_MS - 220L).coerceAtLeast(180L))
                onRequestHeroDetails().invoke(item)
            }
        }
    }

    internal fun onServiceBrandFocused(brand: TvServiceBrand) {
        if (focusedServiceBrand?.filter == brand.filter) return
        heroSettleJob?.cancel()
        focusedServiceBrand = brand
    }

    fun resetForProviderSwitch() {
        heroSettleJob?.cancel()
        rapidScrollResetJob?.cancel()
        prefetchJob?.cancel()
        focusedMedia = null
        settledHeroMedia = null
        focusedRemainingMs = null
        focusedServiceBrand = null
        userLockedHero = false
        spotlightIndex = 0
        isRapidScrolling = false
        lastRowId = null
        lastRowIndex = -1
    }

    fun syncSpotlightSize(size: Int) {
        if (size > 0 && spotlightIndex >= size) {
            spotlightIndex = 0
        }
    }

    fun advanceSpotlight(size: Int) {
        if (size > 1) {
            spotlightIndex = (spotlightIndex + 1) % size
        }
    }

    fun stepSpotlight(delta: Int, size: Int) {
        if (size <= 1) return
        focusedMedia = null
        settledHeroMedia = null
        focusedRemainingMs = null
        focusedServiceBrand = null
        userLockedHero = false
        spotlightIndex = ((spotlightIndex + delta) % size + size) % size
    }

    fun selectSpotlight(index: Int, size: Int) {
        if (size <= 0) return
        focusedMedia = null
        settledHeroMedia = null
        focusedRemainingMs = null
        focusedServiceBrand = null
        userLockedHero = false
        spotlightIndex = index.coerceIn(0, size - 1)
    }

    fun resolveActiveHeroMedia(
        spotlightItems: List<MediaSummary>,
        defaultContinueEntry: LibraryEntry?,
        filteredRows: List<CatalogRow>
    ): MediaSummary? {
        val spotlightActive = spotlightItems.getOrNull(spotlightIndex)
        return settledHeroMedia
            ?: focusedMedia
            ?: spotlightActive
            ?: defaultContinueEntry?.toMediaSummary()
            ?: filteredRows.firstOrNull()?.items?.firstOrNull()
    }

    fun resolveEffectiveRemainingMs(
        activeHeroMedia: MediaSummary?,
        defaultContinueEntry: LibraryEntry?
    ): Long? {
        return when {
            focusedMedia != null -> focusedRemainingMs
            defaultContinueEntry != null &&
                activeHeroMedia?.id == defaultContinueEntry.mediaId &&
                activeHeroMedia.providerId == defaultContinueEntry.providerId ->
                defaultContinueEntry.remainingPlaybackMs()
            else -> null
        }
    }

    private fun scheduleDirectionalPrefetch(
        items: List<MediaSummary>,
        currentIndex: Int,
        direction: Int,
        isLandscape: Boolean
    ) {
        if (items.isEmpty()) return
        val prefetchCount = if (lowRamTv) 2 else 3
        val width = if (isLandscape) TV_LANDSCAPE_W else TV_POSTER_W
        val height = if (isLandscape) TV_LANDSCAPE_H else TV_POSTER_H

        prefetchJob?.cancel()
        prefetchJob = scope.launch {
            delay(PREFETCH_DELAY_MS)
            for (step in 1..prefetchCount) {
                val idx = currentIndex + (step * direction)
                val target = items.getOrNull(idx) ?: continue
                val url = if (isLandscape) {
                    target.backdropUrl?.takeIf { it.isNotBlank() } ?: target.posterUrl
                } else {
                    target.posterUrl
                }
                KestrelImageLoading.prefetchTvImage(
                    context = appContext,
                    url = url,
                    headers = target.posterHeaders,
                    width = width,
                    height = height
                )
            }
        }
    }

    fun dispose() {
        heroSettleJob?.cancel()
        rapidScrollResetJob?.cancel()
        prefetchJob?.cancel()
    }

    companion object {
        const val TV_POSTER_W = 240
        const val TV_POSTER_H = 360
        const val TV_LANDSCAPE_W = 384
        const val TV_LANDSCAPE_H = 216
        const val TV_HERO_BACKDROP_W = 960
        const val TV_HERO_BACKDROP_H = 540
        const val TV_HERO_LOGO_W = 520
        const val TV_HERO_LOGO_H = 180

        private const val RAPID_SCROLL_THRESHOLD_MS = 190L
        private const val RAPID_SCROLL_COOLDOWN_MS = 260L
        private const val HERO_RAPID_SETTLE_MS = 220L
        private const val HERO_SINGLE_TAP_ENRICH_MS = 130L
        private const val PREFETCH_DELAY_MS = 70L
    }
}

@Composable
fun rememberTvHomeScreenManager(
    onRequestHeroDetails: (MediaSummary) -> Unit
): TvHomeScreenManager {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latestRequest = rememberUpdatedState(onRequestHeroDetails)
    val manager = remember(context, scope) {
        TvHomeScreenManager(
            context = context,
            scope = scope,
            onRequestHeroDetails = { latestRequest.value }
        )
    }
    DisposableEffect(manager) {
        onDispose { manager.dispose() }
    }
    return manager
}
