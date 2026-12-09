// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.repository

import com.kestrel.domain.model.AiChatMessage
import com.kestrel.domain.model.AiCuratorPreferences
import com.kestrel.domain.model.AiRecommendedPick
import com.kestrel.domain.model.DiscoveredGitHubRepo
import com.kestrel.domain.model.DiscoveredLanServer
import com.kestrel.domain.model.DiscoveredProviderPreview
import com.kestrel.domain.model.EnrichedMediaMetadata
import com.kestrel.domain.model.HomeServerConfig
import com.kestrel.domain.model.HomeServerType
import com.kestrel.domain.model.IntegrationAccount
import com.kestrel.domain.model.IntegrationCatalogItem
import com.kestrel.domain.model.IntegrationLibraryStatus
import com.kestrel.domain.model.IntegrationService
import com.kestrel.domain.model.KestrelDeviceAuthSession
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.QuickConnectChallenge
import com.kestrel.domain.model.RepoEcosystemCategory
import com.kestrel.domain.model.UserMediaRating
import kotlinx.coroutines.flow.Flow

interface HomeServerRepository {
    val servers: Flow<List<HomeServerConfig>>
    suspend fun registerEnabledServersInRuntime()
    suspend fun discoverLanServers(): List<DiscoveredLanServer>
    suspend fun authenticateAndAddServer(
        name: String,
        type: HomeServerType,
        baseUrl: String,
        username: String,
        passwordOrToken: String,
        useTokenDirectly: Boolean = false
    ): Result<HomeServerConfig>
    suspend fun startQuickConnect(type: HomeServerType, baseUrl: String): Result<QuickConnectChallenge>
    suspend fun pollQuickConnect(
        name: String,
        type: HomeServerType,
        baseUrl: String,
        challenge: QuickConnectChallenge
    ): Result<HomeServerConfig>
    suspend fun refreshServer(serverId: String): Result<HomeServerConfig>
    suspend fun browseServerItems(serverId: String, libraryId: String? = null): Result<List<MediaSummary>>
    suspend fun toggleServerEnabled(serverId: String, enabled: Boolean)
    suspend fun toggleLibraryEnabled(serverId: String, libraryId: String, enabled: Boolean)
    suspend fun updatePlaybackOptions(serverId: String, preferDirectPlay: Boolean, maxBitrateMbps: Int)
    suspend fun removeServer(serverId: String)
}

interface IntegrationRepository {
    val accounts: Flow<List<IntegrationAccount>>
    val ratings: Flow<List<UserMediaRating>>
    suspend fun saveApiKeyOrToken(
        service: IntegrationService,
        apiKey: String,
        accessToken: String = "",
        username: String = ""
    ): Result<IntegrationAccount>
    suspend fun buildBrowserOAuthUrl(
        service: IntegrationService,
        clientIdOverride: String = ""
    ): Result<String>
    suspend fun handleOAuthCallback(callbackUri: String): Result<IntegrationAccount>
    suspend fun startDeviceAuth(service: IntegrationService): Result<KestrelDeviceAuthSession>
    suspend fun pollDeviceAuth(session: KestrelDeviceAuthSession): Result<IntegrationAccount>
    suspend fun disconnect(service: IntegrationService)
    suspend fun updateAccountPreferences(
        service: IntegrationService,
        autoSyncRatings: Boolean,
        autoSyncWatchHistory: Boolean,
        useForMetadata: Boolean,
        useForTrailers: Boolean
    )
    suspend fun fetchConnectedCatalog(
        service: IntegrationService,
        status: IntegrationLibraryStatus = IntegrationLibraryStatus.WATCHING
    ): Result<List<IntegrationCatalogItem>>
    suspend fun enrichMediaDetails(details: MediaDetails): EnrichedMediaMetadata
    suspend fun rateAndSyncMedia(
        details: MediaDetails,
        scoreOutOf10: Float,
        note: String = ""
    ): Result<UserMediaRating>
}

interface AiCuratorRepository {
    val preferences: Flow<AiCuratorPreferences>
    val chatMessages: Flow<List<AiChatMessage>>
    val latestRecommendations: Flow<List<AiRecommendedPick>>
    suspend fun updatePreferences(transform: (AiCuratorPreferences) -> AiCuratorPreferences)
    suspend fun sendMessage(userPrompt: String): Result<AiChatMessage>
    suspend fun generateProactiveRecommendations(triggerNotification: Boolean): Result<List<AiRecommendedPick>>
    suspend fun clearChat()
}

interface GitHubRepoBrowserRepository {
    suspend fun discoverRepositories(
        ecosystem: RepoEcosystemCategory = RepoEcosystemCategory.ALL,
        query: String = "",
        forceRefresh: Boolean = false
    ): Result<List<DiscoveredGitHubRepo>>
    suspend fun addDiscoveredRepo(repo: DiscoveredGitHubRepo): Result<String>
    suspend fun inspectRepoProviders(repo: DiscoveredGitHubRepo): Result<List<DiscoveredProviderPreview>>
    suspend fun installProviderFromBrowser(
        repo: DiscoveredGitHubRepo,
        provider: DiscoveredProviderPreview
    ): Result<Unit>
}
