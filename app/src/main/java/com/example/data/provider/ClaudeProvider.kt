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

class ClaudeProvider(
    private val httpClient: OkHttpClient,
    private val baseUrl: String = ProviderType.CLAUDE_API.baseUrl,
) : AIProvider {

    override val providerType: ProviderType = ProviderType.CLAUDE_API
    private val activeProfiles = mutableSetOf<String>()

    override suspend fun connect(profile: ProviderProfile, apiKey: String): ConnectionTestResult {
        val result = testConnection(profile, apiKey)
        if (result.isSuccess) activeProfiles.add(profile.id)
        return result
    }

    override suspend fun disconnect(profileId: String) {
        activeProfiles.remove(profileId)
    }

    override suspend fun testConnection(profile: ProviderProfile, apiKey: String): ConnectionTestResult =
        withContext(Dispatchers.IO) {
            if (profile.authMode != AuthMode.API_KEY_OPTIONAL || apiKey.isBlank()) {
                return@withContext ConnectionTestResult(
                    isSuccess = true,
                    latencyMs = 1L,
                    discoveredModelCount = ModelCatalog.defaultClaudeModels.size,
                    message = "Official Claude.ai Account Portal ready (no API key required). Open claude.ai with 1-tap context handoff, or attach an optional Anthropic Console API key for direct in-app streaming.",
                )
            }
            val start = System.currentTimeMillis()
            val request = Request.Builder()
                .url("$baseUrl/models")
                .header("x-api-key", apiKey.trim())
                .header("anthropic-version", ANTHROPIC_VERSION)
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
                        message = "Connected to official Anthropic API (${models.size} models available, ${latency}ms).",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val aiError = mapNetworkException(e)
                ConnectionTestResult(
                    isSuccess = false,
                    latencyMs = System.currentTimeMillis() - start,
                    discoveredModelCount = 0,
                    message = aiError.userMessage,
                    error = aiError,
                )
            }
        }

    override suspend fun getAvailableModels(profile: ProviderProfile, apiKey: String?): List<AIModelInfo> =
        withContext(Dispatchers.IO) {
            if (apiKey.isNullOrBlank()) return@withContext ModelCatalog.defaultClaudeModels
            val request = Request.Builder()
                .url("$baseUrl/models")
                .header("x-api-key", apiKey.trim())
                .header("anthropic-version", ANTHROPIC_VERSION)
                .header("Accept", "application/json")
                .get()
                .build()
            try {
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@withContext ModelCatalog.defaultClaudeModels
                    val body = response.body?.string().orEmpty()
                    val discovered = parseModelsResponse(body)
                    if (discovered.isNotEmpty()) discovered else ModelCatalog.defaultClaudeModels
                }
            } catch (_: Exception) {
                ModelCatalog.defaultClaudeModels
            }
        }

    override suspend fun sendMessage(request: ChatRequest): AIResponse = withContext(Dispatchers.IO) {
        validateKeyOrWebPortal(request)
        val payload = buildMessagesPayload(request, stream = false).toString()
        val httpReq = Request.Builder()
            .url("$baseUrl/messages")
            .header("x-api-key", request.apiKey.trim())
            .header("anthropic-version", ANTHROPIC_VERSION)
            .header("content-type", "application/json")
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
                val rateLimits = extractRateLimitHeaders(response.headers)
                parseMessageResponse(body, rateLimits)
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
        validateKeyOrWebPortal(request)
        val payload = buildMessagesPayload(request, stream = true).toString()
        val httpReq = Request.Builder()
            .url("$baseUrl/messages")
            .header("x-api-key", request.apiKey.trim())
            .header("anthropic-version", ANTHROPIC_VERSION)
            .header("content-type", "application/json")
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
                val rateLimits = extractRateLimitHeaders(response.headers)
                val source = response.body?.source()
                    ?: throw ProviderException(AIError.MalformedResponse("Empty stream from Anthropic API."))

                var inputTokens = 0
                var outputTokens = 0

                while (!source.exhausted() && currentCoroutineContext().isActive) {
                    val line = source.readUtf8Line() ?: break
                    when (val event = parseSseDataLine(line)) {
                        is ClaudeSseEvent.TextDelta -> emit(StreamChunk.TextDelta(event.text))
                        is ClaudeSseEvent.UsageUpdate -> {
                            if (event.inputTokens > 0) inputTokens = event.inputTokens
                            if (event.outputTokens > 0) outputTokens = event.outputTokens
                        }
                        is ClaudeSseEvent.StreamError -> {
                            throw ProviderException(event.aiError)
                        }
                        ClaudeSseEvent.MessageStop -> break
                        null -> Unit
                    }
                }

                emit(
                    StreamChunk.Metadata(
                        inputTokens = inputTokens,
                        outputTokens = outputTokens,
                        rateLimitRemainingRequests = rateLimits.remainingRequests,
                        rateLimitRemainingTokens = rateLimits.remainingTokens,
                        rateLimitResetAt = rateLimits.resetAt,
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
            providerType = ProviderType.CLAUDE_API,
            localRequests = profile.totalRequests,
            localInputTokens = profile.totalInputTokens,
            localOutputTokens = profile.totalOutputTokens,
            officialRemainingRequests = profile.rateLimitRemainingRequests,
            officialRemainingTokens = profile.rateLimitRemainingTokens,
            officialResetTime = profile.rateLimitResetAt,
            officialQuotaNote = if (profile.authMode == AuthMode.API_KEY_OPTIONAL) {
                "Official Anthropic rate-limit headers are captured automatically on each API response when provided. Credit balance is managed in Anthropic Console."
            } else {
                "Claude.ai web account usage is governed directly on claude.ai. Claude Switch never bypasses Claude.ai limits or asks for passwords."
            },
        )
    }

    private fun validateKeyOrWebPortal(request: ChatRequest) {
        if (request.profile.authMode != AuthMode.API_KEY_OPTIONAL || request.apiKey.isBlank()) {
            throw ProviderException(
                AIError.UnsupportedLogin(
                    "Anthropic does not offer an official third-party native consumer OAuth API for Claude.ai accounts. Tap 'Open Official Account' to continue in claude.ai with your conversation context copied, switch to your Google Gemini Account (zero API key), or attach an optional Anthropic API key."
                )
            )
        }
    }

    data class RateLimitInfo(
        val remainingRequests: Int? = null,
        val remainingTokens: Int? = null,
        val resetAt: String? = null,
    )

    sealed class ClaudeSseEvent {
        data class TextDelta(val text: String) : ClaudeSseEvent()
        data class UsageUpdate(val inputTokens: Int = 0, val outputTokens: Int = 0) : ClaudeSseEvent()
        data class StreamError(val aiError: AIError) : ClaudeSseEvent()
        data object MessageStop : ClaudeSseEvent()
    }

    companion object {
        const val ANTHROPIC_VERSION = "2023-06-01"
        val SUPPORTED_IMAGE_MIME_TYPES = setOf("image/jpeg", "image/png", "image/gif", "image/webp")
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        const val CLAUDE_WEB_AUTH_LIMITATION_TITLE = "Claude.ai Consumer Login Not Officially Available"
        const val CLAUDE_WEB_AUTH_LIMITATION_BODY =
            "Anthropic does not publish an official third-party OAuth or mobile authorization flow for Claude.ai Free or Pro consumer accounts. " +
                "To protect your account and respect Anthropic's Terms of Service, Claude Switch never collects Claude.ai passwords, never extracts browser session cookies, and never automates web sessions. " +
                "You can connect Claude legitimately using an official Anthropic Console API key (sk-ant-...), while using Google Gemini's official free tier independently."

        fun buildMessagesPayload(request: ChatRequest, stream: Boolean): JSONObject {
            val root = JSONObject()
            root.put("model", request.modelId.trim())
            root.put("max_tokens", request.maxOutputTokens.coerceIn(64, 64_000))
            root.put("stream", stream)
            root.put("temperature", request.temperature.toDouble().coerceIn(0.0, 1.0))

            if (request.systemPrompt.isNotBlank()) {
                root.put("system", request.systemPrompt.trim())
            }

            // Anthropic requires strictly alternating user/assistant turns starting with user.
            val normalized = mutableListOf<Pair<String, JSONArray>>()
            request.messages
                .filter { it.role != MessageRole.SYSTEM && (it.content.isNotBlank() || !request.resolvedAttachments[it.id].isNullOrEmpty()) }
                .forEach { msg ->
                    val role = if (msg.role == MessageRole.ASSISTANT) "assistant" else "user"
                    val blocks = JSONArray()
                    request.resolvedAttachments[msg.id].orEmpty()
                        .filter { it.mimeType in SUPPORTED_IMAGE_MIME_TYPES }
                        .forEach { att ->
                            blocks.put(
                                JSONObject()
                                    .put("type", "image")
                                    .put(
                                        "source",
                                        JSONObject()
                                            .put("type", "base64")
                                            .put("media_type", att.mimeType)
                                            .put("data", att.base64Data)
                                    )
                            )
                        }
                    if (msg.content.isNotBlank()) {
                        blocks.put(JSONObject().put("type", "text").put("text", msg.content))
                    }
                    if (blocks.length() == 0) return@forEach

                    if (normalized.isEmpty() && role == "assistant") {
                        // Prepend placeholder context turn only if a conversation starts with assistant
                        normalized.add("user" to JSONArray().put(JSONObject().put("type", "text").put("text", "(Previous context)")))
                    }

                    if (normalized.isNotEmpty() && normalized.last().first == role) {
                        val lastBlocks = normalized.last().second
                        for (i in 0 until blocks.length()) {
                            lastBlocks.put(blocks.get(i))
                        }
                    } else {
                        normalized.add(role to blocks)
                    }
                }

            val messagesArray = JSONArray()
            normalized.forEach { (role, blocks) ->
                messagesArray.put(
                    JSONObject()
                        .put("role", role)
                        .put("content", blocks)
                )
            }
            root.put("messages", messagesArray)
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
                    val displayName = obj.optString("display_name", id).ifBlank { id }
                    result.add(
                        AIModelInfo(
                            id = id,
                            displayName = displayName,
                            providerType = ProviderType.CLAUDE_API,
                            contextWindowTokens = 200_000,
                            maxOutputTokens = if (id.contains("haiku")) 8_192 else 64_000,
                            supportsVision = true,
                            supportsStreaming = true,
                            supportsSystemPrompt = true,
                            isFreeTierEligible = false,
                            description = "Official Anthropic API model.",
                        )
                    )
                }
                result
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun parseMessageResponse(rawJson: String, rateLimits: RateLimitInfo = RateLimitInfo()): AIResponse {
            return try {
                val root = JSONObject(rawJson)
                val contentArr = root.optJSONArray("content")
                    ?: throw ProviderException(AIError.MalformedResponse("Anthropic response missing content blocks."))
                val sb = StringBuilder()
                for (i in 0 until contentArr.length()) {
                    val block = contentArr.optJSONObject(i) ?: continue
                    if (block.optString("type") == "text") {
                        sb.append(block.optString("text", ""))
                    }
                }
                val usage = root.optJSONObject("usage")
                AIResponse(
                    content = sb.toString(),
                    inputTokens = usage?.optInt("input_tokens", 0) ?: 0,
                    outputTokens = usage?.optInt("output_tokens", 0) ?: 0,
                    rateLimitRemainingRequests = rateLimits.remainingRequests,
                    rateLimitRemainingTokens = rateLimits.remainingTokens,
                    rateLimitResetAt = rateLimits.resetAt,
                )
            } catch (e: ProviderException) {
                throw e
            } catch (_: Exception) {
                throw ProviderException(AIError.MalformedResponse("Failed to parse Anthropic JSON response."))
            }
        }

        fun parseSseDataLine(line: String): ClaudeSseEvent? {
            val trimmed = line.trim()
            if (!trimmed.startsWith("data:")) return null
            val data = trimmed.removePrefix("data:").trim()
            if (data.isEmpty()) return null
            return try {
                val root = JSONObject(data)
                when (root.optString("type")) {
                    "message_start" -> {
                        val usage = root.optJSONObject("message")?.optJSONObject("usage")
                        ClaudeSseEvent.UsageUpdate(inputTokens = usage?.optInt("input_tokens", 0) ?: 0)
                    }
                    "content_block_delta" -> {
                        val delta = root.optJSONObject("delta")
                        if (delta?.optString("type") == "text_delta") {
                            val text = delta.optString("text", "")
                            if (text.isNotEmpty()) ClaudeSseEvent.TextDelta(text) else null
                        } else null
                    }
                    "message_delta" -> {
                        val usage = root.optJSONObject("usage")
                        ClaudeSseEvent.UsageUpdate(outputTokens = usage?.optInt("output_tokens", 0) ?: 0)
                    }
                    "message_stop" -> ClaudeSseEvent.MessageStop
                    "error" -> {
                        val errObj = root.optJSONObject("error")
                        val errType = errObj?.optString("type", "").orEmpty()
                        val errMsg = SecretRedactor.redact(errObj?.optString("message", "").orEmpty())
                        val mapped = when (errType) {
                            "overloaded_error" -> AIError.ProviderUnavailable(529)
                            "rate_limit_error" -> AIError.RateLimited(15L, errMsg.ifBlank { null })
                            "authentication_error" -> AIError.InvalidApiKey()
                            else -> AIError.MalformedResponse(errMsg.ifBlank { "Anthropic stream error." })
                        }
                        ClaudeSseEvent.StreamError(mapped)
                    }
                    else -> null
                }
            } catch (_: Exception) {
                null
            }
        }

        fun extractRateLimitHeaders(headers: Headers): RateLimitInfo {
            return RateLimitInfo(
                remainingRequests = headers["anthropic-ratelimit-requests-remaining"]?.toIntOrNull(),
                remainingTokens = headers["anthropic-ratelimit-tokens-remaining"]?.toIntOrNull(),
                resetAt = headers["anthropic-ratelimit-requests-reset"],
            )
        }

        fun mapHttpError(statusCode: Int, rawBody: String, retryAfterHeader: String?, modelId: String): AIError {
            val (errType, message) = extractErrorTypeAndMessage(rawBody)
            val lower = message.lowercase()
            val retryAfter = retryAfterHeader?.trim()?.toLongOrNull()

            return when {
                statusCode == 400 && (lower.contains("credit balance") || lower.contains("billing")) ->
                    AIError.BillingRequired("Anthropic Console API credit balance is too low. Add billing credits in Anthropic Console.")
                statusCode == 400 && (lower.contains("prompt is too long") || lower.contains("max_tokens") || lower.contains("context")) ->
                    AIError.ContextTooLong()
                statusCode == 400 -> AIError.InvalidRequest(
                    SecretRedactor.redact(message.ifBlank { "Anthropic API rejected this request (HTTP 400)." })
                )
                statusCode == 401 -> if (lower.contains("expired")) AIError.ExpiredAuthorization() else AIError.InvalidApiKey()
                statusCode == 402 -> AIError.BillingRequired()
                statusCode == 403 -> AIError.InvalidApiKey("Anthropic API key lacks permission for this action.")
                statusCode == 404 -> AIError.UnsupportedModel(modelId)
                statusCode == 429 -> AIError.RateLimited(retryAfter ?: 20L)
                statusCode == 529 || errType == "overloaded_error" -> AIError.ProviderUnavailable(529, retryAfter ?: 10L)
                statusCode in 500..504 -> AIError.ProviderUnavailable(statusCode, retryAfter)
                else -> AIError.MalformedResponse("Unexpected Anthropic API HTTP status $statusCode.")
            }
        }

        private fun extractErrorTypeAndMessage(rawBody: String): Pair<String, String> {
            return try {
                val root = JSONObject(rawBody)
                val err = root.optJSONObject("error")
                val type = err?.optString("type", "").orEmpty()
                val msg = SecretRedactor.redact(err?.optString("message", "").orEmpty())
                type to msg
            } catch (_: Exception) {
                "" to ""
            }
        }

        private fun mapNetworkException(e: Exception): AIError = when (e) {
            is SecurityException -> AIError.InvalidRequest(e.message ?: "Security policy blocked the request.")
            is SocketTimeoutException -> AIError.RequestTimeout()
            is UnknownHostException -> AIError.NoInternet()
            is IOException -> AIError.ProviderUnavailable(503)
            else -> AIError.MalformedResponse("Unexpected client error while communicating with Anthropic API.")
        }
    }
}
