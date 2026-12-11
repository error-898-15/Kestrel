// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.echo

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.kestrel.core.di.IoDispatcher
import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.PluginMetadata
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.model.ResolvedLinks
import com.kestrel.domain.model.StreamFormat
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.model.SubtitleTrack
import com.kestrel.domain.provider.SourceProvider
import com.kestrel.domain.repository.EchoMusicCollection
import com.kestrel.domain.repository.EchoMusicItem
import com.kestrel.domain.repository.EchoMusicItemKind
import com.kestrel.domain.repository.EchoMusicProviderInfo
import com.kestrel.domain.repository.EchoMusicRuntimeBridge
import com.kestrel.domain.repository.EchoMusicShelf
import com.kestrel.domain.repository.EchoResolvedAudioStream
import com.kestrel.domain.repository.EchoResolvedLyrics
import dagger.hilt.android.qualifiers.ApplicationContext
import dalvik.system.PathClassLoader
import dev.brahmkshatriya.echo.common.clients.AlbumClient
import dev.brahmkshatriya.echo.common.clients.ArtistClient
import dev.brahmkshatriya.echo.common.clients.ExtensionClient
import dev.brahmkshatriya.echo.common.clients.HomeFeedClient
import dev.brahmkshatriya.echo.common.clients.LyricsClient
import dev.brahmkshatriya.echo.common.clients.PlaylistClient
import dev.brahmkshatriya.echo.common.clients.SearchFeedClient
import dev.brahmkshatriya.echo.common.clients.TrackClient
import dev.brahmkshatriya.echo.common.helpers.PagedData
import dev.brahmkshatriya.echo.common.models.Album
import dev.brahmkshatriya.echo.common.models.Artist
import dev.brahmkshatriya.echo.common.models.EchoMediaItem
import dev.brahmkshatriya.echo.common.models.Feed
import dev.brahmkshatriya.echo.common.models.ImageHolder
import dev.brahmkshatriya.echo.common.models.Lyrics
import dev.brahmkshatriya.echo.common.models.Playlist
import dev.brahmkshatriya.echo.common.models.Shelf
import dev.brahmkshatriya.echo.common.models.Streamable
import dev.brahmkshatriya.echo.common.models.Track
import dev.brahmkshatriya.echo.common.settings.AndroidEchoSettings
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Native Echo (.eapk / .apk) Main-App Architecture Engine.
 *
 * Loads Echo extension packages via Android `PathClassLoader` using Kestrel's binary-compatible
 * `dev.brahmkshatriya.echo.common.*` host shims and routes every installed extension strictly to
 * its rightful tab:
 * - Music / Radio / Audio / Lyrics providers -> [EchoMusicRuntimeBridge] (Music tab)
 * - Anime / Movie / Series / Drama / IPTV providers -> [EchoVideoSourceAdapter] (Home tab)
 */
@Singleton
class EchoExtensionEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : EchoMusicRuntimeBridge {

    private data class LoadedEchoEntry(
        val providerId: String,
        val plugin: PluginMetadata,
        val client: ExtensionClient,
        val isVideo: Boolean,
        val info: EchoMusicProviderInfo,
        val trackCache: ConcurrentHashMap<String, Track> = ConcurrentHashMap(),
        val albumCache: ConcurrentHashMap<String, Album> = ConcurrentHashMap(),
        val playlistCache: ConcurrentHashMap<String, Playlist> = ConcurrentHashMap(),
        val artistCache: ConcurrentHashMap<String, Artist> = ConcurrentHashMap()
    )

    private val loadedEntries = ConcurrentHashMap<String, LoadedEchoEntry>()
    private val entryByPluginId = ConcurrentHashMap<String, LoadedEchoEntry>()
    private val _installedMusicProviders = MutableStateFlow<List<EchoMusicProviderInfo>>(emptyList())
    override val installedMusicProviders: StateFlow<List<EchoMusicProviderInfo>> =
        _installedMusicProviders.asStateFlow()

