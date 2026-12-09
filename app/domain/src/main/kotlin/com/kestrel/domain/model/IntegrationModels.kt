// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class IntegrationService(
    val displayName: String,
    val shortBadge: String,
    val supportsMetadata: Boolean,
    val supportsTrailers: Boolean,
    val supportsRatingSync: Boolean,
    val supportsDeviceAuth: Boolean,
    val supportsBrowserOAuth: Boolean,
    val supportsApiKey: Boolean,
    val supportsCatalog: Boolean,
    val developerPortalUrl: String,
    val redirectUri: String,
    val setupSteps: List<String>
) {
    ANILIST(
        displayName = "AniList",
        shortBadge = "AL",
        supportsMetadata = true,
        supportsTrailers = true,
        supportsRatingSync = true,
        supportsDeviceAuth = false,
        supportsBrowserOAuth = true,
        supportsApiKey = true,
        supportsCatalog = true,
        developerPortalUrl = "https://anilist.co/settings/developer",
        redirectUri = "kestrel://auth/anilist",
        setupSteps = listOf(
            "Tap 'Open Developer Portal' below and sign in to AniList.",
            "Tap 'Create New Client', name it Kestrel, and paste the Redirect URI: kestrel://auth/anilist",
            "Copy your numeric Client ID into Kestrel, then tap 'Authorize in Browser' (just like CloudStream).",
            "Approve access on AniList — it redirects back automatically and loads your Watching, Completed & Planning lists."
        )
    ),
    TMDB(
        displayName = "TMDB",
        shortBadge = "TMDB",
        supportsMetadata = true,
        supportsTrailers = true,
        supportsRatingSync = true,
        supportsDeviceAuth = false,
        supportsBrowserOAuth = true,
        supportsApiKey = true,
        supportsCatalog = true,
        developerPortalUrl = "https://www.themoviedb.org/settings/api",
        redirectUri = "kestrel://auth/tmdb",
        setupSteps = listOf(
            "Tap 'Open Developer Portal' and log in to TMDB (free account).",
            "Under API -> Request an API Key -> Developer -> copy your API Key (v3) or Read Access Token (v4).",
            "Paste the API Key in Kestrel and tap 'Save & Connect' to unlock Trending movies/shows, HD backdrops & trailers.",
            "Optional: tap 'Authorize in Browser' after saving your API key to sync your personal TMDB Watchlist & Ratings."
        )
    ),
    TRAKT(
        displayName = "Trakt.tv",
        shortBadge = "TRK",
        supportsMetadata = true,
        supportsTrailers = true,
        supportsRatingSync = true,
        supportsDeviceAuth = true,
        supportsBrowserOAuth = true,
        supportsApiKey = true,
        supportsCatalog = true,
        developerPortalUrl = "https://trakt.tv/oauth/applications/new",
        redirectUri = "kestrel://auth/trakt",
        setupSteps = listOf(
            "Tap 'Open Developer Portal' to create a free Trakt API App named Kestrel.",
            "Set Redirect URI to: kestrel://auth/trakt (or urn:ietf:wg:oauth:2.0:oob for TV Device Code).",
            "Paste your Client ID into Kestrel and tap 'Authorize in Browser' or 'TV Device Code'.",
            "Approve Kestrel on Trakt.tv — your Watchlist, History & Trending catalog will appear immediately."
        )
    ),
    MYANIMELIST(
        displayName = "MyAnimeList",
        shortBadge = "MAL",
        supportsMetadata = true,
        supportsTrailers = false,
        supportsRatingSync = true,
        supportsDeviceAuth = false,
        supportsBrowserOAuth = true,
        supportsApiKey = true,
        supportsCatalog = true,
        developerPortalUrl = "https://myanimelist.net/apiconfig",
        redirectUri = "kestrel://auth/mal",
        setupSteps = listOf(
            "Tap 'Open Developer Portal' and click 'Create ID' on MyAnimeList.",
            "Choose App Type 'Android' and enter App Redirect URL: kestrel://auth/mal",
            "Copy your Client ID into Kestrel and tap 'Authorize in Browser' (PKCE OAuth2).",
            "Once approved, your MAL Anime List (Watching, Completed, Plan to Watch) and Top Anime sync automatically."
        )
    ),
    SIMKL(
        displayName = "Simkl",
        shortBadge = "S",
        supportsMetadata = true,
        supportsTrailers = true,
        supportsRatingSync = true,
        supportsDeviceAuth = true,
        supportsBrowserOAuth = true,
        supportsApiKey = true,
        supportsCatalog = true,
        developerPortalUrl = "https://simkl.com/settings/developer/new/",
        redirectUri = "kestrel://auth/simkl",
        setupSteps = listOf(
            "Tap 'Open Developer Portal' and create a new Simkl App named Kestrel.",
            "Set Redirect URL to: kestrel://auth/simkl and copy your Client ID.",
            "Paste your Client ID in Kestrel and tap 'TV Device Code' (PIN) or 'Authorize in Browser'.",
            "Enter the PIN on simkl.com/pin to sync Anime, TV Shows & Movies watchlists."
        )
    ),
    OMDB(
        displayName = "OMDb (IMDb / RT)",
        shortBadge = "OMDb",
        supportsMetadata = true,
        supportsTrailers = false,
        supportsRatingSync = false,
        supportsDeviceAuth = false,
        supportsBrowserOAuth = false,
        supportsApiKey = true,
        supportsCatalog = false,
        developerPortalUrl = "https://www.omdbapi.com/apikey.aspx",
        redirectUri = "",
        setupSteps = listOf(
            "Tap 'Open Developer Portal' and choose the FREE (1,000 daily) plan.",
            "Enter your email, click the activation link in your inbox, and copy your API key.",
            "Paste it below and tap 'Save & Connect' to show IMDb, Rotten Tomatoes & Metacritic ratings."
        )
    ),
    TVDB(
        displayName = "TheTVDB",
        shortBadge = "TVDB",
        supportsMetadata = true,
        supportsTrailers = true,
        supportsRatingSync = false,
        supportsDeviceAuth = false,
        supportsBrowserOAuth = false,
        supportsApiKey = true,
        supportsCatalog = false,
        developerPortalUrl = "https://thetvdb.com/api-information",
        redirectUri = "",
        setupSteps = listOf(
            "Tap 'Open Developer Portal' and sign in to TheTVDB Dashboard.",
            "Create a project key and copy your v4 API Key.",
            "Paste it below and tap 'Save & Connect' for rich series episode metadata."
        )
    ),
    FANART_TV(
        displayName = "Fanart.tv",
        shortBadge = "FAN",
        supportsMetadata = true,
        supportsTrailers = false,
        supportsRatingSync = false,
        supportsDeviceAuth = false,
        supportsBrowserOAuth = false,
        supportsApiKey = true,
        supportsCatalog = false,
        developerPortalUrl = "https://fanart.tv/get-an-api-key/",
        redirectUri = "",
        setupSteps = listOf(
            "Tap 'Open Developer Portal' and register a free Personal API Key.",
            "Paste your API Key below to automatically display HD ClearLogos & Posters on details pages."
        )
    ),
    MDBLIST(
        displayName = "MDBList",
        shortBadge = "MDB",
        supportsMetadata = true,
        supportsTrailers = false,
        supportsRatingSync = false,
        supportsDeviceAuth = false,
        supportsBrowserOAuth = false,
        supportsApiKey = true,
        supportsCatalog = true,
        developerPortalUrl = "https://mdblist.com/preferences/",
        redirectUri = "",
        setupSteps = listOf(
            "Tap 'Open Developer Portal', scroll to API Access, and tap 'New API Key'.",
            "Paste your key below to browse your custom MDBList lists and multi-site scores."
        )
    )
}

@Serializable
enum class IntegrationLibraryStatus(val label: String) {
    WATCHING("Watching"),
    COMPLETED("Completed"),
    PLAN_TO_WATCH("Plan to Watch"),
    ON_HOLD("On-Hold"),
    DROPPED("Dropped"),
    TRENDING("Trending")
}

@Serializable
data class IntegrationCatalogItem(
    val id: String,
    val service: IntegrationService,
    val title: String,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val mediaType: MediaType = MediaType.ANIME,
    val year: Int? = null,
    val scoreText: String? = null,
    val progressText: String? = null,
    val overview: String? = null,
    val externalIds: ExternalMediaIds = ExternalMediaIds(),
    val status: IntegrationLibraryStatus = IntegrationLibraryStatus.TRENDING
)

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
