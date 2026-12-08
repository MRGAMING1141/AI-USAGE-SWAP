package com.example.domain.provider

import com.example.domain.model.AIError
import com.example.domain.model.AIModelInfo
import com.example.domain.model.ChatMessage
import com.example.domain.model.ConnectionTestResult
import com.example.domain.model.ProviderProfile
import com.example.domain.model.ProviderType
import com.example.domain.model.UsageInfo
import kotlinx.coroutines.flow.Flow

data class ResolvedAttachment(
    val mimeType: String,
    val base64Data: String,
    val displayName: String,
)

data class ChatRequest(
    val requestId: String,
    val profile: ProviderProfile,
    val apiKey: String,
    val modelId: String,
    val systemPrompt: String,
    val messages: List<ChatMessage>,
    val resolvedAttachments: Map<String, List<ResolvedAttachment>> = emptyMap(),
    val temperature: Float = profile.temperature,
    val topP: Float = profile.topP,
    val maxOutputTokens: Int = profile.maxOutputTokens,
)

sealed class StreamChunk {
    data class TextDelta(val text: String) : StreamChunk()
    data class Metadata(
        val inputTokens: Int = 0,
        val outputTokens: Int = 0,
        val rateLimitRemainingRequests: Int? = null,
        val rateLimitRemainingTokens: Int? = null,
        val rateLimitResetAt: String? = null,
    ) : StreamChunk()
    data object Completed : StreamChunk()
}

data class AIResponse(
    val content: String,
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
    val rateLimitRemainingRequests: Int? = null,
    val rateLimitRemainingTokens: Int? = null,
    val rateLimitResetAt: String? = null,
)

class ProviderException(val aiError: AIError, cause: Throwable? = null) :
    Exception(aiError.userMessage, cause)

interface AIProvider {
    val providerType: ProviderType

    suspend fun connect(profile: ProviderProfile, apiKey: String): ConnectionTestResult
    suspend fun disconnect(profileId: String)
    suspend fun testConnection(profile: ProviderProfile, apiKey: String): ConnectionTestResult
    suspend fun getAvailableModels(profile: ProviderProfile, apiKey: String?): List<AIModelInfo>
    suspend fun sendMessage(request: ChatRequest): AIResponse
    fun streamMessage(request: ChatRequest): Flow<StreamChunk>
    suspend fun getUsageIfSupported(profile: ProviderProfile): UsageInfo
}

object ModelCatalog {
    val defaultGeminiModels: List<AIModelInfo> = listOf(
        AIModelInfo(
            id = "gemini-4-hydrogen",
            displayName = "Gemini 4 Hydrogen",
            providerType = ProviderType.GEMINI,
            contextWindowTokens = 1_048_576,
            maxOutputTokens = 65_536,
            supportsVision = true,
            supportsStreaming = true,
            supportsSystemPrompt = true,
            isFreeTierEligible = true,
            description = "Default zero-API-key Gemini model via Google Account & Firebase AI Logic with automatic fast fallback.",
        ),
        AIModelInfo(
            id = "gemini-3.5-flash-lite",
            displayName = "Gemini 3.5 Flash-Lite",
            providerType = ProviderType.GEMINI,
            contextWindowTokens = 1_048_576,
            maxOutputTokens = 65_536,
            supportsVision = true,
            supportsStreaming = true,
            supportsSystemPrompt = true,
            isFreeTierEligible = true,
            description = "Ultra-fast zero-API-key Gemini model for instant chat and automatic fallback.",
        ),
        AIModelInfo(
            id = "gemini-3.8-flash",
            displayName = "Gemini 3.8 Flash",
            providerType = ProviderType.GEMINI,
            contextWindowTokens = 1_048_576,
            maxOutputTokens = 65_536,
            supportsVision = true,
            supportsStreaming = true,
            supportsSystemPrompt = true,
            isFreeTierEligible = true,
            description = "General-use multimodal Gemini model available without an API key.",
        ),
        AIModelInfo(
            id = "gemini-4-argon",
            displayName = "Gemini 4 Argon",
            providerType = ProviderType.GEMINI,
            contextWindowTokens = 1_048_576,
            maxOutputTokens = 65_536,
            supportsVision = true,
            supportsStreaming = true,
            supportsSystemPrompt = true,
            isFreeTierEligible = false,
            description = "Advanced coding, math, and deep STEM reasoning model.",
        ),
    )

