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
import com.kestrel.domain.model.NotificationCategory
import com.kestrel.domain.model.NotificationHistoryItem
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
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID
import java.util.concurrent.TimeUnit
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
                ```json fences at the very end of your reply, shaped exactly like:
                {"picks":[{"title":"Title","year":2024,"mediaType":"MOVIE","reason":"Why it fits","matchPercent":90}]}
                mediaType must be one of MOVIE, SERIES, ANIME, MANGA, NOVEL. Do not mention the JSON block in your text.
            """.trimIndent()

            val history = _chatMessages.value.takeLast(MAX_HISTORY_MESSAGES)
            val rawReply = callProvider(activeCfg, systemInstruction, history)
            val picks = parsePicks(rawReply)
            val displayText = stripJsonBlock(rawReply).ifBlank {
                if (picks.isNotEmpty()) "Here are some picks for you:" else rawReply.trim()
            }

            val aiMsg = AiChatMessage(
                id = UUID.randomUUID().toString(),
                isUser = false,
                text = displayText,
                picks = picks,
                providerUsed = activeCfg.provider
            )
            _chatMessages.update { it + aiMsg }
            aiMsg
        }
    }

    override suspend fun generateProactiveRecommendations(
        triggerNotification: Boolean
    ): Result<List<AiRecommendedPick>> = withContext(ioDispatcher) {
        runCatching {
            val prefs = preferences.first()
            val activeCfg = resolveActiveProviderConfig(prefs)
            val tasteSummary = buildUserTasteSummary(prefs)
            val scope = if (prefs.includeAnimeMangaNovels) {
                "movies, TV series, anime, manga and novels"
            } else {
                "movies and TV series"
            }
            val systemInstruction = """
                You are Kestrel AI Curator. Recommend recent or upcoming $scope the user has NOT already watched.
                User's Taste Profile: $tasteSummary
                Reply ONLY with JSON (no prose, no markdown), shaped exactly like:
                {"picks":[{"title":"Title","year":2025,"mediaType":"MOVIE","reason":"One short sentence on why it fits","matchPercent":90}]}
                mediaType must be one of MOVIE, SERIES, ANIME, MANGA, NOVEL. Return 5 picks.
            """.trimIndent()
            val prompt = AiChatMessage(
                id = UUID.randomUUID().toString(),
                isUser = true,
                text = "Pick 5 titles I'd probably love right now."
            )

            val rawReply = callProvider(activeCfg, systemInstruction, listOf(prompt))
            val picks = parsePicks(rawReply)
            if (picks.isEmpty()) {
                throw IllegalStateException("${activeCfg.provider.displayName} returned no recommendations")
            }

            context.aiCuratorDataStore.edit { store ->
                store[recsKey] = json.encodeToString(picks)
            }

            if (triggerNotification && notificationHelper.hasNotificationPermission()) {
                val top = picks.first()
                val now = System.currentTimeMillis()
                val others = picks.drop(1).take(3).joinToString(", ") { it.title }
                val message = buildString {
                    append(top.reason)
                    if (others.isNotBlank()) append(" Also: ").append(others)
                }
                notificationHelper.postSystemNotification(
                    NotificationHistoryItem(
                        id = "ai_pick_$now",
                        category = NotificationCategory.NEW_CONTENT,
                        title = "Maybe you'll like ${top.title}" + (top.year?.let { " ($it)" } ?: ""),
                        message = message,
                        timestampEpochMs = now,
                        targetRoute = "",
                        imageUrl = top.posterUrl,
                        count = picks.size
                    )
                )
                updatePreferences { it.copy(lastNotificationEpochMs = now) }
            }
            picks
        }
    }

    override suspend fun clearChat() {
        _chatMessages.value = emptyList()
    }

    // region Provider resolution & taste profile

    private fun resolveActiveProviderConfig(prefs: AiCuratorPreferences): AiProviderConfig {
        val cfg = prefs.providers.firstOrNull { it.provider == prefs.activeProvider }
            ?: AiProviderConfig(prefs.activeProvider)
        val needsKey = cfg.provider != AiProviderType.OLLAMA_LOCAL
        if (needsKey && cfg.apiKey.isBlank()) {
            throw IllegalStateException("Add an API key for ${cfg.provider.displayName} in AI APIs first")
        }
        return cfg.copy(
            baseUrl = cfg.baseUrl.ifBlank { cfg.provider.defaultBaseUrl }.trimEnd('/'),
            model = cfg.model.ifBlank { cfg.provider.defaultModel }
        )
    }

    private suspend fun buildUserTasteSummary(prefs: AiCuratorPreferences): String {
        val favorites = runCatching { libraryRepository.favorites.first() }.getOrDefault(emptyList())
        val history = runCatching { libraryRepository.history.first() }.getOrDefault(emptyList())
        val ratings = runCatching { integrationRepository.ratings.first() }.getOrDefault(emptyList())

        val parts = mutableListOf<String>()
        if (prefs.preferredMoods.isNotEmpty()) {
            parts += "Preferred moods/genres: ${prefs.preferredMoods.joinToString(", ")}"
        }
        if (favorites.isNotEmpty()) {
            parts += "Favorites: " + favorites.take(15).joinToString(", ") { "${it.title} (${it.type})" }
        }
        if (history.isNotEmpty()) {
            parts += "Recently watched: " + history
                .sortedByDescending { it.updatedAtEpochMs }
                .take(20)
                .joinToString(", ") { "${it.title} (${it.type})" }
        }
        if (ratings.isNotEmpty()) {
            parts += "Ratings out of 10: " + ratings
                .sortedByDescending { it.updatedAtEpochMs }
                .take(20)
                .joinToString(", ") { r ->
                    "${r.title}${r.year?.let { " ($it)" } ?: ""} = ${"%.1f".format(r.scoreOutOf10)}"
                }
        }
        if (!prefs.includeAnimeMangaNovels) {
            parts += "Only recommend movies and TV series."
        }
        return parts.joinToString(". ").ifBlank { "No watch history yet; suggest popular, well-reviewed titles." }
    }

    // endregion

    // region Provider HTTP calls

    private fun callProvider(
        cfg: AiProviderConfig,
        systemInstruction: String,
        history: List<AiChatMessage>
    ): String = when (cfg.provider) {
        AiProviderType.GEMINI -> callGemini(cfg, systemInstruction, history)
        AiProviderType.ANTHROPIC -> callAnthropic(cfg, systemInstruction, history)
        AiProviderType.OPENAI,
        AiProviderType.GROQ,
        AiProviderType.OPENROUTER,
        AiProviderType.OLLAMA_LOCAL -> callOpenAiCompatible(cfg, systemInstruction, history)
    }

    private fun callGemini(
        cfg: AiProviderConfig,
        systemInstruction: String,
        history: List<AiChatMessage>
    ): String {
        val contents = JsonArray(
            history.map { msg ->
                JsonObject(
                    mapOf(
                        "role" to JsonPrimitive(if (msg.isUser) "user" else "model"),
                        "parts" to JsonArray(listOf(JsonObject(mapOf("text" to JsonPrimitive(msg.text)))))
                    )
                )
            }
        )
        val body = JsonObject(
            mapOf(
                "systemInstruction" to JsonObject(
                    mapOf("parts" to JsonArray(listOf(JsonObject(mapOf("text" to JsonPrimitive(systemInstruction))))))
                ),
                "contents" to contents
            )
        )
        val request = Request.Builder()
            .url("${cfg.baseUrl}/models/${cfg.model}:generateContent")
            .header("x-goog-api-key", cfg.apiKey)
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val root = executeForJson(cfg, request)
        val candidate = (root["candidates"] as? JsonArray)?.firstOrNull() as? JsonObject
        val parts = ((candidate?.get("content") as? JsonObject)?.get("parts") as? JsonArray).orEmpty()
        return parts.mapNotNull { (it as? JsonObject)?.stringOrNull("text") }
            .joinToString("")
            .ifBlank { throw IllegalStateException("Gemini returned an empty reply") }
    }

    private fun callAnthropic(
        cfg: AiProviderConfig,
        systemInstruction: String,
        history: List<AiChatMessage>
    ): String {
        val messages = JsonArray(
            history.map { msg ->
                JsonObject(
                    mapOf(
                        "role" to JsonPrimitive(if (msg.isUser) "user" else "assistant"),
                        "content" to JsonPrimitive(msg.text)
                    )
                )
            }
        )
        val body = JsonObject(
            mapOf(
                "model" to JsonPrimitive(cfg.model),
                "max_tokens" to JsonPrimitive(MAX_OUTPUT_TOKENS),
                "system" to JsonPrimitive(systemInstruction),
                "messages" to messages
            )
        )
        val request = Request.Builder()
            .url("${cfg.baseUrl}/messages")
            .header("x-api-key", cfg.apiKey)
            .header("anthropic-version", ANTHROPIC_VERSION)
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val root = executeForJson(cfg, request)
        val content = (root["content"] as? JsonArray).orEmpty()
        return content.mapNotNull { block ->
            val obj = block as? JsonObject ?: return@mapNotNull null
            if (obj.stringOrNull("type") == "text") obj.stringOrNull("text") else null
        }.joinToString("").ifBlank { throw IllegalStateException("Claude returned an empty reply") }
    }

    private fun callOpenAiCompatible(
        cfg: AiProviderConfig,
        systemInstruction: String,
        history: List<AiChatMessage>
    ): String {
        val messages = buildList {
            add(
                JsonObject(
                    mapOf("role" to JsonPrimitive("system"), "content" to JsonPrimitive(systemInstruction))
                )
            )
            history.forEach { msg ->
                add(
                    JsonObject(
                        mapOf(
                            "role" to JsonPrimitive(if (msg.isUser) "user" else "assistant"),
                            "content" to JsonPrimitive(msg.text)
                        )
                    )
                )
            }
        }
        val body = JsonObject(
            mapOf(
                "model" to JsonPrimitive(cfg.model),
                "messages" to JsonArray(messages)
            )
        )
        val builder = Request.Builder()
            .url("${cfg.baseUrl}/chat/completions")
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
        if (cfg.apiKey.isNotBlank()) {
            builder.header("Authorization", "Bearer ${cfg.apiKey}")
        }
        if (cfg.provider == AiProviderType.OPENROUTER) {
            builder.header("X-Title", "Kestrel")
        }
        val root = executeForJson(cfg, builder.build())
        val choice = (root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
        val message = choice?.get("message") as? JsonObject
        return message?.stringOrNull("content")
            ?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("${cfg.provider.displayName} returned an empty reply")
    }

    private fun executeForJson(cfg: AiProviderConfig, request: Request): JsonObject =
        aiHttpClient.newCall(request).execute().use { response ->
            val bodyText = response.body.string()
            if (!response.isSuccessful) {
                val apiMessage = runCatching {
                    val err = json.parseToJsonElement(bodyText) as? JsonObject
                    val errObj = err?.get("error")
                    (errObj as? JsonObject)?.stringOrNull("message")
                        ?: (errObj as? JsonPrimitive)?.contentOrNull
                }.getOrNull()
                throw IllegalStateException(
                    "${cfg.provider.displayName} error ${response.code}: " +
                        (apiMessage ?: bodyText.take(200).ifBlank { response.message })
                )
            }
            json.parseToJsonElement(bodyText) as? JsonObject
                ?: throw IllegalStateException("${cfg.provider.displayName} returned an unexpected response")
        }

    // endregion

    // region Reply parsing

    private fun parsePicks(reply: String): List<AiRecommendedPick> {
        val candidates = buildList {
            JSON_FENCE_REGEX.findAll(reply).forEach { add(it.groupValues[1].trim()) }
            add(reply.trim())
            val objStart = reply.indexOf('{')
            val objEnd = reply.lastIndexOf('}')
            if (objStart in 0 until objEnd) add(reply.substring(objStart, objEnd + 1))
            val arrStart = reply.indexOf('[')
            val arrEnd = reply.lastIndexOf(']')
            if (arrStart in 0 until arrEnd) add(reply.substring(arrStart, arrEnd + 1))
        }
        for (candidate in candidates) {
            val element = runCatching { json.parseToJsonElement(candidate) }.getOrNull() ?: continue
            val picks = picksFromElement(element)
            if (picks.isNotEmpty()) return picks
        }
        return emptyList()
    }

    private fun picksFromElement(element: JsonElement): List<AiRecommendedPick> {
        val array = when (element) {
            is JsonArray -> element
            is JsonObject -> (element["picks"] as? JsonArray)
                ?: (element["recommendations"] as? JsonArray)
                ?: return emptyList()
            else -> return emptyList()
        }
        return array.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val title = obj.stringOrNull("title")?.trim().orEmpty()
            if (title.isBlank()) return@mapNotNull null
            AiRecommendedPick(
                title = title,
                year = (obj["year"] as? JsonPrimitive)?.let { it.intOrNull ?: it.contentOrNull?.take(4)?.toIntOrNull() },
                mediaType = obj.stringOrNull("mediaType")?.uppercase()?.ifBlank { null } ?: "MOVIE",
                reason = obj.stringOrNull("reason")?.ifBlank { null } ?: "Matches your taste profile",
                matchPercent = ((obj["matchPercent"] as? JsonPrimitive)?.intOrNull ?: 90).coerceIn(0, 100),
                searchQuery = obj.stringOrNull("searchQuery")?.ifBlank { null } ?: title,
                posterUrl = obj.stringOrNull("posterUrl")?.takeIf { it.startsWith("http") }
            )
        }
    }

    private fun stripJsonBlock(reply: String): String =
        reply.replace(JSON_FENCE_REGEX, "").trim()

    private fun JsonObject.stringOrNull(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    // endregion

    private val aiHttpClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(90, TimeUnit.SECONDS)
            .build()
    }

    private companion object {
        const val MAX_HISTORY_MESSAGES = 12
        const val MAX_OUTPUT_TOKENS = 1024
        const val ANTHROPIC_VERSION = "2023-06-01"
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        val JSON_FENCE_REGEX = Regex("```(?:json)?\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
    }
}