    /**
     * Loads an installed Echo `.eapk`/`.apk` file.
     * Returns a [SourceProvider] ONLY if this Echo extension provides video/anime/movies/series
     * (so it registers on the Home tab). Music/Lyrics extensions register into
     * [installedMusicProviders] for the Music tab and return `null` here.
     */
    suspend fun loadPlugin(plugin: PluginMetadata): Result<SourceProvider?> = withContext(ioDispatcher) {
        runCatching {
            val path = plugin.localFilePath ?: error("Echo extension not downloaded: ${plugin.displayName}")
            val apkFile = File(path)
            require(apkFile.exists() && apkFile.length() > 64L) {
                "Missing Echo extension package for ${plugin.displayName}"
            }
            if (apkFile.canWrite()) {
                apkFile.setWritable(false, false)
                apkFile.setReadOnly()
            }

            val classNames = discoverEchoClassNames(apkFile, plugin)
            val classLoader = PathClassLoader(apkFile.absolutePath, context.classLoader)
            var instance: ExtensionClient? = null
            var lastErr: Throwable? = null
            for (className in classNames) {
                val clazz = runCatching { classLoader.loadClass(className) }
                    .onFailure { lastErr = it }
                    .getOrNull() ?: continue
                if (!ExtensionClient::class.java.isAssignableFrom(clazz)) continue
                instance = runCatching { instantiateEchoClient(clazz) }
                    .onFailure { lastErr = it }
                    .getOrNull()
                if (instance != null) break
            }
            val client = instance ?: error(
                lastErr?.message ?: "Could not load Echo ExtensionClient from ${apkFile.name}"
            )

            val settings = AndroidEchoSettings(context, "echo_ext_${plugin.internalName}")
            runCatching { client.setSettings(settings) }
            runCatching { client.onInitialize() }
            runCatching { client.onExtensionSelected() }

            val providerId = "echo:${plugin.internalName}"
            val isVideo = isEchoVideoExtension(plugin)
            val info = EchoMusicProviderInfo(
                id = providerId,
                pluginId = plugin.id,
                name = plugin.displayName,
                subtitle = plugin.description.ifBlank { "Echo Extension" },
                iconUrl = plugin.iconUrl,
                supportsHome = client is HomeFeedClient,
                supportsSearch = client is SearchFeedClient,
                supportsLyrics = client is LyricsClient
            )

            val entry = LoadedEchoEntry(
                providerId = providerId,
                plugin = plugin,
                client = client,
                isVideo = isVideo,
                info = info
            )
            loadedEntries[providerId] = entry
            entryByPluginId[plugin.id] = entry
            refreshMusicProviderList()

            if (isVideo) {
                EchoVideoSourceAdapter(
                    entry = entry,
                    ioDispatcher = ioDispatcher
                )
            } else {
                null
            }
        }
    }

    fun unloadPlugin(pluginId: String) {
        val removed = entryByPluginId.remove(pluginId) ?: return
        loadedEntries.remove(removed.providerId)
        refreshMusicProviderList()
    }

    private fun refreshMusicProviderList() {
        val musicList = loadedEntries.values
            .filterNot { it.isVideo }
            .map { it.info }
            .sortedBy { it.name.lowercase() }
        _installedMusicProviders.update { musicList }
    }

    // ==================== EchoMusicRuntimeBridge (Music Tab) ====================

    override suspend fun fetchHome(providerId: String): Result<List<EchoMusicShelf>> =
        withContext(ioDispatcher) {
            runCatching {
                val entry = loadedEntries[providerId]
                    ?: error("Echo music provider is not loaded")
                val homeClient = entry.client as? HomeFeedClient
                    ?: error("${entry.info.name} does not expose a Home feed — try searching instead")
                val feed = homeClient.loadHomeFeed()
                val rawShelves = loadFirstPageShelves(feed)
                rawShelves.mapNotNull { shelfToMusicShelf(entry, it) }
            }
        }

    override suspend fun search(providerId: String, query: String): Result<List<EchoMusicShelf>> =
        withContext(ioDispatcher) {
            runCatching {
                val entry = loadedEntries[providerId]
                    ?: error("Echo music provider is not loaded")
                val searchClient = entry.client as? SearchFeedClient
                    ?: error("${entry.info.name} does not support search")
                val feed = searchClient.loadSearchFeed(query)
                val rawShelves = loadFirstPageShelves(feed)
                rawShelves.mapNotNull { shelfToMusicShelf(entry, it) }
            }
        }

