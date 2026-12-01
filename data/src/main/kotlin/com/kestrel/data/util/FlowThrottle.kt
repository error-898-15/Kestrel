// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.util

import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/**
 * Emits the first value immediately, then at most one value per [periodMs] (always the latest one,
 * and the very last value is never dropped).
 *
 * PERF: Room re-emits a whole table on every row write. Installing plugins writes rows constantly,
 * so without this the 369-row plugin list was decoded and pushed through every ViewModel and
 * recomposed on the UI once per write.
 */
fun <T> Flow<T>.throttleLatest(periodMs: Long): Flow<T> {
    val upstream = this
    return channelFlow {
        val lastEmit = AtomicLong(0L)
        var pending: Job? = null
        val scope: ProducerScope<T> = this
        upstream.collect { value ->
            pending?.cancel()
            val wait = lastEmit.get() + periodMs - System.currentTimeMillis()
            if (wait <= 0L) {
                lastEmit.set(System.currentTimeMillis())
                scope.send(value)
            } else {
                pending = scope.launch {
                    delay(wait)
                    lastEmit.set(System.currentTimeMillis())
                    scope.send(value)
                }
            }
        }
    }
}
