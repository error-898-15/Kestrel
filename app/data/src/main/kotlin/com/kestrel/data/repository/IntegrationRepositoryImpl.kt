// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.repository

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.kestrel.core.di.IoDispatcher
import com.kestrel.domain.model.EnrichedMediaMetadata
import com.kestrel.domain.model.ExternalMediaIds
import com.kestrel.domain.model.IntegrationAccount
import com.kestrel.domain.model.IntegrationCatalogItem
import com.kestrel.domain.model.IntegrationLibraryStatus
import com.kestrel.domain.model.IntegrationService
import com.kestrel.domain.model.KestrelDeviceAuthSession
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.SiteScoreBadge
import com.kestrel.domain.model.TrailerInfo
import com.kestrel.domain.model.UserMediaRating
import com.kestrel.domain.repository.IntegrationRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

private val Context.integrationsDataStore by preferencesDataStore(name = "kestrel_integrations_auth")

@Singleton
class IntegrationRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val json: Json,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : IntegrationRepository {

    private val accountsKey = stringPreferencesKey("accounts_json")
    private val ratingsKey = stringPreferencesKey("ratings_json")
    private val malPkceKey = stringPreferencesKey("mal_pkce_verifier")

    override val accounts: Flow<List<IntegrationAccount>> = context.integrationsDataStore.data.map { prefs ->
        val raw = prefs[accountsKey].orEmpty()
        val stored = if (raw.isBlank()) emptyList()
        else runCatching { json.decodeFromString<List<IntegrationAccount>>(raw) }.getOrDefault(emptyList())
        val byService = stored.associateBy { it.service }
        IntegrationService.entries.map { svc -> byService[svc] ?: IntegrationAccount(service = svc) }
    }

    override val ratings: Flow<List<UserMediaRating>> = context.integrationsDataStore.data.map { prefs ->
        val raw = prefs[ratingsKey].orEmpty()
        if (raw.isBlank()) emptyList()
        else runCatching { json.decodeFromString<List<UserMediaRating>>(raw) }.getOrDefault(emptyList())
    }

    override suspend fun saveApiKeyOrToken(
        service: IntegrationService,
        apiKey: String,
        accessToken: String,
        username: String
    ): Result<IntegrationAccount> = withContext(ioDispatcher) {
        runCatching {
            val cleanKey = apiKey.trim()
            val cleanToken = accessToken.trim()
            require(cleanKey.isNotBlank() || cleanToken.isNotBlank()) {
                "Enter an API Key / Client ID or Access Token for ${service.displayName}"
            }
            val current = accounts.first().firstOrNull { it.service == service } ?: IntegrationAccount(service)
            val verifiedProfile = verifyCredentialsAndFetchProfile(service, cleanKey, cleanToken)
            val updated = current.copy(
                isEnabled = true,
                isConnected = true,
                apiKey = cleanKey.ifBlank { current.apiKey },
                accessToken = cleanToken.ifBlank { current.accessToken },
                username = verifiedProfile.first.ifBlank { username.ifBlank { current.username.ifBlank { "Connected" } } },
                avatarUrl = verifiedProfile.second ?: current.avatarUrl,
                lastSyncedEpochMs = System.currentTimeMillis(),
                lastError = null
            )
            upsertAccount(updated)
            updated
        }
    }

    /**
     * Generates a 1-tap CloudStream-style Browser OAuth URL that redirects straight back into Kestrel
     * via `kestrel://auth/{provider}`!
     */
    override suspend fun buildBrowserOAuthUrl(
        service: IntegrationService,
        clientIdOverride: String
    ): Result<String> = withContext(ioDispatcher) {
        runCatching {
            val existing = accounts.first().firstOrNull { it.service == service } ?: IntegrationAccount(service)
            val clientId = clientIdOverride.trim().ifBlank { existing.apiKey.trim() }
            if (clientIdOverride.isNotBlank() && clientIdOverride.trim() != existing.apiKey) {
                upsertAccount(existing.copy(apiKey = clientIdOverride.trim()))
            }

            when (service) {
                IntegrationService.ANILIST -> {
                    require(clientId.isNotBlank()) {
                        "Paste your AniList Client ID first (tap 'Open Developer Portal' below — takes 20 seconds)."
                    }
                    "https://anilist.co/api/v2/oauth/authorize?client_id=${URLEncoder.encode(clientId, "UTF-8")}&response_type=token"
                }
                IntegrationService.TRAKT -> {
                    require(clientId.isNotBlank()) {
                        "Paste your Trakt Client ID first (or tap 'Open Developer Portal' below)."
                    }
                    val redir = URLEncoder.encode(service.redirectUri, "UTF-8")
                    "https://trakt.tv/oauth/authorize?response_type=code&client_id=${URLEncoder.encode(clientId, "UTF-8")}&redirect_uri=$redir"
                }
                IntegrationService.MYANIMELIST -> {
                    require(clientId.isNotBlank()) {
                        "Paste your MyAnimeList Client ID first (tap 'Open Developer Portal' below)."
                    }
                    val verifier = generatePkceVerifier()
                    context.integrationsDataStore.edit { it[malPkceKey] = verifier }
                    val redir = URLEncoder.encode(service.redirectUri, "UTF-8")
                    "https://myanimelist.net/v1/oauth2/authorize?response_type=code&client_id=${URLEncoder.encode(clientId, "UTF-8")}&code_challenge=$verifier&code_challenge_method=plain&redirect_uri=$redir"
                }
                IntegrationService.SIMKL -> {
                    require(clientId.isNotBlank()) {
                        "Paste your Simkl Client ID first (tap 'Open Developer Portal' below)."
                    }
                    val redir = URLEncoder.encode(service.redirectUri, "UTF-8")
                    "https://simkl.com/oauth/authorize?response_type=code&client_id=${URLEncoder.encode(clientId, "UTF-8")}&redirect_uri=$redir"
                }
                IntegrationService.TMDB -> {
                    require(clientId.isNotBlank()) {
                        "Paste your TMDB v3 API Key first, then tap 'Authorize in Browser' to approve session sync."
                    }
                    val tokenReq = Request.Builder()
                        .url("https://api.themoviedb.org/3/authentication/token/new?api_key=${URLEncoder.encode(clientId, "UTF-8")}")
                        .get()
                        .build()
                    val requestToken = okHttpClient.newCall(tokenReq).execute().use { resp ->
                        require(resp.isSuccessful) { "TMDB rejected API Key (HTTP ${resp.code}). Check your v3 key." }
                        val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                        obj.str("request_token") ?: error("Missing TMDB request_token")
                    }
                    val redir = URLEncoder.encode(service.redirectUri, "UTF-8")
                    "https://www.themoviedb.org/authenticate/$requestToken?redirect_to=$redir"
                }
                else -> error("${service.displayName} uses direct API Key login.")
            }
        }
    }

