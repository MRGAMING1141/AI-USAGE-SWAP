package com.example.data.provider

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
import com.example.domain.provider.StreamChunk
import com.example.security.SecretRedactor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * ChatGPT / OpenAI provider supporting:
 * 1. Official ChatGPT.com Web Account Portal handoff (zero API key required, copies conversation
 *    context cleanly and opens official https://chatgpt.com without ever collecting passwords or cookies).
 * 2. Optional official OpenAI API key integration (`https://api.openai.com/v1/chat/completions`)
 *    with SSE streaming and rate-limit header tracking.
 */
class OpenAiChatGptProvider(
    private val httpClient: OkHttpClient,
    private val baseUrl: String = ProviderType.CHATGPT.baseUrl,
) : AIProvider {

    override val providerType: ProviderType = ProviderType.CHATGPT

    override suspend fun connect(profile: ProviderProfile, apiKey: String): ConnectionTestResult =
        testConnection(profile, apiKey)

    override suspend fun disconnect(profileId: String) = Unit

    override suspend fun testConnection(profile: ProviderProfile, apiKey: String): ConnectionTestResult =
        withContext(Dispatchers.IO) {
            if (profile.authMode != AuthMode.API_KEY_OPTIONAL || apiKey.isBlank()) {
                return@withContext ConnectionTestResult(
                    isSuccess = true,
                    latencyMs = 1L,
                    discoveredModelCount = ModelCatalog.defaultChatGptModels.size,
                    message = "Official ChatGPT.com Account Portal ready (no API key required). Open ChatGPT with 1-tap context handoff, or attach an optional OpenAI API key for direct in-app streaming.",
                )
            }

            val start = System.currentTimeMillis()
            val request = Request.Builder()
                .url("$baseUrl/models")
                .header("Authorization", "Bearer ${apiKey.trim()}")
                .header("Accept", "application/json")
                .get()
                .build()

            try {
                httpClient.newCall(request).execute().use { response ->
                    val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val aiError = mapHttpError(response.code, body, response.header("Retry-After"), profile.selectedModelId)
                        return@withContext ConnectionTestResult(
                            isSuccess = false,
                            latencyMs = latency,
                            discoveredModelCount = 0,
                            message = aiError.userMessage,
                            error = aiError,
                        )
                    }
                    val models = parseModelsResponse(body)
                    ConnectionTestResult(
                        isSuccess = true,
                        latencyMs = latency,
                        discoveredModelCount = models.size,
                        message = "Connected to official OpenAI API (${models.size} models available, ${latency}ms).",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val aiError = mapNetworkException(e)
                ConnectionTestResult(
                    isSuccess = false,
                    latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L),
                    discoveredModelCount = 0,
                    message = aiError.userMessage,
                    error = aiError,
                )
            }
        }

    override suspend fun getAvailableModels(profile: ProviderProfile, apiKey: String?): List<AIModelInfo> =
        withContext(Dispatchers.IO) {
            if (profile.authMode != AuthMode.API_KEY_OPTIONAL || apiKey.isNullOrBlank()) {
                return@withContext ModelCatalog.defaultChatGptModels
            }
            val request = Request.Builder()
                .url("$baseUrl/models")
                .header("Authorization", "Bearer ${apiKey.trim()}")
                .header("Accept", "application/json")
                .get()
                .build()
            try {
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@withContext ModelCatalog.defaultChatGptModels
                    val discovered = parseModelsResponse(response.body?.string().orEmpty())
                    if (discovered.isNotEmpty()) discovered else ModelCatalog.defaultChatGptModels
                }
            } catch (_: Exception) {
                ModelCatalog.defaultChatGptModels
            }
        }

    override suspend fun sendMessage(request: ChatRequest): AIResponse = withContext(Dispatchers.IO) {
        ensureApiModeOrExplainWebPortal(request)
        val payload = buildChatCompletionsPayload(request, stream = false).toString()
        val httpReq = Request.Builder()
            .url("$baseUrl/chat/completions")
            .header("Authorization", "Bearer ${request.apiKey.trim()}")
            .header("Content-Type", "application/json")
            .header("X-Client-Request-Id", request.requestId)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val call = httpClient.newCall(httpReq)
        try {
            call.execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw ProviderException(
                        mapHttpError(response.code, body, response.header("Retry-After"), request.modelId)
                    )
                }
                val limits = extractRateLimitHeaders(response.headers)
                parseCompletionResponse(body, limits)
            }
        } catch (e: CancellationException) {
            call.cancel()
            throw e
        } catch (e: ProviderException) {
            throw e
        } catch (e: Exception) {
            throw ProviderException(mapNetworkException(e), e)
        }
    }

    override fun streamMessage(request: ChatRequest): Flow<StreamChunk> = flow {
        ensureApiModeOrExplainWebPortal(request)
        val payload = buildChatCompletionsPayload(request, stream = true).toString()
        val httpReq = Request.Builder()
            .url("$baseUrl/chat/completions")
            .header("Authorization", "Bearer ${request.apiKey.trim()}")
            .header("Content-Type", "application/json")
            .header("Accept", "text/event-stream")
            .header("X-Client-Request-Id", request.requestId)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val call = httpClient.newCall(httpReq)
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val errBody = response.body?.string().orEmpty()
                    throw ProviderException(
                        mapHttpError(response.code, errBody, response.header("Retry-After"), request.modelId)
                    )
                }
                val limits = extractRateLimitHeaders(response.headers)
                val source = response.body?.source()
                    ?: throw ProviderException(AIError.MalformedResponse("Empty stream from OpenAI API."))

                var inputTokens = 0
                var outputTokens = 0

                while (!source.exhausted() && currentCoroutineContext().isActive) {
                    val line = source.readUtf8Line() ?: break
                    val parsed = parseSseDataLine(line) ?: continue
                    if (parsed.isDone) break
                    if (parsed.textDelta.isNotEmpty()) {
                        emit(StreamChunk.TextDelta(parsed.textDelta))
                    }
                    if (parsed.inputTokens > 0) inputTokens = parsed.inputTokens
                    if (parsed.outputTokens > 0) outputTokens = parsed.outputTokens
                }

                emit(
                    StreamChunk.Metadata(
                        inputTokens = inputTokens,
                        outputTokens = outputTokens,
                        rateLimitRemainingRequests = limits.remainingRequests,
                        rateLimitRemainingTokens = limits.remainingTokens,
                        rateLimitResetAt = limits.resetAt,
                    )
                )
                emit(StreamChunk.Completed)
            }
        } catch (e: CancellationException) {
            call.cancel()
            throw e
        } catch (e: ProviderException) {
            throw e
        } catch (e: Exception) {
            throw ProviderException(mapNetworkException(e), e)
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun getUsageIfSupported(profile: ProviderProfile): UsageInfo {
        return UsageInfo(
            profileId = profile.id,
            providerType = ProviderType.CHATGPT,
            localRequests = profile.totalRequests,
            localInputTokens = profile.totalInputTokens,
            localOutputTokens = profile.totalOutputTokens,
            officialRemainingRequests = profile.rateLimitRemainingRequests,
            officialRemainingTokens = profile.rateLimitRemainingTokens,
            officialResetTime = profile.rateLimitResetAt,
            officialQuotaNote = if (profile.authMode == AuthMode.API_KEY_OPTIONAL) {
                "Official OpenAI rate-limit headers are captured automatically on each API response."
            } else {
                "ChatGPT web account sessions are managed directly on chatgpt.com. Claude Switch tracks local handoffs and optional API usage separately."
            },
        )
    }

    private fun ensureApiModeOrExplainWebPortal(request: ChatRequest) {
        if (request.profile.authMode != AuthMode.API_KEY_OPTIONAL || request.apiKey.isBlank()) {
            throw ProviderException(
                AIError.UnsupportedLogin(
                    "OpenAI does not publish an official third-party native consumer OAuth API for ChatGPT.com accounts. Tap 'Open Official Account' to continue in chatgpt.com with your conversation copied, switch to your Google Gemini Account (zero API key), or attach an optional OpenAI API key."
                )
            )
        }
    }

    data class RateLimitInfo(
        val remainingRequests: Int? = null,
        val remainingTokens: Int? = null,
        val resetAt: String? = null,
    )

    data class SseParsedChunk(
        val textDelta: String = "",
        val inputTokens: Int = 0,
        val outputTokens: Int = 0,
        val isDone: Boolean = false,
    )

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        const val CHATGPT_WEB_AUTH_LIMITATION_TITLE = "ChatGPT Official Account Session Policy"
        const val CHATGPT_WEB_AUTH_LIMITATION_BODY =
            "OpenAI does not offer an official third-party native mobile OAuth API for ChatGPT.com consumer sessions. " +
                "Claude Switch never collects ChatGPT passwords or scrapes browser cookies. Use 1-tap Official Account Portal handoff to chatgpt.com with your context preserved, or add an optional OpenAI API key."

        fun buildChatCompletionsPayload(request: ChatRequest, stream: Boolean): JSONObject {
            val root = JSONObject()
            root.put("model", request.modelId.trim())
            root.put("stream", stream)
            if (stream) {
                root.put("stream_options", JSONObject().put("include_usage", true))
            }
            root.put("temperature", request.temperature.toDouble().coerceIn(0.0, 2.0))
            root.put("top_p", request.topP.toDouble().coerceIn(0.05, 1.0))
            root.put("max_tokens", request.maxOutputTokens.coerceIn(64, 16_384))

            val messagesArr = JSONArray()
            if (request.systemPrompt.isNotBlank()) {
                messagesArr.put(
                    JSONObject()
                        .put("role", "system")
                        .put("content", request.systemPrompt.trim())
                )
            }
            request.messages
                .filter { it.role != MessageRole.SYSTEM && (it.content.isNotBlank() || !request.resolvedAttachments[it.id].isNullOrEmpty()) }
                .forEach { msg ->
                    val role = if (msg.role == MessageRole.ASSISTANT) "assistant" else "user"
                    val atts = request.resolvedAttachments[msg.id].orEmpty()
                    if (atts.isEmpty()) {
                        messagesArr.put(
                            JSONObject()
                                .put("role", role)
                                .put("content", msg.content)
                        )
                    } else {
                        val parts = JSONArray()
                        if (msg.content.isNotBlank()) {
                            parts.put(JSONObject().put("type", "text").put("text", msg.content))
                        }
                        atts.forEach { att ->
                            parts.put(
                                JSONObject()
                                    .put("type", "image_url")
                                    .put(
                                        "image_url",
                                        JSONObject().put("url", "data:${att.mimeType};base64,${att.base64Data}")
                                    )
                            )
                        }
                        messagesArr.put(
                            JSONObject()
                                .put("role", role)
                                .put("content", parts)
                        )
                    }
                }
            root.put("messages", messagesArr)
            return root
        }

        fun parseModelsResponse(rawJson: String): List<AIModelInfo> {
            return try {
                val root = JSONObject(rawJson)
                val data = root.optJSONArray("data") ?: return emptyList()
                val result = mutableListOf<AIModelInfo>()
                for (i in 0 until data.length()) {
                    val obj = data.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "")
                    if (id.isBlank()) continue
                    if (!id.startsWith("gpt-") && !id.startsWith("o1") && !id.startsWith("o3") && !id.startsWith("o4")) continue
                    result.add(
                        AIModelInfo(
                            id = id,
                            displayName = id,
                            providerType = ProviderType.CHATGPT,
                            contextWindowTokens = 128_000,
                            maxOutputTokens = 16_384,
                            supportsVision = id.contains("4o") || id.contains("4.1"),
                            supportsStreaming = true,
                            supportsSystemPrompt = true,
                            isFreeTierEligible = false,
                            description = "Official OpenAI API model.",
                        )
                    )
                }
                result.sortedBy { it.id }
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun parseCompletionResponse(rawJson: String, limits: RateLimitInfo = RateLimitInfo()): AIResponse {
            return try {
                val root = JSONObject(rawJson)
                val choices = root.optJSONArray("choices")
                    ?: throw ProviderException(AIError.MalformedResponse("OpenAI response missing choices."))
                val content = choices.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content", "")
                    .orEmpty()
                val usage = root.optJSONObject("usage")
                AIResponse(
                    content = content,
                    inputTokens = usage?.optInt("prompt_tokens", 0) ?: 0,
                    outputTokens = usage?.optInt("completion_tokens", 0) ?: 0,
                    rateLimitRemainingRequests = limits.remainingRequests,
                    rateLimitRemainingTokens = limits.remainingTokens,
                    rateLimitResetAt = limits.resetAt,
                )
            } catch (e: ProviderException) {
                throw e
            } catch (_: Exception) {
                throw ProviderException(AIError.MalformedResponse("Failed to parse OpenAI JSON response."))
            }
        }

        fun parseSseDataLine(line: String): SseParsedChunk? {
            val trimmed = line.trim()
            if (!trimmed.startsWith("data:")) return null
            val data = trimmed.removePrefix("data:").trim()
            if (data.isEmpty()) return null
            if (data == "[DONE]") return SseParsedChunk(isDone = true)
            return try {
                val root = JSONObject(data)
                val delta = root.optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("delta")
                    ?.optString("content", "")
                    .orEmpty()
                val usage = root.optJSONObject("usage")
                SseParsedChunk(
                    textDelta = delta,
                    inputTokens = usage?.optInt("prompt_tokens", 0) ?: 0,
                    outputTokens = usage?.optInt("completion_tokens", 0) ?: 0,
                )
            } catch (_: Exception) {
                null
            }
        }

        fun extractRateLimitHeaders(headers: Headers): RateLimitInfo {
            return RateLimitInfo(
                remainingRequests = headers["x-ratelimit-remaining-requests"]?.toIntOrNull(),
                remainingTokens = headers["x-ratelimit-remaining-tokens"]?.toIntOrNull(),
                resetAt = headers["x-ratelimit-reset-requests"],
            )
        }

        fun mapHttpError(statusCode: Int, rawBody: String, retryAfterHeader: String?, modelId: String): AIError {
            val message = extractErrorMessage(rawBody)
            val lower = message.lowercase()
            val retryAfter = retryAfterHeader?.trim()?.toLongOrNull()
            return when (statusCode) {
                400 -> if (lower.contains("context_length") || lower.contains("maximum context")) {
                    AIError.ContextTooLong()
                } else {
                    AIError.InvalidRequest(message.ifBlank { "OpenAI rejected this request (HTTP 400)." })
                }
                401 -> AIError.InvalidApiKey()
                402 -> AIError.BillingRequired()
                403 -> AIError.InvalidApiKey("OpenAI key lacks permission for this model.")
                404 -> AIError.UnsupportedModel(modelId)
                429 -> if (lower.contains("insufficient_quota") || lower.contains("exceeded your current quota")) {
                    AIError.QuotaExhausted("OpenAI account quota reached. Claude Switch can switch to another connected account if available.")
                } else {
                    AIError.RateLimited(retryAfter ?: 20L)
                }
                500, 502, 503, 504 -> AIError.ProviderUnavailable(statusCode, retryAfter)
                else -> AIError.MalformedResponse("Unexpected OpenAI HTTP status $statusCode.")
            }
        }

        private fun extractErrorMessage(rawBody: String): String {
            return try {
                val err = JSONObject(rawBody).optJSONObject("error")
                SecretRedactor.redact(err?.optString("message", "").orEmpty())
            } catch (_: Exception) {
                ""
            }
        }

        private fun mapNetworkException(e: Exception): AIError = when (e) {
            is SecurityException -> AIError.InvalidRequest(e.message ?: "Security policy blocked request.")
            is SocketTimeoutException -> AIError.RequestTimeout()
            is UnknownHostException -> AIError.NoInternet()
            is IOException -> AIError.ProviderUnavailable(503)
            else -> AIError.MalformedResponse("Unexpected client error while communicating with OpenAI.")
        }
    }
}
