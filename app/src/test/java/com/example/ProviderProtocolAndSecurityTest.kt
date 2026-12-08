package com.example

import com.example.data.provider.ClaudeProvider
import com.example.data.provider.GeminiProvider
import com.example.data.provider.OpenAiChatGptProvider
import com.example.data.update.ApkUpdateManager
import com.example.domain.model.AIError
import com.example.domain.model.AuthMode
import com.example.domain.model.ChatMessage
import com.example.domain.model.MessageRole
import com.example.domain.model.ProviderProfile
import com.example.domain.model.ProviderType
import com.example.domain.provider.ChatRequest
import com.example.security.HttpsEnforcementInterceptor
import com.example.security.InMemoryAesCredentialVault
import com.example.security.SecretRedactor
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProviderProtocolAndSecurityTest {

    private val sampleMessages = listOf(
        ChatMessage(id = "1", conversationId = "c1", role = MessageRole.USER, content = "Hello"),
        ChatMessage(id = "2", conversationId = "c1", role = MessageRole.ASSISTANT, content = "Hi"),
        ChatMessage(id = "3", conversationId = "c1", role = MessageRole.USER, content = "Explain Kotlin Flow"),
    )

    @Test
    fun `Gemini payload serialization, SSE streaming parsing, and error mapping work accurately`() {
        val profile = ProviderProfile(
            id = "g1",
            name = "Gemini",
            providerType = ProviderType.GEMINI,
            authMode = AuthMode.API_KEY_OPTIONAL,
            selectedModelId = "gemini-4-hydrogen",
            priority = 1,
        )
        val req = ChatRequest(
            requestId = "r1",
            profile = profile,
            apiKey = "AIzaTestFakeKey1234567890",
            modelId = "gemini-2.5-flash",
            systemPrompt = "Be concise",
            messages = sampleMessages,
        )

        val payload = GeminiProvider.buildGeneratePayload(req)
        assertTrue(payload.has("system_instruction"))
        assertEquals(3, payload.getJSONArray("contents").length())
        assertEquals("model", payload.getJSONArray("contents").getJSONObject(1).getString("role"))

        // Streaming SSE line parsing
        val sseLine = """data: {"candidates":[{"content":{"parts":[{"text":"Flow is cold"}]}}],"usageMetadata":{"promptTokenCount":12,"candidatesTokenCount":4}}"""
        val chunk = GeminiProvider.parseSseDataLine(sseLine)
        assertNotNull(chunk)
        assertEquals("Flow is cold", chunk!!.textDelta)
        assertEquals(12, chunk.inputTokens)
        assertEquals(4, chunk.outputTokens)

        // Model discovery parsing
        val modelsJson = """{"models":[{"name":"models/gemini-2.5-flash","displayName":"Gemini 2.5 Flash","inputTokenLimit":1048576,"outputTokenLimit":65536,"supportedGenerationMethods":["generateContent"]}]}"""
        val models = GeminiProvider.parseModelsResponse(modelsJson)
        assertEquals(1, models.size)
        assertEquals("gemini-2.5-flash", models.first().id)
        assertTrue(models.first().isFreeTierEligible)

        // Error mapping
        assertTrue(GeminiProvider.mapHttpError(401, "", null, "gemini-2.5-flash") is AIError.InvalidApiKey)
        assertTrue(GeminiProvider.mapHttpError(404, "", null, "bad-model") is AIError.UnsupportedModel)
        val rl = GeminiProvider.mapHttpError(429, """{"error":{"message":"Too many requests"}}""", "22", "gemini-2.5-flash")
        assertTrue(rl is AIError.RateLimited)
        assertEquals(22L, rl.retryAfterSeconds)
        val quota = GeminiProvider.mapHttpError(429, """{"error":{"message":"You exceeded your current quota"}}""", null, "gemini-2.5-flash")
        assertTrue(quota is AIError.QuotaExhausted)
    }

    @Test
    fun `Claude payload serialization, SSE streaming, rate-limit headers, and web auth limitation honesty`() {
        val profile = ProviderProfile(
            id = "c1",
            name = "Claude",
            providerType = ProviderType.CLAUDE_API,
            authMode = AuthMode.API_KEY_OPTIONAL,
            selectedModelId = "claude-sonnet-4-20250514",
            priority = 2,
        )
        val req = ChatRequest(
            requestId = "r2",
            profile = profile,
            apiKey = "sk-ant-api03-test-key-12345",
            modelId = "claude-sonnet-4-20250514",
            systemPrompt = "Act as principal engineer",
            messages = sampleMessages,
        )

        val payload = ClaudeProvider.buildMessagesPayload(req, stream = true)
        assertEquals("claude-sonnet-4-20250514", payload.getString("model"))
        assertTrue(payload.getBoolean("stream"))
        assertEquals("Act as principal engineer", payload.getString("system"))
        assertEquals(3, payload.getJSONArray("messages").length())

        // SSE streaming parsing
        val deltaEvent = ClaudeProvider.parseSseDataLine(
            """data: {"type":"content_block_delta","delta":{"type":"text_delta","text":"Structured"}}"""
        )
        assertTrue(deltaEvent is ClaudeProvider.ClaudeSseEvent.TextDelta)
        assertEquals("Structured", (deltaEvent as ClaudeProvider.ClaudeSseEvent.TextDelta).text)

        val stopEvent = ClaudeProvider.parseSseDataLine("""data: {"type":"message_stop"}""")
        assertEquals(ClaudeProvider.ClaudeSseEvent.MessageStop, stopEvent)

        // Rate-limit header extraction
        val headers = Headers.Builder()
            .add("anthropic-ratelimit-requests-remaining", "48")
            .add("anthropic-ratelimit-tokens-remaining", "95000")
            .add("anthropic-ratelimit-requests-reset", "2026-12-07T14:00:00Z")
            .build()
        val limits = ClaudeProvider.extractRateLimitHeaders(headers)
        assertEquals(48, limits.remainingRequests)
        assertEquals(95000, limits.remainingTokens)

        // Error mapping: credit balance maps to BillingRequired (never bypassed)
        val billingErr = ClaudeProvider.mapHttpError(
            400,
            """{"error":{"type":"invalid_request_error","message":"Your credit balance is too low to access the Anthropic API"}}""",
            null,
            "claude-sonnet-4-20250514",
        )
        assertTrue(billingErr is AIError.BillingRequired)
        assertFalse(billingErr.isFailoverEligible)

        // Verify transparent documentation of Claude.ai consumer web limitation
        assertTrue(ClaudeProvider.CLAUDE_WEB_AUTH_LIMITATION_BODY.contains("never collects Claude.ai passwords"))
    }

    @Test
    fun `Security - AES-GCM encryption, credential deletion, secret redaction, and HTTPS enforcement`() {
        val vault = InMemoryAesCredentialVault()
        val rawGeminiKey = "AIzaSyD9876543210FakeTestKey9999"
        vault.saveApiKey("profile-1", rawGeminiKey)

        // Ciphertext must not contain plaintext key
        val rawCipher = vault.getRawCiphertextForTest("profile-1")
        assertNotNull(rawCipher)
        assertFalse(rawCipher!!.contains(rawGeminiKey))
        assertNotEquals(rawGeminiKey, rawCipher)
        assertEquals(rawGeminiKey, vault.getApiKey("profile-1"))

        // Deletion immediately wipes key
        vault.deleteApiKey("profile-1")
        assertNull(vault.getApiKey("profile-1"))
        assertFalse(vault.hasApiKey("profile-1"))

        // SecretRedactor scrubs Gemini keys, Anthropic keys, Bearer tokens, and query params
        val leaked = "Error calling https://api.example.com?key=AIzaSyD9876543210FakeTestKey9999 with sk-ant-api03-secretvalue12345 and Authorization: Bearer eyJhbGciOiJIUzI1NiJ9"
        val safe = SecretRedactor.redact(leaked)
        assertFalse(safe.contains("AIzaSyD9876543210"))
        assertFalse(safe.contains("sk-ant-api03"))
        assertFalse(safe.contains("eyJhbGciOiJIUzI1NiJ9"))

        // HTTPS-only OkHttp interceptor blocks cleartext HTTP
        val client = OkHttpClient.Builder()
            .addInterceptor(HttpsEnforcementInterceptor())
            .build()
        val cleartextReq = Request.Builder().url("http://generativelanguage.googleapis.com/v1beta/models").build()
        var blocked = false
        try {
            client.newCall(cleartextReq).execute()
        } catch (_: SecurityException) {
            blocked = true
        }
        assertTrue("Expected HttpsEnforcementInterceptor to block cleartext HTTP", blocked)
    }

    @Test
    fun `ChatGPT OpenAI protocol and GitHub Release APK JSON parsing work accurately`() {
        val profile = ProviderProfile(
            id = "o1",
            name = "ChatGPT",
            providerType = ProviderType.CHATGPT,
            authMode = AuthMode.API_KEY_OPTIONAL,
            selectedModelId = "gpt-4o-mini",
            priority = 3,
        )
        val req = ChatRequest(
            requestId = "r3",
            profile = profile,
            apiKey = "sk-test-openai-key",
            modelId = "gpt-4o-mini",
            systemPrompt = "Be brief",
            messages = sampleMessages,
        )
        val payload = OpenAiChatGptProvider.buildChatCompletionsPayload(req, stream = true)
        assertEquals("gpt-4o-mini", payload.getString("model"))
        assertEquals(4, payload.getJSONArray("messages").length())

        val sse = OpenAiChatGptProvider.parseSseDataLine("""data: {"choices":[{"delta":{"content":"Hello ChatGPT"}}]}""")
        assertEquals("Hello ChatGPT", sse?.textDelta)

        val releaseJson = """{"tag_name":"v1.3.0","body":"Bug fixes","html_url":"https://github.com/example-owner/example-repo/releases/tag/v1.3.0","assets":[{"name":"claude-switch-1.3.0.apk","size":1234567,"browser_download_url":"https://github.com/example-owner/example-repo/releases/download/v1.3.0/claude-switch-1.3.0.apk"}]}"""
        val parsed = ApkUpdateManager.parseGitHubReleaseJson(releaseJson, "example-owner/example-repo")
        assertNotNull(parsed)
        assertEquals("1.3.0", parsed!!.versionName)
        assertEquals("claude-switch-1.3.0.apk", parsed.apkFileName)
        assertTrue(parsed.apkDownloadUrl!!.startsWith("https://"))
    }
}
