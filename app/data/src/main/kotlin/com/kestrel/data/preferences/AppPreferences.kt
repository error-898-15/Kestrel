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
     * with the user's selected accent color instead of flashing the default color.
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
        val APP_CUSTOMIZE_SETTINGS = stringPreferencesKey("app_customize_settings_json")
        val APP_APPEARANCE_SETTINGS = stringPreferencesKey("app_appearance_settings_json")
        val PROFILES_STATE = stringPreferencesKey("profiles_state_json")
        val KESTREL_PLUG_STATE = stringPreferencesKey("kestrel_plug_state_json")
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
}
