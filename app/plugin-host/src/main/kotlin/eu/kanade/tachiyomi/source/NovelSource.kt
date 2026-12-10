@file:Suppress("unused")

package eu.kanade.tachiyomi.source

/**
 * Legacy marker interface kept for binary compatibility with Tsundoku / NovelSourcery
 * novel extensions declaring `: HttpSource(), NovelSource`.
 */
interface NovelSource : Source {
    override val isNovelSource: Boolean get() = true
}

/**
 * Checks if this source is a novel source. Lives in its own top-level file so the JVM
 * class `eu.kanade.tachiyomi.source.NovelSourceKt` matches Tsundoku extension bytecode.
 */
fun Source.isNovelSource(): Boolean = isNovelSource || this is NovelSource
