// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.perf

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Process
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * PERF: keeps third-party / background work from fighting with the UI for the CPU.
 *
 * Provider plugins (CloudStream .cs3, Aniyomi, Nuvio ...) start their own coroutines on
 * Dispatchers.IO / Dispatchers.Default and their own thread pools. Those threads run at the SAME
 * priority as the UI thread, so while a provider scrapes and parses its catalog the CPU is shared
 * 50/50 with scrolling and the list stutters / freezes.
 *
 * Kestrel's own pools already run at a lower priority. This guard lowers the rest: every few
 * hundred milliseconds (only while the app is on screen) it finds new worker threads by name and
 * moves them to nice 9 (still on the big cores when the CPU is free, but the UI / render thread
 * always wins when it is busy). Threads that must stay fast (poster downloads) register themselves
 * with [protectCurrentThread].
 */
object BackgroundThreadPriority {

    /** Same value Kestrel's own IO pool uses (THREAD_PRIORITY_BACKGROUND + MORE_FAVORABLE). */
    const val BACKGROUND_NICE = 9

    private const val SWEEP_INTERVAL_MS = 1_200L

    /** Linux thread names are cut to 15 characters, so these are prefixes. */
    private val lowerPrefixes = listOf(
        "DefaultDispatch", // Dispatchers.IO / Dispatchers.Default workers (DefaultDispatcher-worker-N)
        "Rx",              // RxJava schedulers used by Aniyomi extensions
        "pool-"            // plain Executors.* pools created by plugins
    )

    private val installed = AtomicBoolean(false)
    private val startedActivities = AtomicInteger(0)
    private val protectedTids: MutableSet<Int> = ConcurrentHashMap.newKeySet()

    /** Call from the thread (e.g. in a ThreadFactory runnable) that must keep normal priority. */
    fun protectCurrentThread() {
        protectedTids.add(Process.myTid())
    }

    /** Lowers the calling thread (Kestrel's own pools use this when a thread starts). */
    fun lowerCurrentThread() {
        runCatching { Process.setThreadPriority(BACKGROUND_NICE) }
    }

    fun install(application: Application) {
        if (!installed.compareAndSet(false, true)) return

        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                startedActivities.incrementAndGet()
            }

            override fun onActivityStopped(activity: Activity) {
                startedActivities.updateAndGet { if (it > 0) it - 1 else 0 }
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })

        Thread(
            {
                lowerCurrentThread()
                val handled = HashSet<Int>()
                while (true) {
                    if (startedActivities.get() > 0) {
                        runCatching { sweep(handled) }
                    }
                    try {
                        Thread.sleep(SWEEP_INTERVAL_MS)
                    } catch (_: InterruptedException) {
                        break
                    }
                }
            },
            "kestrel-prio-guard"
        ).apply { isDaemon = true }.start()
    }

    private fun sweep(handled: MutableSet<Int>) {
        val taskDir = File("/proc/self/task")
        val names = taskDir.list() ?: return
        val alive = HashSet<Int>(names.size * 2)
        for (name in names) {
            val tid = name.toIntOrNull() ?: continue
            alive.add(tid)
            if (tid in handled || tid in protectedTids) continue
            val comm = runCatching { File(taskDir, "$name/comm").readText().trim() }.getOrNull() ?: continue
            handled.add(tid)
            if (lowerPrefixes.any { comm.startsWith(it) }) {
                runCatching { Process.setThreadPriority(tid, BACKGROUND_NICE) }
            }
        }
        // Thread ids are reused by the OS: forget threads that no longer exist.
        handled.retainAll(alive)
        protectedTids.retainAll(alive)
    }
}
