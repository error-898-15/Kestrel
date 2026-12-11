@file:Suppress("unused")

package dev.brahmkshatriya.echo.common.models

import dev.brahmkshatriya.echo.common.helpers.PagedData
import java.io.InputStream
import java.io.Serializable

data class NetworkRequest(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val method: String = "GET",
    val body: String? = null
) : Serializable {
    companion object {
        fun String.toGetRequest(headers: Map<String, String> = emptyMap()): NetworkRequest =
            NetworkRequest(url = this, headers = headers)
    }
}

sealed class ImageHolder : Serializable {
    open val crop: Boolean = false

    data class UrlRequestImageHolder(
        val request: NetworkRequest,
        override val crop: Boolean = false
    ) : ImageHolder()

    data class ResourceImageHolder(
        val resId: Int,
        override val crop: Boolean = false
    ) : ImageHolder()

    companion object {
        fun String.toImageHolder(
            headers: Map<String, String> = emptyMap(),
            crop: Boolean = false
        ): UrlRequestImageHolder = UrlRequestImageHolder(NetworkRequest(this, headers), crop)

        fun NetworkRequest.toImageHolder(crop: Boolean = false): UrlRequestImageHolder =
            UrlRequestImageHolder(this, crop)
    }
}

data class Date(
    val year: Int,
    val month: Int? = null,
    val day: Int? = null
) : Serializable

data class Tab(
    val id: String,
    val title: String,
    val extras: Map<String, String> = emptyMap()
) : Serializable

sealed class EchoMediaItem : Serializable {
    abstract val id: String
    abstract val title: String
    abstract val cover: ImageHolder?
    abstract val subtitle: String?
    abstract val extras: Map<String, String>
}

data class Artist(
    override val id: String,
    val name: String,
    override val cover: ImageHolder? = null,
    val bio: String? = null,
    val background: ImageHolder? = null,
    val followers: Long? = null,
    override val subtitle: String? = null,
    override val extras: Map<String, String> = emptyMap()
) : EchoMediaItem() {
    override val title: String get() = name
}

data class Album(
    override val id: String,
    override val title: String,
    override val cover: ImageHolder? = null,
    val artists: List<Artist> = emptyList(),
    val trackCount: Long? = null,
    val duration: Long? = null,
    val releaseDate: Date? = null,
    val publisher: String? = null,
    val isExplicit: Boolean = false,
    override val subtitle: String? = null,
    val description: String? = null,
    override val extras: Map<String, String> = emptyMap()
) : EchoMediaItem()

data class Playlist(
    override val id: String,
    override val title: String,
    val isEditable: Boolean = false,
    override val cover: ImageHolder? = null,
    val authors: List<Artist> = emptyList(),
    val trackCount: Long? = null,
    val duration: Long? = null,
    val creationDate: Date? = null,
    override val subtitle: String? = null,
    val description: String? = null,
    override val extras: Map<String, String> = emptyMap()
) : EchoMediaItem()

data class Radio(
    override val id: String,
    override val title: String,
    override val cover: ImageHolder? = null,
    override val subtitle: String? = null,
    override val extras: Map<String, String> = emptyMap()
) : EchoMediaItem()

data class Streamable(
    val id: String,
    val quality: Int = 0,
    val type: MediaType = MediaType.Server,
    val title: String? = null,
    val extras: Map<String, String> = emptyMap()
) : Serializable {
    enum class MediaType {
        Server,
        Background,
        Subtitle
    }

    sealed class Source : Serializable {
        data class Http(
            val request: NetworkRequest,
            val type: Type = Type.Progressive,
            val quality: Int = 0,
            val title: String? = null,
            val isVideo: Boolean = false
        ) : Source() {
            enum class Type {
                HLS,
                DASH,
                Progressive
            }
        }

        data class ByteStream(
            val stream: InputStream,
            val totalSize: Long = -1L,
            val quality: Int = 0,
            val title: String? = null
        ) : Source()
    }

    sealed class Media : Serializable {
        data class Server(
            val sources: List<Source>,
            val merged: Boolean = false
        ) : Media()

        data class Background(
            val request: NetworkRequest
        ) : Media()

        data class Subtitle(
            val subtitle: String,
            val type: Type = Type.VTT
        ) : Media() {
            enum class Type {
                VTT,
                SRT,
                ASS
            }
        }
    }

    companion object {
        fun server(
            id: String,
            quality: Int = 0,
            title: String? = null,
            extras: Map<String, String> = emptyMap()
        ): Streamable = Streamable(id, quality, MediaType.Server, title, extras)

        fun background(
            id: String,
            quality: Int = 0,
            title: String? = null,
            extras: Map<String, String> = emptyMap()
        ): Streamable = Streamable(id, quality, MediaType.Background, title, extras)

        fun subtitle(
            id: String,
            title: String? = null,
            extras: Map<String, String> = emptyMap()
        ): Streamable = Streamable(id, 0, MediaType.Subtitle, title, extras)
    }
}

