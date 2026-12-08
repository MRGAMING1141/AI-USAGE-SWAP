package com.example

import com.example.data.provider.NetworkMonitor
import com.example.domain.model.AIError
import com.example.domain.model.AppSettings
import com.example.domain.model.AttachmentMeta
import com.example.domain.model.AuthMode
import com.example.domain.model.ChatMessage
import com.example.domain.model.ConnectionTestResult
import com.example.domain.model.MessageRole
import com.example.domain.model.ProviderProfile
import com.example.domain.model.ProviderType
import com.example.domain.model.UsageInfo
import com.example.domain.orchestrator.OrchestratorEvent
import com.example.domain.orchestrator.ProviderOrchestrator
import com.example.domain.provider.AIProvider
import com.example.domain.provider.AIResponse
import com.example.domain.provider.ChatRequest
import com.example.domain.provider.ModelCatalog
import com.example.domain.provider.ProviderException
import com.example.domain.provider.StreamChunk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderOrchestratorTest {

    private class FakeProvider(
        override val providerType: ProviderType,
        private val behavior: (ChatRequest) -> Flow<StreamChunk>,
    ) : AIProvider {
        val receivedRequests = mutableListOf<ChatRequest>()

        override suspend fun connect(profile: ProviderProfile, apiKey: String) =
            ConnectionTestResult(true, 10L, 1, "ok")

        override suspend fun disconnect(profileId: String) = Unit

        override suspend fun testConnection(profile: ProviderProfile, apiKey: String) =
            ConnectionTestResult(true, 10L, 1, "ok")

        override suspend fun getAvailableModels(profile: ProviderProfile, apiKey: String?) =
            ModelCatalog.defaultsFor(providerType)

        override suspend fun sendMessage(request: ChatRequest): AIResponse {
            receivedRequests.add(request)
            return AIResponse("non-stream response", 10, 5)
        }

        override fun streamMessage(request: ChatRequest): Flow<StreamChunk> {
            receivedRequests.add(request)
            return behavior(request)
        }

        override suspend fun getUsageIfSupported(profile: ProviderProfile) = UsageInfo(
            profile.id, providerType, 0, 0, 0, officialQuotaNote = "local"
        )
    }

    private fun geminiAccountProfile(
        id: String = "g1",
        name: String = "Gemini Account 1",
        priority: Int = 1,
        cooldownUntil: Long = 0L,
    ) = ProviderProfile(
        id = id,
        name = name,
        providerType = ProviderType.GEMINI,
        authMode = AuthMode.ACCOUNT_SESSION,
        selectedModelId = "gemini-4-hydrogen",
        priority = priority,
        isEnabled = true,
        cooldownUntilMs = cooldownUntil,
    )

    private fun claudeApiProfile(id: String = "c1", priority: Int = 2) = ProviderProfile(
        id = id,
        name = "Claude API",
        providerType = ProviderType.CLAUDE_API,
        authMode = AuthMode.API_KEY_OPTIONAL,
        selectedModelId = "claude-sonnet-4-20250514",
        priority = priority,
        isEnabled = true,
    )

    private val sampleHistory = listOf(
        ChatMessage(id = "m1", conversationId = "conv1", role = MessageRole.USER, content = "Hello!"),
        ChatMessage(id = "m2", conversationId = "conv1", role = MessageRole.ASSISTANT, content = "Hi there."),
        ChatMessage(id = "m3", conversationId = "conv1", role = MessageRole.USER, content = "Remember my context."),
    )

    @Test
    fun `zero-API-key Google Account mode executes without requiring any stored API key`() = runTest {
        val gemini = FakeProvider(ProviderType.GEMINI) {
            flow {
                emit(StreamChunk.TextDelta("Hello without an API key!"))
                emit(StreamChunk.Completed)
            }
        }
        val orchestrator = ProviderOrchestrator(
            providers = mapOf(ProviderType.GEMINI to gemini),
            apiKeyLookup = { null }, // No API keys stored anywhere!
            networkMonitor = object : NetworkMonitor { override fun isOnline() = true },
        )

        val g1 = geminiAccountProfile()
        assertTrue(orchestrator.checkAvailability(g1).isAvailable)

        val events = orchestrator.executeRequest(
            requestId = "req-zero-key",
            preferredProfileId = "g1",
            modelOverrideId = null,
            systemPrompt = "Be helpful",
            messages = sampleHistory,
            resolvedAttachments = emptyMap(),
            allProfiles = listOf(g1),
            settings = AppSettings(),
        ).toList()

        val completed = events.filterIsInstance<OrchestratorEvent.Completed>().single()
        assertEquals("Hello without an API key!", completed.fullContent)
        assertEquals("g1", completed.profile.id)
    }

    @Test
    fun `same-provider account switching switches to another Gemini account first before cross-provider fallback`() = runTest {
        val gemini = FakeProvider(ProviderType.GEMINI) { req ->
            if (req.profile.id == "g1") {
                flow { throw ProviderException(AIError.RateLimited(retryAfterSec = 30L)) }
            } else {
                flow {
                    emit(StreamChunk.TextDelta("Continued on Gemini Account 2!"))
                    emit(StreamChunk.Completed)
                }
            }
        }
        val claude = FakeProvider(ProviderType.CLAUDE_API) {
            flow { emit(StreamChunk.TextDelta("Should not be picked before same-provider g2")) }
        }

        val g1 = geminiAccountProfile(id = "g1", name = "Gemini Account 1", priority = 1)
        val c1 = claudeApiProfile(id = "c1", priority = 2)
        val g2 = geminiAccountProfile(id = "g2", name = "Gemini Account 2", priority = 3)

        val orchestrator = ProviderOrchestrator(
            providers = mapOf(ProviderType.GEMINI to gemini, ProviderType.CLAUDE_API to claude),
            apiKeyLookup = { if (it == "c1") "sk-ant-optional-key" else null },
            networkMonitor = object : NetworkMonitor { override fun isOnline() = true },
            sleeper = {},
        )

        val events = orchestrator.executeRequest(
            requestId = "req-same-provider",
            preferredProfileId = "g1",
            modelOverrideId = null,
            systemPrompt = "Keep context intact",
            messages = sampleHistory,
            resolvedAttachments = emptyMap(),
            allProfiles = listOf(g1, c1, g2),
            settings = AppSettings(autoFailoverEnabled = true, preferSameProviderSwitching = true, maxRetries = 1),
        ).toList()

        val switched = events.filterIsInstance<OrchestratorEvent.SwitchedProvider>().single()
        assertEquals("g1", switched.fromProfile.id)
        assertEquals("g2", switched.toProfile.id)
        val completed = events.filterIsInstance<OrchestratorEvent.Completed>().single()
        assertEquals("g2", completed.profile.id)
        assertEquals("Continued on Gemini Account 2!", completed.fullContent)
        assertTrue(claude.receivedRequests.isEmpty())
        assertEquals(3, gemini.receivedRequests.last().messages.size)
    }

    @Test
    fun `selectProvider respects priority and skips cooling-down profiles`() {
        val now = 10_000L
        val g1 = geminiAccountProfile(id = "g1", priority = 1, cooldownUntil = now + 30_000L)
        val c1 = claudeApiProfile(id = "c1", priority = 2)
        val orchestrator = ProviderOrchestrator(
            providers = emptyMap(),
            apiKeyLookup = { "valid-key" },
            networkMonitor = object : NetworkMonitor { override fun isOnline() = true },
            clockMs = { now },
        )

        val selected = orchestrator.selectProvider(listOf(c1, g1), preferredProfileId = "g1", nowMs = now)
        assertEquals("c1", selected?.id)
    }

    @Test
    fun `failover triggers on 503 unavailable and preserves full conversation context`() = runTest {
        val gemini = FakeProvider(ProviderType.GEMINI) {
            flow { throw ProviderException(AIError.ProviderUnavailable(503)) }
        }
        val claude = FakeProvider(ProviderType.CLAUDE_API) {
            flow {
                emit(StreamChunk.TextDelta("Preserved "))
                emit(StreamChunk.TextDelta("reply!"))
                emit(StreamChunk.Metadata(inputTokens = 42, outputTokens = 12))
                emit(StreamChunk.Completed)
            }
        }
        val delays = mutableListOf<Long>()
        val orchestrator = ProviderOrchestrator(
            providers = mapOf(ProviderType.GEMINI to gemini, ProviderType.CLAUDE_API to claude),
            apiKeyLookup = { if (it == "c1") "sk-ant-test-key-123456" else null },
            networkMonitor = object : NetworkMonitor { override fun isOnline() = true },
            sleeper = { delays.add(it) },
        )

        val events = orchestrator.executeRequest(
            requestId = "req-failover-1",
            preferredProfileId = "g1",
            modelOverrideId = null,
            systemPrompt = "Always answer concisely.",
            messages = sampleHistory,
            resolvedAttachments = emptyMap(),
            allProfiles = listOf(geminiAccountProfile(), claudeApiProfile()),
            settings = AppSettings(autoFailoverEnabled = true, maxRetries = 1, baseRetryDelayMs = 500L),
        ).toList()

        assertTrue(events.any { it is OrchestratorEvent.Retrying })
        assertTrue(events.any { it is OrchestratorEvent.SwitchedProvider })
        val completed = events.filterIsInstance<OrchestratorEvent.Completed>().single()
        assertEquals("c1", completed.profile.id)
        assertEquals("Preserved reply!", completed.fullContent)
        assertEquals("Gemini Account 1", completed.switchedFromProviderName)

        val claudeReq = claude.receivedRequests.single()
        assertEquals("Always answer concisely.", claudeReq.systemPrompt)
        assertEquals(3, claudeReq.messages.size)
        assertEquals("Remember my context.", claudeReq.messages.last().content)
        assertEquals(listOf(500L), delays)
    }

    @Test
    fun `authentication and billing errors are surfaced and NEVER trigger failover`() = runTest {
        val gemini = FakeProvider(ProviderType.GEMINI) {
            flow { throw ProviderException(AIError.InvalidApiKey()) }
        }
        val claude = FakeProvider(ProviderType.CLAUDE_API) {
            flow { emit(StreamChunk.TextDelta("Should never run")) }
        }
        val orchestrator = ProviderOrchestrator(
            providers = mapOf(ProviderType.GEMINI to gemini, ProviderType.CLAUDE_API to claude),
            apiKeyLookup = { "test-key" },
            networkMonitor = object : NetworkMonitor { override fun isOnline() = true },
            sleeper = {},
        )

        val events = orchestrator.executeRequest(
            requestId = "req-auth-fail",
            preferredProfileId = "g1",
            modelOverrideId = null,
            systemPrompt = "",
            messages = sampleHistory,
            resolvedAttachments = emptyMap(),
            allProfiles = listOf(geminiAccountProfile(), claudeApiProfile()),
            settings = AppSettings(autoFailoverEnabled = true, maxRetries = 3),
        ).toList()

        assertFalse(events.any { it is OrchestratorEvent.SwitchedProvider })
        assertTrue(claude.receivedRequests.isEmpty())
        val failed = events.filterIsInstance<OrchestratorEvent.Failed>().single()
        assertTrue(failed.error is AIError.InvalidApiKey)

        val billingDecision = orchestrator.handleFailure(
            claudeApiProfile(),
            AIError.BillingRequired(),
            attempt = 0,
            settings = AppSettings(autoFailoverEnabled = true, maxRetries = 3),
        )
        assertFalse(billingDecision.shouldRetrySameProvider)
        assertFalse(billingDecision.shouldFailoverToAnother)
    }

    @Test
    fun `Retry-After header is respected in failure decision and cooldown`() {
        val orchestrator = ProviderOrchestrator(
            providers = emptyMap(),
            apiKeyLookup = { "key" },
            networkMonitor = object : NetworkMonitor { override fun isOnline() = true },
        )
        val decision = orchestrator.handleFailure(
            profile = geminiAccountProfile(),
            error = AIError.RateLimited(retryAfterSec = 30L),
            attempt = 0,
            settings = AppSettings(autoFailoverEnabled = true, maxRetries = 2, baseRetryDelayMs = 1000L),
            nowMs = 100_000L,
        )
        assertEquals(30_000L, decision.retryDelayMs)
        assertEquals(130_000L, decision.cooldownUntilMs)
        assertFalse(decision.shouldRetrySameProvider)
        assertTrue(decision.shouldFailoverToAnother)
    }

    @Test
    fun `offline device immediately returns NoInternet without invoking provider`() = runTest {
        val gemini = FakeProvider(ProviderType.GEMINI) {
            flow { emit(StreamChunk.TextDelta("unreachable")) }
        }
        val orchestrator = ProviderOrchestrator(
            providers = mapOf(ProviderType.GEMINI to gemini),
            apiKeyLookup = { null },
            networkMonitor = object : NetworkMonitor { override fun isOnline() = false },
        )

        val events = orchestrator.executeRequest(
            requestId = "req-offline",
            preferredProfileId = "g1",
            modelOverrideId = null,
            systemPrompt = "",
            messages = sampleHistory,
            resolvedAttachments = emptyMap(),
            allProfiles = listOf(geminiAccountProfile()),
            settings = AppSettings(),
        ).toList()

        assertTrue(gemini.receivedRequests.isEmpty())
        val failed = events.filterIsInstance<OrchestratorEvent.Failed>().single()
        assertTrue(failed.error is AIError.NoInternet)
    }

    @Test
    fun `preserveConversation warns instead of silently dropping unsupported attachment formats`() {
        val orchestrator = ProviderOrchestrator(
            providers = emptyMap(),
            apiKeyLookup = { "key" },
            networkMonitor = object : NetworkMonitor { override fun isOnline() = true },
        )
        val msgWithBmp = ChatMessage(
            id = "att1",
            conversationId = "c",
            role = MessageRole.USER,
            content = "Inspect this",
            attachments = listOf(AttachmentMeta("content://img/1", "image/bmp", "scan.bmp", 1024)),
        )
        val claudeModel = ModelCatalog.defaultClaudeModels.first()
        val preserved = orchestrator.preserveConversation(listOf(msgWithBmp), "System", claudeModel)
        assertTrue(preserved.compatibilityWarnings.isNotEmpty())
        assertNotNull(preserved.compatibilityWarnings.firstOrNull { it.contains("Anthropic") })
    }
}
