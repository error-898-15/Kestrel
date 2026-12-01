// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager

/**
 * TV-only display refresh-rate, hardware-acceleration, sustained-performance, and RAM
 * capability controller. All mutating methods no-op immediately when [isTv] is false so
 * the Phone layout and runtime remain completely untouched.
 */
object TvDisplayPerformanceController {

    fun isLowRamTv(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return true
        if (am.isLowRamDevice) return true
        if (am.memoryClass <= 192) return true
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.totalMem <= 2_300_000_000L
    }

    fun tvMemoryClassMb(context: Context): Int {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        return am?.memoryClass ?: 128
    }

    fun applyTvHighRefreshRate(activity: Activity, isTv: Boolean) {
        if (!isTv) return
        val window = activity.window ?: return
        runCatching {
            window.addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)
            val display: Display? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                activity.display
            } else {
                @Suppress("DEPRECATION")
                activity.windowManager.defaultDisplay
            }
            if (display != null) {
                val activeMode = display.mode
                val supported = display.supportedModes
                val bestMode = supported
                    .filter {
                        it.physicalWidth == activeMode.physicalWidth &&
                            it.physicalHeight == activeMode.physicalHeight
                    }
                    .maxByOrNull { it.refreshRate }
                    ?: activeMode

                val lp = window.attributes
                var changed = false
                if (bestMode.refreshRate >= 50f && lp.preferredDisplayModeId != bestMode.modeId) {
                    lp.preferredDisplayModeId = bestMode.modeId
                    changed = true
                }
                if (bestMode.refreshRate >= 50f && lp.preferredRefreshRate != bestMode.refreshRate) {
                    lp.preferredRefreshRate = bestMode.refreshRate
                    changed = true
                }
                if (changed) {
                    window.attributes = lp
                }
            }
        }
    }

    /**
     * Enables/disables sustained performance mode and screen-on lock during TV video
     * playback without re-triggering a window display-mode reset while SurfaceView attaches.
     */
    fun setTvPlaybackPerformanceMode(activity: Activity?, active: Boolean, isTv: Boolean) {
        if (!isTv || activity == null) return
        val window = activity.window ?: return
        runCatching {
            if (active) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                val pm = activity.getSystemService(Context.POWER_SERVICE) as? PowerManager
                if (pm?.isSustainedPerformanceModeSupported == true) {
                    window.setSustainedPerformanceMode(true)
                }
            } else {
                val pm = activity.getSystemService(Context.POWER_SERVICE) as? PowerManager
                if (pm?.isSustainedPerformanceModeSupported == true) {
                    window.setSustainedPerformanceMode(false)
                }
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    fun tvDisplayResolution(context: Context): Pair<Int, Int> {
        return runCatching {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            if (wm != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val bounds = wm.currentWindowMetrics.bounds
                    val w = maxOf(bounds.width(), bounds.height())
                    val h = minOf(bounds.width(), bounds.height())
                    if (w >= 720 && h >= 480) return@runCatching w to h
                } else {
                    val dm = DisplayMetrics()
                    @Suppress("DEPRECATION")
                    wm.defaultDisplay?.getRealMetrics(dm)
                    val w = maxOf(dm.widthPixels, dm.heightPixels)
                    val h = minOf(dm.widthPixels, dm.heightPixels)
                    if (w >= 720 && h >= 480) return@runCatching w to h
                }
            }
            1920 to 1080
        }.getOrDefault(1920 to 1080)
    }
}
