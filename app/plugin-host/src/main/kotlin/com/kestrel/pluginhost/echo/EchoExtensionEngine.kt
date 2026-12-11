// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.echo

import android.content.Context
import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.util.Log
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebStorage
import android.webkit.WebView
import com.kestrel.core.di.IoDispatcher
import com.kestrel.core.network.KestrelCookieJar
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
import dev.brahmkshatriya.echo.common.clients.LoginClient
import dev.brahmkshatriya.echo.common.clients.LyricsClient
import dev.brahmkshatriya.echo.common.clients.PlaylistClient
import dev.brahmkshatriya.echo.common.clients.SearchFeedClient
import dev.brahmkshatriya.echo.common.clients.TrackClient
import dev.brahmkshatriya.echo.common.helpers.PagedData
import dev.brahmkshatriya.echo.common.helpers.WebViewClient
import dev.brahmkshatriya.echo.common.helpers.WebViewRequest
import dev.brahmkshatriya.echo.common.models.Album
import dev.brahmkshatriya.echo.common.models.Artist
import dev.brahmkshatriya.echo.common.models.EchoMediaItem
import dev.brahmkshatriya.echo.common.models.ExtensionType
import dev.brahmkshatriya.echo.common.models.Feed
import dev.brahmkshatriya.echo.common.models.ImageHolder
import dev.brahmkshatriya.echo.common.models.ImportType
import dev.brahmkshatriya.echo.common.models.Lyrics
import dev.brahmkshatriya.echo.common.models.Metadata
import dev.brahmkshatriya.echo.common.models.NetworkConnection
import dev.brahmkshatriya.echo.common.models.NetworkRequest
import dev.brahmkshatriya.echo.common.models.Playlist
import dev.brahmkshatriya.echo.common.models.Radio
import dev.brahmkshatriya.echo.common.models.Shelf
import dev.brahmkshatriya.echo.common.models.Streamable
import dev.brahmkshatriya.echo.common.models.Track
import dev.brahmkshatriya.echo.common.providers.GlobalSettingsProvider
import dev.brahmkshatriya.echo.common.providers.MetadataProvider
import dev.brahmkshatriya.echo.common.providers.NetworkConnectionProvider
import dev.brahmkshatriya.echo.common.providers.WebViewClientProvider
import dev.brahmkshatriya.echo.common.settings.Settings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton

/**
 * SharedPreferences-backed implementation of the official Echo [Settings] interface.
 */
class AndroidEchoSettings(
    context: Context,
    prefsName: String
) : Settings {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    override fun getString(key: String): String? =
        if (prefs.contains(key)) prefs.getString(key, null) else null

    override fun putString(key: String, value: String?) {
        prefs.edit().apply {
            if (value == null) remove(key) else putString(key, value)
        }.apply()
    }

    override fun getStringSet(key: String): Set<String>? =
        if (prefs.contains(key)) prefs.getStringSet(key, null)?.toSet() else null

    override fun putStringSet(key: String, value: Set<String>?) {
        prefs.edit().apply {
            if (value == null) remove(key) else putStringSet(key, value)
        }.apply()
    }

    override fun getInt(key: String): Int? =
        if (prefs.contains(key)) prefs.getInt(key, 0) else null

    override fun putInt(key: String, value: Int?) {
        prefs.edit().apply {
            if (value == null) remove(key) else putInt(key, value)
        }.apply()
    }

    override fun getBoolean(key: String): Boolean? =
        if (prefs.contains(key)) prefs.getBoolean(key, false) else null

    override fun putBoolean(key: String, value: Boolean?) {
        prefs.edit().apply {
            if (value == null) remove(key) else putBoolean(key, value)
        }.apply()
    }
}

/**
 * Native Echo (.eapk / .apk) Main-App Architecture Engine.
 *
 * Loads Echo extension packages via Android `PathClassLoader` against the official
 * `dev.brahmkshatriya.echo:common:1.0.0` ABI. Discovers extension classes reliably from:
 * 1. Binary `AndroidManifest.xml` (AXML) `<meta-data android:name="class" .../>`
 * 2. Direct DEX (`classes*.dex`) `class_defs` scanning (finds `AniDBExtension`, `ADSpotifyExtension`,
 *    `SaavnExtension`, `AndroidED`, etc. even when class names don't match repo IDs)
 * 3. Android `PackageManager` fallback via temporary `.apk` copy
 *
 * Routes every installed extension strictly to its rightful tab:
 * - Music / Radio / Audio / Lyrics providers -> [EchoMusicRuntimeBridge] (Music tab)
 * - Anime / Movie / Series / Drama / IPTV providers -> [EchoVideoSourceAdapter] (Home tab)
 */