    override suspend fun loadCollection(
        providerId: String,
        itemId: String,
        kind: EchoMusicItemKind
    ): Result<EchoMusicCollection> = withContext(ioDispatcher) {
        runCatching {
            val entry = loadedEntries[providerId]
                ?: error("Echo music provider is not loaded")
            when (kind) {
                EchoMusicItemKind.ALBUM -> {
                    val albumClient = entry.client as? AlbumClient
                        ?: error("${entry.info.name} cannot open albums")
                    val seed = entry.albumCache[itemId] ?: Album(id = itemId, title = "")
                    val loaded = albumClient.loadAlbum(seed)
                    entry.albumCache[loaded.id] = loaded
                    val tracks = albumClient.loadTracks(loaded)?.let { loadFeedTracks(it) }.orEmpty()
                    tracks.forEach { entry.trackCache[it.id] = it }
                    val shelves = albumClient.loadFeed(loaded)?.let { loadFirstPageShelves(it) }
                        .orEmpty().mapNotNull { shelfToMusicShelf(entry, it) }
                    EchoMusicCollection(
                        id = loaded.id,
                        providerId = providerId,
                        title = loaded.title,
                        subtitle = loaded.artists.joinToString(", ") { it.name }.ifBlank { loaded.subtitle.orEmpty() },
                        description = loaded.description.orEmpty(),
                        artworkUrl = imageUrlOf(loaded.cover),
                        kind = EchoMusicItemKind.ALBUM,
                        tracks = tracks.map { trackToItem(entry, it) },
                        shelves = shelves
                    )
                }

                EchoMusicItemKind.PLAYLIST -> {
                    val playlistClient = entry.client as? PlaylistClient
                        ?: error("${entry.info.name} cannot open playlists")
                    val seed = entry.playlistCache[itemId] ?: Playlist(id = itemId, title = "", isEditable = false)
                    val loaded = playlistClient.loadPlaylist(seed)
                    entry.playlistCache[loaded.id] = loaded
                    val tracks = loadFeedTracks(playlistClient.loadTracks(loaded))
                    tracks.forEach { entry.trackCache[it.id] = it }
                    val shelves = playlistClient.loadFeed(loaded)?.let { loadFirstPageShelves(it) }
                        .orEmpty().mapNotNull { shelfToMusicShelf(entry, it) }
                    EchoMusicCollection(
                        id = loaded.id,
                        providerId = providerId,
                        title = loaded.title,
                        subtitle = loaded.authors.joinToString(", ") { it.name }.ifBlank { loaded.subtitle.orEmpty() },
                        description = loaded.description.orEmpty(),
                        artworkUrl = imageUrlOf(loaded.cover),
                        kind = EchoMusicItemKind.PLAYLIST,
                        tracks = tracks.map { trackToItem(entry, it) },
                        shelves = shelves
                    )
                }

                EchoMusicItemKind.ARTIST -> {
                    val artistClient = entry.client as? ArtistClient
                        ?: error("${entry.info.name} cannot open artists")
                    val seed = entry.artistCache[itemId] ?: Artist(id = itemId, name = "")
                    val loaded = artistClient.loadArtist(seed)
                    entry.artistCache[loaded.id] = loaded
                    val shelves = loadFirstPageShelves(artistClient.loadFeed(loaded))
                        .mapNotNull { shelfToMusicShelf(entry, it) }
                    val flatTracks = shelves.flatMap { it.items }.filter { it.kind == EchoMusicItemKind.TRACK }
                    EchoMusicCollection(
                        id = loaded.id,
                        providerId = providerId,
                        title = loaded.name,
                        subtitle = loaded.subtitle.orEmpty(),
                        description = loaded.bio.orEmpty(),
                        artworkUrl = imageUrlOf(loaded.cover),
                        kind = EchoMusicItemKind.ARTIST,
                        tracks = flatTracks,
                        shelves = shelves
                    )
                }

                else -> error("Unsupported Echo collection kind: $kind")
            }
        }
    }

