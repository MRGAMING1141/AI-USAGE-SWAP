package com.example.data.provider

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.example.domain.model.AIError
import com.example.domain.model.AIModelInfo
import com.example.domain.model.AuthMode
import com.example.domain.model.ConnectionTestResult
import com.example.domain.model.MessageRole
import com.example.domain.model.ProviderProfile
import com.example.domain.model.ProviderType
import com.example.domain.model.UsageInfo
import com.example.domain.provider.AIProvider
import com.example.domain.provider.AIResponse
import com.example.domain.provider.ChatRequest
import com.example.domain.provider.ModelCatalog
import com.example.domain.provider.ProviderException
import com.example.domain.provider.ResolvedAttachment
import com.example.domain.provider.StreamChunk
import com.example.security.SecretRedactor
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.FirebaseAIException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Zero-API-key Google Gemini provider powered by Firebase AI Logic (`Firebase.ai` + App Check).
 *
 * - In [AuthMode.ACCOUNT_SESSION], users chat immediately using their signed-in Google account
 *   without needing to create or paste any API key.
 * - Automatically pairs primary Gemini models (`gemini-4-hydrogen` with ThinkingLevel.LOW)
 *   with split-timeout fallback to `gemini-3.5-flash-lite` (ThinkingLevel.MINIMAL).
 * - In [AuthMode.API_KEY_OPTIONAL], delegates seamlessly to [GeminiProvider] for power users
 *   who optionally attach a personal Google AI Studio API key.
 */
