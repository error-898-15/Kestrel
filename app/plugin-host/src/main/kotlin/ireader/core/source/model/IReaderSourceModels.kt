@file:Suppress("unused")
package ireader.core.source.model

import kotlinx.serialization.Serializable

abstract class Listing(val name: String)

@Serializable
data class MangaInfo(
    val key: String,
    val title: String,
    val artist: String = "",
    val author: String = "",
    val description: String = "",
    val genres: List<String> = emptyList(),
    val status: Long = UNKNOWN,
    val cover: String = ""
) {
    companion object {
        const val UNKNOWN = 0L
        const val ONGOING = 1L
        const val COMPLETED = 2L
        const val LICENSED = 3L
        const val PUBLISHING_FINISHED = 4L
        const val CANCELLED = 5L
        const val ON_HIATUS = 6L

        fun parseStatus(statusText: String): Long = when (statusText.trim().lowercase()) {
            "ongoing", "publishing", "serializing" -> ONGOING
            "completed", "complete", "finished" -> COMPLETED
            "licensed" -> LICENSED
            "cancelled", "canceled", "dropped" -> CANCELLED
            "hiatus", "on hiatus", "on hold" -> ON_HIATUS
            else -> UNKNOWN
        }
    }

    fun isOngoing(): Boolean = status == ONGOING
    fun isCompleted(): Boolean = status == COMPLETED || status == PUBLISHING_FINISHED
    fun isValid(): Boolean = key.isNotBlank() && title.isNotBlank()
    fun getCleanDescription(): String = description.replace(Regex("\\s+"), " ").trim()
}

@Serializable
data class MangasPageInfo(
    val mangas: List<MangaInfo>,
    val hasNextPage: Boolean
) {
    companion object {
        fun empty(): MangasPageInfo = MangasPageInfo(emptyList(), false)
        fun lastPage(mangas: List<MangaInfo>): MangasPageInfo = MangasPageInfo(mangas, false)
    }

    fun isEmpty(): Boolean = mangas.isEmpty()
    fun isNotEmpty(): Boolean = mangas.isNotEmpty()
    fun size(): Int = mangas.size
}

@Serializable
data class ChapterInfo(
    var key: String,
    var name: String,
    var dateUpload: Long = 0,
    var number: Float = -1f,
    var scanlator: String = "",
    var type: Long = NOVEL
) {
    companion object {
        const val MIX = 0L
        const val NOVEL = 1L
        const val MUSIC = 2L
        const val MANGA = 3L
        const val MOVIE = 4L

        fun extractChapterNumber(name: String): Float {
            val patterns = listOf(
                Regex("(?:chapter|ch\\.?|episode|ep\\.?)\\s*(\\d+(?:\\.\\d+)?)", RegexOption.IGNORE_CASE),
                Regex("^(\\d+(?:\\.\\d+)?)(?:\\s*[-:.]|\\s+)")
            )
            for (p in patterns) {
                val m = p.find(name)
                if (m != null) return m.groupValues[1].toFloatOrNull() ?: -1f
            }
            return -1f
        }
    }

    fun hasValidNumber(): Boolean = number >= 0f
    fun isNovel(): Boolean = type == NOVEL
    fun isValid(): Boolean = key.isNotBlank() && name.isNotBlank()
}

@Serializable
data class ChaptersPageInfo(
    val chapters: List<ChapterInfo>,
    val currentPage: Int = 1,
    val totalPages: Int = 1,
    val hasNextPage: Boolean = false
) {
    companion object {
        fun singlePage(chapters: List<ChapterInfo>): ChaptersPageInfo =
            ChaptersPageInfo(chapters = chapters, currentPage = 1, totalPages = 1, hasNextPage = false)
    }
}

@Serializable
data class RecommendationInfo(
    val key: String,
    val title: String,
    val cover: String = ""
)

@Serializable
sealed class Page

@Serializable
data class PageUrl(val url: String) : Page()

@Serializable
sealed class PageComplete : Page()

@Serializable
data class ImageUrl(val url: String) : PageComplete()

@Serializable
data class ImageBase64(val data: String) : PageComplete()

@Serializable
data class Text(val text: String) : PageComplete()

@Serializable
data class MovieUrl(val url: String) : PageComplete()

@Serializable
data class Subtitle(
    val url: String,
    val language: String? = null,
    val name: String? = null
) : PageComplete()

sealed class Filter<V>(val name: String, val initialValue: V) {
    var value: V = initialValue

    open fun isDefaultValue(): Boolean = initialValue == value
    fun reset() { value = initialValue }
    open fun isValid(): Boolean = true

    class Note(name: String) : Filter<Unit>(name, Unit)
    open class Text(name: String, value: String = "") : Filter<String>(name, value)
    open class Check(
        name: String,
        val allowsExclusion: Boolean = false,
        value: Boolean? = null
    ) : Filter<Boolean?>(name, value)
    open class Select(
        name: String,
        val options: Array<String>,
        value: Int = 0
    ) : Filter<Int>(name, value) {
        fun getSelectedOption(): String? = options.getOrNull(value)
    }
    open class Group(name: String, val filters: List<Filter<*>>) : Filter<Unit>(name, Unit)
    open class Sort(
        name: String,
        val options: Array<String>,
        value: Selection? = null
    ) : Filter<Sort.Selection?>(name, value) {
        data class Selection(val index: Int, val ascending: Boolean)
    }

    class Title(name: String = "Title") : Text(name)
    class Author(name: String = "Author") : Text(name)
    class Artist(name: String = "Artist") : Text(name)
    class Genre(name: String, allowsExclusion: Boolean = false) : Check(name, allowsExclusion)
}

typealias FilterList = List<Filter<*>>

sealed class Command<V>(val name: String, val initialValue: V) {
    var value: V = initialValue
    open fun isDefaultValue(): Boolean = value == initialValue
    fun reset() { value = initialValue }
    open fun getValueDescription(): String = value.toString()

    open class Fetchers(open val url: String = "", open val html: String = "") : Command<String>(url, html)

    sealed class Detail {
        open class Fetch(override val url: String = "", override val html: String = "") : Fetchers(url, html)
    }

    sealed class Chapter {
        open class Fetch(override val url: String = "", override val html: String = "") : Fetchers(url, html)
    }

    sealed class Content {
        open class Fetch(override val url: String = "", override val html: String = "") : Fetchers(url, html)
    }

    sealed class Explore {
        open class Fetch(override val url: String = "", override val html: String = "") : Fetchers(url, html)
    }
}

typealias CommandList = List<Command<*>>
