@file:Suppress("unused")

package dev.brahmkshatriya.echo.common.clients

import dev.brahmkshatriya.echo.common.helpers.PagedData
import dev.brahmkshatriya.echo.common.models.Album
import dev.brahmkshatriya.echo.common.models.Artist
import dev.brahmkshatriya.echo.common.models.EchoMediaItem
import dev.brahmkshatriya.echo.common.models.Feed
import dev.brahmkshatriya.echo.common.models.Lyrics
import dev.brahmkshatriya.echo.common.models.Playlist
import dev.brahmkshatriya.echo.common.models.QuickSearchItem
import dev.brahmkshatriya.echo.common.models.Radio
import dev.brahmkshatriya.echo.common.models.Shelf
import dev.brahmkshatriya.echo.common.models.Streamable
import dev.brahmkshatriya.echo.common.models.Track
import dev.brahmkshatriya.echo.common.models.User
import dev.brahmkshatriya.echo.common.settings.Setting
import dev.brahmkshatriya.echo.common.settings.Settings

interface ExtensionClient {
    suspend fun getSettingItems(): List<Setting> = emptyList()
    fun setSettings(settings: Settings) {}
    suspend fun onExtensionSelected() {}
    suspend fun onInitialize() {}
}

interface HomeFeedClient : ExtensionClient {
    suspend fun loadHomeFeed(): Feed<Shelf>
}

interface SearchFeedClient : ExtensionClient {
    suspend fun loadSearchFeed(query: String): Feed<Shelf>
}

interface QuickSearchClient : ExtensionClient {
    suspend fun quickSearch(query: String): List<QuickSearchItem>
    suspend fun deleteQuickSearch(item: QuickSearchItem) {}
}

interface TrackClient : ExtensionClient {
    suspend fun loadTrack(track: Track, isDownload: Boolean = false): Track
    suspend fun loadStreamableMedia(streamable: Streamable, isDownload: Boolean = false): Streamable.Media
    suspend fun loadFeed(track: Track): Feed<Shelf>? = null
}

interface AlbumClient : ExtensionClient {
    suspend fun loadAlbum(album: Album): Album
    suspend fun loadTracks(album: Album): Feed<Track>? = null
    suspend fun loadFeed(album: Album): Feed<Shelf>? = null
}

interface ArtistClient : ExtensionClient {
    suspend fun loadArtist(artist: Artist): Artist
    suspend fun loadFeed(artist: Artist): Feed<Shelf>
}

interface PlaylistClient : ExtensionClient {
    suspend fun loadPlaylist(playlist: Playlist): Playlist
    suspend fun loadTracks(playlist: Playlist): Feed<Track>
    suspend fun loadFeed(playlist: Playlist): Feed<Shelf>? = null
}

interface RadioClient : ExtensionClient {
    suspend fun radio(item: EchoMediaItem, context: EchoMediaItem? = null): Radio
    suspend fun loadRadio(radio: Radio): Radio = radio
    suspend fun loadTracks(radio: Radio): Feed<Track>
}

interface LyricsClient : ExtensionClient {
    suspend fun searchTrackLyrics(clientId: String, track: Track): Feed<Lyrics>
    suspend fun loadLyrics(lyrics: Lyrics): Lyrics
}

interface ShareClient : ExtensionClient {
    suspend fun onShare(item: EchoMediaItem): String
}

interface LoginClient : ExtensionClient {
    suspend fun onSetLoginUser(user: User?) {}
    suspend fun getCurrentUser(): User? = null
}