    override suspend fun resolveStream(
        providerId: String,
        trackId: String
    ): Result<EchoResolvedAudioStream> = withContext(ioDispatcher) {
        runCatching {
            val entry = loadedEntries[providerId]
                ?: error("Echo music provider is not loaded")
            val trackClient = entry.client as? TrackClient
                ?: error("${entry.info.name} does not provide audio playback")
            val seed = entry.trackCache[trackId] ?: Track(id = trackId, title = "")
            val fullTrack = runCatching { trackClient.loadTrack(seed, false) }.getOrDefault(seed)
            entry.trackCache[fullTrack.id] = fullTrack
            val serverStreamable = fullTrack.streamables
                .filter { it.type == Streamable.MediaType.Server }
                .maxByOrNull { it.quality }
                ?: fullTrack.streamables.firstOrNull()
                ?: error("No playable audio streams returned by ${entry.info.name}")

            val media = trackClient.loadStreamableMedia(serverStreamable, false)
            val httpSource = when (media) {
                is Streamable.Media.Server -> media.sources
                    .filterIsInstance<Streamable.Source.Http>()
                    .sortedByDescending { it.quality }
                    .firstOrNull()
                is Streamable.Media.Background -> Streamable.Source.Http(request = media.request)
                else -> null
            } ?: error("No HTTP audio source returned by ${entry.info.name}")

            val url = httpSource.request.url
            val isHls = httpSource.type == Streamable.Source.Http.Type.HLS ||
                url.contains(".m3u8", ignoreCase = true)
            EchoResolvedAudioStream(
                url = url,
                mimeType = when (httpSource.type) {
                    Streamable.Source.Http.Type.HLS -> "application/x-mpegURL"
                    Streamable.Source.Http.Type.DASH -> "application/dash+xml"
                    Streamable.Source.Http.Type.Progressive -> when {
                        url.contains(".flac", true) -> "audio/flac"
                        url.contains(".opus", true) || url.contains(".webm", true) -> "audio/webm"
                        url.contains(".mp3", true) -> "audio/mpeg"
                        else -> "audio/mp4"
                    }
                },
                bitrateKbps = httpSource.quality.takeIf { it > 0 } ?: serverStreamable.quality.coerceAtLeast(128),
                codec = when {
                    url.contains(".flac", true) -> "FLAC"
                    url.contains(".opus", true) || url.contains(".webm", true) -> "OPUS"
                    url.contains(".mp3", true) -> "MP3"
                    else -> "AAC"
                },
                isHls = isHls,
                headers = httpSource.request.headers,
                durationSeconds = ((fullTrack.duration ?: 0L) / 1000L).toInt(),
                title = fullTrack.title.takeIf { it.isNotBlank() },
                artist = fullTrack.artists.joinToString(", ") { it.name }.takeIf { it.isNotBlank() },
                artworkUrl = imageUrlOf(fullTrack.cover).takeIf { it.isNotBlank() }
            )
        }
    }

    override suspend fun fetchLyrics(
        providerId: String?,
        trackId: String?,
        title: String,
        artist: String
    ): Result<EchoResolvedLyrics?> = withContext(ioDispatcher) {
        runCatching {
            val candidates = buildList {
                providerId?.let { loadedEntries[it] }?.takeIf { it.client is LyricsClient }?.let { add(it) }
                loadedEntries.values.filter { it.client is LyricsClient && it.providerId != providerId }.forEach { add(it) }
            }
            if (candidates.isEmpty()) return@runCatching null
            val queryTrack = Track(
                id = trackId ?: title,
                title = title,
                artists = listOfNotNull(artist.takeIf { it.isNotBlank() }?.let { Artist(id = it, name = it) })
            )
            for (entry in candidates) {
                val lyricsClient = entry.client as LyricsClient
                val feed = runCatching { lyricsClient.searchTrackLyrics(entry.providerId, queryTrack) }.getOrNull()
                    ?: continue
                val first = runCatching { loadPagedItems(feed.getPagedData(feed.tabs.firstOrNull())).firstOrNull() }
                    .getOrNull() ?: continue
                val loaded = runCatching { lyricsClient.loadLyrics(first) }.getOrDefault(first)
                return@runCatching when (val timed = loaded.lyrics) {
                    is Lyrics.TimedLyrics.Synced -> EchoResolvedLyrics(
                        syncedLines = timed.list.map { it.startTime to it.text }
                    )
                    is Lyrics.TimedLyrics.Simple -> EchoResolvedLyrics(
                        plainLyrics = timed.text.takeIf { it.isNotBlank() }
                    )
                }
            }
            null
        }
    }

    // ==================== Internal Helpers ====================