class FirebaseAiGeminiProvider(
    private val restFallbackProvider: GeminiProvider,
) : AIProvider {

    override val providerType: ProviderType = ProviderType.GEMINI

    override suspend fun connect(profile: ProviderProfile, apiKey: String): ConnectionTestResult =
        testConnection(profile, apiKey)

    override suspend fun disconnect(profileId: String) {
        restFallbackProvider.disconnect(profileId)
    }

    override suspend fun testConnection(profile: ProviderProfile, apiKey: String): ConnectionTestResult {
        if (profile.authMode == AuthMode.API_KEY_OPTIONAL && apiKey.isNotBlank()) {
            return restFallbackProvider.testConnection(profile, apiKey)
        }
        if (profile.authMode == AuthMode.WEB_ACCOUNT_PORTAL) {
            return ConnectionTestResult(
                isSuccess = true,
                latencyMs = 1L,
                discoveredModelCount = ModelCatalog.defaultGeminiModels.size,
                message = "Official Gemini Web Portal configured (${ProviderType.GEMINI.webPortalUrl}). Switch to Google Account Mode for native zero-API-key streaming.",
            )
        }

        return withContext(Dispatchers.IO) {
            val start = System.currentTimeMillis()
            try {
                val model = createModel(
                    modelId = FALLBACK_MODEL_ID,
                    systemPrompt = "",
                    temperature = 0.2f,
                    topP = 0.9f,
                    maxOutputTokens = 64,
                )
                val response = withTimeout(PRIMARY_TIMEOUT_MS) {
                    model.generateContent("Reply with OK.")
                }
                val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                val text = response.text.orEmpty().trim()
                ConnectionTestResult(
                    isSuccess = true,
                    latencyMs = latency,
                    discoveredModelCount = ModelCatalog.defaultGeminiModels.size,
                    message = "Connected to Google Gemini (No API Key Required, ${latency}ms${if (text.isNotEmpty()) ", ready" else ""}).",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val mapped = mapFirebaseAiError(e, profile.selectedModelId)
                ConnectionTestResult(
                    isSuccess = false,
                    latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L),
                    discoveredModelCount = 0,
                    message = mapped.userMessage,
                    error = mapped,
                )
            }
        }
    }

    override suspend fun getAvailableModels(profile: ProviderProfile, apiKey: String?): List<AIModelInfo> {
        if (profile.authMode == AuthMode.API_KEY_OPTIONAL && !apiKey.isNullOrBlank()) {
            return restFallbackProvider.getAvailableModels(profile, apiKey)
        }
        return ModelCatalog.defaultGeminiModels
    }

    override suspend fun sendMessage(request: ChatRequest): AIResponse {
        if (request.profile.authMode == AuthMode.API_KEY_OPTIONAL && request.apiKey.isNotBlank()) {
            return restFallbackProvider.sendMessage(request)
        }
        if (request.profile.authMode == AuthMode.WEB_ACCOUNT_PORTAL) {
            throw ProviderException(
                AIError.UnsupportedLogin(
                    "This profile is set to Official Web Portal mode. Switch its mode to Google Account (No API Key) for direct in-app Gemini chat, or tap Open Official Account."
                )
            )
        }

        return withContext(Dispatchers.IO) {
            val primaryModelId = normalizeFirebaseAiModel(request.modelId)
            val (history, promptContent) = buildChatContents(request)
            try {
                withTimeout(PRIMARY_TIMEOUT_MS) {
                    val model = createModel(
                        modelId = primaryModelId,
                        systemPrompt = request.systemPrompt,
                        temperature = request.temperature,
                        topP = request.topP,
                        maxOutputTokens = request.maxOutputTokens,
                    )
                    val chat = model.startChat(history)
                    val response = chat.sendMessage(promptContent)
                    AIResponse(
                        content = response.text.orEmpty(),
                        inputTokens = response.usageMetadata?.promptTokenCount ?: 0,
                        outputTokens = response.usageMetadata?.candidatesTokenCount ?: 0,
                    )
                }
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException && primaryModelId != FALLBACK_MODEL_ID) {
                    executeFallbackSend(request, history, promptContent)
                } else if (e is TimeoutCancellationException) {
                    throw ProviderException(AIError.RequestTimeout(), e)
                } else {
                    throw e
                }
            } catch (e: Exception) {
                if (shouldFallbackToLite(e, primaryModelId)) {
                    executeFallbackSend(request, history, promptContent)
                } else {
                    throw ProviderException(mapFirebaseAiError(e, primaryModelId), e)
                }
            }
        }
    }

    override fun streamMessage(request: ChatRequest): Flow<StreamChunk> {
        if (request.profile.authMode == AuthMode.API_KEY_OPTIONAL && request.apiKey.isNotBlank()) {
            return restFallbackProvider.streamMessage(request)
        }
        if (request.profile.authMode == AuthMode.WEB_ACCOUNT_PORTAL) {
            return flow {
                throw ProviderException(
                    AIError.UnsupportedLogin(
                        "This profile is set to Official Web Portal mode. Switch its mode to Google Account (No API Key) for direct in-app Gemini chat, or tap Open Official Account."
                    )
                )
            }
        }

        return flow {
            val primaryModelId = normalizeFirebaseAiModel(request.modelId)
            val (history, promptContent) = buildChatContents(request)
            var emittedAnyText = false

            try {
                withTimeout(PRIMARY_TIMEOUT_MS) {
                    val model = createModel(
                        modelId = primaryModelId,
                        systemPrompt = request.systemPrompt,
                        temperature = request.temperature,
                        topP = request.topP,
                        maxOutputTokens = request.maxOutputTokens,
                    )
                    val chat = model.startChat(history)
                    var inTokens = 0
                    var outTokens = 0
                    chat.sendMessageStream(promptContent).collect { chunk ->
                        val delta = chunk.text.orEmpty()
                        if (delta.isNotEmpty()) {
                            emittedAnyText = true
                            emit(StreamChunk.TextDelta(delta))
                        }
                        chunk.usageMetadata?.let { u ->
                            if (u.promptTokenCount > 0) inTokens = u.promptTokenCount
                            val cand = u.candidatesTokenCount ?: 0
                            if (cand > 0) outTokens = cand
                        }
                    }
                    if (inTokens > 0 || outTokens > 0) {
                        emit(StreamChunk.Metadata(inputTokens = inTokens, outputTokens = outTokens))
                    }
                    emit(StreamChunk.Completed)
                }
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException && !emittedAnyText && primaryModelId != FALLBACK_MODEL_ID) {
                    streamFallbackLite(request, history, promptContent).collect { emit(it) }
                } else if (e is TimeoutCancellationException) {
                    throw ProviderException(AIError.RequestTimeout(), e)
                } else {
                    throw e
                }
            } catch (e: Exception) {
                if (!emittedAnyText && shouldFallbackToLite(e, primaryModelId)) {
                    streamFallbackLite(request, history, promptContent).collect { emit(it) }
                } else {
                    throw ProviderException(mapFirebaseAiError(e, primaryModelId), e)
                }
            }
        }.flowOn(Dispatchers.IO)
    }

    override suspend fun getUsageIfSupported(profile: ProviderProfile): UsageInfo {
        if (profile.authMode == AuthMode.API_KEY_OPTIONAL) {
            return restFallbackProvider.getUsageIfSupported(profile)
        }
        return UsageInfo(
            profileId = profile.id,
            providerType = ProviderType.GEMINI,
            localRequests = profile.totalRequests,
            localInputTokens = profile.totalInputTokens,
            localOutputTokens = profile.totalOutputTokens,
            officialRemainingRequests = profile.rateLimitRemainingRequests,
            officialRemainingTokens = profile.rateLimitRemainingTokens,
            officialResetTime = profile.rateLimitResetAt,
            officialQuotaNote = "Zero-API-key Google Account mode via Firebase AI Logic. Request and token counters shown above are tracked locally per account on this device.",
        )
    }

    private suspend fun executeFallbackSend(
        request: ChatRequest,
        history: List<Content>,
        promptContent: Content,
    ): AIResponse {
        return try {
            withTimeout(FALLBACK_TIMEOUT_MS) {
                val fallbackModel = createModel(
                    modelId = FALLBACK_MODEL_ID,
                    systemPrompt = request.systemPrompt,
                    temperature = request.temperature,
                    topP = request.topP,
                    maxOutputTokens = request.maxOutputTokens,
                )
                val chat = fallbackModel.startChat(history)
                val response = chat.sendMessage(promptContent)
                AIResponse(
                    content = response.text.orEmpty(),
                    inputTokens = response.usageMetadata?.promptTokenCount ?: 0,
                    outputTokens = response.usageMetadata?.candidatesTokenCount ?: 0,
                )
            }
        } catch (e: TimeoutCancellationException) {
            throw ProviderException(AIError.RequestTimeout(), e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw ProviderException(mapFirebaseAiError(e, FALLBACK_MODEL_ID), e)
        }
    }

    private fun streamFallbackLite(
        request: ChatRequest,
        history: List<Content>,
        promptContent: Content,
    ): Flow<StreamChunk> = flow {
        try {
            withTimeout(FALLBACK_TIMEOUT_MS) {
                val fallbackModel = createModel(
                    modelId = FALLBACK_MODEL_ID,
                    systemPrompt = request.systemPrompt,
                    temperature = request.temperature,
                    topP = request.topP,
                    maxOutputTokens = request.maxOutputTokens,
                )
                val chat = fallbackModel.startChat(history)
                var inTokens = 0
                var outTokens = 0
                chat.sendMessageStream(promptContent).collect { chunk ->
                    val delta = chunk.text.orEmpty()
                    if (delta.isNotEmpty()) emit(StreamChunk.TextDelta(delta))
                    chunk.usageMetadata?.let { u ->
                        if (u.promptTokenCount > 0) inTokens = u.promptTokenCount
                        val cand = u.candidatesTokenCount ?: 0
                        if (cand > 0) outTokens = cand
                    }
                }
                if (inTokens > 0 || outTokens > 0) {
                    emit(StreamChunk.Metadata(inputTokens = inTokens, outputTokens = outTokens))
                }
                emit(StreamChunk.Completed)
            }
        } catch (e: TimeoutCancellationException) {
            throw ProviderException(AIError.RequestTimeout(), e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw ProviderException(mapFirebaseAiError(e, FALLBACK_MODEL_ID), e)
        }
    }

    private fun createModel(
        modelId: String,
        systemPrompt: String,
        temperature: Float,
        topP: Float,
        maxOutputTokens: Int,
    ): GenerativeModel {
        val thinking = when (modelId) {
            FALLBACK_MODEL_ID -> ThinkingLevel.MINIMAL
            else -> ThinkingLevel.LOW
        }
        val config = generationConfig {
            this.temperature = temperature.coerceIn(0f, 2f)
            this.topP = topP.coerceIn(0.05f, 1f)
            this.maxOutputTokens = maxOutputTokens.coerceIn(64, 65_536)
            thinkingConfig = thinkingConfig {
                thinkingLevel = thinking
            }
        }
        val systemContent = systemPrompt.trim().takeIf { it.isNotEmpty() }?.let { prompt ->
            content { text(prompt) }
        }
        return Firebase.ai.generativeModel(
            modelName = modelId,
            generationConfig = config,
            systemInstruction = systemContent,
        )
    }

    private fun buildChatContents(request: ChatRequest): Pair<List<Content>, Content> {
        val usable = request.messages.filter {
            it.role != MessageRole.SYSTEM &&
                (it.content.isNotBlank() || !request.resolvedAttachments[it.id].isNullOrEmpty())
        }
        if (usable.isEmpty()) {
            return emptyList<Content>() to content(role = "user") { text("Hello") }
        }
        val mapped = usable.map { msg ->
            val role = if (msg.role == MessageRole.ASSISTANT) "model" else "user"
            val atts = request.resolvedAttachments[msg.id].orEmpty()
            content(role = role) {
                if (msg.content.isNotBlank()) {
                    text(msg.content)
                }
                atts.forEach { att ->
                    decodeAttachmentBitmap(att)?.let { bmp -> image(bmp) }
                }
            }
        }
        return if (mapped.size == 1) {
            emptyList<Content>() to mapped.first()
        } else {
            mapped.dropLast(1) to mapped.last()
        }
    }

    private fun decodeAttachmentBitmap(att: ResolvedAttachment): Bitmap? {
        return runCatching {
            val bytes = Base64.decode(att.base64Data, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }

    private fun normalizeFirebaseAiModel(modelId: String): String {
        val clean = modelId.trim().removePrefix("models/")
        return when {
            clean in ALLOWED_FIREBASE_AI_MODELS -> clean
            else -> PRIMARY_MODEL_ID
        }
    }

    private fun shouldFallbackToLite(error: Exception, currentModelId: String): Boolean {
        if (currentModelId == FALLBACK_MODEL_ID) return false
        val msg = (error.message ?: "").lowercase()
        // Never fall back on bad client request (400) or App Check / auth rejection (403)
        if (msg.contains("400") || msg.contains("invalid argument") || msg.contains("403") || msg.contains("app check")) {
            return false
        }
        return msg.contains("503") ||
            msg.contains("504") ||
            msg.contains("unavailable") ||
            msg.contains("overloaded") ||
            msg.contains("deadline") ||
            msg.contains("timeout")
    }

    private fun mapFirebaseAiError(error: Exception, modelId: String): AIError {
        val raw = SecretRedactor.redact(error.message ?: error.toString())
        val lower = raw.lowercase()
        return when {
            lower.contains("429") || lower.contains("resource_exhausted") || lower.contains("quota") || lower.contains("rate limit") ->
                AIError.RateLimited(20L, "Usage limit reached on this Google Gemini account. Switching to another eligible account if configured.")
            lower.contains("403") || lower.contains("app check") || lower.contains("unauthenticated") || lower.contains("401") ->
                AIError.InvalidApiKey("App Check or Google session verification failed ($raw). Please re-sign in with Google.")
            lower.contains("404") || lower.contains("not found") ->
                AIError.UnsupportedModel(modelId)
            lower.contains("400") || lower.contains("invalid argument") ->
                AIError.InvalidRequest(raw)
            lower.contains("503") || lower.contains("504") || lower.contains("500") || lower.contains("unavailable") || lower.contains("overloaded") ->
                AIError.ProviderUnavailable(503)
            lower.contains("unable to resolve host") || lower.contains("network") || lower.contains("offline") ->
                AIError.NoInternet()
            error is FirebaseAIException ->
                AIError.ProviderUnavailable(503)
            else ->
                AIError.MalformedResponse(raw.ifBlank { "Unexpected error while calling Gemini via Firebase AI Logic." })
        }
    }

    companion object {
        const val PRIMARY_MODEL_ID = "gemini-4-hydrogen"
        const val FALLBACK_MODEL_ID = "gemini-3.5-flash-lite"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L

        private val ALLOWED_FIREBASE_AI_MODELS = setOf(
            "gemini-4-hydrogen",
            "gemini-3.5-flash-lite",
            "gemini-3.8-flash",
            "gemini-4-argon",
        )
    }
}