    val defaultClaudeModels: List<AIModelInfo> = listOf(
        AIModelInfo(
            id = "claude-sonnet-4-20250514",
            displayName = "Claude Sonnet 4",
            providerType = ProviderType.CLAUDE_API,
            contextWindowTokens = 200_000,
            maxOutputTokens = 64_000,
            supportsVision = true,
            supportsStreaming = true,
            supportsSystemPrompt = true,
            isFreeTierEligible = false,
            description = "Flagship balanced Claude model (official Claude.ai account portal or optional Anthropic API key).",
        ),
        AIModelInfo(
            id = "claude-3-7-sonnet-20250219",
            displayName = "Claude 3.7 Sonnet",
            providerType = ProviderType.CLAUDE_API,
            contextWindowTokens = 200_000,
            maxOutputTokens = 64_000,
            supportsVision = true,
            supportsStreaming = true,
            supportsSystemPrompt = true,
            isFreeTierEligible = false,
            description = "Hybrid reasoning Claude model via official Anthropic integration.",
        ),
        AIModelInfo(
            id = "claude-3-5-haiku-20241022",
            displayName = "Claude 3.5 Haiku",
            providerType = ProviderType.CLAUDE_API,
            contextWindowTokens = 200_000,
            maxOutputTokens = 8_192,
            supportsVision = true,
            supportsStreaming = true,
            supportsSystemPrompt = true,
            isFreeTierEligible = false,
            description = "Fast, lightweight Claude model.",
        ),
    )

    val defaultChatGptModels: List<AIModelInfo> = listOf(
        AIModelInfo(
            id = "gpt-4o-mini",
            displayName = "GPT-4o mini",
            providerType = ProviderType.CHATGPT,
            contextWindowTokens = 128_000,
            maxOutputTokens = 16_384,
            supportsVision = true,
            supportsStreaming = true,
            supportsSystemPrompt = true,
            isFreeTierEligible = true,
            description = "Fast multimodal ChatGPT model (official ChatGPT.com account portal or optional OpenAI API key).",
        ),
        AIModelInfo(
            id = "gpt-4o",
            displayName = "GPT-4o",
            providerType = ProviderType.CHATGPT,
            contextWindowTokens = 128_000,
            maxOutputTokens = 16_384,
            supportsVision = true,
            supportsStreaming = true,
            supportsSystemPrompt = true,
            isFreeTierEligible = false,
            description = "Omnimodal ChatGPT flagship model.",
        ),
        AIModelInfo(
            id = "o3-mini",
            displayName = "o3-mini",
            providerType = ProviderType.CHATGPT,
            contextWindowTokens = 200_000,
            maxOutputTokens = 65_536,
            supportsVision = false,
            supportsStreaming = true,
            supportsSystemPrompt = true,
            isFreeTierEligible = false,
            description = "STEM and coding reasoning model from OpenAI.",
        ),
    )

    fun defaultsFor(providerType: ProviderType): List<AIModelInfo> = when (providerType) {
        ProviderType.GEMINI -> defaultGeminiModels
        ProviderType.CLAUDE_API -> defaultClaudeModels
        ProviderType.CHATGPT -> defaultChatGptModels
    }

    fun defaultModelId(providerType: ProviderType): String = defaultsFor(providerType).first().id

    fun findModel(providerType: ProviderType, modelId: String): AIModelInfo {
        val list = defaultsFor(providerType)
        return list.firstOrNull { it.id == modelId } ?: AIModelInfo(
            id = modelId,
            displayName = modelId,
            providerType = providerType,
            contextWindowTokens = if (providerType == ProviderType.GEMINI) 1_048_576 else 128_000,
            maxOutputTokens = 8_192,
            supportsVision = true,
            supportsStreaming = true,
            supportsSystemPrompt = true,
            isFreeTierEligible = providerType == ProviderType.GEMINI,
            description = "Selected model for ${providerType.displayName}.",
        )
    }
}