data class Track(
    override val id: String,
    override val title: String,
    val type: Type = Type.Song,
    override val cover: ImageHolder? = null,
    val artists: List<Artist> = emptyList(),
    val album: Album? = null,
    val duration: Long? = null,
    val playedDuration: Long? = null,
    val plays: Long? = null,
    val releaseDate: Date? = null,
    val description: String? = null,
    val background: ImageHolder? = null,
    val genres: List<String> = emptyList(),
    val streamables: List<Streamable> = emptyList(),
    val albumOrderNumber: Long? = null,
    val albumDiscNumber: Long? = null,
    val playlistAddedDate: Date? = null,
    val isExplicit: Boolean = false,
    override val subtitle: String? = null,
    override val extras: Map<String, String> = emptyMap(),
    val isPlayable: Playable = Playable.Yes
) : EchoMediaItem() {
    enum class Type {
        Song,
        Podcast,
        Video,
        AudioBook
    }

    sealed class Playable : Serializable {
        data object Yes : Playable()
        data class No(val reason: String) : Playable()
    }
}

sealed class Shelf : Serializable {
    abstract val id: String
    abstract val title: String
    open val subtitle: String? = null

    data class Item(
        val media: EchoMediaItem
    ) : Shelf() {
        override val id: String get() = media.id
        override val title: String get() = media.title
        override val subtitle: String? get() = media.subtitle
    }

    data class Category(
        override val id: String,
        override val title: String,
        val items: PagedData<Shelf>,
        override val subtitle: String? = null
    ) : Shelf()

    sealed class Lists : Shelf() {
        abstract val list: List<EchoMediaItem>
        open val more: PagedData<Shelf>? = null

        data class Tracks(
            override val id: String,
            override val title: String,
            override val list: List<Track>,
            override val subtitle: String? = null,
            override val more: PagedData<Shelf>? = null
        ) : Lists()

        data class Items(
            override val id: String,
            override val title: String,
            override val list: List<EchoMediaItem>,
            override val subtitle: String? = null,
            override val more: PagedData<Shelf>? = null
        ) : Lists()

        data class Categories(
            override val id: String,
            override val title: String,
            val categories: List<Category>,
            override val subtitle: String? = null,
            override val more: PagedData<Shelf>? = null
        ) : Lists() {
            override val list: List<EchoMediaItem> get() = emptyList()
        }
    }
}

data class Feed<T>(
    val tabs: List<Tab> = emptyList(),
    val getPagedData: (Tab?) -> PagedData<T>
) {
    data class Buttons(
        val showSearch: Boolean = true,
        val showPlayNext: Boolean = false
    )

    companion object {
        fun <T> List<T>.toFeed(): Feed<T> = Feed(emptyList()) {
            PagedData.Single { this }
        }

        fun <T> PagedData<T>.toFeed(): Feed<T> = Feed(emptyList()) { this }
    }
}

sealed class QuickSearchItem : Serializable {
    abstract val title: String
    open val searched: Boolean = false

    data class Query(
        override val title: String,
        override val searched: Boolean = false
    ) : QuickSearchItem()

    data class Media(
        val media: EchoMediaItem,
        override val searched: Boolean = false
    ) : QuickSearchItem() {
        override val title: String get() = media.title
    }
}

data class Lyrics(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val lyrics: TimedLyrics = TimedLyrics.Simple(""),
    val extras: Map<String, String> = emptyMap()
) : Serializable {
    data class Item(
        val text: String,
        val startTime: Long,
        val endTime: Long = startTime
    ) : Serializable

    sealed class TimedLyrics : Serializable {
        data class Simple(val text: String) : TimedLyrics()
        data class Synced(val list: List<Item>) : TimedLyrics()
    }
}

data class User(
    val id: String,
    val name: String,
    val cover: ImageHolder? = null,
    val subtitle: String? = null,
    val extras: Map<String, String> = emptyMap()
) : Serializable