@Singleton
class EchoExtensionEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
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
                if (clazz.isInterface || java.lang.reflect.Modifier.isAbstract(clazz.modifiers)) continue
                if (!ExtensionClient::class.java.isAssignableFrom(clazz)) continue
                instance = runCatching { instantiateEchoClient(clazz) }
                    .onFailure {
                        Log.w(TAG, "Failed instantiating Echo class $className", it)
                        lastErr = it
                    }
                    .getOrNull()
                if (instance != null) {
                    Log.i(TAG, "Loaded Echo extension ${plugin.displayName} via $className")
                    break
                }
            }

            val client = instance ?: error(
                lastErr?.message ?: "Could not find an ExtensionClient inside ${apkFile.name} (checked ${classNames.size} candidates)"
            )

            val globalSettings = AndroidEchoSettings(context, "echo_global_settings")
            val settings = AndroidEchoSettings(context, "echo_ext_${plugin.internalName}")
            val extMetadata = Metadata(
                className = client.javaClass.name,
                path = apkFile.absolutePath,
                importType = ImportType.File,
                type = if (client is LyricsClient && client !is HomeFeedClient && client !is SearchFeedClient) {
                    ExtensionType.LYRICS
                } else {
                    ExtensionType.MUSIC
                },
                id = plugin.internalName,
                name = plugin.displayName,
                version = plugin.version.toString(),
                description = plugin.description,
                author = plugin.authors.joinToString(", ").ifBlank { "Echo" },
                icon = plugin.iconUrl?.takeIf { it.isNotBlank() }?.let {
                    ImageHolder.NetworkRequestImageHolder(NetworkRequest(url = it), crop = false)
                },
                isEnabled = true
            )
            if (client is MetadataProvider) {
                runCatching { client.setMetadata(extMetadata) }
            }
            if (client is GlobalSettingsProvider) {
                runCatching { client.setGlobalSettings(globalSettings) }
            }
            runCatching { client.setSettings(settings) }
            if (client is WebViewClientProvider) {
                runCatching { client.setWebViewClient(createHeadlessWebViewClient(plugin.internalName)) }
            }
            if (client is NetworkConnectionProvider) {
                runCatching { client.setNetworkConnection(NetworkConnection.Unmetered) }
            }
            runCatching { client.onInitialize() }
                .onFailure { Log.w(TAG, "Echo onInitialize warning (${plugin.displayName}): ${it.message}") }
            if (client is LoginClient) {
                runCatching { client.setLoginUser(null) }
                    .onFailure { Log.w(TAG, "Echo setLoginUser(null) warning (${plugin.displayName}): ${it.message}") }
            }
            runCatching { client.onExtensionSelected() }
                .onFailure { Log.w(TAG, "Echo onExtensionSelected warning (${plugin.displayName}): ${it.message}") }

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
            publishMusicProviders()

            if (isVideo) {
                EchoVideoSourceAdapter(entry, ioDispatcher)
            } else {
                null
            }
        }
    }

    fun unloadPlugin(pluginId: String) {
        val removed = entryByPluginId.remove(pluginId)
        if (removed != null) {
            loadedEntries.remove(removed.providerId)
            publishMusicProviders()
        }
    }

    private fun publishMusicProviders() {
        val musicList = loadedEntries.values
            .filter { !it.isVideo }
            .map { it.info }
            .sortedBy { it.name.lowercase() }
        _installedMusicProviders.update { musicList }
    }

    // ==================== EchoMusicRuntimeBridge (Music Tab) ====================

    private suspend fun <T> withEchoAuthRetry(entry: LoadedEchoEntry, block: suspend () -> T): T {
        return try {
            block()
        } catch (t: Throwable) {
            val msg = t.message.orEmpty()
            val looksUnauthorized = msg.contains("unauthoriz", ignoreCase = true) ||
                msg.contains("401", ignoreCase = true) ||
                msg.contains("token", ignoreCase = true) ||
                msg.contains("expired", ignoreCase = true) ||
                t.javaClass.simpleName.contains("Unauthorized", ignoreCase = true)
            if (!looksUnauthorized) throw t
            Log.i(TAG, "Echo auth refresh retry for ${entry.plugin.displayName} after: $msg")
            if (entry.client is LoginClient) {
                runCatching { entry.client.setLoginUser(null) }
            }
            runCatching { entry.client.onExtensionSelected() }
            block()
        }
    }

    override suspend fun fetchHome(providerId: String): Result<List<EchoMusicShelf>> = withContext(ioDispatcher) {
        runCatching {
            val entry = loadedEntries[providerId]
                ?: error("Echo music provider $providerId is not loaded")
            val homeClient = entry.client as? HomeFeedClient
                ?: error("${entry.plugin.displayName} does not provide a home feed")
            withEchoAuthRetry(entry) {
                val feed = homeClient.loadHomeFeed()
                val shelves = loadFirstPageShelves(feed)
                convertShelvesToMusicShelves(entry, shelves)
            }
        }
    }

    override suspend fun search(providerId: String, query: String): Result<List<EchoMusicShelf>> =
        withContext(ioDispatcher) {
            runCatching {
                val entry = loadedEntries[providerId]
                    ?: error("Echo music provider $providerId is not loaded")
                val searchClient = entry.client as? SearchFeedClient
                    ?: error("${entry.plugin.displayName} does not support search")
                withEchoAuthRetry(entry) {
                    val feed = searchClient.loadSearchFeed(query)
                    val shelves = loadFirstPageShelves(feed)
                    convertShelvesToMusicShelves(entry, shelves)
                }
            }
        }

    override suspend fun loadCollection(
        providerId: String,
        itemId: String,
        kind: EchoMusicItemKind
    ): Result<EchoMusicCollection> = withContext(ioDispatcher) {
        runCatching {
            val entry = loadedEntries[providerId]
                ?: error("Echo music provider $providerId is not loaded")
            when (kind) {
                EchoMusicItemKind.ALBUM -> {
                    val albumClient = entry.client as? AlbumClient
                        ?: error("${entry.plugin.displayName} does not support albums")
                    val seed = entry.albumCache[itemId] ?: Album(id = itemId, title = itemId)
                    val loaded = runCatching { albumClient.loadAlbum(seed) }.getOrDefault(seed)
                    entry.albumCache[loaded.id] = loaded
                    val tracks = runCatching {
                        albumClient.loadTracks(loaded)?.let { loadFeedTracks(it) }.orEmpty()
                    }.getOrDefault(emptyList())
                    tracks.forEach { entry.trackCache[it.id] = it }
                    val subShelves = runCatching {
                        albumClient.loadFeed(loaded)?.let { loadFirstPageShelves(it) }.orEmpty()
                    }.getOrDefault(emptyList())
                    EchoMusicCollection(
                        id = loaded.id,
                        providerId = providerId,
                        title = loaded.title,
                        subtitle = loaded.subtitle ?: loaded.artists.joinToString(", ") { it.name },
                        description = loaded.description.orEmpty(),
                        artworkUrl = imageUrlOf(loaded.cover),
                        kind = EchoMusicItemKind.ALBUM,
                        tracks = tracks.map { trackToEchoItem(entry, it) },
                        shelves = convertShelvesToMusicShelves(entry, subShelves)
                    )
                }

                EchoMusicItemKind.PLAYLIST -> {
                    val playlistClient = entry.client as? PlaylistClient
                        ?: error("${entry.plugin.displayName} does not support playlists")
                    val seed = entry.playlistCache[itemId]
                        ?: Playlist(id = itemId, title = itemId, isEditable = false)
                    val loaded = runCatching { playlistClient.loadPlaylist(seed) }.getOrDefault(seed)
                    entry.playlistCache[loaded.id] = loaded
                    val tracks = runCatching {
                        loadFeedTracks(playlistClient.loadTracks(loaded))
                    }.getOrDefault(emptyList())
                    tracks.forEach { entry.trackCache[it.id] = it }
                    val subShelves = runCatching {
                        playlistClient.loadFeed(loaded)?.let { loadFirstPageShelves(it) }.orEmpty()
                    }.getOrDefault(emptyList())
                    EchoMusicCollection(
                        id = loaded.id,
                        providerId = providerId,
                        title = loaded.title,
                        subtitle = loaded.subtitle ?: loaded.authors.joinToString(", ") { it.name },
                        description = loaded.description.orEmpty(),
                        artworkUrl = imageUrlOf(loaded.cover),
                        kind = EchoMusicItemKind.PLAYLIST,
                        tracks = tracks.map { trackToEchoItem(entry, it) },
                        shelves = convertShelvesToMusicShelves(entry, subShelves)
                    )
                }

                EchoMusicItemKind.ARTIST -> {
                    val artistClient = entry.client as? ArtistClient
                        ?: error("${entry.plugin.displayName} does not support artists")
                    val seed = entry.artistCache[itemId] ?: Artist(id = itemId, name = itemId)
                    val loaded = runCatching { artistClient.loadArtist(seed) }.getOrDefault(seed)
                    entry.artistCache[loaded.id] = loaded
                    val shelves = runCatching {
                        loadFirstPageShelves(artistClient.loadFeed(loaded))
                    }.getOrDefault(emptyList())
                    val converted = convertShelvesToMusicShelves(entry, shelves)
                    val tracks = converted
                        .flatMap { it.items }
                        .filter { it.kind == EchoMusicItemKind.TRACK }
                        .distinctBy { it.id }
                    EchoMusicCollection(
                        id = loaded.id,
                        providerId = providerId,
                        title = loaded.name,
                        subtitle = loaded.subtitle.orEmpty(),
                        description = loaded.bio.orEmpty(),
                        artworkUrl = imageUrlOf(loaded.cover),
                        kind = EchoMusicItemKind.ARTIST,
                        tracks = tracks,
                        shelves = converted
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
                ?: error("Echo music provider $providerId is not loaded")
            val trackClient = entry.client as? TrackClient
                ?: error("${entry.plugin.displayName} cannot play tracks")
            val seed = entry.trackCache[trackId] ?: Track(id = trackId, title = trackId)
            val fullTrack = runCatching { trackClient.loadTrack(seed, false) }.getOrDefault(seed)
            entry.trackCache[fullTrack.id] = fullTrack

            val serverStreamables = fullTrack.streamables
                .filter { it.type == Streamable.MediaType.Server }
                .ifEmpty { fullTrack.streamables }
                .sortedByDescending { it.quality }

            var bestHttp: Streamable.Source.Http? = null
            for (streamable in serverStreamables) {
                val media = runCatching { trackClient.loadStreamableMedia(streamable, false) }.getOrNull()
                    ?: continue
                if (media is Streamable.Media.Server) {
                    val candidates = media.sources.filterIsInstance<Streamable.Source.Http>()
                        .sortedByDescending { it.quality }
                    val audioFirst = candidates.firstOrNull { !it.isVideo } ?: candidates.firstOrNull()
                    if (audioFirst != null && audioFirst.request.url.isNotBlank()) {
                        bestHttp = audioFirst
                        break
                    }
                }
            }

            val chosen = bestHttp ?: error("No playable stream returned by ${entry.plugin.displayName}")
            val url = chosen.request.url
            val isHls = chosen.type == Streamable.SourceType.HLS || url.contains(".m3u8", ignoreCase = true)
            val codec = when {
                url.contains(".flac", ignoreCase = true) -> "FLAC"
                url.contains(".opus", ignoreCase = true) -> "OPUS"
                url.contains(".mp3", ignoreCase = true) -> "MP3"
                isHls -> "HLS"
                else -> "AAC"
            }

            EchoResolvedAudioStream(
                url = url,
                mimeType = when (codec) {
                    "FLAC" -> "audio/flac"
                    "MP3" -> "audio/mpeg"
                    "OPUS" -> "audio/opus"
                    "HLS" -> "application/x-mpegURL"
                    else -> "audio/mp4"
                },
                bitrateKbps = chosen.quality,
                codec = codec,
                isHls = isHls,
                headers = chosen.request.headers,
                durationSeconds = ((fullTrack.duration ?: 0L) / 1000L).toInt().coerceAtLeast(0),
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
                if (!providerId.isNullOrBlank()) {
                    loadedEntries[providerId]?.takeIf { it.client is LyricsClient }?.let(::add)
                }
                loadedEntries.values
                    .filter { it.client is LyricsClient && it.providerId != providerId }
                    .forEach(::add)
            }
            if (candidates.isEmpty()) return@runCatching null

            val seedTrack = Track(
                id = trackId.orEmpty().ifBlank { "$title::$artist" },
                title = title,
                artists = if (artist.isNotBlank()) listOf(Artist(id = artist, name = artist)) else emptyList()
            )
            for (entry in candidates) {
                val lyricsClient = entry.client as? LyricsClient ?: continue
                val feed = runCatching {
                    lyricsClient.searchTrackLyrics(entry.plugin.internalName, seedTrack)
                }.getOrNull() ?: continue
                val first = runCatching {
                    val tab = feed.notSortTabs.firstOrNull() ?: feed.tabs.firstOrNull()
                    val paged = feed.getPagedData(tab).pagedData
                    loadPagedItems(paged).firstOrNull()
                }.getOrNull() ?: continue
                val loaded = runCatching { lyricsClient.loadLyrics(first) }.getOrDefault(first)
                val parsed = convertLyrics(loaded)
                if (parsed != null) return@runCatching parsed
            }
            null
        }
    }

    private fun convertLyrics(lyrics: Lyrics): EchoResolvedLyrics? {
        return when (val body = lyrics.lyrics) {
            is Lyrics.Timed -> {
                val lines = body.list.map { it.startTime to it.text }.filter { it.second.isNotBlank() }
                if (lines.isNotEmpty()) EchoResolvedLyrics(syncedLines = lines) else null
            }

            is Lyrics.WordByWord -> {
                val lines = body.list.mapNotNull { wordList ->
                    val start = wordList.firstOrNull()?.startTime ?: return@mapNotNull null
                    val text = wordList.joinToString("") { it.text }.trim()
                    if (text.isBlank()) null else start to text
                }
                if (lines.isNotEmpty()) EchoResolvedLyrics(syncedLines = lines) else null
            }

            is Lyrics.Simple -> {
                val plain = body.text.trim()
                if (plain.isNotBlank()) EchoResolvedLyrics(plainLyrics = plain) else null
            }

            null -> null
        }
    }

    private fun convertShelvesToMusicShelves(
        entry: LoadedEchoEntry,
        shelves: List<Shelf>
    ): List<EchoMusicShelf> {
        val out = mutableListOf<EchoMusicShelf>()
        val looseItems = mutableListOf<EchoMusicItem>()
        shelves.forEachIndexed { idx, shelf ->
            when (shelf) {
                is Shelf.Lists.Items -> {
                    val mapped = shelf.list.mapNotNull { mediaToEchoItem(entry, it) }
                    if (mapped.isNotEmpty()) {
                        out.add(
                            EchoMusicShelf(
                                id = "${entry.providerId}_${shelf.id.ifBlank { "items_$idx" }}",
                                title = shelf.title.ifBlank { entry.plugin.displayName },
                                subtitle = shelf.subtitle,
                                items = mapped
                            )
                        )
                    }
                }

                is Shelf.Lists.Tracks -> {
                    val mapped = shelf.list.map { trackToEchoItem(entry, it) }
                    if (mapped.isNotEmpty()) {
                        out.add(
                            EchoMusicShelf(
                                id = "${entry.providerId}_${shelf.id.ifBlank { "tracks_$idx" }}",
                                title = shelf.title.ifBlank { "Tracks" },
                                subtitle = shelf.subtitle,
                                items = mapped
                            )
                        )
                    }
                }

                is Shelf.Item -> {
                    mediaToEchoItem(entry, shelf.media)?.let { looseItems.add(it) }
                }

                is Shelf.Lists.Categories,
                is Shelf.Category -> Unit
            }
        }
        if (looseItems.isNotEmpty()) {
            out.add(
                EchoMusicShelf(
                    id = "${entry.providerId}_results",
                    title = if (out.isEmpty()) entry.plugin.displayName else "More Results",
                    items = looseItems
                )
            )
        }
        return out
    }

    private fun trackToEchoItem(entry: LoadedEchoEntry, track: Track): EchoMusicItem {
        entry.trackCache[track.id] = track
        val artistStr = track.artists.joinToString(", ") { it.name }
        return EchoMusicItem(
            id = track.id,
            providerId = entry.providerId,
            title = track.title.ifBlank { track.id },
            subtitle = track.subtitle ?: artistStr,
            artist = artistStr,
            albumTitle = track.album?.title,
            artworkUrl = imageUrlOf(track.cover),
            durationSeconds = ((track.duration ?: 0L) / 1000L).toInt().coerceAtLeast(0),
            kind = EchoMusicItemKind.TRACK
        )
    }

    private fun mediaToEchoItem(entry: LoadedEchoEntry, item: EchoMediaItem): EchoMusicItem? = when (item) {
        is Track -> trackToEchoItem(entry, item)
        is Album -> {
            entry.albumCache[item.id] = item
            val artistStr = item.artists.joinToString(", ") { it.name }
            EchoMusicItem(
                id = item.id,
                providerId = entry.providerId,
                title = item.title.ifBlank { item.id },
                subtitle = item.subtitle ?: artistStr.ifBlank { "Album" },
                artist = artistStr,
                artworkUrl = imageUrlOf(item.cover),
                kind = EchoMusicItemKind.ALBUM
            )
        }

        is Playlist -> {
            entry.playlistCache[item.id] = item
            val authorStr = item.authors.joinToString(", ") { it.name }
            EchoMusicItem(
                id = item.id,
                providerId = entry.providerId,
                title = item.title.ifBlank { item.id },
                subtitle = item.subtitle ?: authorStr.ifBlank { "Playlist" },
                artist = authorStr,
                artworkUrl = imageUrlOf(item.cover),
                kind = EchoMusicItemKind.PLAYLIST
            )
        }

        is Artist -> {
            entry.artistCache[item.id] = item
            EchoMusicItem(
                id = item.id,
                providerId = entry.providerId,
                title = item.name.ifBlank { item.id },
                subtitle = item.subtitle ?: "Artist",
                artist = item.name,
                artworkUrl = imageUrlOf(item.cover),
                kind = EchoMusicItemKind.ARTIST
            )
        }

        is Radio -> {
            EchoMusicItem(
                id = item.id,
                providerId = entry.providerId,
                title = item.title.ifBlank { item.id },
                subtitle = item.subtitle ?: "Radio",
                artworkUrl = imageUrlOf(item.cover),
                kind = EchoMusicItemKind.RADIO
            )
        }
    }

    // ==================== Real Headless Android WebViewClient for Echo Extensions ====================
    // Matches brahmkshatriya/echo WebViewUtils.kt: supports WebViewRequest.Headers, Cookie, and Evaluate
    // so extensions like Spotify, Deezer, Tidal, and YouTube Music can obtain anonymous bearer/client tokens.

    private val webViewScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private fun createHeadlessWebViewClient(extKey: String): WebViewClient = object : WebViewClient {
        override suspend fun await(
            showWebView: Boolean,
            reason: String,
            request: WebViewRequest<String>
        ): Result<String?> = executeEchoWebViewRequest(extKey, request)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun executeEchoWebViewRequest(
        extKey: String,
        target: WebViewRequest<String>
    ): Result<String?> {
        val stopRegex = target.stopUrlRegex
        val interceptRegex = (target as? WebViewRequest.Headers)?.interceptUrlRegex
        val timeoutMs = target.maxTimeout.coerceIn(15_000L, 35_000L)
        val completion = CompletableDeferred<Result<String?>>()
        val capturedRequests = Collections.synchronizedList(mutableListOf<NetworkRequest>())
        val stopMutex = Mutex()
        val finished = AtomicBoolean(false)
        var webViewRef: WebView? = null

        suspend fun evaluateJsInWebView(webView: WebView, script: String): String? =
            withContext(Dispatchers.Main.immediate) {
                suspendCancellableCoroutine { cont ->
                    try {
                        val wrapped = "(function(){ try { var __r = (function(){ $script })(); return __r === undefined ? null : (typeof __r === 'string' ? __r : JSON.stringify(__r)); } catch(e) { return null; } })()"
                        webView.evaluateJavascript(wrapped) { raw ->
                            val decoded = decodeEvaluateJsResult(raw)
                            if (cont.isActive) cont.resume(decoded)
                        }
                    } catch (_: Throwable) {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }

        fun recordAndCheckStop(webView: WebView, netReq: NetworkRequest) {
            if (finished.get()) return
            if (target is WebViewRequest.Headers) {
                if (interceptRegex == null || interceptRegex.matches(netReq.url) || interceptRegex.containsMatchIn(netReq.url)) {
                    capturedRequests.add(netReq)
                }
            }
            if (stopRegex.find(netReq.url) == null) return

            webViewScope.launch(ioDispatcher) {
                stopMutex.withLock {
                    if (!finished.compareAndSet(false, true)) return@withLock
                    val outcome = runCatching {
                        val snapshot = synchronized(capturedRequests) { capturedRequests.toList() }
                        val headerRes = if (target is WebViewRequest.Headers) {
                            target.onStop(snapshot)
                        } else null
                        val cookieRes = if (target is WebViewRequest.Cookie) {
                            val cookieStr = withContext(Dispatchers.Main.immediate) {
                                runCatching {
                                    CookieManager.getInstance().getCookie(netReq.url)
                                        ?: CookieManager.getInstance().getCookie(target.initialUrl.url)
                                        ?: ""
                                }.getOrDefault("")
                            }
                            target.onStop(netReq, cookieStr)
                        } else null
                        val evalRes = if (target is WebViewRequest.Evaluate) {
                            val jsResult = evaluateJsInWebView(webView, target.javascriptToEvaluate)
                            target.onStop(netReq, jsResult)
                        } else null
                        evalRes ?: cookieRes ?: headerRes
                    }
                    if (!completion.isCompleted) completion.complete(outcome)
                }
            }
        }

        try {
            withContext(Dispatchers.Main.immediate) {
                val cm = CookieManager.getInstance()
                if (target.dontCache) {
                    runCatching { WebStorage.getInstance().deleteAllData() }
                    runCatching {
                        cm.removeAllCookies(null)
                        cm.flush()
                    }
                }
                val wv = WebView(context)
                webViewRef = wv
                cm.setAcceptCookie(true)
                runCatching { cm.setAcceptThirdPartyCookies(wv, true) }

                wv.settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    databaseEnabled = true
                    mediaPlaybackRequiresUserGesture = true
                    loadsImagesAutomatically = false
                    blockNetworkImage = true
                    userAgentString = target.initialUrl.headers.entries
                        .firstOrNull { it.key.equals("user-agent", ignoreCase = true) }
                        ?.value
                        ?: ECHO_WEBVIEW_USER_AGENT
                }

                // JS bridge mirrors fetch() and XMLHttpRequest headers (including Authorization / client-token
                // headers that Android WebView may omit on certain subresource calls) straight into recordAndCheckStop.
                val jsInterceptorBridge = object {
                    @JavascriptInterface
                    fun onHttpRequest(method: String?, url: String?, headersJson: String?) {
                        val u = url?.takeIf { it.startsWith("http", ignoreCase = true) } ?: return
                        val hdrs = LinkedHashMap<String, String>()
                        if (!headersJson.isNullOrBlank()) {
                            runCatching {
                                val obj = JSONObject(headersJson)
                                val it = obj.keys()
                                while (it.hasNext()) {
                                    val k = it.next()
                                    val v = obj.optString(k)
                                    if (v.isNotBlank()) hdrs[k] = v
                                }
                            }
                        }
                        val m = runCatching {
                            NetworkRequest.Method.valueOf((method ?: "GET").uppercase())
                        }.getOrDefault(NetworkRequest.Method.GET)
                        recordAndCheckStop(wv, NetworkRequest(url = u, headers = hdrs, method = m, bodyBase64 = null))
                    }
                }
                wv.addJavascriptInterface(jsInterceptorBridge, "__kestrelEchoNet")

                wv.webViewClient = object : android.webkit.WebViewClient() {
                    override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                        super.onPageStarted(view, url, favicon)
                        if (finished.get()) return
                        view.evaluateJavascript(ECHO_WEBVIEW_SPY_JS, null)
                        if (target is WebViewRequest.Evaluate) {
                            target.javascriptToEvaluateOnPageStart?.let { startJs ->
                                view.evaluateJavascript(startJs, null)
                            }
                        }
                    }

                    override fun shouldInterceptRequest(
                        view: WebView,
                        request: WebResourceRequest
                    ): WebResourceResponse? {
                        val reqUrl = request.url?.toString()
                        if (!reqUrl.isNullOrBlank()) {
                            val method = runCatching {
                                NetworkRequest.Method.valueOf(request.method.uppercase())
                            }.getOrDefault(NetworkRequest.Method.GET)
                            val hdrs = LinkedHashMap<String, String>()
                            request.requestHeaders?.forEach { (k, v) ->
                                if (!k.isNullOrBlank() && !v.isNullOrBlank()) hdrs[k] = v
                            }
                            recordAndCheckStop(view, NetworkRequest(url = reqUrl, headers = hdrs, method = method, bodyBase64 = null))
                        }
                        return super.shouldInterceptRequest(view, request)
                    }

                    override fun onPageFinished(view: WebView, url: String) {
                        super.onPageFinished(view, url)
                        if (!finished.get() && stopRegex.find(url) != null) {
                            recordAndCheckStop(view, NetworkRequest(url = url, headers = target.initialUrl.headers))
                        }
                    }
                }

                val initHeaders = LinkedHashMap<String, String>(target.initialUrl.headers)
                wv.loadUrl(target.initialUrl.url, initHeaders)
            }

            val result = withTimeoutOrNull(timeoutMs) { completion.await() }
            if (result != null) {
                return result
            }

            val snapshot = synchronized(capturedRequests) { capturedRequests.toList() }
            if (target is WebViewRequest.Headers && snapshot.isNotEmpty()) {
                val fallback = runCatching { target.onStop(snapshot) }
                if (fallback.isSuccess && fallback.getOrNull() != null) {
                    return fallback
                }
            }
            Log.w(TAG, "Echo WebView timed out for $extKey after ${timeoutMs}ms (captured ${snapshot.size} requests)")
            return Result.failure(IllegalStateException("Echo WebView timed out after ${timeoutMs}ms"))
        } catch (t: Throwable) {
            return Result.failure(t)
        } finally {
            withContext(Dispatchers.Main.immediate) {
                runCatching {
                    webViewRef?.apply {
                        stopLoading()
                        loadUrl("about:blank")
                        removeJavascriptInterface("__kestrelEchoNet")
                        clearHistory()
                        removeAllViews()
                        destroy()
                    }
                }
            }
        }
    }

    private fun decodeEvaluateJsResult(raw: String?): String? {
        if (raw == null || raw == "null" || raw == "undefined") return null
        return runCatching {
            if (raw.startsWith("\"") && raw.endsWith("\"")) {
                JSONObject("{\"v\":$raw}").optString("v")
            } else {
                raw
            }
        }.getOrDefault(raw)
    }

    // ==================== Class Discovery (AXML + DEX + PM) ====================

    private fun instantiateEchoClient(clazz: Class<*>): ExtensionClient {
        // 1. No-arg constructor
        runCatching {
            val ctor = clazz.getDeclaredConstructor()
            ctor.isAccessible = true
            return ctor.newInstance() as ExtensionClient
        }
        // 2. Context constructor
        runCatching {
            val ctor = clazz.getDeclaredConstructor(Context::class.java)
            ctor.isAccessible = true
            return ctor.newInstance(context) as ExtensionClient
        }
        // 3. Kotlin object singleton INSTANCE
        runCatching {
            val instField = clazz.getDeclaredField("INSTANCE")
            instField.isAccessible = true
            val obj = instField.get(null)
            if (obj is ExtensionClient) return obj
        }
        // 4. Default-args Kotlin synthetic constructor or first public constructor with nulls/defaults
        clazz.declaredConstructors.firstOrNull()?.let { ctor ->
            ctor.isAccessible = true
            val params = ctor.parameterTypes.map { pt ->
                when {
                    Context::class.java.isAssignableFrom(pt) -> context
                    pt == Boolean::class.javaPrimitiveType -> false
                    pt == Int::class.javaPrimitiveType -> 0
                    pt == Long::class.javaPrimitiveType -> 0L
                    pt == Float::class.javaPrimitiveType -> 0f
                    pt == Double::class.javaPrimitiveType -> 0.0
                    else -> null
                }
            }.toTypedArray()
            return ctor.newInstance(*params) as ExtensionClient
        }
        error("No usable constructor found on ${clazz.name}")
    }

    private fun discoverEchoClassNames(apkFile: File, plugin: PluginMetadata): List<String> {
        val found = LinkedHashSet<String>()

        // 1. Parse binary AndroidManifest.xml (AXML) directly from the .eapk/.apk archive.
        //    Official Echo extensions declare `<meta-data android:name="class" android:value="dev.brahmkshatriya.echo.extension.FooExtension"/>`.
        runCatching {
            ZipFile(apkFile).use { zip ->
                val manifestEntry = zip.getEntry("AndroidManifest.xml")
                if (manifestEntry != null) {
                    val bytes = zip.getInputStream(manifestEntry).use { it.readBytes() }
                    extractEchoClassesFromAxml(bytes).forEach { found.add(it) }
                }
            }
        }

        // 2. PackageManager fallback (copy .eapk -> temp .apk because Android PM rejects .eapk filenames).
        runCatching {
            val pmFile = if (apkFile.extension.equals("apk", ignoreCase = true)) {
                apkFile
            } else {
                File(context.cacheDir, "echo_pm_${plugin.internalName.hashCode()}.apk").apply {
                    apkFile.copyTo(this, overwrite = true)
                }
            }
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    pmFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_META_DATA.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(pmFile.absolutePath, PackageManager.GET_META_DATA)
            }
            val meta = info?.applicationInfo?.metaData
            val pkg = info?.packageName.orEmpty()
            for (key in listOf("class", "echo.extension.class", "extension.class", "mainClass")) {
                val raw = meta?.getString(key)?.trim().orEmpty()
                if (raw.isNotBlank()) {
                    val fqcn = when {
                        raw.startsWith(".") && pkg.isNotBlank() -> "$pkg$raw"
                        raw.contains('.') -> raw
                        pkg.isNotBlank() -> "$pkg.$raw"
                        else -> "dev.brahmkshatriya.echo.extension.$raw"
                    }
                    found.add(fqcn)
                }
            }
            if (pmFile != apkFile) pmFile.delete()
        }

        // 3. Direct DEX (`classes*.dex`) class_defs scan — 100% immune to mismatched class names
        //    (e.g. `AniDBExtension`, `ADSpotifyExtension`, `SaavnExtension`, `AndroidED`, `EDExtension`).
        runCatching {
            val dexClasses = scanDexClassNames(apkFile)
            val echoPkgClasses = dexClasses.filter { cls ->
                !cls.contains('$') && (
                    cls.startsWith("dev.brahmkshatriya.echo.extension.") ||
                        cls.endsWith("Extension")
                    )
            }
            // Prioritize classes directly in `dev.brahmkshatriya.echo.extension.*` whose name ends in Extension
            echoPkgClasses
                .sortedWith(
                    compareByDescending<String> { it.startsWith("dev.brahmkshatriya.echo.extension.") }
                        .thenByDescending { it.endsWith("Extension") }
                        .thenBy { it.count { ch -> ch == '.' } }
                )
                .forEach { found.add(it) }
            // Also keep non-inner classes in non-library packages as last resort
            dexClasses
                .filter { cls ->
                    !cls.contains('$') &&
                        !cls.startsWith("kotlin.") &&
                        !cls.startsWith("kotlinx.") &&
                        !cls.startsWith("java.") &&
                        !cls.startsWith("javax.") &&
                        !cls.startsWith("android.") &&
                        !cls.startsWith("androidx.") &&
                        !cls.startsWith("com.google.") &&
                        !cls.startsWith("okhttp3.") &&
                        !cls.startsWith("okio.") &&
                        !cls.startsWith("org.") &&
                        !cls.startsWith("io.ktor.") &&
                        !cls.startsWith("dev.brahmkshatriya.echo.common.")
                }
                .take(80)
                .forEach { found.add(it) }
        }

        // 4. Conventional Echo class name heuristics as final fallback
        val cleanId = plugin.internalName.replace(Regex("[^A-Za-z0-9]"), "")
        val cleanName = plugin.displayName.replace(Regex("[^A-Za-z0-9]"), "")
        for (stem in listOf(cleanName, cleanId).filter { it.isNotBlank() }) {
            val cap = stem.replaceFirstChar { it.uppercaseChar() }
            found.add("dev.brahmkshatriya.echo.extension.${cap}Extension")
            found.add("dev.brahmkshatriya.echo.extension.$cap")
        }

        return found.toList()
    }

    /**
     * Extracts Echo extension class names from the string pool of a binary AndroidManifest.xml (AXML).
     */
    private fun extractEchoClassesFromAxml(bytes: ByteArray): List<String> {
        if (bytes.size < 32) return emptyList()
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val strings = mutableListOf<String>()
        try {
            // Walk chunks starting after 8-byte XML header
            var offset = 8
            while (offset + 8 <= bytes.size) {
                val chunkType = buf.getShort(offset).toInt() and 0xFFFF
                val headerSize = buf.getShort(offset + 2).toInt() and 0xFFFF
                val chunkSize = buf.getInt(offset + 4)
                if (chunkSize <= 0 || offset + chunkSize > bytes.size) break
                if (chunkType == 0x0001) { // RES_STRING_POOL_TYPE
                    val stringCount = buf.getInt(offset + 8)
                    val flags = buf.getInt(offset + 16)
                    val stringsStart = buf.getInt(offset + 20)
                    val isUtf8 = (flags and (1 shl 8)) != 0
                    val offsetsBase = offset + headerSize
                    val dataBase = offset + stringsStart
                    for (i in 0 until stringCount) {
                        val strOffset = buf.getInt(offsetsBase + i * 4)
                        val p = dataBase + strOffset
                        if (p < 0 || p >= bytes.size) continue
                        val str = if (isUtf8) readAxmlUtf8(bytes, p) else readAxmlUtf16(bytes, p)
                        if (str.isNotBlank()) strings.add(str)
                    }
                    break
                }
                offset += chunkSize
            }
        } catch (_: Throwable) {
        }

        val pkg = strings.firstOrNull {
            it.startsWith("dev.brahmkshatriya.echo.extension.") && it.count { c -> c == '.' } >= 4 && !it.endsWith("Extension")
        }
        val candidates = LinkedHashSet<String>()
        for (s in strings) {
            val trimmed = s.trim()
            if (trimmed.startsWith("dev.brahmkshatriya.echo.extension.") &&
                trimmed.substringAfterLast('.').firstOrNull()?.isUpperCase() == true
            ) {
                candidates.add(trimmed)
            } else if (trimmed.startsWith(".") && trimmed.length > 2 && trimmed[1].isUpperCase() && pkg != null) {
                candidates.add("$pkg$trimmed")
            }
        }
        return candidates.toList()
    }

    private fun readAxmlUtf8(bytes: ByteArray, start: Int): String {
        var pos = start
        // char length (1 or 2 bytes)
        if (pos >= bytes.size) return ""
        if ((bytes[pos++].toInt() and 0x80) != 0) pos++
        if (pos >= bytes.size) return ""
        var byteLen = bytes[pos++].toInt() and 0xFF
        if ((byteLen and 0x80) != 0 && pos < bytes.size) {
            byteLen = ((byteLen and 0x7F) shl 8) or (bytes[pos++].toInt() and 0xFF)
        }
        if (byteLen <= 0 || pos + byteLen > bytes.size) return ""
        return String(bytes, pos, byteLen, Charsets.UTF_8)
    }

    private fun readAxmlUtf16(bytes: ByteArray, start: Int): String {
        if (start + 2 > bytes.size) return ""
        var pos = start
        var charLen = (bytes[pos].toInt() and 0xFF) or ((bytes[pos + 1].toInt() and 0xFF) shl 8)
        pos += 2
        if ((charLen and 0x8000) != 0 && pos + 2 <= bytes.size) {
            val low = (bytes[pos].toInt() and 0xFF) or ((bytes[pos + 1].toInt() and 0xFF) shl 8)
            charLen = ((charLen and 0x7FFF) shl 16) or low
            pos += 2
        }
        val byteLen = charLen * 2
        if (byteLen <= 0 || pos + byteLen > bytes.size) return ""
        return String(bytes, pos, byteLen, Charsets.UTF_16LE)
    }

    /**
     * Parses `classes*.dex` headers in pure Kotlin to list every defined class name in the archive.
     */
    private fun scanDexClassNames(apkFile: File): List<String> {
        val result = LinkedHashSet<String>()
        ZipFile(apkFile).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (!entry.name.endsWith(".dex", ignoreCase = true)) continue
                val dex = zip.getInputStream(entry).use { it.readBytes() }
                parseDexDefinedClasses(dex, result)
            }
        }
        return result.toList()
    }

    private fun parseDexDefinedClasses(dex: ByteArray, out: MutableSet<String>) {
        if (dex.size < 112) return
        if (dex[0] != 'd'.code.toByte() || dex[1] != 'e'.code.toByte() || dex[2] != 'x'.code.toByte()) return
        val buf = ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN)
        val stringIdsSize = buf.getInt(56)
        val stringIdsOff = buf.getInt(60)
        val typeIdsSize = buf.getInt(64)
        val typeIdsOff = buf.getInt(68)
        val classDefsSize = buf.getInt(96)
        val classDefsOff = buf.getInt(100)
        if (stringIdsSize <= 0 || typeIdsSize <= 0 || classDefsSize <= 0) return

        for (i in 0 until classDefsSize) {
            val defOff = classDefsOff + i * 32
            if (defOff + 4 > dex.size) break
            val typeIdx = buf.getInt(defOff)
            if (typeIdx < 0 || typeIdx >= typeIdsSize) continue
            val typeOff = typeIdsOff + typeIdx * 4
            if (typeOff + 4 > dex.size) continue
            val strIdx = buf.getInt(typeOff)
            if (strIdx < 0 || strIdx >= stringIdsSize) continue
            val strIdOff = stringIdsOff + strIdx * 4
            if (strIdOff + 4 > dex.size) continue
            val strDataOff = buf.getInt(strIdOff)
            val descriptor = readDexMutf8(dex, strDataOff) ?: continue
            if (descriptor.startsWith("L") && descriptor.endsWith(";")) {
                out.add(descriptor.substring(1, descriptor.length - 1).replace('/', '.'))
            }
        }
    }

    private fun readDexMutf8(dex: ByteArray, startOffset: Int): String? {
        if (startOffset < 0 || startOffset >= dex.size) return null
        var pos = startOffset
        // Skip ULEB128 utf16_size
        var shift = 0
        while (pos < dex.size && shift < 35) {
            val b = dex[pos++].toInt() and 0xFF
            if ((b and 0x80) == 0) break
            shift += 7
        }
        val strStart = pos
        while (pos < dex.size && dex[pos].toInt() != 0) pos++
        if (pos <= strStart) return null
        return String(dex, strStart, pos - strStart, Charsets.UTF_8)
    }

    // ==================== Echo Video SourceProvider Adapter (Home Tab) ====================

    private class EchoVideoSourceAdapter(
        private val entry: LoadedEchoEntry,
        private val ioDispatcher: CoroutineDispatcher
    ) : SourceProvider {

        override val providerId: String = entry.providerId
        override val pluginId: String = entry.plugin.id
        override val name: String = entry.plugin.displayName
        override val language: String = entry.plugin.language
        override val repoType: RepoType = RepoType.ECHO
        override val supportedTypes: Set<MediaType> = buildSet {
            val blob = "${entry.plugin.internalName} ${entry.plugin.displayName} ${entry.plugin.tvTypes.joinToString(" ")}".lowercase()
            if (blob.contains("anime") || blob.contains("anikoto") || blob.contains("anidb")) add(MediaType.ANIME)
            if (blob.contains("iptv") || blob.contains("live")) add(MediaType.LIVE)
            if (blob.contains("movie")) add(MediaType.MOVIE)
            if (blob.contains("drama") || blob.contains("kisskh") || blob.contains("tv") || blob.contains("series")) add(MediaType.TV_SERIES)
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
                val shelves = loadFirstPageShelves(homeClient.loadHomeFeed())
                shelves.mapIndexedNotNull { idx, shelf ->
                    val items = extractMediaItems(shelf).map { mediaToSummary(it) }
                    if (items.isEmpty()) return@mapIndexedNotNull null
                    CatalogRow(
                        id = "${providerId}_row_$idx",
                        providerId = providerId,
                        providerName = name,
                        title = shelf.title.ifBlank { name },
                        items = items,
                        hasNextPage = false
                    )
                }
            }
        }

        override suspend fun search(query: String, page: Int): Result<List<MediaSummary>> = withContext(ioDispatcher) {
            runCatching {
                val searchClient = entry.client as? SearchFeedClient ?: return@runCatching emptyList()
                val shelves = loadFirstPageShelves(searchClient.loadSearchFeed(query))
                shelves.flatMap { extractMediaItems(it) }.map { mediaToSummary(it) }.distinctBy { it.url }
            }
        }

        override suspend fun load(url: String): Result<MediaDetails> = withContext(ioDispatcher) {
            runCatching {
                val defaultType = supportedTypes.firstOrNull() ?: MediaType.TV_SERIES
                when {
                    url.startsWith("album::") -> {
                        val rawId = url.removePrefix("album::")
                        val albumClient = entry.client as? AlbumClient
                        val seed = entry.albumCache[rawId] ?: Album(id = rawId, title = rawId)
                        val loaded = albumClient?.let { runCatching { it.loadAlbum(seed) }.getOrDefault(seed) } ?: seed
                        val tracks = albumClient?.let {
                            runCatching { it.loadTracks(loaded)?.let { f -> loadFeedTracks(f) }.orEmpty() }.getOrDefault(emptyList())
                        }.orEmpty()
                        tracks.forEach { entry.trackCache[it.id] = it }
                        MediaDetails(
                            id = "${providerId}:$rawId",
                            providerId = providerId,
                            providerName = name,
                            title = loaded.title,
                            url = url,
                            type = defaultType,
                            plot = loaded.description ?: loaded.subtitle,
                            posterUrl = imageUrlOf(loaded.cover).takeIf { it.isNotBlank() },
                            episodes = tracks.mapIndexed { idx, t ->
                                Episode(
                                    id = "${providerId}:ep:${t.id}",
                                    name = t.title.ifBlank { "Episode ${idx + 1}" },
                                    episodeNumber = idx + 1,
                                    season = 1,
                                    dataUrl = "track::${t.id}",
                                    posterUrl = imageUrlOf(t.cover).takeIf { it.isNotBlank() },
                                    description = t.description ?: t.subtitle
                                )
                            }
                        )
                    }

                    url.startsWith("playlist::") -> {
                        val rawId = url.removePrefix("playlist::")
                        val playlistClient = entry.client as? PlaylistClient
                        val seed = entry.playlistCache[rawId]
                            ?: Playlist(id = rawId, title = rawId, isEditable = false)
                        val loaded = playlistClient?.let { runCatching { it.loadPlaylist(seed) }.getOrDefault(seed) } ?: seed
                        val tracks = playlistClient?.let {
                            runCatching { loadFeedTracks(it.loadTracks(loaded)) }.getOrDefault(emptyList())
                        }.orEmpty()
                        tracks.forEach { entry.trackCache[it.id] = it }
                        MediaDetails(
                            id = "${providerId}:$rawId",
                            providerId = providerId,
                            providerName = name,
                            title = loaded.title,
                            url = url,
                            type = defaultType,
                            plot = loaded.description ?: loaded.subtitle,
                            posterUrl = imageUrlOf(loaded.cover).takeIf { it.isNotBlank() },
                            episodes = tracks.mapIndexed { idx, t ->
                                Episode(
                                    id = "${providerId}:ep:${t.id}",
                                    name = t.title.ifBlank { "Episode ${idx + 1}" },
                                    episodeNumber = idx + 1,
                                    season = 1,
                                    dataUrl = "track::${t.id}",
                                    posterUrl = imageUrlOf(t.cover).takeIf { it.isNotBlank() },
                                    description = t.description ?: t.subtitle
                                )
                            }
                        )
                    }

                    else -> {
                        val rawId = url.removePrefix("track::")
                        val trackClient = entry.client as? TrackClient
                        val seed = entry.trackCache[rawId] ?: Track(id = rawId, title = rawId)
                        val loaded = trackClient?.let { runCatching { it.loadTrack(seed, false) }.getOrDefault(seed) } ?: seed
                        entry.trackCache[loaded.id] = loaded
                        MediaDetails(
                            id = "${providerId}:${loaded.id}",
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
                                    src.type == Streamable.SourceType.HLS || src.request.url.contains(".m3u8", true) -> StreamFormat.HLS
                                    src.type == Streamable.SourceType.DASH || src.request.url.contains(".mpd", true) -> StreamFormat.DASH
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
                            if (media.url.startsWith("http", ignoreCase = true)) {
                                subtitles.add(
                                    SubtitleTrack(
                                        url = media.url,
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
        private const val ECHO_WEBVIEW_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private const val ECHO_WEBVIEW_SPY_JS = """
            (function(){
              if (window.__kestrelEchoHooked) return;
              window.__kestrelEchoHooked = true;
              function emit(method, url, hdrs) {
                try {
                  var fullUrl = String(url || '');
                  if (fullUrl && fullUrl.indexOf('http') !== 0) {
                    try { fullUrl = new URL(fullUrl, location.href).href; } catch(_) {}
                  }
                  if (window.__kestrelEchoNet && fullUrl) {
                    window.__kestrelEchoNet.onHttpRequest(String(method || 'GET'), fullUrl, JSON.stringify(hdrs || {}));
                  }
                } catch(_) {}
              }
              var origFetch = window.fetch;
              if (origFetch) {
                window.fetch = function(input, init) {
                  try {
                    var url = (typeof input === 'string') ? input : (input && input.url) || '';
                    var method = (init && init.method) || (input && input.method) || 'GET';
                    var hdrs = {};
                    var h = (init && init.headers) || (input && input.headers);
                    if (h) {
                      if (typeof h.forEach === 'function') h.forEach(function(v, k){ hdrs[k] = v; });
                      else if (Array.isArray(h)) h.forEach(function(p){ if (p && p.length >= 2) hdrs[p[0]] = p[1]; });
                      else Object.keys(h).forEach(function(k){ hdrs[k] = String(h[k]); });
                    }
                    emit(method, url, hdrs);
                  } catch(_) {}
                  return origFetch.apply(this, arguments);
                };
              }
              var origOpen = XMLHttpRequest.prototype.open;
              var origSetHdr = XMLHttpRequest.prototype.setRequestHeader;
              var origSend = XMLHttpRequest.prototype.send;
              XMLHttpRequest.prototype.open = function(m, u) {
                this.__keMethod = m; this.__keUrl = u; this.__keHdrs = {};
                return origOpen.apply(this, arguments);
              };
              XMLHttpRequest.prototype.setRequestHeader = function(k, v) {
                if (this.__keHdrs) this.__keHdrs[k] = String(v);
                return origSetHdr.apply(this, arguments);
              };
              XMLHttpRequest.prototype.send = function() {
                emit(this.__keMethod || 'GET', this.__keUrl || '', this.__keHdrs || {});
                return origSend.apply(this, arguments);
              };
            })();
        """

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

        private suspend fun <T : Any> loadPagedItems(paged: PagedData<T>): List<T> =
            runCatching { paged.loadPage(null).data }
                .getOrElse { runCatching { paged.loadAll() }.getOrDefault(emptyList()) }

        private suspend fun loadFirstPageShelves(feed: Feed<Shelf>): List<Shelf> {
            val firstTab = feed.notSortTabs.firstOrNull() ?: feed.tabs.firstOrNull()
            return runCatching {
                val feedData = feed.getPagedData(firstTab)
                loadPagedItems(feedData.pagedData)
            }.getOrDefault(emptyList())
        }

        private suspend fun loadFeedTracks(feed: Feed<Track>): List<Track> {
            val firstTab = feed.notSortTabs.firstOrNull() ?: feed.tabs.firstOrNull()
            return runCatching {
                val feedData = feed.getPagedData(firstTab)
                loadPagedItems(feedData.pagedData)
            }.getOrDefault(emptyList())
        }

        private fun imageUrlOf(holder: ImageHolder?): String = when (holder) {
            is ImageHolder.NetworkRequestImageHolder -> holder.request.url
            is ImageHolder.ResourceUriImageHolder -> holder.uri
            else -> ""
        }
    }
}