    private fun shelfToMusicShelf(entry: LoadedEchoEntry, shelf: Shelf): EchoMusicShelf? {
        val items: List<EchoMusicItem> = when (shelf) {
            is Shelf.Item -> listOf(mediaItemToMusicItem(entry, shelf.media))
            is Shelf.Lists.Tracks -> shelf.list.map { trackToItem(entry, it) }
            is Shelf.Lists.Items -> shelf.list.map { mediaItemToMusicItem(entry, it) }
            is Shelf.Lists.Categories -> shelf.categories.map { cat ->
                EchoMusicItem(
                    id = cat.id,
                    providerId = entry.providerId,
                    title = cat.title,
                    subtitle = cat.subtitle.orEmpty(),
                    kind = EchoMusicItemKind.PLAYLIST
                )
            }
            is Shelf.Category -> emptyList()
        }.filter { it.title.isNotBlank() }
        if (items.isEmpty()) return null
        return EchoMusicShelf(
            id = shelf.id.ifBlank { shelf.title },
            title = shelf.title.ifBlank { entry.info.name },
            subtitle = shelf.subtitle,
            items = items
        )
    }

    private fun mediaItemToMusicItem(entry: LoadedEchoEntry, item: EchoMediaItem): EchoMusicItem = when (item) {
        is Track -> trackToItem(entry, item)
        is Album -> {
            entry.albumCache[item.id] = item
            EchoMusicItem(
                id = item.id,
                providerId = entry.providerId,
                title = item.title,
                subtitle = item.artists.joinToString(", ") { it.name }.ifBlank { item.subtitle.orEmpty() },
                artist = item.artists.joinToString(", ") { it.name },
                artworkUrl = imageUrlOf(item.cover),
                kind = EchoMusicItemKind.ALBUM
            )
        }
        is Playlist -> {
            entry.playlistCache[item.id] = item
            EchoMusicItem(
                id = item.id,
                providerId = entry.providerId,
                title = item.title,
                subtitle = item.authors.joinToString(", ") { it.name }.ifBlank { item.subtitle.orEmpty() },
                artist = item.authors.joinToString(", ") { it.name },
                artworkUrl = imageUrlOf(item.cover),
                kind = EchoMusicItemKind.PLAYLIST
            )
        }
        is Artist -> {
            entry.artistCache[item.id] = item
            EchoMusicItem(
                id = item.id,
                providerId = entry.providerId,
                title = item.name,
                subtitle = item.subtitle.orEmpty(),
                artist = item.name,
                artworkUrl = imageUrlOf(item.cover),
                kind = EchoMusicItemKind.ARTIST
            )
        }
        else -> EchoMusicItem(
            id = item.id,
            providerId = entry.providerId,
            title = item.title,
            subtitle = item.subtitle.orEmpty(),
            artworkUrl = imageUrlOf(item.cover),
            kind = EchoMusicItemKind.RADIO
        )
    }

    private fun trackToItem(entry: LoadedEchoEntry, track: Track): EchoMusicItem {
        entry.trackCache[track.id] = track
        val artistStr = track.artists.joinToString(", ") { it.name }
        return EchoMusicItem(
            id = track.id,
            providerId = entry.providerId,
            title = track.title,
            subtitle = listOfNotNull(
                artistStr.takeIf { it.isNotBlank() },
                track.album?.title?.takeIf { it.isNotBlank() }
            ).joinToString(" • ").ifBlank { track.subtitle.orEmpty() },
            artist = artistStr.ifBlank { entry.info.name },
            albumTitle = track.album?.title,
            artworkUrl = imageUrlOf(track.cover),
            durationSeconds = ((track.duration ?: 0L) / 1000L).toInt(),
            kind = EchoMusicItemKind.TRACK
        )
    }

