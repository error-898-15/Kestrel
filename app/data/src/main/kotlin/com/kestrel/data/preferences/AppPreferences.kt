// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.kestrel.domain.model.AppAppearanceSettings
import com.kestrel.domain.model.AppCustomizeSettings
import com.kestrel.domain.model.KestrelPlugState
import com.kestrel.domain.model.MangaReaderSettings
import com.kestrel.domain.model.NotificationHistoryItem
import com.kestrel.domain.model.NotificationPreferences
import com.kestrel.domain.model.NovelReaderSettings
import com.kestrel.domain.model.PlayerCustomizationSettings
import com.kestrel.domain.model.PlayerOrientationMode
import com.kestrel.domain.model.ProfilesState
import com.kestrel.domain.model.ServerSearchSettings
import com.kestrel.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.kestrelDataStore: DataStore<Preferences> by preferencesDataStore(name = "kestrel_prefs")
private const val STARTUP_MIRROR_PREFS = "kestrel_startup_mirror"
private const val MIRROR_APPEARANCE_JSON = "appearance_json"
private const val MIRROR_CUSTOMIZE_JSON = "customize_json"

@Singleton
class AppPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json
) : SettingsRepository {

    private val startupMirror by lazy(LazyThreadSafetyMode.NONE) {
        context.getSharedPreferences(STARTUP_MIRROR_PREFS, Context.MODE_PRIVATE)
    }

    /**
     * Synchronous, zero-block startup snapshot of the user's selected theme & appearance.
     * Used on frame 0 in MainActivity so the Kestrel intro animation immediately renders
     * with the user's selected theme & accent color instead of flashing the default color.
     */
    fun getCachedAppearanceSettings(): AppAppearanceSettings {
        val raw = runCatching { startupMirror.getString(MIRROR_APPEARANCE_JSON, null) }.getOrNull()
        if (raw.isNullOrBlank()) return AppAppearanceSettings()
        return runCatching {
            json.decodeFromString(AppAppearanceSettings.serializer(), raw)
        }.getOrDefault(AppAppearanceSettings())
    }

    fun getCachedCustomizeSettings(): AppCustomizeSettings {
        val raw = runCatching { startupMirror.getString(MIRROR_CUSTOMIZE_JSON, null) }.getOrNull()
        if (raw.isNullOrBlank()) return AppCustomizeSettings()
        return runCatching {
            json.decodeFromString(AppCustomizeSettings.serializer(), raw)
        }.getOrDefault(AppCustomizeSettings())
    }

    private fun mirrorRawJson(key: String, raw: String?) {
        runCatching {
            val current = startupMirror.getString(key, null)
            if (current != raw) {
                startupMirror.edit().putString(key, raw).apply()
            }
        }
    }

    private object Keys {
        val DISCLAIMER_ACCEPTED = booleanPreferencesKey("disclaimer_accepted")
        val DEFAULT_SPEED = floatPreferencesKey("default_playback_speed")
        val PLAYER_ORIENTATION_MODE = stringPreferencesKey("player_orientation_mode")
        val SERVER_SEARCH_SETTINGS = stringPreferencesKey("server_search_settings_json")
        val SEEDED_DEFAULT_REPO_URLS = stringSetPreferencesKey("seeded_default_repo_urls")
        val SEEDED_MANGA_REPO_URLS = stringSetPreferencesKey("seeded_manga_repo_urls")
        val MANGA_READER_SETTINGS = stringPreferencesKey("manga_reader_settings_json")
        val NOVEL_READER_SETTINGS = stringPreferencesKey("novel_reader_settings_json")
        val APP_CUSTOMIZE_SETTINGS = stringPreferencesKey("app_customize_settings_json")
        val APP_APPEARANCE_SETTINGS = stringPreferencesKey("app_appearance_settings_json")
        val PROFILES_STATE = stringPreferencesKey("profiles_state_json")
        val KESTREL_PLUG_STATE = stringPreferencesKey("kestrel_plug_state_json")
        val RECENT_SEARCHES_JSON = stringPreferencesKey("recent_searches_json")
        val NOTIFICATION_PREFS_JSON = stringPreferencesKey("notification_prefs_json")
        val NOTIFICATION_HISTORY_JSON = stringPreferencesKey("notification_history_json")
        val KNOWN_REPO_PLUGINS = stringSetPreferencesKey("smart_sync_known_repo_plugins")
        val NOTIFIED_PLUGIN_VERSIONS_JSON = stringPreferencesKey("smart_sync_notified_plugin_versions_json")
        val NOTIFIED_APP_VERSION = stringPreferencesKey("smart_sync_notified_app_version")
        val DISMISSED_APP_VERSION = stringPreferencesKey("app_update_dismissed_version")
        val NOTIFIED_CONTENT_IDS = stringSetPreferencesKey("smart_sync_notified_content_ids")
        val KNOWN_PROVIDER_TITLES_JSON = stringPreferencesKey("smart_sync_known_provider_titles_json")
        val NOTIFICATION_PERMISSION_REQUESTED = booleanPreferencesKey("notification_permission_requested")
        val PLAYER_CUSTOMIZATION_SETTINGS = stringPreferencesKey("player_customization_settings_json")
        val WATCH_PARTY_RELAY_URL = stringPreferencesKey("watch_party_relay_url")
    }

    val disclaimerAccepted: Flow<Boolean> = context.kestrelDataStore.data
        .map { prefs -> prefs[Keys.DISCLAIMER_ACCEPTED] ?: false }
        .distinctUntilChanged()

    override val defaultPlaybackSpeed: Flow<Float> = context.kestrelDataStore.data
        .map { prefs -> prefs[Keys.DEFAULT_SPEED] ?: 1.0f }
        .distinctUntilChanged()

    override val playerOrientationMode: Flow<PlayerOrientationMode> = context.kestrelDataStore.data
        .map { prefs -> prefs[Keys.PLAYER_ORIENTATION_MODE] }
        .distinctUntilChanged()
        .map { raw ->
            if (raw.isNullOrBlank()) {
                PlayerOrientationMode.LANDSCAPE
            } else {
                runCatching { PlayerOrientationMode.valueOf(raw) }
                    .getOrDefault(PlayerOrientationMode.LANDSCAPE)
            }
        }
        .distinctUntilChanged()

    override val serverSearchSettings: Flow<ServerSearchSettings> = context.kestrelDataStore.data
        .map { prefs -> prefs[Keys.SERVER_SEARCH_SETTINGS] }
        .distinctUntilChanged()
        .map { raw ->
            if (raw.isNullOrBlank()) {
                ServerSearchSettings()
            } else {
                runCatching {
                    json.decodeFromString(ServerSearchSettings.serializer(), raw)
                }.getOrDefault(ServerSearchSettings())
            }
        }
        .distinctUntilChanged()

    override val appCustomizeSettings: Flow<AppCustomizeSettings> = context.kestrelDataStore.data
        .map { prefs -> prefs[Keys.APP_CUSTOMIZE_SETTINGS] }
        .distinctUntilChanged()
        .onEach { raw -> mirrorRawJson(MIRROR_CUSTOMIZE_JSON, raw) }
        .map { raw ->
            if (raw.isNullOrBlank()) {
                AppCustomizeSettings()
            } else {
                runCatching {
                    json.decodeFromString(AppCustomizeSettings.serializer(), raw)
                }.getOrDefault(AppCustomizeSettings())
            }
        }
        .distinctUntilChanged()

    override val appAppearanceSettings: Flow<AppAppearanceSettings> = context.kestrelDataStore.data
        .map { prefs -> prefs[Keys.APP_APPEARANCE_SETTINGS] }
        .distinctUntilChanged()
        .onEach { raw -> mirrorRawJson(MIRROR_APPEARANCE_JSON, raw) }
        .map { raw ->
            if (raw.isNullOrBlank()) {
                AppAppearanceSettings()
            } else {
                runCatching {
                    json.decodeFromString(AppAppearanceSettings.serializer(), raw)
                }.getOrDefault(AppAppearanceSettings())
            }
        }
        .distinctUntilChanged()

    override val kestrelPlugState: Flow<KestrelPlugState> = context.kestrelDataStore.data
        .map { prefs -> prefs[Keys.KESTREL_PLUG_STATE] }
        .distinctUntilChanged()
        .map { raw ->
            if (raw.isNullOrBlank()) {
                KestrelPlugState()
            } else {
                runCatching {
                    json.decodeFromString(KestrelPlugState.serializer(), raw)
                }.getOrDefault(KestrelPlugState())
            }
        }
        .distinctUntilChanged()


    override val playerCustomizationSettings: Flow<PlayerCustomizationSettings> = context.kestrelDataStore.data
        .map { prefs -> prefs[Keys.PLAYER_CUSTOMIZATION_SETTINGS] }
        .distinctUntilChanged()
        .map { raw ->
            if (raw.isNullOrBlank()) {
                PlayerCustomizationSettings()
            } else {
                runCatching {
                    json.decodeFromString(PlayerCustomizationSettings.serializer(), raw)
                }.getOrDefault(PlayerCustomizationSettings())
            }
        }
        .distinctUntilChanged()

    override val watchPartyRelayUrl: Flow<String> = context.kestrelDataStore.data
        .map { prefs -> prefs[Keys.WATCH_PARTY_RELAY_URL]?.trim().orEmpty() }
        .distinctUntilChanged()
    override val profilesState: Flow<ProfilesState> = context.kestrelDataStore.data
        .map { prefs -> prefs[Keys.PROFILES_STATE] }
        .distinctUntilChanged()
        .map { raw ->
            if (raw.isNullOrBlank()) {
                ProfilesState()
            } else {
                runCatching {
                    json.decodeFromString(ProfilesState.serializer(), raw)
                }.getOrDefault(ProfilesState())
            }
        }
        .distinctUntilChanged()

    suspend fun getSeededDefaultRepoUrls(): Set<String> =
        context.kestrelDataStore.data.first()[Keys.SEEDED_DEFAULT_REPO_URLS].orEmpty()

    suspend fun markDefaultRepoSeeded(url: String) {
        context.kestrelDataStore.edit { prefs ->
            val current = prefs[Keys.SEEDED_DEFAULT_REPO_URLS].orEmpty()
            prefs[Keys.SEEDED_DEFAULT_REPO_URLS] = current + url
        }
    }

    suspend fun clearSeededDefaultRepos() {
        context.kestrelDataStore.edit { prefs ->
            prefs.remove(Keys.SEEDED_DEFAULT_REPO_URLS)
        }
    }

    val mangaReaderSettings: Flow<MangaReaderSettings> =
        context.kestrelDataStore.data
            .map { prefs -> prefs[Keys.MANGA_READER_SETTINGS] }
            .distinctUntilChanged()
            .map { raw ->
                if (raw.isNullOrBlank()) {
                    MangaReaderSettings()
                } else {
                    runCatching {
                        json.decodeFromString(MangaReaderSettings.serializer(), raw)
                    }.getOrDefault(MangaReaderSettings())
                }
            }
            .distinctUntilChanged()

    suspend fun updateMangaReaderSettings(
        transform: (MangaReaderSettings) -> MangaReaderSettings
    ) {
        context.kestrelDataStore.edit { prefs ->
            val current = prefs[Keys.MANGA_READER_SETTINGS]
                ?.takeIf { it.isNotBlank() }
                ?.let { raw ->
                    runCatching {
                        json.decodeFromString(MangaReaderSettings.serializer(), raw)
                    }.getOrNull()
                }
                ?: MangaReaderSettings()
            prefs[Keys.MANGA_READER_SETTINGS] = json.encodeToString(
                MangaReaderSettings.serializer(),
                transform(current)
            )
        }
    }

    val novelReaderSettings: Flow<NovelReaderSettings> =
        context.kestrelDataStore.data
            .map { prefs -> prefs[Keys.NOVEL_READER_SETTINGS] }
            .distinctUntilChanged()
            .map { raw ->
                if (raw.isNullOrBlank()) {
                    NovelReaderSettings()
                } else {
                    runCatching {
                        json.decodeFromString(NovelReaderSettings.serializer(), raw)
                    }.getOrDefault(NovelReaderSettings())
                }
            }
            .distinctUntilChanged()

    suspend fun updateNovelReaderSettings(
        transform: (NovelReaderSettings) -> NovelReaderSettings
    ) {
        context.kestrelDataStore.edit { prefs ->
            val current = prefs[Keys.NOVEL_READER_SETTINGS]
                ?.takeIf { it.isNotBlank() }
                ?.let { raw ->
                    runCatching {
                        json.decodeFromString(NovelReaderSettings.serializer(), raw)
                    }.getOrNull()
                }
                ?: NovelReaderSettings()
            prefs[Keys.NOVEL_READER_SETTINGS] = json.encodeToString(
                NovelReaderSettings.serializer(),
                transform(current)
            )
        }
    }

    suspend fun getSeededMangaRepoUrls(): Set<String> =
        context.kestrelDataStore.data.first()[Keys.SEEDED_MANGA_REPO_URLS].orEmpty()

    suspend fun markMangaRepoSeeded(url: String) {
        context.kestrelDataStore.edit { prefs ->
            val current = prefs[Keys.SEEDED_MANGA_REPO_URLS].orEmpty()
            prefs[Keys.SEEDED_MANGA_REPO_URLS] = current + url
        }
    }

    suspend fun clearSeededMangaRepos() {
        context.kestrelDataStore.edit { prefs ->
            prefs.remove(Keys.SEEDED_MANGA_REPO_URLS)
        }
    }

    suspend fun acceptDisclaimer() {
        context.kestrelDataStore.edit { prefs ->
            prefs[Keys.DISCLAIMER_ACCEPTED] = true
        }
    }

    override suspend fun resetDisclaimer() {
        context.kestrelDataStore.edit { prefs ->
            prefs[Keys.DISCLAIMER_ACCEPTED] = false
        }
    }

    override suspend fun setDefaultPlaybackSpeed(speed: Float) {
        context.kestrelDataStore.edit { prefs ->
            prefs[Keys.DEFAULT_SPEED] = speed.coerceIn(0.5f, 2.0f)
        }
    }

    override suspend fun setPlayerOrientationMode(mode: PlayerOrientationMode) {
        context.kestrelDataStore.edit { prefs ->
            prefs[Keys.PLAYER_ORIENTATION_MODE] = mode.name
        }
    }

    override suspend fun updateServerSearchSettings(
        transform: (ServerSearchSettings) -> ServerSearchSettings
    ) {
        context.kestrelDataStore.edit { prefs ->
            val current = prefs[Keys.SERVER_SEARCH_SETTINGS]
                ?.takeIf { it.isNotBlank() }
                ?.let { raw ->
                    runCatching { json.decodeFromString(ServerSearchSettings.serializer(), raw) }.getOrNull()
                }
                ?: ServerSearchSettings()
            val updated = transform(current)
            prefs[Keys.SERVER_SEARCH_SETTINGS] = json.encodeToString(ServerSearchSettings.serializer(), updated)
        }
    }

    override suspend fun updateAppCustomizeSettings(
        transform: (AppCustomizeSettings) -> AppCustomizeSettings
    ) {
        var encoded: String? = null
        context.kestrelDataStore.edit { prefs ->
            val current = prefs[Keys.APP_CUSTOMIZE_SETTINGS]
                ?.takeIf { it.isNotBlank() }
                ?.let { raw ->
                    runCatching { json.decodeFromString(AppCustomizeSettings.serializer(), raw) }.getOrNull()
                }
                ?: AppCustomizeSettings()
            val updated = transform(current)
            encoded = json.encodeToString(AppCustomizeSettings.serializer(), updated)
            prefs[Keys.APP_CUSTOMIZE_SETTINGS] = encoded!!
        }
        mirrorRawJson(MIRROR_CUSTOMIZE_JSON, encoded)
    }

    override suspend fun updateAppAppearanceSettings(
        transform: (AppAppearanceSettings) -> AppAppearanceSettings
    ) {
        var encoded: String? = null
        context.kestrelDataStore.edit { prefs ->
            val current = prefs[Keys.APP_APPEARANCE_SETTINGS]
                ?.takeIf { it.isNotBlank() }
                ?.let { raw ->
                    runCatching { json.decodeFromString(AppAppearanceSettings.serializer(), raw) }.getOrNull()
                }
                ?: AppAppearanceSettings()
            val updated = transform(current)
            encoded = json.encodeToString(AppAppearanceSettings.serializer(), updated)
            prefs[Keys.APP_APPEARANCE_SETTINGS] = encoded!!
        }
        mirrorRawJson(MIRROR_APPEARANCE_JSON, encoded)
    }

    override suspend fun updateProfilesState(
        transform: (ProfilesState) -> ProfilesState
    ) {
        context.kestrelDataStore.edit { prefs ->
            val current = prefs[Keys.PROFILES_STATE]
                ?.takeIf { it.isNotBlank() }
                ?.let { raw ->
                    runCatching { json.decodeFromString(ProfilesState.serializer(), raw) }.getOrNull()
                }
                ?: ProfilesState()
            val updated = transform(current)
            prefs[Keys.PROFILES_STATE] = json.encodeToString(ProfilesState.serializer(), updated)
        }
    }

    override suspend fun updateKestrelPlugState(
        transform: (KestrelPlugState) -> KestrelPlugState
    ) {
        context.kestrelDataStore.edit { prefs ->
            val current = prefs[Keys.KESTREL_PLUG_STATE]
                ?.takeIf { it.isNotBlank() }
                ?.let { raw ->
                    runCatching {
                        json.decodeFromString(KestrelPlugState.serializer(), raw)
                    }.getOrNull()
                }
                ?: KestrelPlugState()
            val updated = transform(current)
            prefs[Keys.KESTREL_PLUG_STATE] = json.encodeToString(
                KestrelPlugState.serializer(),
                updated
            )
        }
    }

    override val recentSearches: Flow<List<String>> = context.kestrelDataStore.data
        .map { prefs -> prefs[Keys.RECENT_SEARCHES_JSON] }
        .distinctUntilChanged()
        .map { raw ->
            if (raw.isNullOrBlank()) emptyList()
            else runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
        }
        .distinctUntilChanged()

    override val notificationPreferences: Flow<NotificationPreferences> = context.kestrelDataStore.data
        .map { prefs -> prefs[Keys.NOTIFICATION_PREFS_JSON] }
        .distinctUntilChanged()
        .map { raw ->
            if (raw.isNullOrBlank()) NotificationPreferences()
            else runCatching {
                json.decodeFromString(NotificationPreferences.serializer(), raw)
            }.getOrDefault(NotificationPreferences())
        }
        .distinctUntilChanged()

    override val notificationHistory: Flow<List<NotificationHistoryItem>> = context.kestrelDataStore.data
        .map { prefs -> prefs[Keys.NOTIFICATION_HISTORY_JSON] }
        .distinctUntilChanged()
        .map { raw ->
            if (raw.isNullOrBlank()) emptyList()
            else runCatching {
                json.decodeFromString<List<NotificationHistoryItem>>(raw)
            }.getOrDefault(emptyList())
        }
        .distinctUntilChanged()

    override suspend fun addRecentSearch(query: String) {
        val clean = query.trim()
        if (clean.isBlank()) return
        context.kestrelDataStore.edit { prefs ->
            val current = prefs[Keys.RECENT_SEARCHES_JSON]
                ?.takeIf { it.isNotBlank() }
                ?.let { raw -> runCatching { json.decodeFromString<List<String>>(raw) }.getOrNull() }
                ?: emptyList()
            val updated = (listOf(clean) + current.filterNot { it.equals(clean, ignoreCase = true) }).take(12)
            prefs[Keys.RECENT_SEARCHES_JSON] = json.encodeToString(updated)
        }
    }

    override suspend fun removeRecentSearch(query: String) {
        val clean = query.trim()
        if (clean.isBlank()) return
        context.kestrelDataStore.edit { prefs ->
            val current = prefs[Keys.RECENT_SEARCHES_JSON]
                ?.takeIf { it.isNotBlank() }
                ?.let { raw -> runCatching { json.decodeFromString<List<String>>(raw) }.getOrNull() }
                ?: emptyList()
            val updated = current.filterNot { it.equals(clean, ignoreCase = true) }
            prefs[Keys.RECENT_SEARCHES_JSON] = json.encodeToString(updated)
        }
    }

    override suspend fun clearRecentSearches() {
        context.kestrelDataStore.edit { prefs ->
            prefs.remove(Keys.RECENT_SEARCHES_JSON)
        }
    }

    override suspend fun updateNotificationPreferences(
        transform: (NotificationPreferences) -> NotificationPreferences
    ) {
        context.kestrelDataStore.edit { prefs ->
            val current = prefs[Keys.NOTIFICATION_PREFS_JSON]
                ?.takeIf { it.isNotBlank() }
                ?.let { raw ->
                    runCatching { json.decodeFromString(NotificationPreferences.serializer(), raw) }.getOrNull()
                }
                ?: NotificationPreferences()
            prefs[Keys.NOTIFICATION_PREFS_JSON] = json.encodeToString(
                NotificationPreferences.serializer(),
                transform(current)
            )
        }
    }

    override suspend fun appendNotificationHistory(items: List<NotificationHistoryItem>) {
        if (items.isEmpty()) return
        context.kestrelDataStore.edit { prefs ->
            val current = prefs[Keys.NOTIFICATION_HISTORY_JSON]
                ?.takeIf { it.isNotBlank() }
                ?.let { raw ->
                    runCatching { json.decodeFromString<List<NotificationHistoryItem>>(raw) }.getOrNull()
                }
                ?: emptyList()
            val merged = (items + current)
                .distinctBy { it.id }
                .sortedByDescending { it.timestampEpochMs }
                .take(60)
            prefs[Keys.NOTIFICATION_HISTORY_JSON] = json.encodeToString(merged)
        }
    }

    override suspend fun clearNotificationHistory() {
        context.kestrelDataStore.edit { prefs ->
            prefs.remove(Keys.NOTIFICATION_HISTORY_JSON)
        }
    }

    // Smart notification & updater deduplication helpers
    suspend fun getKnownRepoPlugins(): Set<String> =
        context.kestrelDataStore.data.first()[Keys.KNOWN_REPO_PLUGINS].orEmpty()

    suspend fun saveKnownRepoPlugins(ids: Set<String>) {
        context.kestrelDataStore.edit { prefs ->
            prefs[Keys.KNOWN_REPO_PLUGINS] = ids
        }
    }

    suspend fun getNotifiedPluginVersions(): Map<String, Int> {
        val raw = context.kestrelDataStore.data.first()[Keys.NOTIFIED_PLUGIN_VERSIONS_JSON]
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching { json.decodeFromString<Map<String, Int>>(raw) }.getOrDefault(emptyMap())
    }

    suspend fun saveNotifiedPluginVersions(versions: Map<String, Int>) {
        context.kestrelDataStore.edit { prefs ->
            prefs[Keys.NOTIFIED_PLUGIN_VERSIONS_JSON] = json.encodeToString(versions)
        }
    }

    suspend fun getNotifiedAppVersion(): String? =
        context.kestrelDataStore.data.first()[Keys.NOTIFIED_APP_VERSION]

    suspend fun setNotifiedAppVersion(version: String) {
        context.kestrelDataStore.edit { prefs ->
            prefs[Keys.NOTIFIED_APP_VERSION] = version
        }
    }

    suspend fun getDismissedAppVersion(): String? =
        context.kestrelDataStore.data.first()[Keys.DISMISSED_APP_VERSION]

    suspend fun setDismissedAppVersion(version: String) {
        context.kestrelDataStore.edit { prefs ->
            prefs[Keys.DISMISSED_APP_VERSION] = version
        }
    }

    suspend fun getNotifiedContentIds(): Set<String> =
        context.kestrelDataStore.data.first()[Keys.NOTIFIED_CONTENT_IDS].orEmpty()

    suspend fun saveNotifiedContentIds(ids: Set<String>) {
        context.kestrelDataStore.edit { prefs ->
            // Bound retained set size so DataStore never grows unbounded
            prefs[Keys.NOTIFIED_CONTENT_IDS] = ids.toList().takeLast(250).toSet()
        }
    }

    suspend fun getKnownProviderTitles(): Map<String, List<String>> {
        val raw = context.kestrelDataStore.data.first()[Keys.KNOWN_PROVIDER_TITLES_JSON]
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching { json.decodeFromString<Map<String, List<String>>>(raw) }.getOrDefault(emptyMap())
    }

    suspend fun saveKnownProviderTitles(titlesByProvider: Map<String, List<String>>) {
        val bounded = titlesByProvider.entries
            .take(120)
            .associate { (providerId, keys) -> providerId to keys.distinct().take(200) }
        context.kestrelDataStore.edit { prefs ->
            prefs[Keys.KNOWN_PROVIDER_TITLES_JSON] = json.encodeToString(bounded)
        }
    }

    suspend fun hasPromptedNotificationPermission(): Boolean =
        context.kestrelDataStore.data.first()[Keys.NOTIFICATION_PERMISSION_REQUESTED] ?: false

    suspend fun markNotificationPermissionPrompted() {
        context.kestrelDataStore.edit { prefs ->
            prefs[Keys.NOTIFICATION_PERMISSION_REQUESTED] = true
        }
    }

    override suspend fun updatePlayerCustomizationSettings(
        transform: (PlayerCustomizationSettings) -> PlayerCustomizationSettings
    ) {
        context.kestrelDataStore.edit { prefs ->
            val current = prefs[Keys.PLAYER_CUSTOMIZATION_SETTINGS]
                ?.takeIf { it.isNotBlank() }
                ?.let { raw ->
                    runCatching { json.decodeFromString(PlayerCustomizationSettings.serializer(), raw) }.getOrNull()
                }
                ?: PlayerCustomizationSettings()
            val updated = transform(current)
            prefs[Keys.PLAYER_CUSTOMIZATION_SETTINGS] =
                json.encodeToString(PlayerCustomizationSettings.serializer(), updated)
        }
    }

    override suspend fun setWatchPartyRelayUrl(url: String) {
        context.kestrelDataStore.edit { prefs ->
            val clean = url.trim()
            if (clean.isEmpty()) {
                prefs.remove(Keys.WATCH_PARTY_RELAY_URL)
            } else {
                prefs[Keys.WATCH_PARTY_RELAY_URL] = clean
            }
        }
    }
}

