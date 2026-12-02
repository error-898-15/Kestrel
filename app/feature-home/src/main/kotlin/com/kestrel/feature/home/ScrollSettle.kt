// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.home

import android.os.SystemClock
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

private const val SCROLL_IDLE_MS = 220L
private const val SCROLL_POLL_MS = 90L

/**
 * Knows whether the user is scrolling RIGHT NOW, vertically (the page) or horizontally (a poster
 * row, including a fling that is still running). Put [connection] on the page's LazyColumn with
 * Modifier.nestedScroll: scroll events of the rows inside it bubble up to it as well.
 */
@Stable
class ScrollActivityGate {
    @Volatile
    private var lastScrollAt = 0L

    fun isBusy(): Boolean = SystemClock.uptimeMillis() - lastScrollAt < SCROLL_IDLE_MS

    private fun mark() {
        lastScrollAt = SystemClock.uptimeMillis()
    }

    val connection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            mark()
            return Offset.Zero
        }

        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource
        ): Offset {
            mark()
            return Offset.Zero
        }
    }
}

/**
 * PERF: returns [value], but a NEW value is only handed to the UI once scrolling has stopped.
 *
 * Providers answer one by one, so new catalog rows / feed pages keep arriving while the user is
 * already swiping through the page. Every arrival changes the lazy list (new items, new keys,
 * re-measure, new image requests) in the middle of a fling, which is exactly what made the screen
 * stutter and "stick". Updates are simply held back for a moment and applied the instant the
 * finger / fling stops, so scrolling always gets the full frame budget.
 */
@Composable
fun <T> rememberSettledValue(
    value: T,
    gate: ScrollActivityGate,
    listState: LazyListState
): T {
    var shown by remember { mutableStateOf(value) }
    val latest = rememberUpdatedState(value)
    LaunchedEffect(gate, listState) {
        snapshotFlow { latest.value }.collectLatest { next ->
            while (listState.isScrollInProgress || gate.isBusy()) {
                delay(SCROLL_POLL_MS)
            }
            shown = next
        }
    }
    return shown
}
