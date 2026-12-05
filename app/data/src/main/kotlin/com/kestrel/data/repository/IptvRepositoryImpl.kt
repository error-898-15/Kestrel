// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.repository

import android.content.Context
import com.kestrel.core.di.IoDispatcher
import com.kestrel.domain.model.DEFAULT_IPTV_PLAYLIST_ID
import com.kestrel.domain.model.DEFAULT_IPTV_PLAYLIST_NAME
import com.kestrel.domain.model.DEFAULT_IPTV_PLAYLIST_URL
import com.kestrel.domain.model.IptvChannel
import com.kestrel.domain.model.IptvGroupMeta
import com.kestrel.domain.model.IptvPlaylistSource
import com.kestrel.domain.model.IptvUserPreferences
import com.kestrel.domain.repository.IptvRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class IptvRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val json: Json,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : IptvRepository {

    private val _channels = MutableStateFlow<List<IptvChannel>>(emptyList())
    override val channels: StateFlow<List<IptvChannel>> = _channels.asStateFlow()

    private val _preferences = MutableStateFlow(IptvUserPreferences())
    override val preferences: StateFlow<IptvUserPreferences> = _preferences.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    override val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    override val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val ioMutex = Mutex()
    private var loadedFromDisk = false

    override suspend fun ensureLoaded() = withContext(ioDispatcher) {
        ioMutex.withLock {
            if (!loadedFromDisk) {
                loadPreferencesFromDisk()
                loadChannelsFromDisk()
                loadedFromDisk = true
            }
        }
        val prefs = _preferences.value
        val stale = prefs.playlists.any { src ->
            src.enabled && (System.currentTimeMillis() - src.lastUpdatedMs > CACHE_TTL_MS)
        }
        if (_channels.value.isEmpty() || stale) {
            refreshAll(force = _channels.value.isEmpty())
        }
    }

    override suspend fun refreshAll(force: Boolean): Result<Int> = withContext(ioDispatcher) {
        if (!force && _isLoading.value) {
            return@withContext Result.success(_channels.value.size)
        }
        _isLoading.value = true
        _errorMessage.value = null
        try {
            val currentPrefs = ioMutex.withLock {
                if (!loadedFromDisk) {
                    loadPreferencesFromDisk()
                    loadedFromDisk = true
                }
                _preferences.value
            }
            val enabledSources = currentPrefs.playlists.filter { it.enabled }
            if (enabledSources.isEmpty()) {
                _channels.value = emptyList()
                saveChannelsToDisk(emptyList())
                _isLoading.value = false
                return@withContext Result.success(0)
            }

            val parsedLists = supervisorScope {
                enabledSources.map { source ->
                    async {
                        source.id to fetchAndParseSource(source.url)
                    }
                }.awaitAll()
            }

            val merged = ArrayList<IptvChannel>(4096)
            val seenStreamUrls = HashSet<String>(4096)
            val updatedCounts = HashMap<String, Int>()
            var lastFailure: Throwable? = null
            var nextNumber = 1

            for ((sourceId, result) in parsedLists) {
                result.onSuccess { list ->
                    updatedCounts[sourceId] = list.size
                    for (channel in list) {
                        if (seenStreamUrls.add(channel.streamUrl)) {
                            merged.add(channel.copy(number = nextNumber++))
                        }
                    }
                }.onFailure { err ->
                    lastFailure = err
                }
            }

            if (merged.isEmpty() && lastFailure != null) {
                val msg = lastFailure?.message ?: "Failed to load IPTV playlist"
                _errorMessage.value = msg
                _isLoading.value = false
                return@withContext Result.failure(lastFailure!!)
            }

            val now = System.currentTimeMillis()
            val updatedPlaylists = currentPrefs.playlists.map { src ->
                val count = updatedCounts[src.id]
                if (count != null) {
                    src.copy(lastUpdatedMs = now, channelCount = count)
                } else {
                    src
                }
            }

            val existingGroups = currentPrefs.groupMetas.toMutableMap()
            var nextOrder = (existingGroups.values.maxOfOrNull { it.sortOrder } ?: -1) + 1
            for (ch in merged) {
                val key = ch.groupTitle
                if (key !in existingGroups) {
                    existingGroups[key] = IptvGroupMeta(
                        originalName = key,
                        displayName = key,
                        sortOrder = nextOrder++
                    )
                }
            }

            val nextPrefs = currentPrefs.copy(
                playlists = updatedPlaylists,
                groupMetas = existingGroups
            )
            ioMutex.withLock {
                _channels.value = merged
                _preferences.value = nextPrefs
                saveChannelsToDisk(merged)
                savePreferencesToDisk(nextPrefs)
            }
            _isLoading.value = false
            Result.success(merged.size)
        } catch (err: Throwable) {
            _errorMessage.value = err.message ?: "Unable to refresh IPTV channels"
            _isLoading.value = false
            Result.failure(err)
        }
    }

    override suspend fun addPlaylist(name: String, url: String): Result<Unit> = withContext(ioDispatcher) {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("http://", ignoreCase = true) &&
            !cleanUrl.startsWith("https://", ignoreCase = true)
        ) {
            return@withContext Result.failure(IllegalArgumentException("Enter a valid http/https M3U playlist URL"))
        }
        val cleanName = name.trim().ifBlank {
            runCatching { java.net.URI(cleanUrl).host?.removePrefix("www.") }.getOrNull().orEmpty()
                .ifBlank { "Custom IPTV" }
        }
        updatePreferences { prefs ->
            if (prefs.playlists.any { it.url.equals(cleanUrl, ignoreCase = true) }) {
                return@updatePreferences prefs
            }
            val newSource = IptvPlaylistSource(
                id = "iptv_${System.currentTimeMillis()}",
                name = cleanName,
                url = cleanUrl,
                isDefault = false,
                enabled = true
            )
            prefs.copy(playlists = prefs.playlists + newSource)
        }
        val refreshRes = refreshAll(force = true)
        if (refreshRes.isSuccess) Result.success(Unit)
        else Result.failure(refreshRes.exceptionOrNull() ?: IllegalStateException("Refresh failed"))
    }

    override suspend fun removePlaylist(playlistId: String) {
        updatePreferences { prefs ->
            val filtered = prefs.playlists.filterNot { it.id == playlistId && !it.isDefault }
            prefs.copy(playlists = filtered)
        }
        refreshAll(force = true)
    }

    override suspend fun togglePlaylistEnabled(playlistId: String, enabled: Boolean) {
        updatePreferences { prefs ->
            prefs.copy(
                playlists = prefs.playlists.map { src ->
                    if (src.id == playlistId) src.copy(enabled = enabled) else src
                }
            )
        }
        refreshAll(force = true)
    }

    override suspend fun recordRecentlyWatched(channelId: String) {
        updatePreferences { prefs ->
            val updated = (listOf(channelId) + prefs.recentlyWatchedIds.filterNot { it == channelId })
                .take(MAX_RECENT_CHANNELS)
            prefs.copy(recentlyWatchedIds = updated)
        }
    }

    override suspend fun toggleGroupFavorite(groupOriginalName: String) {
        updatePreferences { prefs ->
            val current = prefs.groupMetas[groupOriginalName]
                ?: IptvGroupMeta(originalName = groupOriginalName, displayName = groupOriginalName)
            prefs.copy(
                groupMetas = prefs.groupMetas + (groupOriginalName to current.copy(isFavorite = !current.isFavorite))
            )
        }
    }

    override suspend fun toggleGroupHidden(groupOriginalName: String) {
        updatePreferences { prefs ->
            val current = prefs.groupMetas[groupOriginalName]
                ?: IptvGroupMeta(originalName = groupOriginalName, displayName = groupOriginalName)
            prefs.copy(
                groupMetas = prefs.groupMetas + (groupOriginalName to current.copy(isHidden = !current.isHidden))
            )
        }
    }

    override suspend fun renameGroup(groupOriginalName: String, newName: String) {
        val clean = newName.trim().ifBlank { groupOriginalName }
        updatePreferences { prefs ->
            val current = prefs.groupMetas[groupOriginalName]
                ?: IptvGroupMeta(originalName = groupOriginalName, displayName = groupOriginalName)
            prefs.copy(
                groupMetas = prefs.groupMetas + (groupOriginalName to current.copy(displayName = clean))
            )
        }
    }

    override suspend fun setGroupOrder(orderedOriginalNames: List<String>) {
        updatePreferences { prefs ->
            val map = prefs.groupMetas.toMutableMap()
            orderedOriginalNames.forEachIndexed { idx, original ->
                val existing = map[original] ?: IptvGroupMeta(originalName = original, displayName = original)
                map[original] = existing.copy(sortOrder = idx)
            }
            prefs.copy(groupMetas = map)
        }
    }

    override suspend fun toggleChannelHidden(channelId: String) {
        updatePreferences { prefs ->
            val next = if (channelId in prefs.hiddenChannelIds) {
                prefs.hiddenChannelIds - channelId
            } else {
                prefs.hiddenChannelIds + channelId
            }
            prefs.copy(hiddenChannelIds = next)
        }
    }

    override suspend fun toggleChannelFavorite(channelId: String) {
        updatePreferences { prefs ->
            val next = if (channelId in prefs.favoriteChannelIds) {
                prefs.favoriteChannelIds - channelId
            } else {
                prefs.favoriteChannelIds + channelId
            }
            prefs.copy(favoriteChannelIds = next)
        }
    }

    private suspend fun updatePreferences(transform: (IptvUserPreferences) -> IptvUserPreferences) {
        withContext(ioDispatcher) {
            ioMutex.withLock {
                if (!loadedFromDisk) {
                    loadPreferencesFromDisk()
                    loadedFromDisk = true
                }
                val updated = transform(_preferences.value)
                _preferences.value = updated
                savePreferencesToDisk(updated)
            }
        }
    }

    private fun fetchAndParseSource(url: String): Result<List<IptvChannel>> = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Kestrel/1.0 IPTV")
            .build()
        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                error("HTTP ${response.code} loading playlist")
            }
            val body = response.body ?: error("Empty playlist response")
            body.charStream().buffered(64 * 1024).use { reader ->
                M3uPlaylistParser.parse(reader)
            }
        }
    }

    private fun loadPreferencesFromDisk() {
        runCatching {
            val file = File(context.filesDir, PREFS_FILE)
            if (file.exists() && file.length() > 2L) {
                val decoded = json.decodeFromString(IptvUserPreferences.serializer(), file.readText())
                val hasDefault = decoded.playlists.any { it.id == DEFAULT_IPTV_PLAYLIST_ID || it.url == DEFAULT_IPTV_PLAYLIST_URL }
                _preferences.value = if (hasDefault) {
                    decoded
                } else {
                    decoded.copy(
                        playlists = listOf(
                            IptvPlaylistSource(
                                id = DEFAULT_IPTV_PLAYLIST_ID,
                                name = DEFAULT_IPTV_PLAYLIST_NAME,
                                url = DEFAULT_IPTV_PLAYLIST_URL,
                                isDefault = true,
                                enabled = true
                            )
                        ) + decoded.playlists
                    )
                }
            }
        }
    }

    private fun savePreferencesToDisk(prefs: IptvUserPreferences) {
        runCatching {
            val file = File(context.filesDir, PREFS_FILE)
            val tmp = File(context.filesDir, "$PREFS_FILE.tmp")
            tmp.writeText(json.encodeToString(IptvUserPreferences.serializer(), prefs))
            tmp.renameTo(file)
        }
    }

    private fun loadChannelsFromDisk() {
        runCatching {
            val file = File(context.filesDir, CHANNELS_CACHE_FILE)
            if (file.exists() && file.length() > 2L) {
                val decoded = json.decodeFromString(ListSerializer(IptvChannel.serializer()), file.readText())
                if (decoded.isNotEmpty()) {
                    _channels.value = decoded
                }
            }
        }
    }

    private fun saveChannelsToDisk(channels: List<IptvChannel>) {
        runCatching {
            val file = File(context.filesDir, CHANNELS_CACHE_FILE)
            val tmp = File(context.filesDir, "$CHANNELS_CACHE_FILE.tmp")
            tmp.writeText(json.encodeToString(ListSerializer(IptvChannel.serializer()), channels))
            tmp.renameTo(file)
        }
    }

    private companion object {
        const val PREFS_FILE = "iptv_user_prefs_v1.json"
        const val CHANNELS_CACHE_FILE = "iptv_channels_cache_v1.json"
        const val CACHE_TTL_MS = 12L * 60L * 60L * 1000L
        const val MAX_RECENT_CHANNELS = 30
    }
}