    /**
     * Captures `kestrel://auth/{provider}` deep links from Android browser OAuth redirects.
     */
    override suspend fun handleOAuthCallback(callbackUri: String): Result<IntegrationAccount> =
        withContext(ioDispatcher) {
            runCatching {
                val uri = Uri.parse(callbackUri)
                val path = uri.path.orEmpty().trim('/').lowercase()
                val fragmentParams = parseQueryParams(uri.fragment.orEmpty())
                val queryParams = parseQueryParams(uri.encodedQuery.orEmpty())
                val params = queryParams + fragmentParams

                when {
                    path.startsWith("anilist") -> {
                        val token = params["access_token"]
                            ?: error("AniList did not return an access_token. Make sure your AniList Redirect URI is kestrel://auth/anilist.")
                        val current = accounts.first().firstOrNull { it.service == IntegrationService.ANILIST }
                            ?: IntegrationAccount(IntegrationService.ANILIST)
                        val (username, avatar) = fetchAniListViewer(token)
                        val updated = current.copy(
                            isEnabled = true,
                            isConnected = true,
                            accessToken = token,
                            username = username.ifBlank { "AniList User" },
                            avatarUrl = avatar,
                            lastSyncedEpochMs = System.currentTimeMillis(),
                            lastError = null
                        )
                        upsertAccount(updated)
                        updated
                    }
                    path.startsWith("tmdb") -> {
                        val requestToken = params["request_token"]
                            ?: error("Missing TMDB request_token from callback")
                        val current = accounts.first().firstOrNull { it.service == IntegrationService.TMDB }
                            ?: IntegrationAccount(IntegrationService.TMDB)
                        require(current.apiKey.isNotBlank()) { "Save your TMDB API Key first" }
                        val body = """{"request_token":"$requestToken"}"""
                            .toRequestBody("application/json".toMediaType())
                        val req = Request.Builder()
                            .url("https://api.themoviedb.org/3/authentication/session/new?api_key=${current.apiKey}")
                            .post(body)
                            .build()
                        val sessionId = okHttpClient.newCall(req).execute().use { resp ->
                            require(resp.isSuccessful) { "TMDB session creation failed (HTTP ${resp.code})" }
                            json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject.str("session_id")
                                ?: error("Missing TMDB session_id")
                        }
                        val (username, avatar) = fetchTmdbAccountProfile(current.apiKey, sessionId)
                        val updated = current.copy(
                            isEnabled = true,
                            isConnected = true,
                            sessionId = sessionId,
                            username = username.ifBlank { "TMDB User" },
                            avatarUrl = avatar,
                            lastSyncedEpochMs = System.currentTimeMillis(),
                            lastError = null
                        )
                        upsertAccount(updated)
                        updated
                    }
                    path.startsWith("mal") -> {
                        val code = params["code"] ?: error("Missing MAL authorization code")
                        val current = accounts.first().firstOrNull { it.service == IntegrationService.MYANIMELIST }
                            ?: IntegrationAccount(IntegrationService.MYANIMELIST)
                        val verifier = context.integrationsDataStore.data.first()[malPkceKey].orEmpty()
                        require(current.apiKey.isNotBlank() && verifier.isNotBlank()) { "Restart MAL browser sign-in from Kestrel" }
                        val form = FormBody.Builder()
                            .add("client_id", current.apiKey)
                            .add("grant_type", "authorization_code")
                            .add("code", code)
                            .add("code_verifier", verifier)
                            .add("redirect_uri", IntegrationService.MYANIMELIST.redirectUri)
                            .build()
                        val req = Request.Builder()
                            .url("https://myanimelist.net/v1/oauth2/token")
                            .post(form)
                            .build()
                        val (token, refresh) = okHttpClient.newCall(req).execute().use { resp ->
                            require(resp.isSuccessful) { "MAL token exchange failed (HTTP ${resp.code})" }
                            val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                            (obj.str("access_token") ?: error("Missing MAL token")) to obj.str("refresh_token").orEmpty()
                        }
                        val (username, avatar) = fetchMalProfile(token)
                        val updated = current.copy(
                            isEnabled = true,
                            isConnected = true,
                            accessToken = token,
                            refreshToken = refresh,
                            username = username.ifBlank { "MAL User" },
                            avatarUrl = avatar,
                            lastSyncedEpochMs = System.currentTimeMillis(),
                            lastError = null
                        )
                        upsertAccount(updated)
                        updated
                    }
                    path.startsWith("trakt") -> {
                        val token = params["access_token"]
                        val code = params["code"]
                        val current = accounts.first().firstOrNull { it.service == IntegrationService.TRAKT }
                            ?: IntegrationAccount(IntegrationService.TRAKT)
                        val resolvedToken = when {
                            !token.isNullOrBlank() -> token
                            !code.isNullOrBlank() -> {
                                // Trakt code flow needs client_secret or TV device code; store code notice cleanly
                                error("Trakt browser code received — for passwordless login without Client Secret, tap 'TV Device Code' on Trakt.")
                            }
                            else -> error("Missing Trakt authorization token")
                        }
                        val (username, avatar) = fetchTraktProfile(current.apiKey, resolvedToken)
                        val updated = current.copy(
                            isEnabled = true,
                            isConnected = true,
                            accessToken = resolvedToken,
                            username = username.ifBlank { "Trakt User" },
                            avatarUrl = avatar,
                            lastSyncedEpochMs = System.currentTimeMillis(),
                            lastError = null
                        )
                        upsertAccount(updated)
                        updated
                    }
                    path.startsWith("simkl") -> {
                        val token = params["access_token"]
                        if (token.isNullOrBlank()) {
                            error("For Simkl without Client Secret, tap 'TV Device Code (PIN)' — it connects in 1 step.")
                        }
                        val current = accounts.first().firstOrNull { it.service == IntegrationService.SIMKL }
                            ?: IntegrationAccount(IntegrationService.SIMKL)
                        val updated = current.copy(
                            isEnabled = true,
                            isConnected = true,
                            accessToken = token,
                            username = "Simkl User",
                            lastSyncedEpochMs = System.currentTimeMillis(),
                            lastError = null
                        )
                        upsertAccount(updated)
                        updated
                    }
                    else -> error("Unknown OAuth callback path: $path")
                }
            }
        }

