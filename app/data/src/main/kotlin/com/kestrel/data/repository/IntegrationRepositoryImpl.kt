// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.repository

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.kestrel.core.di.IoDispatcher
import com.kestrel.domain.model.EnrichedMediaMetadata
import com.kestrel.domain.model.ExternalMediaIds
import com.kestrel.domain.model.IntegrationAccount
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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

private val Context.integrationsDataStore by preferencesDataStore(name = "kestrel_integrations_auth")

/**
 * Unified Kestrel Auth, Multi-Site Metadata/Trailer Aggregator, and Two-Way Rating Sync.
 * Supports TMDB, AniList, Trakt.tv, MyAnimeList, Simkl, OMDb, TVDB, Fanart.tv, and MDBList.
 */
@Singleton
class IntegrationRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val json: Json,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : IntegrationRepository {

    private val accountsKey = stringPreferencesKey("accounts_json")
    private val ratingsKey = stringPreferencesKey("ratings_json")

    override val accounts: Flow<List<IntegrationAccount>> = context.integrationsDataStore.data.map { prefs ->
        val saved = prefs[accountsKey]?.let {
            runCatching { json.decodeFromString<List<IntegrationAccount>>(it) }.getOrDefault(emptyList())
        }.orEmpty().associateBy { it.service }
        IntegrationService.entries.map { service ->
            saved[service] ?: IntegrationAccount(service = service)
        }
    }

    override val ratings: Flow<List<UserMediaRating>> = context.integrationsDataStore.data.map { prefs ->
        prefs[ratingsKey]?.let {
            runCatching { json.decodeFromString<List<UserMediaRating>>(it) }.getOrDefault(emptyList())
        }.orEmpty().sortedByDescending { it.updatedAtEpochMs }
    }

    override suspend fun saveApiKeyOrToken(
        service: IntegrationService,
        apiKey: String,
        accessToken: String,
        username: String
    ): Result<IntegrationAccount> = withContext(ioDispatcher) {
        runCatching {
            val resolvedUsername = when (service) {
                IntegrationService.ANILIST -> fetchAniListViewerName(accessToken).ifBlank { username.ifBlank { "AniList User" } }
                IntegrationService.TMDB -> username.ifBlank { "TMDB Account" }
                else -> username.ifBlank { service.displayName }
            }
            val updated = IntegrationAccount(
                service = service,
                isEnabled = true,
                isConnected = apiKey.isNotBlank() || accessToken.isNotBlank(),
                username = resolvedUsername,
                apiKey = apiKey.trim(),
                accessToken = accessToken.trim(),
                lastSyncedEpochMs = System.currentTimeMillis()
            )
            upsertAccount(updated)
            updated
        }
    }

