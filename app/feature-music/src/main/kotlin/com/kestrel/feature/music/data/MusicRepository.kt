// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.music.data

import android.content.Context
import com.kestrel.core.download.HighSpeedDownloadManager
import com.kestrel.domain.model.DownloadStatus
import com.kestrel.domain.model.DownloadTask
import com.kestrel.domain.repository.EchoMusicItem
import com.kestrel.domain.repository.EchoMusicItemKind
import com.kestrel.domain.repository.EchoMusicProviderInfo
import com.kestrel.domain.repository.EchoMusicRuntimeBridge
import com.kestrel.domain.repository.EchoMusicShelf
import com.kestrel.feature.music.model.AudioQualityOption
import com.kestrel.feature.music.model.MusicCardItem
import com.kestrel.feature.music.model.MusicItemType
import com.kestrel.feature.music.model.SyncLyricLine
import com.kestrel.feature.music.model.LyricsState
import com.kestrel.feature.music.model.MusicCollectionDetail
import com.kestrel.feature.music.model.MusicSearchFilter
import com.kestrel.feature.music.model.MusicShelf
import com.kestrel.feature.music.model.MusicTrack
import com.kestrel.feature.music.model.ResolvedMusicStreams
import com.kestrel.feature.music.remote.LyricsClient
import com.kestrel.feature.music.remote.MusicHomeResponse
import com.kestrel.feature.music.remote.MusicSearchResponse
import com.kestrel.feature.music.remote.MusicUpNextResult
import com.kestrel.feature.music.remote.YouTubeMusicClient
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class SavedTrackDto(
    val videoId: String,
    val title: String,
    val artist: String,
    val artistId: String? = null,
    val albumTitle: String? = null,
    val albumId: String? = null,
    val thumbnailUrl: String = "",
    val durationSeconds: Int = 0
) {
    fun toDomain(): MusicTrack = MusicTrack(
        videoId = videoId,
        title = title,
        artist = artist,
        artistId = artistId,
        albumTitle = albumTitle,
        albumId = albumId,
        thumbnailUrl = thumbnailUrl,
        durationSeconds = durationSeconds
    )
}

@Serializable
private data class PersistedMusicUserState(
    val likedTracks: List<SavedTrackDto> = emptyList(),
    val recentTracks: List<SavedTrackDto> = emptyList()
)

