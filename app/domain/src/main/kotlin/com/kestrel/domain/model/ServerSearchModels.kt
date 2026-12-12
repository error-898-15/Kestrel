// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class PlaybackStartMode {
    FIRST_FOUND,
    WAIT_FOR_MORE
}

@Serializable
enum class PlayerOrientationMode {
    LANDSCAPE,
    AUTO
}

@Serializable
data class ServerSearchSettings(
    val searchAllInstalled: Boolean = false,
    val searchEveryNuvio: Boolean = true,
    val searchEveryStremio: Boolean = true,
    val searchEveryCloudStream: Boolean = false,
    val searchEveryVega: Boolean = false,
    val searchEveryZangetsu: Boolean = false,
    val searchEverySkyStream: Boolean = false,
    val searchEveryHikari: Boolean = false,
    val selectedNuvioIds: Set<String> = emptySet(),
    val selectedStremioIds: Set<String> = emptySet(),
    val selectedCloudStreamIds: Set<String> = emptySet(),
    val selectedVegaIds: Set<String> = emptySet(),
    val selectedZangetsuIds: Set<String> = emptySet(),
    val selectedSkyStreamIds: Set<String> = emptySet(),
    val selectedHikariIds: Set<String> = emptySet(),
    val sameSearchTimeForAll: Boolean = true,
    val globalSearchTimeoutSec: Int = 25,
    val perExtensionTimeoutsSec: Map<String, Int> = emptyMap(),
    val playbackStartMode: PlaybackStartMode = PlaybackStartMode.WAIT_FOR_MORE,
    val alwaysShowServerList: Boolean = true,
    val askWhereToPlay: Boolean = false
)

@Serializable
data class ServerQueryOptions(
    val customQuery: String = "",
    val smartSearch: Boolean = true,
    val searchAcrossProviders: Boolean = true,
    val targetProviderId: String? = null,
    val searchBatches: Boolean = false,
    val resolution: String = "",
    val bestReleases: Boolean = false
)

data class ServerSearchTarget(
    val originProviderId: String,
    val originDataUrl: String,
    val title: String,
    val mediaType: MediaType,
    val year: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val rawMediaUrl: String? = null,
    val queryOptions: ServerQueryOptions = ServerQueryOptions()
)

data class ProviderServerProgress(
    val providerId: String,
    val providerName: String,
    val repoType: RepoType,
    val isFetching: Boolean,
    val streams: List<StreamSource> = emptyList(),
    val subtitles: List<SubtitleTrack> = emptyList(),
    val errorMessage: String? = null,
    val supportsSmartSearch: Boolean = false,
    val smartSearchFilters: List<String> = emptyList(),
    val isTorrentProvider: Boolean = false
)

data class MultiServerResolutionUpdate(
    val providers: List<ProviderServerProgress> = emptyList(),
    val allStreams: List<StreamSource> = emptyList(),
    val allSubtitles: List<SubtitleTrack> = emptyList(),
    val isComplete: Boolean = false,
    val completedCount: Int = 0,
    val totalCount: Int = 0
)
