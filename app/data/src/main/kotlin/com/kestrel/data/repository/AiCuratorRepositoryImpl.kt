// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.repository

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.kestrel.core.di.IoDispatcher
import com.kestrel.data.notifications.KestrelNotificationHelper
import com.kestrel.domain.model.AiChatMessage
import com.kestrel.domain.model.AiCuratorPreferences
import com.kestrel.domain.model.AiProviderConfig
import com.kestrel.domain.model.AiProviderType
import com.kestrel.domain.model.AiRecommendedPick
import com.kestrel.domain.repository.AiCuratorRepository
import com.kestrel.domain.repository.IntegrationRepository
import com.kestrel.domain.repository.LibraryRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private val Context.aiCuratorDataStore by preferencesDataStore(name = "kestrel_ai_curator")

/**
 * Multi-AI API Curator supporting Google Gemini, OpenAI, Anthropic Claude, Groq, OpenRouter,
 * and local Ollama endpoints. Uses Kestrel library history & user ratings to recommend
 * latest movies, shows, anime, manga, and novels and trigger proactive "Maybe you'll like" alerts.
 */
@Singleton
class AiCuratorRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val libraryRepository: LibraryRepository,
    private val integrationRepository: IntegrationRepository,
    private val notificationHelper: KestrelNotificationHelper,
    private val json: Json,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : AiCuratorRepository {

    private val prefsKey = stringPreferencesKey("ai_prefs_json")
    private val recsKey = stringPreferencesKey("ai_latest_recs_json")

    private val _chatMessages = MutableStateFlow<List<AiChatMessage>>(emptyList())
    override val chatMessages: Flow<List<AiChatMessage>> = _chatMessages.asStateFlow()

    override val preferences: Flow<AiCuratorPreferences> = context.aiCuratorDataStore.data.map { prefs ->
        prefs[prefsKey]?.let {
            runCatching { json.decodeFromString<AiCuratorPreferences>(it) }.getOrNull()
        } ?: AiCuratorPreferences()
    }

    override val latestRecommendations: Flow<List<AiRecommendedPick>> = context.aiCuratorDataStore.data.map { prefs ->
        prefs[recsKey]?.let {
            runCatching { json.decodeFromString<List<AiRecommendedPick>>(it) }.getOrDefault(emptyList())
        }.orEmpty()
    }

    override suspend fun updatePreferences(transform: (AiCuratorPreferences) -> AiCuratorPreferences) {
        context.aiCuratorDataStore.edit { prefs ->
            val current = prefs[prefsKey]?.let {
                runCatching { json.decodeFromString<AiCuratorPreferences>(it) }.getOrNull()
            } ?: AiCuratorPreferences()
            prefs[prefsKey] = json.encodeToString(transform(current))
        }
    }

    override suspend fun sendMessage(userPrompt: String): Result<AiChatMessage> = withContext(ioDispatcher) {
        runCatching {
            val userMsg = AiChatMessage(
                id = UUID.randomUUID().toString(),
                isUser = true,
                text = userPrompt
            )
            _chatMessages.update { it + userMsg }

            val prefs = preferences.first()
            val activeCfg = resolveActiveProviderConfig(prefs)
            val tasteSummary = buildUserTasteSummary(prefs)
            val systemInstruction = """
                You are Kestrel AI Curator, a smart movies, TV series, anime, manga, and novel discovery assistant.
                User's Taste Profile: $tasteSummary
                Respond concisely and enthusiastically. When suggesting titles, ALSO append a JSON block wrapped in
                