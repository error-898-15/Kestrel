// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.music.data

import android.content.Context
import com.kestrel.core.download.HighSpeedDownloadManager
import com.kestrel.domain.model.DownloadStatus
import com.kestrel.domain.model.DownloadTask
import com.kestrel.feature.music.model.AudioQualityOption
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
    private val highSpeedDownloadManager: HighSpeedDownloadManager,
    private val json: Json
) {
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateFile by lazy { File(context.filesDir, "kestrel_music_state.json") }

    private val _likedTracks = MutableStateFlow<List<MusicTrack>>(emptyList())
    val likedTracks: StateFlow<List<MusicTrack>> = _likedTracks.asStateFlow()

    private val _recentTracks = MutableStateFlow<List<MusicTrack>>(emptyList())
    val recentTracks: StateFlow<List<MusicTrack>> = _recentTracks.asStateFlow()

    val musicDownloads: Flow<List<DownloadTask>> = highSpeedDownloadManager.downloads
        .map { list -> list.filter { it.providerId == HighSpeedDownloadManager.MUSIC_PROVIDER_ID } }

    init {
        ioScope.launch { loadPersistedUserState() }
    }

    suspend fun fetchHome(
        browseId: String = "FEmusic_home",
        params: String? = null,
        forceRefresh: Boolean = false
    ): Result<MusicHomeResponse> =
        youTubeMusicClient.fetchHome(browseId = browseId, params = params, forceRefresh = forceRefresh)

    suspend fun getSearchSuggestions(query: String): List<String> =
        youTubeMusicClient.getSearchSuggestions(query)

    suspend fun fetchHomeContinuation(continuationToken: String, pageIndex: Int): Result<MusicHomeResponse> =
        youTubeMusicClient.fetchHomeContinuation(continuationToken = continuationToken, pageIndex = pageIndex)

    suspend fun search(query: String, filter: MusicSearchFilter): Result<List<MusicShelf>> =
        youTubeMusicClient.search(query = query, filter = filter)

    suspend fun searchPaged(query: String, filter: MusicSearchFilter): Result<MusicSearchResponse> =
        youTubeMusicClient.searchPaged(query = query, filter = filter)

    suspend fun fetchCollection(browseId: String, params: String? = null): Result<MusicCollectionDetail> =
        youTubeMusicClient.fetchCollection(browseId = browseId, params = params)

    suspend fun fetchUpNextAndRelated(videoId: String, playlistId: String? = null): Result<MusicUpNextResult> =
        youTubeMusicClient.fetchUpNextAndRelated(videoId = videoId, playlistId = playlistId)

    suspend fun fetchMixForTrack(videoId: String): Result<MusicUpNextResult> =
        youTubeMusicClient.fetchUpNextAndRelated(videoId = videoId, playlistId = "RDAMVM$videoId")

    suspend fun resolveStreams(
        videoId: String,
        excludeClients: Set<String> = emptySet()
    ): Result<ResolvedMusicStreams> =
        youTubeMusicClient.resolveStreams(
            videoId = videoId,
            excludeClients = excludeClients
        )

    suspend fun resolveMusicVideoForTrack(
        track: MusicTrack,
        excludeClients: Set<String> = emptySet()
    ): Result<ResolvedMusicStreams> =
        youTubeMusicClient.resolveMusicVideoForTrack(
            track = track,
            excludeClients = excludeClients
        )

    suspend fun fetchLyrics(track: MusicTrack): LyricsState =
        lyricsClient.fetchLyrics(
            videoId = track.videoId,
            title = track.title,
            artist = track.artist,
            durationSeconds = track.durationSeconds
        )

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
        return youTubeMusicClient.resolveStreams(track.videoId).mapCatching { resolved ->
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
}