@Singleton
class MusicRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val youTubeMusicClient: YouTubeMusicClient,
    private val lyricsClient: LyricsClient,
    private val echoMusicBridge: EchoMusicRuntimeBridge,
    private val highSpeedDownloadManager: HighSpeedDownloadManager,
    private val json: Json
) {
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateFile by lazy { File(context.filesDir, "kestrel_music_state.json") }

    private val _likedTracks = MutableStateFlow<List<MusicTrack>>(emptyList())
    val likedTracks: StateFlow<List<MusicTrack>> = _likedTracks.asStateFlow()

    private val _recentTracks = MutableStateFlow<List<MusicTrack>>(emptyList())
    val recentTracks: StateFlow<List<MusicTrack>> = _recentTracks.asStateFlow()

    private val echoTrackMetaCache = ConcurrentHashMap<String, EchoMusicItem>()

    val echoMusicProviders: StateFlow<List<EchoMusicProviderInfo>> = echoMusicBridge.installedMusicProviders

    val musicDownloads: Flow<List<DownloadTask>> = highSpeedDownloadManager.downloads
        .map { list -> list.filter { it.providerId == HighSpeedDownloadManager.MUSIC_PROVIDER_ID } }

    init {
        ioScope.launch { loadPersistedUserState() }
    }

    suspend fun fetchHome(
        browseId: String = "FEmusic_home",
        params: String? = null,
        forceRefresh: Boolean = false,
        echoProviderId: String? = null
    ): Result<MusicHomeResponse> {
        if (!echoProviderId.isNullOrBlank()) {
            return echoMusicBridge.fetchHome(echoProviderId).map { echoShelves ->
                MusicHomeResponse(
                    shelves = echoShelves.map { it.toMusicShelf() },
                    chips = emptyList(),
                    continuationToken = null
                )
            }
        }
        return youTubeMusicClient.fetchHome(browseId = browseId, params = params, forceRefresh = forceRefresh)
    }

    suspend fun getSearchSuggestions(query: String): List<String> =
        youTubeMusicClient.getSearchSuggestions(query)

    suspend fun fetchHomeContinuation(continuationToken: String, pageIndex: Int): Result<MusicHomeResponse> =
        youTubeMusicClient.fetchHomeContinuation(continuationToken = continuationToken, pageIndex = pageIndex)

    suspend fun search(
        query: String,
        filter: MusicSearchFilter,
        echoProviderId: String? = null
    ): Result<List<MusicShelf>> {
        if (!echoProviderId.isNullOrBlank()) {
            return echoMusicBridge.search(echoProviderId, query).map { list ->
                list.map { it.toMusicShelf() }
            }
        }
        return youTubeMusicClient.search(query = query, filter = filter)
    }

    suspend fun searchPaged(query: String, filter: MusicSearchFilter): Result<MusicSearchResponse> =
        youTubeMusicClient.searchPaged(query = query, filter = filter)

    suspend fun fetchCollection(browseId: String, params: String? = null): Result<MusicCollectionDetail> {
        if (browseId.startsWith(ECHO_COLLECTION_PREFIX)) {
            val parts = browseId.removePrefix(ECHO_COLLECTION_PREFIX).split("::", limit = 3)
            val providerId = parts.getOrNull(0).orEmpty()
            val kindName = parts.getOrNull(1).orEmpty()
            val itemId = parts.getOrNull(2).orEmpty()
            val kind = runCatching { EchoMusicItemKind.valueOf(kindName) }.getOrDefault(EchoMusicItemKind.PLAYLIST)
            return echoMusicBridge.loadCollection(providerId, itemId, kind).map { col ->
                MusicCollectionDetail(
                    browseId = browseId,
                    title = col.title,
                    subtitle = col.subtitle,
                    description = col.description,
                    thumbnailUrl = col.artworkUrl,
                    itemType = when (col.kind) {
                        EchoMusicItemKind.ALBUM -> MusicItemType.ALBUM
                        EchoMusicItemKind.ARTIST -> MusicItemType.ARTIST
                        else -> MusicItemType.PLAYLIST
                    },
                    tracks = col.tracks.map { it.toMusicTrack() },
                    shelves = col.shelves.map { it.toMusicShelf() }
                )
            }
        }
        return youTubeMusicClient.fetchCollection(browseId = browseId, params = params)
    }

    private suspend fun findYtmMatchForEchoTrack(
        videoId: String,
        providerId: String,
        trackId: String
    ): Pair<EchoMusicItem, String>? {
        val meta = echoTrackMetaCache[videoId]
            ?: echoMusicBridge.resolveTrackMetadata(providerId, trackId)?.also {
                echoTrackMetaCache[videoId] = it
            }
            ?: return null
        val query = listOf(meta.title, meta.artist)
            .filter { it.isNotBlank() && it != trackId }
            .joinToString(" ")
            .trim()
        if (query.isBlank()) return null
        val shelves = youTubeMusicClient.search(query, MusicSearchFilter.SONGS).getOrNull().orEmpty()
        val matchedId = shelves.asSequence()
            .flatMap { it.items.asSequence() }
            .firstOrNull { !it.videoId.isNullOrBlank() }
            ?.videoId
            ?: return null
        return meta to matchedId
    }

    suspend fun fetchUpNextAndRelated(videoId: String, playlistId: String? = null): Result<MusicUpNextResult> {
        if (videoId.startsWith(ECHO_TRACK_PREFIX)) {
            val parts = videoId.removePrefix(ECHO_TRACK_PREFIX).split("::", limit = 2)
            val providerId = parts.getOrNull(0).orEmpty()
            val trackId = parts.getOrNull(1).orEmpty()
            val match = findYtmMatchForEchoTrack(videoId, providerId, trackId)
            if (match != null) {
                return youTubeMusicClient.fetchUpNextAndRelated(videoId = match.second, playlistId = null)
            }
            return Result.success(MusicUpNextResult())
        }
        return youTubeMusicClient.fetchUpNextAndRelated(videoId = videoId, playlistId = playlistId)
    }

    suspend fun fetchMixForTrack(videoId: String): Result<MusicUpNextResult> {
        if (videoId.startsWith(ECHO_TRACK_PREFIX)) {
            return fetchUpNextAndRelated(videoId, null)
        }
        return youTubeMusicClient.fetchUpNextAndRelated(videoId = videoId, playlistId = "RDAMVM$videoId")
    }

    suspend fun resolveStreams(
        videoId: String,
        excludeClients: Set<String> = emptySet()
    ): Result<ResolvedMusicStreams> {
        if (videoId.startsWith(ECHO_TRACK_PREFIX)) {
            val parts = videoId.removePrefix(ECHO_TRACK_PREFIX).split("::", limit = 2)
            val providerId = parts.getOrNull(0).orEmpty()
            val trackId = parts.getOrNull(1).orEmpty()
            val direct = echoMusicBridge.resolveStream(providerId, trackId)
            val directStream = direct.getOrNull()
            if (directStream != null && directStream.url.isNotBlank()) {
                val option = AudioQualityOption(
                    itag = 0,
                    label = if (directStream.bitrateKbps > 0) "${directStream.bitrateKbps} kbps ${directStream.codec}" else directStream.codec,
                    subtitle = "Echo Stream",
                    codec = directStream.codec,
                    bitrateKbps = directStream.bitrateKbps.coerceAtLeast(128),
                    mimeType = directStream.mimeType ?: "audio/mp4",
                    url = directStream.url,
                    isHiRes = directStream.bitrateKbps >= 256 || directStream.codec.equals("FLAC", true),
                    isHls = directStream.isHls
                )
                return Result.success(
                    ResolvedMusicStreams(
                        videoId = videoId,
                        audioUrl = if (directStream.isHls) null else directStream.url,
                        audioHlsUrl = if (directStream.isHls) directStream.url else null,
                        audioMimeType = directStream.mimeType,
                        audioBitrateKbps = directStream.bitrateKbps,
                        audioCodec = directStream.codec,
                        audioQualityOptions = listOf(option),
                        requestHeaders = directStream.headers,
                        clientTag = "ECHO:$providerId",
                        durationSeconds = directStream.durationSeconds,
                        title = directStream.title,
                        author = directStream.artist,
                        thumbnailUrl = directStream.artworkUrl
                    )
                )
            }

            val ytmMatch = findYtmMatchForEchoTrack(videoId, providerId, trackId)
            if (ytmMatch != null) {
                val (meta, matchedVideoId) = ytmMatch
                val resolvedFallback = youTubeMusicClient.resolveStreams(
                    videoId = matchedVideoId,
                    excludeClients = excludeClients
                )
                if (resolvedFallback.isSuccess) {
                    return resolvedFallback.map { stream ->
                        stream.copy(
                            videoId = videoId,
                            title = meta.title.ifBlank { stream.title.orEmpty() },
                            author = meta.artist.ifBlank { stream.author.orEmpty() },
                            thumbnailUrl = meta.artworkUrl.ifBlank { stream.thumbnailUrl },
                            durationSeconds = if (meta.durationSeconds > 0) meta.durationSeconds else stream.durationSeconds
                        )
                    }
                }
            }
            return Result.failure(
                direct.exceptionOrNull() ?: IllegalStateException("No playable stream available for $providerId")
            )
        }
        return youTubeMusicClient.resolveStreams(
            videoId = videoId,
            excludeClients = excludeClients
        )
    }

    suspend fun resolveMusicVideoForTrack(
        track: MusicTrack,
        excludeClients: Set<String> = emptySet()
    ): Result<ResolvedMusicStreams> =
        youTubeMusicClient.resolveMusicVideoForTrack(
            track = track,
            excludeClients = excludeClients
        )

    suspend fun fetchLyrics(track: MusicTrack): LyricsState {
        val echoProviderId = if (track.videoId.startsWith(ECHO_TRACK_PREFIX)) {
            track.videoId.removePrefix(ECHO_TRACK_PREFIX).substringBefore("::")
        } else {
            null
        }
        val rawTrackId = if (track.videoId.startsWith(ECHO_TRACK_PREFIX)) {
            track.videoId.removePrefix(ECHO_TRACK_PREFIX).substringAfter("::", "")
        } else {
            null
        }
        val echoLyrics = runCatching {
            echoMusicBridge.fetchLyrics(
                providerId = echoProviderId,
                trackId = rawTrackId,
                title = track.title,
                artist = track.artist
            ).getOrNull()
        }.getOrNull()
        if (echoLyrics != null && (echoLyrics.syncedLines.isNotEmpty() || !echoLyrics.plainLyrics.isNullOrBlank())) {
            return LyricsState(
                videoId = track.videoId,
                isLoading = false,
                syncedLines = echoLyrics.syncedLines.map { (ts, line) -> SyncLyricLine(ts, line) },
                plainLyrics = echoLyrics.plainLyrics
            )
        }
        return lyricsClient.fetchLyrics(
            videoId = track.videoId,
            title = track.title,
            artist = track.artist,
            durationSeconds = track.durationSeconds
        )
    }

    fun findCompletedDownload(videoId: String): DownloadTask? =
        highSpeedDownloadManager.findCompletedMusicDownload(videoId)

    fun toOfflineTrack(task: DownloadTask): MusicTrack = MusicTrack(
        videoId = task.mediaId,
        title = task.title,
        artist = task.episodeLabel?.ifBlank { "Offline Track" } ?: "Offline Track",
        thumbnailUrl = task.posterUrl.orEmpty(),
        isDownloaded = task.status == DownloadStatus.COMPLETED,
        localFilePath = task.localFilePath.takeIf { it.isNotBlank() && File(it).exists() },
        localSizeBytes = task.totalBytes.coerceAtLeast(task.downloadedBytes)
    )

    suspend fun downloadTrack(
        track: MusicTrack,
        preferredQuality: AudioQualityOption? = null
    ): Result<DownloadTask> {
        highSpeedDownloadManager.findCompletedMusicDownload(track.videoId)?.let { existing ->
            if (preferredQuality == null) {
                return Result.success(existing)
            } else {
                highSpeedDownloadManager.deleteMusicDownloadByVideoId(track.videoId)
            }
        }
        return resolveStreams(track.videoId).mapCatching { resolved ->
            val downloadableOptions = resolved.audioQualityOptions.filterNot { it.isHls }
            val selectedOpt = preferredQuality?.takeUnless { it.isHls }?.let { pref ->
                downloadableOptions.firstOrNull { it.itag == pref.itag && it.itag != 0 }
                    ?: downloadableOptions.firstOrNull {
                        it.codec == pref.codec && it.bitrateKbps == pref.bitrateKbps
                    }
                    ?: pref
            } ?: downloadableOptions.firstOrNull()

            val audioUrl = selectedOpt?.url
                ?: resolved.audioUrl?.takeUnless {
                    it.contains(".m3u8", ignoreCase = true) ||
                        it.contains("hls_playlist", ignoreCase = true) ||
                        it.contains("hls_variant", ignoreCase = true)
                }
                ?: error("No downloadable Hi-Res audio stream available")
            val codec = selectedOpt?.codec ?: resolved.audioCodec
            val kbps = selectedOpt?.bitrateKbps ?: resolved.audioBitrateKbps
            val isHiRes = selectedOpt?.isHiRes ?: (kbps >= 145 || codec.equals("OPUS", true))
            val qualityLabel = if (isHiRes) {
                "Hi-Res • ${kbps} kbps $codec"
            } else if (kbps > 0) {
                "${kbps} kbps $codec"
            } else {
                "Hi-Res Audio"
            }
            highSpeedDownloadManager.enqueueMusicDownload(
                videoId = track.videoId,
                title = track.title.ifBlank { resolved.title ?: "Unknown Track" },
                artistName = track.artist.ifBlank { resolved.author ?: "Unknown Artist" },
                artworkUrl = track.thumbnailUrl.ifBlank { resolved.thumbnailUrl },
                streamUrl = audioUrl,
                qualityLabel = qualityLabel,
                headers = resolved.requestHeaders,
                mimeType = selectedOpt?.mimeType ?: resolved.audioMimeType
            )
        }
    }

    fun pauseDownload(taskId: String) = highSpeedDownloadManager.pauseDownload(taskId)
    fun resumeDownload(taskId: String) = highSpeedDownloadManager.resumeDownload(taskId)
    fun retryDownload(taskId: String) = highSpeedDownloadManager.retryDownload(taskId)
    fun deleteDownloadByVideoId(videoId: String) = highSpeedDownloadManager.deleteMusicDownloadByVideoId(videoId)
    fun deleteDownload(taskId: String) = highSpeedDownloadManager.deleteDownload(taskId)

    fun isLiked(videoId: String): Boolean = _likedTracks.value.any { it.videoId == videoId }

    fun toggleLike(track: MusicTrack): Boolean {
        var nowLiked = false
        _likedTracks.update { current ->
            if (current.any { it.videoId == track.videoId }) {
                nowLiked = false
                current.filterNot { it.videoId == track.videoId }
            } else {
                nowLiked = true
                listOf(track) + current
            }
        }
        savePersistedUserStateAsync()
        return nowLiked
    }

    fun recordPlayed(track: MusicTrack) {
        _recentTracks.update { current ->
            (listOf(track) + current.filterNot { it.videoId == track.videoId }).take(40)
        }
        savePersistedUserStateAsync()
    }

    private fun loadPersistedUserState() {
        runCatching {
            if (!stateFile.exists()) return
            val decoded = json.decodeFromString<PersistedMusicUserState>(stateFile.readText())
            _likedTracks.value = decoded.likedTracks.map { it.toDomain() }
            _recentTracks.value = decoded.recentTracks.map { it.toDomain() }
        }
    }

    private fun savePersistedUserStateAsync() {
        val snapshot = PersistedMusicUserState(
            likedTracks = _likedTracks.value.map {
                SavedTrackDto(
                    videoId = it.videoId,
                    title = it.title,
                    artist = it.artist,
                    artistId = it.artistId,
                    albumTitle = it.albumTitle,
                    albumId = it.albumId,
                    thumbnailUrl = it.thumbnailUrl,
                    durationSeconds = it.durationSeconds
                )
            },
            recentTracks = _recentTracks.value.map {
                SavedTrackDto(
                    videoId = it.videoId,
                    title = it.title,
                    artist = it.artist,
                    artistId = it.artistId,
                    albumTitle = it.albumTitle,
                    albumId = it.albumId,
                    thumbnailUrl = it.thumbnailUrl,
                    durationSeconds = it.durationSeconds
                )
            }
        )
        ioScope.launch {
            runCatching {
                stateFile.writeText(json.encodeToString(PersistedMusicUserState.serializer(), snapshot))
            }
        }
    }

    private fun EchoMusicShelf.toMusicShelf(): MusicShelf = MusicShelf(
        id = id,
        title = title,
        strapline = subtitle,
        items = items.map { it.toMusicCardItem() }
    )

    private fun EchoMusicItem.toMusicCardItem(): MusicCardItem = when (kind) {
        EchoMusicItemKind.TRACK,
        EchoMusicItemKind.RADIO -> {
            val fullId = "$ECHO_TRACK_PREFIX$providerId::$id"
            echoTrackMetaCache[fullId] = this
            MusicCardItem(
                id = fullId,
                title = title,
                subtitle = subtitle.ifBlank { artist },
                thumbnailUrl = artworkUrl,
                type = MusicItemType.SONG,
                videoId = fullId,
                durationSeconds = durationSeconds
            )
        }
        EchoMusicItemKind.ALBUM -> MusicCardItem(
            id = "$ECHO_COLLECTION_PREFIX$providerId::ALBUM::$id",
            title = title,
            subtitle = subtitle.ifBlank { artist },
            thumbnailUrl = artworkUrl,
            type = MusicItemType.ALBUM,
            browseId = "$ECHO_COLLECTION_PREFIX$providerId::ALBUM::$id"
        )
        EchoMusicItemKind.PLAYLIST -> MusicCardItem(
            id = "$ECHO_COLLECTION_PREFIX$providerId::PLAYLIST::$id",
            title = title,
            subtitle = subtitle.ifBlank { artist },
            thumbnailUrl = artworkUrl,
            type = MusicItemType.PLAYLIST,
            browseId = "$ECHO_COLLECTION_PREFIX$providerId::PLAYLIST::$id"
        )
        EchoMusicItemKind.ARTIST -> MusicCardItem(
            id = "$ECHO_COLLECTION_PREFIX$providerId::ARTIST::$id",
            title = title,
            subtitle = subtitle,
            thumbnailUrl = artworkUrl,
            type = MusicItemType.ARTIST,
            browseId = "$ECHO_COLLECTION_PREFIX$providerId::ARTIST::$id"
        )
    }

    private fun EchoMusicItem.toMusicTrack(): MusicTrack {
        val fullId = "$ECHO_TRACK_PREFIX$providerId::$id"
        echoTrackMetaCache[fullId] = this
        return MusicTrack(
            videoId = fullId,
            title = title,
            artist = artist.ifBlank { subtitle.ifBlank { "Echo Artist" } },
            albumTitle = albumTitle,
            thumbnailUrl = artworkUrl,
            durationSeconds = durationSeconds
        )
    }

    companion object {
        const val ECHO_TRACK_PREFIX = "echo::"
        const val ECHO_COLLECTION_PREFIX = "echo_col::"
    }
}
