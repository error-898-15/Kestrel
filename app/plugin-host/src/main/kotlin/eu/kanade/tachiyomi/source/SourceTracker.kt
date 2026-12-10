@file:Suppress("unused")

package eu.kanade.tachiyomi.source

import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

/**
 * Optional interface a [Source] can implement to react to user reading/library events.
 * Provided for full binary compatibility with Tsundoku / NovelSourcery extensions-lib 1.6+.
 */
interface SourceTracker {
    val supportsChapterTracking: Boolean
        get() = true

    val supportsFavoritesTracking: Boolean
        get() = false

    suspend fun onChaptersRead(
        manga: SManga,
        changedChapters: List<SChapter>,
        allChapters: List<SChapter>,
        categories: List<String>,
    ) = Unit

    suspend fun onChaptersUnread(
        manga: SManga,
        changedChapters: List<SChapter>,
        allChapters: List<SChapter>,
        categories: List<String>,
    ) = Unit

    suspend fun onFavorited(
        manga: SManga,
        categories: List<String>,
    ) = Unit

    suspend fun onUnfavorited(
        manga: SManga,
        categories: List<String>,
    ) = Unit
}

fun Source.isSourceTracker(): Boolean =
    this::class.java.allInterfaceNames().contains("eu.kanade.tachiyomi.source.SourceTracker")

fun Source.sourceTrackerBoolean(propertyName: String, default: Boolean): Boolean {
    return try {
        val getter = "get" + propertyName.replaceFirstChar { it.uppercase() }
        val method = runCatching { this::class.java.getMethod(getter) }.getOrNull()
            ?: runCatching { this::class.java.getMethod(propertyName) }.getOrNull()
            ?: return default
        method.invoke(this) as? Boolean ?: default
    } catch (_: Exception) {
        default
    }
}

@Suppress("UNCHECKED_CAST")
suspend fun Source.invokeSourceTrackerCallback(
    method: SourceTrackerMethod,
    manga: SManga,
    changedChapters: List<SChapter>,
    allChapters: List<SChapter>,
    categories: List<String>,
) {
    suspendCoroutine<Unit> { continuation ->
        try {
            val cls = this::class.java
            val reflectMethod = when (method) {
                SourceTrackerMethod.ON_CHAPTERS_READ,
                SourceTrackerMethod.ON_CHAPTERS_UNREAD,
                -> cls.getMethod(
                    method.methodName,
                    SManga::class.java,
                    List::class.java,
                    List::class.java,
                    List::class.java,
                    Continuation::class.java,
                )
                SourceTrackerMethod.ON_FAVORITED,
                SourceTrackerMethod.ON_UNFAVORITED,
                -> cls.getMethod(
                    method.methodName,
                    SManga::class.java,
                    List::class.java,
                    Continuation::class.java,
                )
            }
            val callback = object : Continuation<Any?> {
                override val context = continuation.context
                override fun resumeWith(result: Result<Any?>) {
                    result.fold(
                        onSuccess = { continuation.resume(Unit) },
                        onFailure = { continuation.resumeWithException(it) },
                    )
                }
            }
            val args: Array<Any?> = when (method) {
                SourceTrackerMethod.ON_CHAPTERS_READ,
                SourceTrackerMethod.ON_CHAPTERS_UNREAD,
                -> arrayOf(manga, changedChapters, allChapters, categories, callback)
                SourceTrackerMethod.ON_FAVORITED,
                SourceTrackerMethod.ON_UNFAVORITED,
                -> arrayOf(manga, categories, callback)
            }
            val result = reflectMethod.invoke(this, *args)
            if (result != kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED) {
                continuation.resume(Unit)
            }
        } catch (e: Exception) {
            continuation.resumeWithException(e)
        }
    }
}

enum class SourceTrackerMethod(val methodName: String) {
    ON_CHAPTERS_READ("onChaptersRead"),
    ON_CHAPTERS_UNREAD("onChaptersUnread"),
    ON_FAVORITED("onFavorited"),
    ON_UNFAVORITED("onUnfavorited"),
}

private fun Class<*>.allInterfaceNames(): List<String> {
    val result = mutableListOf<String>()
    var current: Class<*>? = this
    while (current != null) {
        current.interfaces.forEach { collectInterfaces(it, result) }
        current = current.superclass
    }
    return result
}

private fun collectInterfaces(iface: Class<*>, out: MutableList<String>) {
    out += iface.name
    iface.interfaces.forEach { collectInterfaces(it, out) }
}