    override suspend fun startDeviceAuth(service: IntegrationService): Result<KestrelDeviceAuthSession> =
        withContext(ioDispatcher) {
            runCatching {
                val acc = accounts.first().firstOrNull { it.service == service }
                val clientId = acc?.apiKey?.trim().orEmpty()
                require(clientId.isNotBlank()) {
                    "Enter your ${service.displayName} Client ID first (see the Setup Guide below)."
                }
                when (service) {
                    IntegrationService.TRAKT -> {
                        val body = """{"client_id":"$clientId"}""".toRequestBody("application/json".toMediaType())
                        val req = Request.Builder()
                            .url("https://api.trakt.tv/oauth/device/code")
                            .post(body)
                            .build()
                        okHttpClient.newCall(req).execute().use { resp ->
                            require(resp.isSuccessful) { "Trakt Device Code failed (HTTP ${resp.code}). Verify Client ID." }
                            val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                            KestrelDeviceAuthSession(
                                service = IntegrationService.TRAKT,
                                userCode = obj.str("user_code") ?: error("Missing user_code"),
                                deviceCode = obj.str("device_code") ?: error("Missing device_code"),
                                verificationUrl = obj.str("verification_url") ?: "https://trakt.tv/activate",
                                intervalSeconds = obj.int("interval") ?: 5,
                                expiresInSeconds = obj.int("expires_in") ?: 600
                            )
                        }
                    }
                    IntegrationService.SIMKL -> {
                        val req = Request.Builder()
                            .url("https://api.simkl.com/oauth/pin?client_id=$clientId")
                            .get()
                            .build()
                        okHttpClient.newCall(req).execute().use { resp ->
                            require(resp.isSuccessful) { "Simkl PIN request failed (HTTP ${resp.code}). Verify Client ID." }
                            val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                            val code = obj.str("user_code") ?: error("Missing Simkl user_code")
                            KestrelDeviceAuthSession(
                                service = IntegrationService.SIMKL,
                                userCode = code,
                                deviceCode = code,
                                verificationUrl = obj.str("verification_url") ?: "https://simkl.com/pin",
                                intervalSeconds = obj.int("interval") ?: 5,
                                expiresInSeconds = obj.int("expires_in") ?: 900
                            )
                        }
                    }
                    else -> error("Use 'Authorize in Browser' or API Key login for ${service.displayName}.")
                }
            }
        }

    override suspend fun pollDeviceAuth(session: KestrelDeviceAuthSession): Result<IntegrationAccount> =
        withContext(ioDispatcher) {
            runCatching {
                val acc = accounts.first().firstOrNull { it.service == session.service }
                    ?: IntegrationAccount(session.service)
                when (session.service) {
                    IntegrationService.TRAKT -> {
                        val payload = JsonObject(
                            mapOf(
                                "code" to JsonPrimitive(session.deviceCode),
                                "client_id" to JsonPrimitive(acc.apiKey),
                                "client_secret" to JsonPrimitive(acc.refreshToken)
                            )
                        ).toString()
                        val req = Request.Builder()
                            .url("https://api.trakt.tv/oauth/device/token")
                            .post(payload.toRequestBody("application/json".toMediaType()))
                            .build()
                        okHttpClient.newCall(req).execute().use { resp ->
                            require(resp.isSuccessful) { "Not approved on Trakt yet (HTTP ${resp.code}). Enter code ${session.userCode} on trakt.tv/activate first." }
                            val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                            val token = obj.str("access_token") ?: error("Missing Trakt access_token")
                            val (username, avatar) = fetchTraktProfile(acc.apiKey, token)
                            val updated = acc.copy(
                                isEnabled = true,
                                isConnected = true,
                                accessToken = token,
                                refreshToken = obj.str("refresh_token") ?: acc.refreshToken,
                                username = username.ifBlank { "Trakt User" },
                                avatarUrl = avatar,
                                lastSyncedEpochMs = System.currentTimeMillis(),
                                lastError = null
                            )
                            upsertAccount(updated)
                            updated
                        }
                    }
                    IntegrationService.SIMKL -> {
                        val req = Request.Builder()
                            .url("https://api.simkl.com/oauth/pin/${session.userCode}?client_id=${acc.apiKey}")
                            .get()
                            .build()
                        okHttpClient.newCall(req).execute().use { resp ->
                            require(resp.isSuccessful) { "Simkl PIN not approved yet (HTTP ${resp.code})" }
                            val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                            val token = obj.str("access_token") ?: error("Enter PIN ${session.userCode} on simkl.com/pin first")
                            val updated = acc.copy(
                                isEnabled = true,
                                isConnected = true,
                                accessToken = token,
                                username = "Simkl User",
                                lastSyncedEpochMs = System.currentTimeMillis(),
                                lastError = null
                            )
                            upsertAccount(updated)
                            updated
                        }
                    }
                    else -> error("Unsupported device auth service")
                }
            }
        }

    override suspend fun disconnect(service: IntegrationService) {
        upsertAccount(IntegrationAccount(service = service))
    }

    override suspend fun updateAccountPreferences(
        service: IntegrationService,
        autoSyncRatings: Boolean,
        autoSyncWatchHistory: Boolean,
        useForMetadata: Boolean,
        useForTrailers: Boolean
    ) {
        val current = accounts.first().firstOrNull { it.service == service } ?: IntegrationAccount(service)
        upsertAccount(
            current.copy(
                autoSyncRatings = autoSyncRatings,
                autoSyncWatchHistory = autoSyncWatchHistory,
                useForMetadata = useForMetadata,
                useForTrailers = useForTrailers
            )
        )
    }

