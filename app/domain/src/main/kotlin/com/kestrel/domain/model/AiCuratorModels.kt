// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class AiProviderType(
    val displayName: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val suggestedModels: List<String>
) {
    GEMINI(
        displayName = "Google Gemini",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
        defaultModel = "gemini-2.5-flash",
        suggestedModels = listOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.5-flash-lite")
    ),
    OPENAI(
        displayName = "OpenAI",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o-mini",
        suggestedModels = listOf("gpt-4o-mini", "gpt-4o", "o4-mini")
    ),
    ANTHROPIC(
        displayName = "Anthropic Claude",
        defaultBaseUrl = "https://api.anthropic.com/v1",
        defaultModel = "claude-sonnet-4-20250514",
        suggestedModels = listOf("claude-sonnet-4-20250514", "claude-3-5-haiku-latest")
    ),
    GROQ(
        displayName = "Groq (Fast)",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        defaultModel = "llama-3.3-70b-versatile",
        suggestedModels = listOf("llama-3.3-70b-versatile", "qwen-qwq-32b", "mixtral-8x7b-32768")
    ),
    OPENROUTER(
        displayName = "OpenRouter",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        defaultModel = "google/gemini-2.5-flash",
        suggestedModels = listOf("google/gemini-2.5-flash", "anthropic/claude-sonnet-4", "deepseek/deepseek-chat-v3-0324")
    ),
    OLLAMA_LOCAL(
        displayName = "Ollama / Local AI",
        defaultBaseUrl = "http://192.168.1.100:11434/v1",
        defaultModel = "llama3.2",
        suggestedModels = listOf("llama3.2", "qwen2.5:7b", "mistral")
    )
}

@Serializable
data class AiProviderConfig(
    val provider: AiProviderType,
    val apiKey: String = "",
    val baseUrl: String = provider.defaultBaseUrl,
    val model: String = provider.defaultModel,
    val isEnabled: Boolean = false
)

@Serializable
data class AiCuratorPreferences(
    val activeProvider: AiProviderType = AiProviderType.GEMINI,
    val providers: List<AiProviderConfig> = AiProviderType.entries.map { AiProviderConfig(it) },
    val proactiveNotificationsEnabled: Boolean = true,
    val checkIntervalHours: Int = 12,
    val includeAnimeMangaNovels: Boolean = true,
    val preferredMoods: List<String> = listOf("Sci-Fi", "Thriller", "Action Anime"),
    val lastNotificationEpochMs: Long = 0L
)

@Serializable
data class AiRecommendedPick(
    val title: String,
    val year: Int? = null,
    val mediaType: String = "MOVIE",
    val reason: String,
    val matchPercent: Int = 92,
    val searchQuery: String = title,
    val posterUrl: String? = null
)

@Serializable
data class AiChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val picks: List<AiRecommendedPick> = emptyList(),
    val providerUsed: AiProviderType? = null,
    val timestampEpochMs: Long = System.currentTimeMillis()
)