    private fun discoverEchoClassNames(apkFile: File, plugin: PluginMetadata): List<String> {
        val found = LinkedHashSet<String>()
        runCatching {
            val pm = context.packageManager
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_META_DATA.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_META_DATA)
            }
            val meta = pkgInfo?.applicationInfo?.metaData
            val rawClass = meta?.getString("class")
                ?: meta?.getString("echo.extension.class")
                ?: meta?.getString("extension.class")
            val pkg = pkgInfo?.packageName.orEmpty()
            if (!rawClass.isNullOrBlank()) {
                val fqcn = if (rawClass.startsWith(".")) "$pkg$rawClass" else rawClass
                found.add(fqcn)
            }
        }
        // Fallback scan for Echo extension manifest metadata inside ZIP entries if PM returns null
        runCatching {
            ZipFile(apkFile).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val name = entries.nextElement().name
                    if (name.endsWith("Extension.class")) {
                        found.add(name.removeSuffix(".class").replace('/', '.'))
                    }
                }
            }
        }
        val cleanId = plugin.internalName.replace(Regex("[^A-Za-z0-9]"), "")
        if (cleanId.isNotBlank()) {
            val cap = cleanId.replaceFirstChar { it.uppercase() }
            found.add("dev.brahmkshatriya.echo.extension.${cap}Extension")
        }
        return found.toList()
    }

    private fun instantiateEchoClient(clazz: Class<*>): ExtensionClient? {
        runCatching {
            val ctor = clazz.getDeclaredConstructor().apply { isAccessible = true }
            return ctor.newInstance() as? ExtensionClient
        }
        runCatching {
            val ctor = clazz.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }
            return ctor.newInstance(context.applicationContext) as? ExtensionClient
        }
        return null
    }

    /**
     * Echo Video Source Adapter — bridges Anime / Movie / Series / Drama / IPTV Echo extensions
     * (e.g. KissKH, AniKoto, AniDB, Torrentio, IPTV-Org) directly into Kestrel's Home tab!
     */
    private inner class EchoVideoSourceAdapter(
        private val entry: LoadedEchoEntry,
        private val ioDispatcher: CoroutineDispatcher
    ) : SourceProvider {
        override val providerId: String = entry.providerId
        override val pluginId: String = entry.plugin.id
        override val name: String = entry.plugin.displayName
        override val language: String = entry.plugin.language
        override val repoType: RepoType = RepoType.ECHO
        override val supportedTypes: Set<MediaType> = buildSet {
            val blob = (entry.plugin.displayName + " " + entry.plugin.description + " " + entry.plugin.tvTypes.joinToString(" ")).lowercase()
            if ("anime" in blob || "ani" in blob) add(MediaType.ANIME)
            if ("movie" in blob || "film" in blob || "torrent" in blob) add(MediaType.MOVIE)
            if ("series" in blob || "drama" in blob || "show" in blob || "tv" in blob) add(MediaType.TV_SERIES)
            if ("iptv" in blob || "live" in blob) add(MediaType.LIVE)
            if (isEmpty()) {
                add(MediaType.ANIME)
                add(MediaType.MOVIE)
                add(MediaType.TV_SERIES)
            }
        }
        override val hasCatalog: Boolean = entry.client is HomeFeedClient
        override val iconUrl: String? = entry.plugin.iconUrl

        override suspend fun getCatalog(page: Int): Result<List<CatalogRow>> = withContext(ioDispatcher) {
            runCatching {
                val homeClient = entry.client as? HomeFeedClient ?: return@runCatching emptyList()
                val rawShelves = loadFirstPageShelves(homeClient.loadHomeFeed())
                rawShelves.mapNotNull { shelf ->
                    val items = extractMediaItems(shelf).map { mediaToSummary(it) }
                    if (items.isEmpty()) null else CatalogRow(
                        id = "${providerId}_${shelf.id.ifBlank { shelf.title }}",
                        providerId = providerId,
                        providerName = name,
                        title = shelf.title.ifBlank { name },
                        items = items,
                        hasNextPage = false
                    )
                }
            }
        }

        override suspend fun search(query: String, page: Int): Result<List<MediaSummary>> =
            withContext(ioDispatcher) {
                runCatching {
                    val searchClient = entry.client as? SearchFeedClient ?: return@runCatching emptyList()
                    val rawShelves = loadFirstPageShelves(searchClient.loadSearchFeed(query))
                    rawShelves.flatMap { extractMediaItems(it) }
                        .distinctBy { it.id }
                        .map { mediaToSummary(it) }
                }
            }

        override suspend fun load(url: String): Result<MediaDetails> = withContext(ioDispatcher) {
            runCatching {
                val parts = url.split("::", limit = 2)
                val kind = parts.getOrNull(0).orEmpty()
                val rawId = parts.getOrNull(1) ?: url
                val defaultType = supportedTypes.firstOrNull() ?: MediaType.TV_SERIES

                when (kind) {
                    "album" -> {
                        val albumClient = entry.client as? AlbumClient
                        val seed = entry.albumCache[rawId] ?: Album(id = rawId, title = rawId)
                        val loaded = albumClient?.let { runCatching { it.loadAlbum(seed) }.getOrDefault(seed) } ?: seed
                        val tracks = albumClient?.let {
                            runCatching { it.loadTracks(loaded)?.let { f -> loadFeedTracks(f) }.orEmpty() }.getOrDefault(emptyList())
                        }.orEmpty()
                        tracks.forEach { entry.trackCache[it.id] = it }
                        MediaDetails(
                            id = loaded.id,
                            providerId = providerId,
                            providerName = name,
                            title = loaded.title,
                            url = url,
                            type = defaultType,
                            plot = loaded.description ?: loaded.subtitle,
                            posterUrl = imageUrlOf(loaded.cover).takeIf { it.isNotBlank() },
                            episodes = tracks.mapIndexed { idx, t ->
                                Episode(
                                    id = t.id,
                                    name = t.title.ifBlank { "Episode ${idx + 1}" },
                                    season = 1,
                                    episodeNumber = idx + 1,
                                    dataUrl = "track::${t.id}",
                                    posterUrl = imageUrlOf(t.cover).takeIf { it.isNotBlank() }
                                )
                            }
                        )
                    }

                    "playlist" -> {
                        val playlistClient = entry.client as? PlaylistClient
                        val seed = entry.playlistCache[rawId] ?: Playlist(id = rawId, title = rawId, isEditable = false)
                        val loaded = playlistClient?.let { runCatching { it.loadPlaylist(seed) }.getOrDefault(seed) } ?: seed
                        val tracks = playlistClient?.let {
                            runCatching { loadFeedTracks(it.loadTracks(loaded)) }.getOrDefault(emptyList())
                        }.orEmpty()
                        tracks.forEach { entry.trackCache[it.id] = it }
                        MediaDetails(
                            id = loaded.id,
                            providerId = providerId,
                            providerName = name,
                            title = loaded.title,
                            url = url,
                            type = defaultType,
                            plot = loaded.description ?: loaded.subtitle,
                            posterUrl = imageUrlOf(loaded.cover).takeIf { it.isNotBlank() },
                            episodes = tracks.mapIndexed { idx, t ->
                                Episode(
                                    id = t.id,
                                    name = t.title.ifBlank { "Episode ${idx + 1}" },
                                    season = 1,
                                    episodeNumber = idx + 1,
                                    dataUrl = "track::${t.id}",
                                    posterUrl = imageUrlOf(t.cover).takeIf { it.isNotBlank() }
                                )
                            }
                        )
                    }

                    else -> {
                        val trackClient = entry.client as? TrackClient
                        val seed = entry.trackCache[rawId] ?: Track(id = rawId, title = rawId)
                        val loaded = trackClient?.let { runCatching { it.loadTrack(seed, false) }.getOrDefault(seed) } ?: seed
                        entry.trackCache[loaded.id] = loaded
                        MediaDetails(
                            id = loaded.id,
                            providerId = providerId,
                            providerName = name,
                            title = loaded.title,
                            url = url,
                            type = if (defaultType == MediaType.LIVE) MediaType.LIVE else MediaType.MOVIE,
                            plot = loaded.description ?: loaded.subtitle,
                            posterUrl = imageUrlOf(loaded.cover).takeIf { it.isNotBlank() },
                            playDataUrl = "track::${loaded.id}"
                        )
                    }
                }
            }
        }

        override suspend fun getLinks(data: String): Result<ResolvedLinks> = withContext(ioDispatcher) {
            runCatching {
                val rawId = data.removePrefix("track::")
                val trackClient = entry.client as? TrackClient
                    ?: error("$name cannot resolve streams")
                val seed = entry.trackCache[rawId] ?: Track(id = rawId, title = rawId)
                val full = runCatching { trackClient.loadTrack(seed, false) }.getOrDefault(seed)
                val streams = mutableListOf<StreamSource>()
                val subtitles = mutableListOf<SubtitleTrack>()
                for (streamable in full.streamables) {
                    val media = runCatching { trackClient.loadStreamableMedia(streamable, false) }.getOrNull()
                        ?: continue
                    when (media) {
                        is Streamable.Media.Server -> {
                            media.sources.filterIsInstance<Streamable.Source.Http>().forEachIndexed { idx, src ->
                                val fmt = when {
                                    src.type == Streamable.Source.Http.Type.HLS || src.request.url.contains(".m3u8", true) -> StreamFormat.HLS
                                    src.type == Streamable.Source.Http.Type.DASH || src.request.url.contains(".mpd", true) -> StreamFormat.DASH
                                    src.request.url.contains(".mp4", true) -> StreamFormat.MP4
                                    else -> StreamFormat.OTHER
                                }
                                streams.add(
                                    StreamSource(
                                        id = "${providerId}_${streamable.id}_$idx",
                                        providerId = providerId,
                                        providerName = name,
                                        extractorName = streamable.title ?: src.title ?: name,
                                        url = src.request.url,
                                        qualityLabel = src.title ?: streamable.title ?: if (src.quality > 0) "${src.quality}p" else "Auto",
                                        qualityScore = src.quality,
                                        format = fmt,
                                        headers = src.request.headers,
                                        referer = src.request.headers["Referer"]
                                    )
                                )
                            }
                        }
                        is Streamable.Media.Subtitle -> {
                            if (media.subtitle.startsWith("http", ignoreCase = true)) {
                                subtitles.add(
                                    SubtitleTrack(
                                        url = media.subtitle,
                                        language = streamable.title ?: "en",
                                        label = streamable.title ?: "Subtitle"
                                    )
                                )
                            }
                        }
                        else -> Unit
                    }
                }
                ResolvedLinks(streams = streams, subtitles = subtitles)
            }
        }

        private fun extractMediaItems(shelf: Shelf): List<EchoMediaItem> = when (shelf) {
            is Shelf.Item -> listOf(shelf.media)
            is Shelf.Lists.Tracks -> shelf.list
            is Shelf.Lists.Items -> shelf.list
            else -> emptyList()
        }

        private fun mediaToSummary(item: EchoMediaItem): MediaSummary {
            val encodedUrl = when (item) {
                is Track -> {
                    entry.trackCache[item.id] = item
                    "track::${item.id}"
                }
                is Album -> {
                    entry.albumCache[item.id] = item
                    "album::${item.id}"
                }
                is Playlist -> {
                    entry.playlistCache[item.id] = item
                    "playlist::${item.id}"
                }
                else -> "track::${item.id}"
            }
            return MediaSummary(
                id = "${providerId}:${item.id}",
                providerId = providerId,
                providerName = name,
                title = item.title.ifBlank { item.id },
                url = encodedUrl,
                type = supportedTypes.firstOrNull() ?: MediaType.TV_SERIES,
                posterUrl = imageUrlOf(item.cover).takeIf { it.isNotBlank() }
            )
        }
    }

    companion object {
        private const val TAG = "EchoExtensionEngine"

        fun isEchoVideoExtension(plugin: PluginMetadata): Boolean {
            if (plugin.tvTypes.any {
                    it.equals("Anime", true) || it.equals("Movie", true) ||
                        it.equals("TvSeries", true) || it.equals("Live", true) ||
                        it.equals("AsianDrama", true)
                }
            ) {
                return true
            }
            if (plugin.tvTypes.any {
                    it.equals("Music", true) || it.equals("Lyrics", true) || it.equals("Radio", true)
                }
            ) {
                return false
            }
            val blob = "${plugin.internalName} ${plugin.displayName} ${plugin.description}".lowercase()
            return blob.contains("anime") ||
                blob.contains("anikoto") ||
                blob.contains("anidb") ||
                blob.contains("kisskh") ||
                blob.contains("torrentio") ||
                blob.contains("iptv") ||
                blob.contains("movie") ||
                blob.contains("tv show") ||
                blob.contains("k-drama") ||
                blob.contains("drama")
        }

        private suspend fun <T> loadPagedItems(paged: PagedData<T>): List<T> = when (paged) {
            is PagedData.Single -> paged.load()
            is PagedData.Continuous -> paged.loadPage(null).data
        }

        private suspend fun loadFirstPageShelves(feed: Feed<Shelf>): List<Shelf> {
            val firstTab = feed.tabs.firstOrNull()
            return runCatching { loadPagedItems(feed.getPagedData(firstTab)) }.getOrDefault(emptyList())
        }

        private suspend fun loadFeedTracks(feed: Feed<Track>): List<Track> {
            val firstTab = feed.tabs.firstOrNull()
            return runCatching { loadPagedItems(feed.getPagedData(firstTab)) }.getOrDefault(emptyList())
        }

        private fun imageUrlOf(holder: ImageHolder?): String = when (holder) {
            is ImageHolder.UrlRequestImageHolder -> holder.request.url
            else -> ""
        }
    }
}
