package com.example.data.provider

import com.example.domain.model.AIError
import com.example.domain.model.AIModelInfo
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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class GeminiProvider(
    private val httpClient: OkHttpClient,
    private val baseUrl: String = ProviderType.GEMINI.baseUrl,
) : AIProvider {

    override val providerType: ProviderType = ProviderType.GEMINI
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
            if (apiKey.isBlank()) {
                val err = AIError.InvalidApiKey("Gemini API key is missing.")
                return@withContext ConnectionTestResult(false, 0L, 0, err.userMessage, err)
            }
            val start = System.currentTimeMillis()
            val request = Request.Builder()
                .url("$baseUrl/models?pageSize=50")
                .header("x-goog-api-key", apiKey.trim())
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
                        message = "Connected to Google Gemini API (${models.size} models available, ${latency}ms).",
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
            if (apiKey.isNullOrBlank()) return@withContext ModelCatalog.defaultGeminiModels
            val request = Request.Builder()
                .url("$baseUrl/models?pageSize=100")
                .header("x-goog-api-key", apiKey.trim())
                .header("Accept", "application/json")
                .get()
                .build()
            try {
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@withContext ModelCatalog.defaultGeminiModels
                    val body = response.body?.string().orEmpty()
                    val discovered = parseModelsResponse(body)
                    if (discovered.isNotEmpty()) discovered else ModelCatalog.defaultGeminiModels
                }
            } catch (_: Exception) {
                ModelCatalog.defaultGeminiModels
            }
        }

    override suspend fun sendMessage(request: ChatRequest): AIResponse = withContext(Dispatchers.IO) {
        validateKey(request.apiKey)
        val payload = buildGeneratePayload(request).toString()
        val url = "$baseUrl/models/${sanitizeModelId(request.modelId)}:generateContent"
        val httpReq = Request.Builder()
            .url(url)
            .header("x-goog-api-key", request.apiKey.trim())
            .header("Content-Type", "application/json")
            .header("X-Request-Id", request.requestId)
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
                parseGenerateResponse(body)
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
        validateKey(request.apiKey)
        val payload = buildGeneratePayload(request).toString()
        val url = "$baseUrl/models/${sanitizeModelId(request.modelId)}:streamGenerateContent?alt=sse"
        val httpReq = Request.Builder()
            .url(url)
            .header("x-goog-api-key", request.apiKey.trim())
            .header("Content-Type", "application/json")
            .header("Accept", "text/event-stream")
            .header("X-Request-Id", request.requestId)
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
                val source = response.body?.source()
                    ?: throw ProviderException(AIError.MalformedResponse("Empty stream body from Gemini."))

                var latestInputTokens = 0
                var latestOutputTokens = 0

                while (!source.exhausted() && currentCoroutineContext().isActive) {
                    val line = source.readUtf8Line() ?: break
                    val parsed = parseSseDataLine(line) ?: continue
                    if (parsed.textDelta.isNotEmpty()) {
                        emit(StreamChunk.TextDelta(parsed.textDelta))
                    }
                    if (parsed.inputTokens > 0) latestInputTokens = parsed.inputTokens
                    if (parsed.outputTokens > 0) latestOutputTokens = parsed.outputTokens
                }

                if (latestInputTokens > 0 || latestOutputTokens > 0) {
                    emit(StreamChunk.Metadata(inputTokens = latestInputTokens, outputTokens = latestOutputTokens))
                }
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
            providerType = ProviderType.GEMINI,
            localRequests = profile.totalRequests,
            localInputTokens = profile.totalInputTokens,
            localOutputTokens = profile.totalOutputTokens,
            officialRemainingRequests = profile.rateLimitRemainingRequests,
            officialRemainingTokens = profile.rateLimitRemainingTokens,
            officialResetTime = profile.rateLimitResetAt,
            officialQuotaNote = "Google AI Studio does not expose live remaining free-tier quota via the Gemini API. Token and request counts shown here are tracked locally on this device.",
        )
    }

    private fun validateKey(apiKey: String) {
        if (apiKey.isBlank()) {
            throw ProviderException(AIError.InvalidApiKey("Gemini API key is not configured for this profile."))
        }
    }

    private fun sanitizeModelId(modelId: String): String {
        val clean = modelId.trim().removePrefix("models/")
        if (!clean.matches(Regex("[A-Za-z0-9._\\-]+"))) {
            throw ProviderException(AIError.UnsupportedModel(modelId))
        }
        return clean
    }

    data class SseParsedChunk(
        val textDelta: String,
        val inputTokens: Int = 0,
        val outputTokens: Int = 0,
    )

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun buildGeneratePayload(request: ChatRequest): JSONObject {
            val root = JSONObject()

            if (request.systemPrompt.isNotBlank()) {
                root.put(
                    "system_instruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", request.systemPrompt.trim()))
                    )
                )
            }

            val contents = JSONArray()
            request.messages
                .filter { it.role != MessageRole.SYSTEM && (it.content.isNotBlank() || !request.resolvedAttachments[it.id].isNullOrEmpty()) }
                .forEach { msg ->
                    val role = if (msg.role == MessageRole.ASSISTANT) "model" else "user"
                    val parts = JSONArray()
                    if (msg.content.isNotBlank()) {
                        parts.put(JSONObject().put("text", msg.content))
                    }
                    request.resolvedAttachments[msg.id].orEmpty().forEach { attachment ->
                        parts.put(
                            JSONObject().put(
                                "inline_data",
                                JSONObject()
                                    .put("mime_type", attachment.mimeType)
                                    .put("data", attachment.base64Data)
                            )
                        )
                    }
                    if (parts.length() > 0) {
                        contents.put(
                            JSONObject()
                                .put("role", role)
                                .put("parts", parts)
                        )
                    }
                }
            root.put("contents", contents)

            root.put(
                "generationConfig",
                JSONObject()
                    .put("temperature", request.temperature.toDouble().coerceIn(0.0, 2.0))
                    .put("topP", request.topP.toDouble().coerceIn(0.0, 1.0))
                    .put("maxOutputTokens", request.maxOutputTokens.coerceIn(64, 65_536))
            )
            return root
        }

        fun parseModelsResponse(rawJson: String): List<AIModelInfo> {
            return try {
                val root = JSONObject(rawJson)
                val modelsArr = root.optJSONArray("models") ?: return emptyList()
                val result = mutableListOf<AIModelInfo>()
                for (i in 0 until modelsArr.length()) {
                    val obj = modelsArr.optJSONObject(i) ?: continue
                    val methods = obj.optJSONArray("supportedGenerationMethods")
                    var supportsGenerate = false
                    if (methods != null) {
                        for (j in 0 until methods.length()) {
                            if (methods.optString(j) == "generateContent") {
                                supportsGenerate = true
                                break
                            }
                        }
                    }
                    if (!supportsGenerate) continue
                    val fullName = obj.optString("name", "")
                    val id = fullName.removePrefix("models/")
                    if (!id.startsWith("gemini")) continue
                    val displayName = obj.optString("displayName", id).ifBlank { id }
                    val description = obj.optString("description", "").ifBlank { "Official Google Gemini model." }
                    val inputLimit = obj.optInt("inputTokenLimit", 1_048_576).coerceAtLeast(1024)
                    val outputLimit = obj.optInt("outputTokenLimit", 8_192).coerceAtLeast(256)
                    val freeEligible = id.contains("flash", ignoreCase = true) || id.contains("2.5-pro", ignoreCase = true)
                    result.add(
                        AIModelInfo(
                            id = id,
                            displayName = displayName,
                            providerType = ProviderType.GEMINI,
                            contextWindowTokens = inputLimit,
                            maxOutputTokens = outputLimit,
                            supportsVision = true,
                            supportsStreaming = true,
                            supportsSystemPrompt = true,
                            isFreeTierEligible = freeEligible,
                            description = description,
                        )
                    )
                }
                result.sortedWith(
                    compareByDescending<AIModelInfo> { it.id.contains("2.5-flash") }
                        .thenByDescending { it.isFreeTierEligible }
                        .thenBy { it.displayName }
                )
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun parseGenerateResponse(rawJson: String): AIResponse {
            return try {
                val root = JSONObject(rawJson)
                val text = extractTextFromCandidates(root)
                val usage = root.optJSONObject("usageMetadata")
                val inputTokens = usage?.optInt("promptTokenCount", 0) ?: 0
                val outputTokens = usage?.optInt("candidatesTokenCount", 0) ?: 0
                if (text.isEmpty() && root.optJSONArray("candidates") == null) {
                    throw ProviderException(AIError.MalformedResponse("Gemini response contained no candidates."))
                }
                AIResponse(
                    content = text,
                    inputTokens = inputTokens,
                    outputTokens = outputTokens,
                )
            } catch (e: ProviderException) {
                throw e
            } catch (_: Exception) {
                throw ProviderException(AIError.MalformedResponse("Failed to parse Gemini JSON response."))
            }
        }

        fun parseSseDataLine(line: String): SseParsedChunk? {
            val trimmed = line.trim()
            if (!trimmed.startsWith("data:")) return null
            val data = trimmed.removePrefix("data:").trim()
            if (data.isEmpty() || data == "[DONE]") return null
            return try {
                val root = JSONObject(data)
                val text = extractTextFromCandidates(root)
                val usage = root.optJSONObject("usageMetadata")
                SseParsedChunk(
                    textDelta = text,
                    inputTokens = usage?.optInt("promptTokenCount", 0) ?: 0,
                    outputTokens = usage?.optInt("candidatesTokenCount", 0) ?: 0,
                )
            } catch (_: Exception) {
                null
            }
        }

        private fun extractTextFromCandidates(root: JSONObject): String {
            val candidates = root.optJSONArray("candidates") ?: return ""
            val sb = StringBuilder()
            for (i in 0 until candidates.length()) {
                val candidate = candidates.optJSONObject(i) ?: continue
                val content = candidate.optJSONObject("content") ?: continue
                val parts = content.optJSONArray("parts") ?: continue
                for (j in 0 until parts.length()) {
                    val part = parts.optJSONObject(j) ?: continue
                    val text = part.optString("text", "")
                    if (text.isNotEmpty()) sb.append(text)
                }
            }
            return sb.toString()
        }

        fun mapHttpError(statusCode: Int, rawBody: String, retryAfterHeader: String?, modelId: String): AIError {
            val message = extractErrorMessage(rawBody)
            val lower = message.lowercase()
            val retryAfter = retryAfterHeader?.trim()?.toLongOrNull()

            return when (statusCode) {
                400 -> when {
                    lower.contains("api key") || lower.contains("api_key_invalid") -> AIError.InvalidApiKey()
                    lower.contains("token") && (lower.contains("exceed") || lower.contains("limit") || lower.contains("too long")) ->
                        AIError.ContextTooLong()
                    else -> AIError.InvalidRequest(
                        SecretRedactor.redact(message.ifBlank { "Gemini rejected this request (HTTP 400)." })
                    )
                }
                401 -> if (lower.contains("expired")) AIError.ExpiredAuthorization() else AIError.InvalidApiKey()
                403 -> if (lower.contains("billing")) AIError.BillingRequired() else AIError.InvalidApiKey()
                404 -> AIError.UnsupportedModel(modelId)
                429 -> when {
                    lower.contains("quota") && (lower.contains("daily") || lower.contains("exceeded your current quota") || lower.contains("billing")) ->
                        AIError.QuotaExhausted("Gemini API quota exhausted for this key. Check Google AI Studio limits.")
                    else -> AIError.RateLimited(retryAfter ?: 15L)
                }
                500, 502, 503, 504 -> AIError.ProviderUnavailable(statusCode, retryAfter)
                else -> AIError.MalformedResponse("Unexpected Gemini HTTP status $statusCode.")
            }
        }

        private fun extractErrorMessage(rawBody: String): String {
            return try {
                val obj = JSONObject(rawBody)
                val err = obj.optJSONObject("error")
                SecretRedactor.redact(err?.optString("message", "").orEmpty())
            } catch (_: Exception) {
                ""
            }
        }

        private fun mapNetworkException(e: Exception): AIError = when (e) {
            is SecurityException -> AIError.InvalidRequest(e.message ?: "Security policy blocked the request.")
            is SocketTimeoutException -> AIError.RequestTimeout()
            is UnknownHostException -> AIError.NoInternet()
            is IOException -> AIError.ProviderUnavailable(503)
            else -> AIError.MalformedResponse("Unexpected client error while communicating with Gemini.")
        }
    }
}