    /**
     * Fetches LIVE user library lists (Watching, Completed, Plan to Watch, On-Hold, Dropped)
     * and Trending/Popular catalogs directly from the connected integration!
     */
    override suspend fun fetchConnectedCatalog(
        service: IntegrationService,
        status: IntegrationLibraryStatus
    ): Result<List<IntegrationCatalogItem>> = withContext(ioDispatcher) {
        runCatching {
            val acc = accounts.first().firstOrNull { it.service == service }
                ?: error("${service.displayName} account not configured")
            when (service) {
                IntegrationService.ANILIST -> fetchAniListCatalog(acc, status)
                IntegrationService.TMDB -> fetchTmdbCatalog(acc, status)
                IntegrationService.TRAKT -> fetchTraktCatalog(acc, status)
                IntegrationService.MYANIMELIST -> fetchMalCatalog(acc, status)
                IntegrationService.SIMKL -> fetchSimklCatalog(acc, status)
                IntegrationService.MDBLIST -> fetchMdbListCatalog(acc)
                else -> emptyList()
            }
        }
    }

    private fun fetchAniListCatalog(acc: IntegrationAccount, status: IntegrationLibraryStatus): List<IntegrationCatalogItem> {
        if (status == IntegrationLibraryStatus.TRENDING || acc.accessToken.isBlank()) {
            val gql = """{"query":"query{Page(page:1,perPage:24){media(type:ANIME,sort:TRENDING_DESC){id idMal title{english romaji} coverImage{large} bannerImage averageScore seasonYear episodes description}}}"}"""
            val req = Request.Builder()
                .url("https://graphql.anilist.co")
                .post(gql.toRequestBody("application/json".toMediaType()))
                .build()
            return okHttpClient.newCall(req).execute().use { resp ->
                require(resp.isSuccessful) { "AniList trending failed (HTTP ${resp.code})" }
                val mediaArr = (((json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject["data"] as? JsonObject)
                    ?.get("Page") as? JsonObject)?.get("media") as? JsonArray).orEmpty()
                mediaArr.mapNotNull { parseAniListMediaObject(it as? JsonObject, IntegrationLibraryStatus.TRENDING, null) }
            }
        }
        val viewerName = acc.username.takeIf { it.isNotBlank() && it != "Connected" }
            ?: fetchAniListViewer(acc.accessToken).first
        require(viewerName.isNotBlank()) { "Authorize AniList in Browser to load your personal library." }
        val aniStatus = when (status) {
            IntegrationLibraryStatus.WATCHING -> "CURRENT"
            IntegrationLibraryStatus.COMPLETED -> "COMPLETED"
            IntegrationLibraryStatus.PLAN_TO_WATCH -> "PLANNING"
            IntegrationLibraryStatus.ON_HOLD -> "PAUSED"
            IntegrationLibraryStatus.DROPPED -> "DROPPED"
            IntegrationLibraryStatus.TRENDING -> "CURRENT"
        }
        val gql = """{"query":"query(${"$"}user:String,${"$"}status:MediaListStatus){MediaListCollection(userName:${"$"}user,type:ANIME,status:${"$"}status){lists{entries{progress score media{id idMal title{english romaji} coverImage{large} bannerImage averageScore seasonYear episodes description}}}}}","variables":{"user":${json.encodeToString(viewerName)},"status":"$aniStatus"}}"""
        val req = Request.Builder()
            .url("https://graphql.anilist.co")
            .header("Authorization", "Bearer ${acc.accessToken}")
            .post(gql.toRequestBody("application/json".toMediaType()))
            .build()
        return okHttpClient.newCall(req).execute().use { resp ->
            require(resp.isSuccessful) { "AniList library fetch failed (HTTP ${resp.code})" }
            val lists = (((json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject["data"] as? JsonObject)
                ?.get("MediaListCollection") as? JsonObject)?.get("lists") as? JsonArray).orEmpty()
            lists.flatMap { listEl ->
                ((listEl as? JsonObject)?.get("entries") as? JsonArray).orEmpty().mapNotNull { entryEl ->
                    val entry = entryEl as? JsonObject ?: return@mapNotNull null
                    val media = entry["media"] as? JsonObject ?: return@mapNotNull null
                    val prog = entry.int("progress")
                    val total = media.int("episodes")
                    val progText = if (prog != null) "Ep $prog${total?.let { "/$it" }.orEmpty()}" else null
                    parseAniListMediaObject(media, status, progText)
                }
            }
        }
    }

    private fun parseAniListMediaObject(
        media: JsonObject?,
        status: IntegrationLibraryStatus,
        progressText: String?
    ): IntegrationCatalogItem? {
        if (media == null) return null
        val id = media.int("id") ?: return null
        val titleObj = media["title"] as? JsonObject
        val title = titleObj?.str("english")?.takeIf { it.isNotBlank() }
            ?: titleObj?.str("romaji")
            ?: return null
        val cover = (media["coverImage"] as? JsonObject)?.str("large")
        val avg = media.int("averageScore")
        return IntegrationCatalogItem(
            id = "anilist:$id",
            service = IntegrationService.ANILIST,
            title = title,
            posterUrl = cover,
            backdropUrl = media.str("bannerImage"),
            mediaType = MediaType.ANIME,
            year = media.int("seasonYear"),
            scoreText = avg?.let { "$it%" },
            progressText = progressText,
            overview = media.str("description")?.replace(Regex("<[^>]*>"), ""),
            externalIds = ExternalMediaIds(anilistId = id, malId = media.int("idMal")),
            status = status
        )
    }