    override suspend fun startDeviceAuth(service: IntegrationService): Result<KestrelDeviceAuthSession> =
        withContext(ioDispatcher) {
            runCatching {
                val acc = accounts.first().firstOrNull { it.service == service }
                val clientId = acc?.apiKey?.takeIf { it.isNotBlank() }
                    ?: error("Enter your ${service.displayName} Client ID in Kestrel Auth first to start Device Pairing.")
                when (service) {
                    IntegrationService.TRAKT -> {
                        val req = Request.Builder()
                            .url("https://api.trakt.tv/oauth/device/code")
                            .post("""{"client_id":"$clientId"}""".toRequestBody("application/json".toMediaType()))
                            .build()
                        okHttpClient.newCall(req).execute().use { resp ->
                            require(resp.isSuccessful) { "Trakt device auth failed (HTTP ${resp.code})" }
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
                            require(resp.isSuccessful) { "Simkl PIN request failed (HTTP ${resp.code})" }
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
                    else -> error("Use API Key / Access Token login for ${service.displayName}.")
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
                                "client_secret" to JsonPrimitive(acc.sessionId)
                            )
                        ).toString()
                        val req = Request.Builder()
                            .url("https://api.trakt.tv/oauth/device/token")
                            .post(payload.toRequestBody("application/json".toMediaType()))
                            .build()
                        okHttpClient.newCall(req).execute().use { resp ->
                            require(resp.isSuccessful) { "Waiting for activation at ${session.verificationUrl}..." }
                            val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                            val updated = acc.copy(
                                isEnabled = true,
                                isConnected = true,
                                accessToken = obj.str("access_token").orEmpty(),
                                refreshToken = obj.str("refresh_token").orEmpty(),
                                username = "Trakt Connected",
                                lastSyncedEpochMs = System.currentTimeMillis()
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
                            val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                            val token = obj.str("access_token")?.takeIf { it.isNotBlank() }
                                ?: error("Waiting for PIN activation at simkl.com/pin...")
                            val updated = acc.copy(
                                isEnabled = true,
                                isConnected = true,
                                accessToken = token,
                                username = "Simkl Connected",
                                lastSyncedEpochMs = System.currentTimeMillis()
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

    override suspend fun enrichMediaDetails(details: MediaDetails): EnrichedMediaMetadata =
        withContext(ioDispatcher) {
            val active = accounts.first().filter { it.isEnabled && it.isConnected }
            val scores = mutableListOf<SiteScoreBadge>()
            val trailers = mutableListOf<TrailerInfo>()
            var overview: String? = details.plot
            var backdrop: String? = details.backdropUrl
            var logo: String? = details.logoUrl
            var extIds = ExternalMediaIds()

            // 1. TMDB enrichment (metadata, trailers, backdrop, score)
            active.firstOrNull { it.service == IntegrationService.TMDB && it.useForMetadata }?.let { tmdb ->
                runCatching {
                    val q = URLEncoder.encode(details.title, "UTF-8")
                    val mediaSegment = if (details.type == MediaType.MOVIE) "movie" else "tv"
                    val searchReq = Request.Builder()
                        .url("https://api.themoviedb.org/3/search/$mediaSegment?query=$q&api_key=${tmdb.apiKey}")
                        .apply {
                            if (tmdb.accessToken.isNotBlank()) header("Authorization", "Bearer ${tmdb.accessToken}")
                        }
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

            // 2. AniList enrichment for Anime (score + YouTube trailer + AniList ID)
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

            // 3. OMDb enrichment (IMDb, Rotten Tomatoes, Metacritic scores)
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
                        (obj["Ratings"] as? JsonArray).orEmpty().forEach { rEl ->
                            val r = rEl as? JsonObject ?: return@forEach
                            val src = r.str("Source").orEmpty()
                            val v = r.str("Value").orEmpty()
                            if (src.contains("Rotten Tomatoes", true)) {
                                val pct = v.removeSuffix("%").toFloatOrNull() ?: 0f
                                scores.add(SiteScoreBadge("Rotten Tomatoes", v, pct / 10f))
                            }
                        }
                    }
                }
            }

            // 4. Fanart.tv HD ClearLogo enrichment
            active.firstOrNull { it.service == IntegrationService.FANART_TV && it.useForMetadata }?.let { fanart ->
                val lookupId = extIds.tmdbId?.toString() ?: extIds.tvdbId?.toString()
                if (!lookupId.isNullOrBlank()) {
                    runCatching {
                        val segment = if (details.type == MediaType.MOVIE) "movies" else "tv"
                        val req = Request.Builder()
                            .url("https://webservice.fanart.tv/v3/$segment/$lookupId?api_key=${fanart.apiKey}")
                            .get()
                            .build()
                        okHttpClient.newCall(req).execute().use { resp ->
                            val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                            val logos = (obj["hdmovielogo"] as? JsonArray) ?: (obj["hdtvlogo"] as? JsonArray)
                            val firstLogo = (logos?.firstOrNull() as? JsonObject)?.str("url")
                            if (!firstLogo.isNullOrBlank()) logo = firstLogo
                        }
                    }
                }
            }

            val savedRating = ratings.first().firstOrNull { it.mediaKey == mediaKeyOf(details) }
            EnrichedMediaMetadata(
                externalIds = extIds,
                overview = overview,
                backdropUrl = backdrop,
                clearLogoUrl = logo,
                trailers = trailers.distinctBy { it.url },
                siteScores = scores.distinctBy { it.source },
                userRatingOutOf10 = savedRating?.scoreOutOf10,
                syncedServices = active.filter { it.service.supportsRatingSync && it.autoSyncRatings }.map { it.service }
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
            val activeSyncAccounts = accounts.first()
                .filter { it.isEnabled && it.isConnected && it.autoSyncRatings && it.service.supportsRatingSync }

            val syncStatuses = coroutineScope {
                activeSyncAccounts.map { account ->
                    async {
                        val status = syncRatingToService(account, details, enriched.externalIds, clamped)
                        account.service.displayName to status
                    }
                }.awaitAll().toMap()
            }

            val ratingRecord = UserMediaRating(
                mediaKey = mediaKeyOf(details),
                title = details.title,
                mediaType = details.type,
                year = details.year,
                externalIds = enriched.externalIds,
                scoreOutOf10 = clamped,
                note = note,
                updatedAtEpochMs = System.currentTimeMillis(),
                syncedResults = syncStatuses
            )

            context.integrationsDataStore.edit { prefs ->
                val list = prefs[ratingsKey]?.let {
                    runCatching { json.decodeFromString<List<UserMediaRating>>(it) }.getOrDefault(emptyList())
                }.orEmpty()
                val updatedList = list.filterNot { it.mediaKey == ratingRecord.mediaKey } + ratingRecord
                prefs[ratingsKey] = json.encodeToString(updatedList)
            }
            ratingRecord
        }
    }

    private fun syncRatingToService(
        account: IntegrationAccount,
        details: MediaDetails,
        ids: ExternalMediaIds,
        scoreOutOf10: Float
    ): String = runCatching {
        when (account.service) {
            IntegrationService.TMDB -> {
                val tmdbId = ids.tmdbId ?: return "Skipped (No TMDB ID)"
                val segment = if (details.type == MediaType.MOVIE) "movie" else "tv"
                val req = Request.Builder()
                    .url("https://api.themoviedb.org/3/$segment/$tmdbId/rating?api_key=${account.apiKey}")
                    .apply {
                        if (account.accessToken.isNotBlank()) header("Authorization", "Bearer ${account.accessToken}")
                    }
                    .post("""{"value":$scoreOutOf10}""".toRequestBody("application/json".toMediaType()))
                    .build()
                okHttpClient.newCall(req).execute().use { if (it.isSuccessful) "Synced" else "HTTP ${it.code}" }
            }
            IntegrationService.ANILIST -> {
                val mediaId = ids.anilistId ?: return "Skipped (No AniList ID)"
                val gql = """{"query":"mutation(${"$"}id:Int,${"$"}score:Float){SaveMediaListEntry(mediaId:${"$"}id,score:${"$"}score){id score}}","variables":{"id":$mediaId,"score":$scoreOutOf10}}"""
                val req = Request.Builder()
                    .url("https://graphql.anilist.co")
                    .header("Authorization", "Bearer ${account.accessToken}")
                    .post(gql.toRequestBody("application/json".toMediaType()))
                    .build()
                okHttpClient.newCall(req).execute().use { if (it.isSuccessful) "Synced" else "HTTP ${it.code}" }
            }
            IntegrationService.TRAKT -> {
                val bucket = if (details.type == MediaType.MOVIE) "movies" else "shows"
                val idBlock = when {
                    !ids.imdbId.isNullOrBlank() -> """"imdb":"${ids.imdbId}""""
                    ids.tmdbId != null -> """"tmdb":${ids.tmdbId}"""
                    else -> return "Skipped (No IMDb/TMDB ID)"
                }
                val payload = """{"$bucket":[{"rating":${scoreOutOf10.toInt()},"ids":{$idBlock}}]}"""
                val req = Request.Builder()
                    .url("https://api.trakt.tv/sync/ratings")
                    .header("trakt-api-version", "2")
                    .header("trakt-api-key", account.apiKey)
                    .header("Authorization", "Bearer ${account.accessToken}")
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .build()
                okHttpClient.newCall(req).execute().use { if (it.isSuccessful) "Synced" else "HTTP ${it.code}" }
            }
            IntegrationService.SIMKL -> {
                val bucket = if (details.type == MediaType.MOVIE) "movies" else "shows"
                val idBlock = when {
                    !ids.imdbId.isNullOrBlank() -> """"imdb":"${ids.imdbId}""""
                    ids.tmdbId != null -> """"tmdb":${ids.tmdbId}"""
                    else -> return "Skipped (No ID)"
                }
                val payload = """{"$bucket":[{"rating":${scoreOutOf10.toInt()},"ids":{$idBlock}}]}"""
                val req = Request.Builder()
                    .url("https://api.simkl.com/sync/ratings")
                    .header("simkl-api-key", account.apiKey)
                    .header("Authorization", "Bearer ${account.accessToken}")
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .build()
                okHttpClient.newCall(req).execute().use { if (it.isSuccessful) "Synced" else "HTTP ${it.code}" }
            }
            IntegrationService.MYANIMELIST -> {
                val malId = ids.malId ?: return "Skipped (No MAL ID)"
                val req = Request.Builder()
                    .url("https://api.myanimelist.net/v2/anime/$malId/my_list_status")
                    .header("Authorization", "Bearer ${account.accessToken}")
                    .patch("score=${scoreOutOf10.toInt()}".toRequestBody("application/x-www-form-urlencoded".toMediaType()))
                    .build()
                okHttpClient.newCall(req).execute().use { if (it.isSuccessful) "Synced" else "HTTP ${it.code}" }
            }
            else -> "Not Supported"
        }
    }.getOrElse { "Failed: ${it.message?.take(36)}" }

    private fun fetchAniListViewerName(token: String): String {
        if (token.isBlank()) return ""
        return runCatching {
            val req = Request.Builder()
                .url("https://graphql.anilist.co")
                .header("Authorization", "Bearer $token")
                .post("""{"query":"query{Viewer{name}}"}""".toRequestBody("application/json".toMediaType()))
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                val data = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject["data"] as? JsonObject
                (data?.get("Viewer") as? JsonObject)?.str("name").orEmpty()
            }
        }.getOrDefault("")
    }

    private suspend fun upsertAccount(account: IntegrationAccount) {
        context.integrationsDataStore.edit { prefs ->
            val current = prefs[accountsKey]?.let {
                runCatching { json.decodeFromString<List<IntegrationAccount>>(it) }.getOrDefault(emptyList())
            }.orEmpty()
            val updated = current.filterNot { it.service == account.service } + account
            prefs[accountsKey] = json.encodeToString(updated)
        }
    }

    private fun mediaKeyOf(details: MediaDetails): String =
        "${details.type.name}:${details.title.lowercase().trim()}:${details.year ?: 0}"

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.dbl(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull
}
