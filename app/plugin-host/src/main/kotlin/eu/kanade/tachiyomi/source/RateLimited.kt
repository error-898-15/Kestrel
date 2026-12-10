@file:Suppress("unused")

package eu.kanade.tachiyomi.source

/**
 * Optional rate-limiting contract implemented by Tsundoku / NovelSourcery extensions-lib 1.6+.
 */
interface RateLimited {
    val minimumDelayMillis: Long

    val recommendedDelayMillis: Long
        get() = minimumDelayMillis

    val recommendedPermits: Int
        get() = 1
}
