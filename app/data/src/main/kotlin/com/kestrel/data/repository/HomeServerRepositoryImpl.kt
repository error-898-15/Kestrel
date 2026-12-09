// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.repository

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.kestrel.core.di.IoDispatcher
import com.kestrel.domain.model.DiscoveredLanServer
import com.kestrel.domain.model.HomeServerConfig
import com.kestrel.domain.model.HomeServerLibrary
import com.kestrel.domain.model.HomeServerType
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.QuickConnectChallenge
import com.kestrel.domain.repository.HomeServerRepository
import com.kestrel.pluginhost.AdapterRegistry
import com.kestrel.pluginhost.homeserver.HomeServerSourceProvider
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
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private val Context.homeServerDataStore by preferencesDataStore(name = "kestrel_home_servers")

@Singleton
class HomeServerRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val adapterRegistry: AdapterRegistry,
    private val json: Json,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : HomeServerRepository {

    private val serversKey = stringPreferencesKey("servers_json")

    override val servers: Flow<List<HomeServerConfig>> = context.homeServerDataStore.data.map { prefs ->
        val raw = prefs[serversKey].orEmpty()
        if (raw.isBlank()) emptyList()
        else runCatching { json.decodeFromString<List<HomeServerConfig>>(raw) }.getOrDefault(emptyList())
    }

    override suspend fun registerEnabledServersInRuntime() = withContext(ioDispatcher) {
        val current = servers.first()
        current.forEach { cfg ->
            val providerId = "homeserver:${cfg.id}"
            adapterRegistry.unregisterByPlugin(providerId)
            if (cfg.isEnabled && cfg.accessToken.isNotBlank()) {
                adapterRegistry.register(HomeServerSourceProvider(cfg, okHttpClient, json))
            }
        }
    }

    override suspend fun discoverLanServers(): List<DiscoveredLanServer> = withContext(ioDispatcher) {
        val found = mutableListOf<DiscoveredLanServer>()
        runCatching {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 1200
                val probes = listOf(
                    "who is JellyfinServer?" to HomeServerType.JELLYFIN,
                    "who is EmbyServer?" to HomeServerType.EMBY
                )
                for ((msg, type) in probes) {
                    val data = msg.toByteArray()
                    val packet = DatagramPacket(data, data.size, InetAddress.getByName("255.255.255.255"), 7359)
                    socket.send(packet)
                    val buf = ByteArray(2048)
                    repeat(4) {
                        val respPacket = DatagramPacket(buf, buf.size)
                        runCatching {
                            socket.receive(respPacket)
                            val payload = String(respPacket.data, 0, respPacket.length)
                            val obj = json.parseToJsonElement(payload).jsonObject
                            val address = (obj["Address"] as? JsonPrimitive)?.contentOrNull
                                ?: "http://${respPacket.address.hostAddress}:${type.defaultPort}"
                            val name = (obj["Name"] as? JsonPrimitive)?.contentOrNull ?: type.displayName
                            val serverId = (obj["Id"] as? JsonPrimitive)?.contentOrNull ?: address
                            if (found.none { it.address.equals(address, true) }) {
                                found.add(DiscoveredLanServer(name, address, serverId, type))
                            }
                        }
                    }
                }
            }
        }
        found
    }

    override suspend fun authenticateAndAddServer(
        name: String,
        type: HomeServerType,
        baseUrl: String,
        username: String,
        passwordOrToken: String,
        useTokenDirectly: Boolean
    ): Result<HomeServerConfig> = withContext(ioDispatcher) {
        runCatching {
            val cleanBase = normalizeBaseUrl(baseUrl)
            val deviceId = "kestrel-${UUID.randomUUID().toString().take(8)}"
            val startMs = System.currentTimeMillis()

            val config = when (type) {
                HomeServerType.JELLYFIN, HomeServerType.EMBY -> {
                    val (token, userId, serverId, serverName, version) = if (useTokenDirectly) {
                        val info = fetchJellyfinSystemInfo(cleanBase, passwordOrToken)
                        JellyfinAuthResult(passwordOrToken, username.ifBlank { "default" }, info.first, info.second, info.third)
                    } else {
                        authenticateJellyfinPassword(cleanBase, username, passwordOrToken, deviceId)
                    }
                    val libraries = fetchJellyfinLibraries(cleanBase, userId, token)
                    HomeServerConfig(
                        id = "srv_${UUID.randomUUID().toString().take(10)}",
                        name = name.ifBlank { serverName.ifBlank { type.displayName } },
                        type = type,
                        baseUrl = cleanBase,
                        username = username,
                        accessToken = token,
                        userId = userId,
                        serverId = serverId,
                        deviceId = deviceId,
                        libraries = libraries,
                        lastLatencyMs = System.currentTimeMillis() - startMs,
                        serverVersion = version,
                        isReachable = true,
                        addedAtEpochMs = System.currentTimeMillis()
                    )
                }
                HomeServerType.PLEX -> {
                    val libraries = fetchPlexLibraries(cleanBase, passwordOrToken)
                    HomeServerConfig(
                        id = "srv_${UUID.randomUUID().toString().take(10)}",
                        name = name.ifBlank { "Plex Media Server" },
                        type = HomeServerType.PLEX,
                        baseUrl = cleanBase,
                        username = username,
                        accessToken = passwordOrToken,
                        deviceId = deviceId,
                        libraries = libraries,
                        lastLatencyMs = System.currentTimeMillis() - startMs,
                        isReachable = true,
                        addedAtEpochMs = System.currentTimeMillis()
                    )
                }
                HomeServerType.WEBDAV, HomeServerType.KOMGA_KAVITA -> {
                    HomeServerConfig(
                        id = "srv_${UUID.randomUUID().toString().take(10)}",
                        name = name.ifBlank { type.displayName },
                        type = type,
                        baseUrl = cleanBase,
                        username = username,
                        accessToken = passwordOrToken,
                        deviceId = deviceId,
                        libraries = listOf(HomeServerLibrary("root", "All Files", "movies", 0, true)),
                        lastLatencyMs = System.currentTimeMillis() - startMs,
                        isReachable = true,
                        addedAtEpochMs = System.currentTimeMillis()
                    )
                }
            }

            saveServerList { list -> list.filterNot { it.id == config.id } + config }
            registerEnabledServersInRuntime()
            config
        }
    }

    override suspend fun startQuickConnect(
        type: HomeServerType,
        baseUrl: String
    ): Result<QuickConnectChallenge> = withContext(ioDispatcher) {
        runCatching {
            val cleanBase = normalizeBaseUrl(baseUrl)
            when (type) {
                HomeServerType.JELLYFIN -> {
                    val req = Request.Builder()
                        .url("$cleanBase/QuickConnect/Initiate")
                        .header("Authorization", """MediaBrowser Client="Kestrel", Device="AndroidTV", DeviceId="kestrel-qc", Version="1.0"""")
                        .post("".toRequestBody("application/json".toMediaType()))
                        .build()
                    okHttpClient.newCall(req).execute().use { resp ->
                        require(resp.isSuccessful) { "Quick Connect disabled on server (HTTP ${resp.code})" }
                        val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                        QuickConnectChallenge(
                            secret = (obj["Secret"] as? JsonPrimitive)?.contentOrNull ?: error("Missing secret"),
                            code = (obj["Code"] as? JsonPrimitive)?.contentOrNull ?: error("Missing code"),
                            verificationUrl = "$cleanBase/web/index.html#!/quickconnect"
                        )
                    }
                }
                HomeServerType.PLEX -> {
                    val req = Request.Builder()
                        .url("https://plex.tv/api/v2/pins?strong=true")
                        .header("Accept", "application/json")
                        .header("X-Plex-Product", "Kestrel")
                        .header("X-Plex-Client-Identifier", "kestrel-tv-pin")
                        .post("".toRequestBody("application/json".toMediaType()))
                        .build()
                    okHttpClient.newCall(req).execute().use { resp ->
                        val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                        QuickConnectChallenge(
                            secret = (obj["id"] as? JsonPrimitive)?.contentOrNull ?: error("Missing PIN id"),
                            code = (obj["code"] as? JsonPrimitive)?.contentOrNull ?: error("Missing PIN code"),
                            verificationUrl = "https://plex.tv/link"
                        )
                    }
                }
                else -> error("Quick Connect is available for Jellyfin and Plex servers.")
            }
        }
    }

    override suspend fun pollQuickConnect(
        name: String,
        type: HomeServerType,
        baseUrl: String,
        challenge: QuickConnectChallenge
    ): Result<HomeServerConfig> = withContext(ioDispatcher) {
        runCatching {
            val cleanBase = normalizeBaseUrl(baseUrl)
            when (type) {
                HomeServerType.JELLYFIN -> {
                    val authReq = Request.Builder()
                        .url("$cleanBase/Users/AuthenticateWithQuickConnect")
                        .header("Authorization", """MediaBrowser Client="Kestrel", Device="AndroidTV", DeviceId="kestrel-qc", Version="1.0"""")
                        .post("""{"Secret":"${challenge.secret}"}""".toRequestBody("application/json".toMediaType()))
                        .build()
                    okHttpClient.newCall(authReq).execute().use { resp ->
                        require(resp.isSuccessful) { "Waiting for approval on Jellyfin Quick Connect..." }
                        val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                        val token = (obj["AccessToken"] as? JsonPrimitive)?.contentOrNull ?: error("No AccessToken yet")
                        val userObj = obj["User"] as? JsonObject
                        val userId = (userObj?.get("Id") as? JsonPrimitive)?.contentOrNull.orEmpty()
                        val userName = (userObj?.get("Name") as? JsonPrimitive)?.contentOrNull.orEmpty()
                        val libraries = fetchJellyfinLibraries(cleanBase, userId, token)
                        val cfg = HomeServerConfig(
                            id = "srv_${UUID.randomUUID().toString().take(10)}",
                            name = name.ifBlank { "Jellyfin Server" },
                            type = HomeServerType.JELLYFIN,
                            baseUrl = cleanBase,
                            username = userName,
                            accessToken = token,
                            userId = userId,
                            libraries = libraries,
                            isReachable = true,
                            addedAtEpochMs = System.currentTimeMillis()
                        )
                        saveServerList { it + cfg }
                        registerEnabledServersInRuntime()
                        cfg
                    }
                }
                HomeServerType.PLEX -> {
                    val req = Request.Builder()
                        .url("https://plex.tv/api/v2/pins/${challenge.secret}")
                        .header("Accept", "application/json")
                        .header("X-Plex-Client-Identifier", "kestrel-tv-pin")
                        .get()
                        .build()
                    okHttpClient.newCall(req).execute().use { resp ->
                        val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                        val authToken = (obj["authToken"] as? JsonPrimitive)?.contentOrNull
                            ?.takeIf { it.isNotBlank() }
                            ?: error("Waiting for PIN approval at plex.tv/link...")
                        authenticateAndAddServer(
                            name = name.ifBlank { "Plex Media Server" },
                            type = HomeServerType.PLEX,
                            baseUrl = cleanBase,
                            username = "Plex User",
                            passwordOrToken = authToken,
                            useTokenDirectly = true
                        ).getOrThrow()
                    }
                }
                else -> error("Unsupported Quick Connect server type")
            }
        }
    }

    override suspend fun refreshServer(serverId: String): Result<HomeServerConfig> = withContext(ioDispatcher) {
        runCatching {
            val existing = servers.first().firstOrNull { it.id == serverId } ?: error("Server not found")
            val start = System.currentTimeMillis()
            val refreshedLibs = when (existing.type) {
                HomeServerType.JELLYFIN, HomeServerType.EMBY ->
                    fetchJellyfinLibraries(existing.baseUrl, existing.userId, existing.accessToken)
                HomeServerType.PLEX ->
                    fetchPlexLibraries(existing.baseUrl, existing.accessToken)
                else -> existing.libraries
            }
            val updated = existing.copy(
                libraries = refreshedLibs,
                isReachable = true,
                lastLatencyMs = System.currentTimeMillis() - start,
                lastError = null
            )
            saveServerList { list -> list.map { if (it.id == serverId) updated else it } }
            registerEnabledServersInRuntime()
            updated
        }
    }

    override suspend fun browseServerItems(serverId: String, libraryId: String?): Result<List<MediaSummary>> =
        withContext(ioDispatcher) {
            runCatching {
                val cfg = servers.first().firstOrNull { it.id == serverId }
                    ?: error("Home server not found")
                val provider = HomeServerSourceProvider(cfg, okHttpClient, json)
                val rows = provider.getCatalog(1).getOrThrow()
                if (libraryId.isNullOrBlank()) {
                    rows.flatMap { it.items }
                } else {
                    rows.firstOrNull { it.id.contains(libraryId) }?.items ?: rows.flatMap { it.items }
                }
            }
        }

    override suspend fun toggleServerEnabled(serverId: String, enabled: Boolean) {
        saveServerList { list -> list.map { if (it.id == serverId) it.copy(isEnabled = enabled) else it } }
        registerEnabledServersInRuntime()
    }

    override suspend fun toggleLibraryEnabled(serverId: String, libraryId: String, enabled: Boolean) {
        saveServerList { list ->
            list.map { srv ->
                if (srv.id != serverId) srv
                else srv.copy(libraries = srv.libraries.map { lib ->
                    if (lib.id == libraryId) lib.copy(isEnabled = enabled) else lib
                })
            }
        }
        registerEnabledServersInRuntime()
    }

    override suspend fun updatePlaybackOptions(serverId: String, preferDirectPlay: Boolean, maxBitrateMbps: Int) {
        saveServerList { list ->
            list.map {
                if (it.id == serverId) it.copy(preferDirectPlay = preferDirectPlay, maxBitrateMbps = maxBitrateMbps)
                else it
            }
        }
        registerEnabledServersInRuntime()
    }

    override suspend fun removeServer(serverId: String) {
        saveServerList { list -> list.filterNot { it.id == serverId } }
        adapterRegistry.unregisterByPlugin("homeserver:$serverId")
    }

    private data class JellyfinAuthResult(
        val token: String,
        val userId: String,
        val serverId: String,
        val serverName: String,
        val version: String
    )

    private fun authenticateJellyfinPassword(
        baseUrl: String,
        username: String,
        password: String,
        deviceId: String
    ): JellyfinAuthResult {
        val bodyJson = JsonObject(
            mapOf("Username" to JsonPrimitive(username), "Pw" to JsonPrimitive(password))
        ).toString()
        val req = Request.Builder()
            .url("$baseUrl/Users/AuthenticateByName")
            .header("Authorization", """MediaBrowser Client="Kestrel", Device="Android", DeviceId="$deviceId", Version="1.0"""")
            .post(bodyJson.toRequestBody("application/json".toMediaType()))
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            require(resp.isSuccessful) { "Login failed (HTTP ${resp.code})" }
            val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            val token = (obj["AccessToken"] as? JsonPrimitive)?.contentOrNull ?: error("Missing AccessToken")
            val userObj = obj["User"] as? JsonObject
            val userId = (userObj?.get("Id") as? JsonPrimitive)?.contentOrNull.orEmpty()
            val serverId = (obj["ServerId"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val info = runCatching { fetchJellyfinSystemInfo(baseUrl, token) }.getOrDefault(Triple(serverId, "Media Server", ""))
            return JellyfinAuthResult(token, userId, info.first, info.second, info.third)
        }
    }

    private fun fetchJellyfinSystemInfo(baseUrl: String, token: String): Triple<String, String, String> {
        val req = Request.Builder()
            .url("$baseUrl/System/Info")
            .header("X-Emby-Token", token)
            .get()
            .build()
        return okHttpClient.newCall(req).execute().use { resp ->
            val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            Triple(
                (obj["Id"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                (obj["ServerName"] as? JsonPrimitive)?.contentOrNull ?: "Media Server",
                (obj["Version"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            )
        }
    }

    private fun fetchJellyfinLibraries(baseUrl: String, userId: String, token: String): List<HomeServerLibrary> {
        val req = Request.Builder()
            .url("$baseUrl/Users/$userId/Views")
            .header("X-Emby-Token", token)
            .get()
            .build()
        return okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            (obj["Items"] as? JsonArray).orEmpty().mapNotNull { el ->
                val item = el as? JsonObject ?: return@mapNotNull null
                val id = (item["Id"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                HomeServerLibrary(
                    id = id,
                    name = (item["Name"] as? JsonPrimitive)?.contentOrNull ?: "Library",
                    collectionType = (item["CollectionType"] as? JsonPrimitive)?.contentOrNull ?: "movies",
                    itemCount = (item["ChildCount"] as? JsonPrimitive)?.intOrNull ?: 0,
                    isEnabled = true
                )
            }
        }
    }

    private fun fetchPlexLibraries(baseUrl: String, token: String): List<HomeServerLibrary> {
        val req = Request.Builder()
            .url("$baseUrl/library/sections?X-Plex-Token=$token")
            .header("Accept", "application/json")
            .get()
            .build()
        return okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            val dirs = ((obj["MediaContainer"] as? JsonObject)?.get("Directory") as? JsonArray).orEmpty()
            dirs.mapNotNull { el ->
                val d = el as? JsonObject ?: return@mapNotNull null
                val key = (d["key"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                HomeServerLibrary(
                    id = key,
                    name = (d["title"] as? JsonPrimitive)?.contentOrNull ?: "Section $key",
                    collectionType = (d["type"] as? JsonPrimitive)?.contentOrNull ?: "movie",
                    isEnabled = true
                )
            }
        }
    }

    private suspend fun saveServerList(transform: (List<HomeServerConfig>) -> List<HomeServerConfig>) {
        context.homeServerDataStore.edit { prefs ->
            val current = prefs[serversKey]?.let {
                runCatching { json.decodeFromString<List<HomeServerConfig>>(it) }.getOrDefault(emptyList())
            }.orEmpty()
            prefs[serversKey] = json.encodeToString(transform(current))
        }
    }

    private fun normalizeBaseUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed
        else "http://$trimmed"
    }
}
