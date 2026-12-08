// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class IntegrationService(
    val displayName: String,
    val supportsMetadata: Boolean,
    val supportsTrailers: Boolean,
    val supportsRatingSync: Boolean,
    val supportsDeviceAuth: Boolean,
    val supportsApiKey: Boolean
) {
    TMDB("TMDB", true, true, true, false, true),
    ANILIST("AniList", true, true, true, true, true),
    TRAKT("Trakt.tv", true, true, true, true, false),
    MYANIMELIST("MyAnimeList", true, false, true, true, true),
    SIMKL("Simkl", true, true, true, true, true),
    OMDB("OMDb (IMDb / RT)", true, false, false, false, true),
    TVDB("TheTVDB", true, true, false, false, true),
    FANART_TV("Fanart.tv", true, false, false, false, true),
    MDBLIST("MDBList", true, false, false, false, true)
}

@Serializable
data class IntegrationAccount(
    val service: IntegrationService,
    val isEnabled: Boolean = false,
    val isConnected: Boolean = false,
    val username: String = "",
    val avatarUrl: String? = null,
    val apiKey: String = "",
    val accessToken: String = "",
    val refreshToken: String = "",
    val sessionId: String = "",
    val expiresAtEpochMs: Long = 0L,
    val autoSyncRatings: Boolean = true,
    val autoSyncWatchHistory: Boolean = true,
    val useForMetadata: Boolean = true,
    val useForTrailers: Boolean = true,
    val lastSyncedEpochMs: Long? = null,
    val lastError: String? = null
)

@Serializable
data class KestrelDeviceAuthSession(
    val service: IntegrationService,
    val userCode: String,
    val deviceCode: String,
    val verificationUrl: String,
    val intervalSeconds: Int = 5,
    val expiresInSeconds: Int = 600
)

@Serializable
data class ExternalMediaIds(
    val imdbId: String? = null,
    val tmdbId: Int? = null,
    val anilistId: Int? = null,
    val malId: Int? = null,
    val traktId: Int? = null,
    val tvdbId: Int? = null
)

@Serializable
data class SiteScoreBadge(
    val source: String,
    val scoreText: String,
    val normalizedOutOf10: Float
)

@Serializable
data class EnrichedMediaMetadata(
    val externalIds: ExternalMediaIds = ExternalMediaIds(),
    val overview: String? = null,
    val backdropUrl: String? = null,
    val clearLogoUrl: String? = null,
    val trailers: List<TrailerInfo> = emptyList(),
    val siteScores: List<SiteScoreBadge> = emptyList(),
    val userRatingOutOf10: Float? = null,
    val syncedServices: List<IntegrationService> = emptyList()
)

@Serializable
data class UserMediaRating(
    val mediaKey: String,
    val title: String,
    val mediaType: MediaType,
    val year: Int? = null,
    val externalIds: ExternalMediaIds = ExternalMediaIds(),
    val scoreOutOf10: Float,
    val note: String = "",
    val updatedAtEpochMs: Long = 0L,
    val syncedResults: Map<String, String> = emptyMap()
)