    private fun fetchTmdbCatalog(acc: IntegrationAccount, status: IntegrationLibraryStatus): List<IntegrationCatalogItem> {
        require(acc.apiKey.isNotBlank() || acc.accessToken.isNotBlank()) { "Add your TMDB API Key first" }
        val endpoint = when {
            status == IntegrationLibraryStatus.PLAN_TO_WATCH && acc.sessionId.isNotBlank() ->
                "https://api.themoviedb.org/3/account/0/watchlist/movies?api_key=${acc.apiKey}&session_id=${acc.sessionId}"
            status == IntegrationLibraryStatus.COMPLETED && acc.sessionId.isNotBlank() ->
                "https://api.themoviedb.org/3/account/0/rated/movies?api_key=${acc.apiKey}&session_id=${acc.sessionId}"
            else ->
                "https://api.themoviedb.org/3/trending/all/week?api_key=${acc.apiKey}"
        }
        val req = Request.Builder()
            .url(endpoint)
            .apply { if (acc.accessToken.isNotBlank()) header("Authorization", "Bearer ${acc.accessToken}") }
            .get()
            .build()
        return okHttpClient.newCall(req).execute().use { resp ->
            require(resp.isSuccessful) { "TMDB catalog failed (HTTP ${resp.code}). Verify API Key." }
            val results = (json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject["results"] as? JsonArray).orEmpty()
            results.mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val id = o.int("id") ?: return@mapNotNull null
                val title = o.str("title") ?: o.str("name") ?: return@mapNotNull null
                val isMovie = o.str("media_type") == "movie" || o.str("title") != null
                val date = o.str("release_date") ?: o.str("first_air_date")
                val vote = o.dbl("vote_average")
                IntegrationCatalogItem(
                    id = "tmdb:$id",
                    service = IntegrationService.TMDB,
                    title = title,
                    posterUrl = o.str("poster_path")?.let { "https://image.tmdb.org/t/p/w500$it" },
                    backdropUrl = o.str("backdrop_path")?.let { "https://image.tmdb.org/t/p/w780$it" },
                    mediaType = if (isMovie) MediaType.MOVIE else MediaType.TV_SERIES,
                    year = date?.take(4)?.toIntOrNull(),
                    scoreText = vote?.takeIf { it > 0 }?.let { String.format("%.1f ★", it) },
                    overview = o.str("overview"),
                    externalIds = ExternalMediaIds(tmdbId = id),
                    status = status
                )
            }
        }
    }

    private fun fetchTraktCatalog(acc: IntegrationAccount, status: IntegrationLibraryStatus): List<IntegrationCatalogItem> {
        require(acc.apiKey.isNotBlank()) { "Add your Trakt Client ID first" }
        val url = when {
            status == IntegrationLibraryStatus.PLAN_TO_WATCH && acc.accessToken.isNotBlank() ->
                "https://api.trakt.tv/sync/watchlist?limit=25"
            status == IntegrationLibraryStatus.COMPLETED && acc.accessToken.isNotBlank() ->
                "https://api.trakt.tv/sync/history?limit=25"
            else -> "https://api.trakt.tv/movies/trending?limit=24"
        }
        val req = Request.Builder()
            .url(url)
            .header("trakt-api-version", "2")
            .header("trakt-api-key", acc.apiKey)
            .apply { if (acc.accessToken.isNotBlank()) header("Authorization", "Bearer ${acc.accessToken}") }
            .get()
            .build()
        return okHttpClient.newCall(req).execute().use { resp ->
            require(resp.isSuccessful) { "Trakt catalog failed (HTTP ${resp.code})" }
            val arr = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonArray
            arr.mapNotNull { el ->
                val wrapper = el as? JsonObject ?: return@mapNotNull null
                val media = (wrapper["movie"] as? JsonObject) ?: (wrapper["show"] as? JsonObject) ?: return@mapNotNull null
                val isMovie = wrapper["movie"] != null
                val ids = media["ids"] as? JsonObject
                val title = media.str("title") ?: return@mapNotNull null
                IntegrationCatalogItem(
                    id = "trakt:${ids?.int("trakt") ?: title.hashCode()}",
                    service = IntegrationService.TRAKT,
                    title = title,
                    mediaType = if (isMovie) MediaType.MOVIE else MediaType.TV_SERIES,
                    year = media.int("year"),
                    externalIds = ExternalMediaIds(
                        traktId = ids?.int("trakt"),
                        tmdbId = ids?.int("tmdb"),
                        imdbId = ids?.str("imdb")
                    ),
                    status = status
                )
            }
        }
    }

    private fun fetchMalCatalog(acc: IntegrationAccount, status: IntegrationLibraryStatus): List<IntegrationCatalogItem> {
        val url = if (acc.accessToken.isNotBlank() && status != IntegrationLibraryStatus.TRENDING) {
            val malStatus = when (status) {
                IntegrationLibraryStatus.WATCHING -> "watching"
                IntegrationLibraryStatus.COMPLETED -> "completed"
                IntegrationLibraryStatus.PLAN_TO_WATCH -> "plan_to_watch"
                IntegrationLibraryStatus.ON_HOLD -> "on_hold"
                IntegrationLibraryStatus.DROPPED -> "dropped"
                IntegrationLibraryStatus.TRENDING -> "watching"
            }
            "https://api.myanimelist.net/v2/users/@me/animelist?status=$malStatus&fields=list_status,mean,num_episodes&limit=30"
        } else {
            "https://api.myanimelist.net/v2/anime/ranking?ranking_type=airing&fields=mean,num_episodes&limit=24"
        }
        val req = Request.Builder()
            .url(url)
            .apply {
                if (acc.accessToken.isNotBlank()) header("Authorization", "Bearer ${acc.accessToken}")
                if (acc.apiKey.isNotBlank()) header("X-MAL-CLIENT-ID", acc.apiKey)
            }
            .get()
            .build()
        return okHttpClient.newCall(req).execute().use { resp ->
            require(resp.isSuccessful) { "MyAnimeList catalog failed (HTTP ${resp.code})" }
            val arr = (json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject["data"] as? JsonArray).orEmpty()
            arr.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val node = obj["node"] as? JsonObject ?: return@mapNotNull null
                val id = node.int("id") ?: return@mapNotNull null
                val pic = (node["main_picture"] as? JsonObject)?.str("large")
                    ?: (node["main_picture"] as? JsonObject)?.str("medium")
                val listStatus = obj["list_status"] as? JsonObject
                val watched = listStatus?.int("num_episodes_watched")
                IntegrationCatalogItem(
                    id = "mal:$id",
                    service = IntegrationService.MYANIMELIST,
                    title = node.str("title") ?: return@mapNotNull null,
                    posterUrl = pic,
                    mediaType = MediaType.ANIME,
                    scoreText = node.dbl("mean")?.let { String.format("%.2f ★", it) },
                    progressText = watched?.let { "Ep $it" },
                    externalIds = ExternalMediaIds(malId = id),
                    status = status
                )
            }
        }
    }

    private fun fetchSimklCatalog(acc: IntegrationAccount, status: IntegrationLibraryStatus): List<IntegrationCatalogItem> {
        require(acc.apiKey.isNotBlank()) { "Add your Simkl Client ID first" }
        val req = Request.Builder()
            .url("https://api.simkl.com/anime/trending?extended=overview&client_id=${acc.apiKey}")
            .apply { if (acc.accessToken.isNotBlank()) header("Authorization", "Bearer ${acc.accessToken}") }
            .get()
            .build()
        return okHttpClient.newCall(req).execute().use { resp ->
            require(resp.isSuccessful) { "Simkl catalog failed (HTTP ${resp.code})" }
            val arr = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonArray
            arr.take(24).mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val title = o.str("title") ?: return@mapNotNull null
                val poster = o.str("poster")?.let { "https://simkl.in/posters/${it}_m.jpg" }
                IntegrationCatalogItem(
                    id = "simkl:${o.str("url") ?: title.hashCode()}",
                    service = IntegrationService.SIMKL,
                    title = title,
                    posterUrl = poster,
                    mediaType = MediaType.ANIME,
                    year = o.int("year"),
                    status = status
                )
            }
        }
    }

    private fun fetchMdbListCatalog(acc: IntegrationAccount): List<IntegrationCatalogItem> {
        require(acc.apiKey.isNotBlank()) { "Add your MDBList API Key first" }
        val req = Request.Builder()
            .url("https://mdblist.com/api/lists/top?apikey=${acc.apiKey}")
            .get()
            .build()
        return okHttpClient.newCall(req).execute().use { resp ->
            require(resp.isSuccessful) { "MDBList request failed (HTTP ${resp.code})" }
            val arr = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonArray
            arr.take(20).mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                IntegrationCatalogItem(
                    id = "mdblist:${o.int("id") ?: return@mapNotNull null}",
                    service = IntegrationService.MDBLIST,
                    title = o.str("name") ?: return@mapNotNull null,
                    mediaType = MediaType.MOVIE,
                    scoreText = o.int("items")?.let { "$it titles" },
                    overview = o.str("description"),
                    status = IntegrationLibraryStatus.TRENDING
                )
            }
        }
    }

    override suspend fun enrichMediaDetails(details: MediaDetails): EnrichedMediaMetadata =
        withContext(ioDispatcher) {
            val active = accounts.first().filter { it.isEnabled && it.isConnected }
            val scores = mutableListOf<SiteScoreBadge>()
            val trailers = mutableListOf<TrailerInfo>()
            var overview: String? = details.plot
            var backdrop: String? = details.backdropUrl
            var logo: String? = details.logoUrl
            var extIds = ExternalMediaIds()

            active.firstOrNull { it.service == IntegrationService.TMDB && it.useForMetadata }?.let { tmdb ->
                runCatching {
                    val q = URLEncoder.encode(details.title, "UTF-8")
                    val mediaSegment = if (details.type == MediaType.MOVIE) "movie" else "tv"
                    val searchReq = Request.Builder()
                        .url("https://api.themoviedb.org/3/search/$mediaSegment?query=$q&api_key=${tmdb.apiKey}")
                        .apply { if (tmdb.accessToken.isNotBlank()) header("Authorization", "Bearer ${tmdb.accessToken}") }
                        .get()
                        .build()
                    val firstMatch = okHttpClient.newCall(searchReq).execute().use { resp ->
                        val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                        (obj["results"] as? JsonArray)?.firstOrNull() as? JsonObject
                    }
                    val tmdbId = firstMatch?.int("id")
                    if (tmdbId != null) {
                        extIds = extIds.copy(tmdbId = tmdbId)
                        firstMatch.dbl("vote_average")?.takeIf { it > 0 }?.let { score ->
                            scores.add(SiteScoreBadge("TMDB", String.format("%.1f / 10", score), score.toFloat()))
                        }
                        if (overview.isNullOrBlank()) overview = firstMatch.str("overview")
                        if (backdrop.isNullOrBlank()) {
                            firstMatch.str("backdrop_path")?.let { backdrop = "https://image.tmdb.org/t/p/original$it" }
                        }
                        if (tmdb.useForTrailers) {
                            val vReq = Request.Builder()
                                .url("https://api.themoviedb.org/3/$mediaSegment/$tmdbId/videos?api_key=${tmdb.apiKey}")
                                .get()
                                .build()
                            okHttpClient.newCall(vReq).execute().use { vResp ->
                                val vObj = json.parseToJsonElement(vResp.body?.string().orEmpty()).jsonObject
                                (vObj["results"] as? JsonArray).orEmpty().forEach { el ->
                                    val v = el as? JsonObject ?: return@forEach
                                    if (v.str("site").equals("YouTube", true)) {
                                        val key = v.str("key") ?: return@forEach
                                        trailers.add(
                                            TrailerInfo(
                                                url = "https://www.youtube.com/watch?v=$key",
                                                title = v.str("name") ?: "Official Trailer",
                                                thumbnailUrl = "https://img.youtube.com/vi/$key/hqdefault.jpg"
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (details.type == MediaType.ANIME) {
                runCatching {
                    val gql = """{"query":"query(${"$"}search:String){Media(search:${"$"}search,type:ANIME){id idMal averageScore description bannerImage trailer{id site}}}","variables":{"search":${json.encodeToString(details.title)}}}"""
                    val req = Request.Builder()
                        .url("https://graphql.anilist.co")
                        .post(gql.toRequestBody("application/json".toMediaType()))
                        .build()
                    okHttpClient.newCall(req).execute().use { resp ->
                        val media = ((json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject["data"] as? JsonObject)
                            ?.get("Media") as? JsonObject)
                        if (media != null) {
                            extIds = extIds.copy(anilistId = media.int("id"), malId = media.int("idMal"))
                            media.int("averageScore")?.let { avg ->
                                scores.add(SiteScoreBadge("AniList", "$avg%", avg / 10f))
                            }
                            val trailerObj = media["trailer"] as? JsonObject
                            val ytId = trailerObj?.str("id")
                            if (!ytId.isNullOrBlank() && trailerObj.str("site").equals("youtube", true)) {
                                trailers.add(
                                    TrailerInfo(
                                        url = "https://www.youtube.com/watch?v=$ytId",
                                        title = "AniList Official Trailer",
                                        thumbnailUrl = "https://img.youtube.com/vi/$ytId/hqdefault.jpg"
                                    )
                                )
                            }
                        }
                    }
                }
            }

            active.firstOrNull { it.service == IntegrationService.OMDB && it.useForMetadata }?.let { omdb ->
                runCatching {
                    val q = URLEncoder.encode(details.title, "UTF-8")
                    val req = Request.Builder()
                        .url("https://www.omdbapi.com/?t=$q&apikey=${omdb.apiKey}")
                        .get()
                        .build()
                    okHttpClient.newCall(req).execute().use { resp ->
                        val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                        obj.str("imdbID")?.let { extIds = extIds.copy(imdbId = it) }
                        obj.str("imdbRating")?.toFloatOrNull()?.let { imdb ->
                            scores.add(SiteScoreBadge("IMDb", "$imdb / 10", imdb))
                        }
                    }
                }
            }

            val existingRating = ratings.first().firstOrNull {
                it.mediaKey == mediaKeyOf(details)
            }?.scoreOutOf10

            EnrichedMediaMetadata(
                externalIds = extIds,
                overview = overview,
                backdropUrl = backdrop,
                clearLogoUrl = logo,
                trailers = trailers.distinctBy { it.url },
                siteScores = scores.distinctBy { it.source },
                userRatingOutOf10 = existingRating,
                syncedServices = active.map { it.service }
            )
        }

    override suspend fun rateAndSyncMedia(
        details: MediaDetails,
        scoreOutOf10: Float,
        note: String
    ): Result<UserMediaRating> = withContext(ioDispatcher) {
        runCatching {
            val clamped = scoreOutOf10.coerceIn(0.5f, 10f)
            val enriched = enrichMediaDetails(details)
            val ids = enriched.externalIds
            val activeSync = accounts.first().filter { it.isEnabled && it.isConnected && it.autoSyncRatings }
            val results = mutableMapOf<String, String>()

            activeSync.forEach { acc ->
                val outcome = runCatching {
                    when (acc.service) {
                        IntegrationService.ANILIST -> syncAniListRating(acc, ids, clamped)
                        IntegrationService.TMDB -> syncTmdbRating(acc, ids, details.type, clamped)
                        IntegrationService.TRAKT -> syncTraktRating(acc, ids, details.type, clamped)
                        IntegrationService.MYANIMELIST -> syncMalRating(acc, ids, clamped)
                        IntegrationService.SIMKL -> syncSimklRating(acc, ids, details.type, clamped)
                        else -> "Metadata-only"
                    }
                }.getOrElse { "Error: ${it.message ?: "sync failed"}" }
                results[acc.service.displayName] = outcome
            }

            val rating = UserMediaRating(
                mediaKey = mediaKeyOf(details),
                title = details.title,
                mediaType = details.type,
                year = details.year,
                externalIds = ids,
                scoreOutOf10 = clamped,
                note = note,
                updatedAtEpochMs = System.currentTimeMillis(),
                syncedResults = results
            )
            saveRating(rating)
            rating
        }
    }

    private fun verifyCredentialsAndFetchProfile(
        service: IntegrationService,
        apiKey: String,
        accessToken: String
    ): Pair<String, String?> {
        return when (service) {
            IntegrationService.ANILIST -> {
                if (accessToken.isNotBlank()) fetchAniListViewer(accessToken)
                else "Client Ready (Tap Authorize)" to null
            }
            IntegrationService.TMDB -> {
                val req = Request.Builder()
                    .url("https://api.themoviedb.org/3/configuration?api_key=$apiKey")
                    .apply { if (accessToken.isNotBlank()) header("Authorization", "Bearer $accessToken") }
                    .get()
                    .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    require(resp.isSuccessful) { "TMDB rejected your API Key (HTTP ${resp.code})" }
                }
                "TMDB Connected" to null
            }
            IntegrationService.OMDB -> {
                val req = Request.Builder().url("https://www.omdbapi.com/?i=tt0111161&apikey=$apiKey").get().build()
                okHttpClient.newCall(req).execute().use { resp ->
                    require(resp.isSuccessful) { "OMDb rejected your API Key (HTTP ${resp.code})" }
                }
                "OMDb Verified" to null
            }
            IntegrationService.MYANIMELIST -> {
                if (accessToken.isNotBlank()) fetchMalProfile(accessToken) else "MAL Client Ready" to null
            }
            IntegrationService.TRAKT -> {
                if (accessToken.isNotBlank()) fetchTraktProfile(apiKey, accessToken) else "Trakt Client Ready" to null
            }
            else -> "Connected" to null
        }
    }

    private fun fetchAniListViewer(accessToken: String): Pair<String, String?> = runCatching {
        val gql = """{"query":"query{Viewer{id name avatar{large medium}}}"}"""
        val req = Request.Builder()
            .url("https://graphql.anilist.co")
            .header("Authorization", "Bearer $accessToken")
            .post(gql.toRequestBody("application/json".toMediaType()))
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            val viewer = ((json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject["data"] as? JsonObject)
                ?.get("Viewer") as? JsonObject)
            val name = viewer?.str("name").orEmpty()
            val avatar = (viewer?.get("avatar") as? JsonObject)?.str("large")
            name to avatar
        }
    }.getOrDefault("" to null)

    private fun fetchTmdbAccountProfile(apiKey: String, sessionId: String): Pair<String, String?> = runCatching {
        val req = Request.Builder()
            .url("https://api.themoviedb.org/3/account?api_key=$apiKey&session_id=$sessionId")
            .get()
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            val username = obj.str("username") ?: obj.str("name").orEmpty()
            val avatarPath = ((obj["avatar"] as? JsonObject)?.get("tmdb") as? JsonObject)?.str("avatar_path")
            username to avatarPath?.let { "https://image.tmdb.org/t/p/w200$it" }
        }
    }.getOrDefault("" to null)

    private fun fetchMalProfile(accessToken: String): Pair<String, String?> = runCatching {
        val req = Request.Builder()
            .url("https://api.myanimelist.net/v2/users/@me")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            obj.str("name").orEmpty() to obj.str("picture")
        }
    }.getOrDefault("" to null)

    private fun fetchTraktProfile(clientId: String, accessToken: String): Pair<String, String?> = runCatching {
        val req = Request.Builder()
            .url("https://api.trakt.tv/users/settings")
            .header("trakt-api-version", "2")
            .header("trakt-api-key", clientId)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            val user = (json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject["user"] as? JsonObject)
            val name = user?.str("username").orEmpty()
            val avatar = ((user?.get("images") as? JsonObject)?.get("avatar") as? JsonObject)?.str("full")
            name to avatar
        }
    }.getOrDefault("" to null)

    private fun syncAniListRating(acc: IntegrationAccount, ids: ExternalMediaIds, score10: Float): String {
        val mediaId = ids.anilistId ?: return "Skipped (no AniList ID)"
        if (acc.accessToken.isBlank()) return "Authorize AniList in Browser first"
        val gql = """{"query":"mutation(${"$"}m:Int,${"$"}s:Float){SaveMediaListEntry(mediaId:${"$"}m,score:${"$"}s){id score}}","variables":{"m":$mediaId,"s":$score10}}"""
        val req = Request.Builder()
            .url("https://graphql.anilist.co")
            .header("Authorization", "Bearer ${acc.accessToken}")
            .post(gql.toRequestBody("application/json".toMediaType()))
            .build()
        return okHttpClient.newCall(req).execute().use { if (it.isSuccessful) "Synced ($score10/10)" else "HTTP ${it.code}" }
    }

    private fun syncTmdbRating(acc: IntegrationAccount, ids: ExternalMediaIds, type: MediaType, score10: Float): String {
        val tmdbId = ids.tmdbId ?: return "Skipped (no TMDB ID)"
        val segment = if (type == MediaType.MOVIE) "movie" else "tv"
        val sessionParam = if (acc.sessionId.isNotBlank()) "&session_id=${acc.sessionId}" else ""
        val req = Request.Builder()
            .url("https://api.themoviedb.org/3/$segment/$tmdbId/rating?api_key=${acc.apiKey}$sessionParam")
            .apply { if (acc.accessToken.isNotBlank()) header("Authorization", "Bearer ${acc.accessToken}") }
            .post("""{"value":$score10}""".toRequestBody("application/json".toMediaType()))
            .build()
        return okHttpClient.newCall(req).execute().use { if (it.isSuccessful) "Synced ($score10/10)" else "HTTP ${it.code}" }
    }

    private fun syncTraktRating(acc: IntegrationAccount, ids: ExternalMediaIds, type: MediaType, score10: Float): String {
        if (acc.accessToken.isBlank()) return "Authorize Trakt first"
        val bucket = if (type == MediaType.MOVIE) "movies" else "shows"
        val idJson = buildList {
            ids.imdbId?.let { add("\"imdb\":\"$it\"") }
            ids.tmdbId?.let { add("\"tmdb\":$it") }
            ids.traktId?.let { add("\"trakt\":$it") }
        }.joinToString(",")
        if (idJson.isBlank()) return "Skipped (no Trakt/TMDB ID)"
        val req = Request.Builder()
            .url("https://api.trakt.tv/sync/ratings")
            .header("trakt-api-version", "2")
            .header("trakt-api-key", acc.apiKey)
            .header("Authorization", "Bearer ${acc.accessToken}")
            .post("""{"$bucket":[{"rating":${score10.toInt().coerceIn(1, 10)},"ids":{$idJson}}]}""".toRequestBody("application/json".toMediaType()))
            .build()
        return okHttpClient.newCall(req).execute().use { if (it.isSuccessful) "Synced (${score10.toInt()}/10)" else "HTTP ${it.code}" }
    }

    private fun syncMalRating(acc: IntegrationAccount, ids: ExternalMediaIds, score10: Float): String {
        val malId = ids.malId ?: return "Skipped (no MAL ID)"
        if (acc.accessToken.isBlank()) return "Authorize MAL first"
        val req = Request.Builder()
            .url("https://api.myanimelist.net/v2/anime/$malId/my_list_status")
            .header("Authorization", "Bearer ${acc.accessToken}")
            .patch(FormBody.Builder().add("score", score10.toInt().coerceIn(1, 10).toString()).build())
            .build()
        return okHttpClient.newCall(req).execute().use { if (it.isSuccessful) "Synced (${score10.toInt()}/10)" else "HTTP ${it.code}" }
    }

    private fun syncSimklRating(acc: IntegrationAccount, ids: ExternalMediaIds, type: MediaType, score10: Float): String {
        if (acc.accessToken.isBlank()) return "Authorize Simkl first"
        val bucket = when (type) {
            MediaType.MOVIE -> "movies"
            MediaType.ANIME -> "anime"
            else -> "shows"
        }
        val idJson = buildList {
            ids.imdbId?.let { add("\"imdb\":\"$it\"") }
            ids.tmdbId?.let { add("\"tmdb\":$it") }
            ids.malId?.let { add("\"mal\":$it") }
        }.joinToString(",")
        if (idJson.isBlank()) return "Skipped (no Simkl ID)"
        val req = Request.Builder()
            .url("https://api.simkl.com/sync/ratings")
            .header("simkl-api-key", acc.apiKey)
            .header("Authorization", "Bearer ${acc.accessToken}")
            .post("""{"$bucket":[{"rating":${score10.toInt().coerceIn(1, 10)},"ids":{$idJson}}]}""".toRequestBody("application/json".toMediaType()))
            .build()
        return okHttpClient.newCall(req).execute().use { if (it.isSuccessful) "Synced (${score10.toInt()}/10)" else "HTTP ${it.code}" }
    }

    private suspend fun upsertAccount(account: IntegrationAccount) {
        context.integrationsDataStore.edit { prefs ->
            val current = prefs[accountsKey]?.takeIf { it.isNotBlank() }?.let {
                runCatching { json.decodeFromString<List<IntegrationAccount>>(it) }.getOrDefault(emptyList())
            }.orEmpty().filterNot { it.service == account.service }
            prefs[accountsKey] = json.encodeToString(current + account)
        }
    }

    private suspend fun saveRating(rating: UserMediaRating) {
        context.integrationsDataStore.edit { prefs ->
            val current = prefs[ratingsKey]?.takeIf { it.isNotBlank() }?.let {
                runCatching { json.decodeFromString<List<UserMediaRating>>(it) }.getOrDefault(emptyList())
            }.orEmpty().filterNot { it.mediaKey == rating.mediaKey }
            prefs[ratingsKey] = json.encodeToString(listOf(rating) + current)
        }
    }

    private fun parseQueryParams(raw: String): Map<String, String> = raw
        .split('&')
        .mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) null
            else pair.substring(0, idx) to Uri.decode(pair.substring(idx + 1))
        }
        .toMap()

    private fun generatePkceVerifier(): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"
        val rnd = SecureRandom()
        return buildString(64) { repeat(64) { append(chars[rnd.nextInt(chars.length)]) } }
    }

    private fun mediaKeyOf(details: MediaDetails): String =
        "${details.type.name}:${details.title.lowercase().replace(Regex("[^a-z0-9]+"), "_")}"

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.dbl(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull
}
