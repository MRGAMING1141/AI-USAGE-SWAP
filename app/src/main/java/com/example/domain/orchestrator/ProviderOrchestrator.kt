package com.example.domain.orchestrator

import com.example.data.provider.ClaudeProvider
import com.example.data.provider.NetworkMonitor
import com.example.domain.model.AIError
import com.example.domain.model.AIModelInfo
import com.example.domain.model.AppSettings
import com.example.domain.model.AuthMode
import com.example.domain.model.ChatMessage
import com.example.domain.model.ConnectionStatus
import com.example.domain.model.ProviderProfile
import com.example.domain.model.ProviderType
import com.example.domain.provider.AIProvider
import com.example.domain.provider.ChatRequest
import com.example.domain.provider.ModelCatalog
import com.example.domain.provider.ProviderException
import com.example.domain.provider.ResolvedAttachment
import com.example.domain.provider.StreamChunk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min
import kotlin.math.pow

data class ProviderAvailability(
    val isAvailable: Boolean,
    val reason: String? = null,
    val cooldownRemainingMs: Long = 0L,
)

data class FailureDecision(
    val shouldRetrySameProvider: Boolean,
    val shouldFailoverToAnother: Boolean,
    val retryDelayMs: Long,
    val cooldownUntilMs: Long,
    val updatedStatus: ConnectionStatus,
)

data class PreservedContext(
    val systemPrompt: String,
    val messages: List<ChatMessage>,
    val compatibilityWarnings: List<String>,
)

sealed class OrchestratorEvent {
    data class ProviderSelected(val profile: ProviderProfile, val modelId: String) : OrchestratorEvent()
    data class CompatibilityWarning(val warning: String) : OrchestratorEvent()
    data class Retrying(
        val profile: ProviderProfile,
        val attempt: Int,
        val maxRetries: Int,
        val delayMs: Long,
        val reason: String,
    ) : OrchestratorEvent()
    data class SwitchedProvider(
        val fromProfile: ProviderProfile,
        val toProfile: ProviderProfile,
        val reason: String,
    ) : OrchestratorEvent()
    data class TextDelta(val text: String) : OrchestratorEvent()
    data class Completed(
        val profile: ProviderProfile,
        val modelId: String,
        val fullContent: String,
        val inputTokens: Int,
        val outputTokens: Int,
        val switchedFromProviderName: String?,
        val rateLimitRemainingRequests: Int?,
        val rateLimitRemainingTokens: Int?,
        val rateLimitResetAt: String?,
    ) : OrchestratorEvent()
    data class Failed(
        val error: AIError,
        val lastProfile: ProviderProfile?,
    ) : OrchestratorEvent()
}

interface OrchestratorCallbacks {
    suspend fun onProfileSuccess(
        profile: ProviderProfile,
        inputTokens: Int,
        outputTokens: Int,
        remainingRequests: Int?,
        remainingTokens: Int?,
        resetAt: String?,
    )

    suspend fun onProfileFailure(
        profile: ProviderProfile,
        error: AIError,
        status: ConnectionStatus,
        cooldownUntilMs: Long,
    )

    suspend fun onDiagnostic(category: String, message: String, isError: Boolean = false)
}

class ProviderOrchestrator(
    private val providers: Map<ProviderType, AIProvider>,
    private val apiKeyLookup: (profileId: String) -> String?,
    private val networkMonitor: NetworkMonitor,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val sleeper: suspend (Long) -> Unit = { delay(it) },
) {
    private val activeRequestIds = ConcurrentHashMap.newKeySet<String>()

    fun selectProvider(
        profiles: List<ProviderProfile>,
        preferredProfileId: String?,
        nowMs: Long = clockMs(),
    ): ProviderProfile? {
        val enabled = profiles
            .filter { it.isEnabled }
            .sortedWith(compareBy<ProviderProfile> { it.priority }.thenBy { it.createdAt })

        if (enabled.isEmpty()) return null

        val preferred = preferredProfileId?.let { id -> enabled.firstOrNull { it.id == id } }
        if (preferred != null && checkAvailability(preferred, nowMs).isAvailable) {
            return preferred
        }

        val firstAvailable = enabled.firstOrNull { checkAvailability(it, nowMs).isAvailable }
        return firstAvailable ?: preferred ?: enabled.first()
    }

    fun checkAvailability(profile: ProviderProfile, nowMs: Long = clockMs()): ProviderAvailability {
        if (!profile.isEnabled) {
            return ProviderAvailability(false, "Account '${profile.name}' is disabled.")
        }
        when (profile.authMode) {
            AuthMode.ACCOUNT_SESSION -> {
                // Zero-API-key built-in account mode (e.g. Google Gemini via Firebase AI Logic)
                // does not require a user-supplied API key.
            }
            AuthMode.WEB_ACCOUNT_PORTAL -> {
                return ProviderAvailability(
                    isAvailable = false,
                    reason = "'${profile.name}' uses Official Web Account Portal (${profile.providerType.webPortalUrl}).",
                )
            }
            AuthMode.API_KEY_OPTIONAL -> {
                val key = apiKeyLookup(profile.id)
                if (key.isNullOrBlank()) {
                    return ProviderAvailability(false, "Optional API key is not set for '${profile.name}'.")
                }
            }
        }
        if (profile.cooldownUntilMs > nowMs) {
            val remaining = profile.cooldownUntilMs - nowMs
            return ProviderAvailability(
                isAvailable = false,
                reason = "Account '${profile.name}' reached its limit and is cooling down for ${(remaining / 1000L).coerceAtLeast(1L)}s.",
                cooldownRemainingMs = remaining,
            )
        }
        return ProviderAvailability(true)
    }

    fun preserveConversation(
        messages: List<ChatMessage>,
        systemPrompt: String,
        targetModel: AIModelInfo,
    ): PreservedContext {
        val warnings = mutableListOf<String>()
        val hasAttachments = messages.any { it.attachments.isNotEmpty() }
        if (hasAttachments && !targetModel.supportsVision) {
            warnings.add(
                "${targetModel.displayName} does not advertise vision support. Attached images may not be interpreted by this model."
            )
        }
        if (targetModel.providerType == ProviderType.CLAUDE_API) {
            val unsupportedAttachments = messages.flatMap { it.attachments }
                .filter { it.mimeType !in ClaudeProvider.SUPPORTED_IMAGE_MIME_TYPES }
            if (unsupportedAttachments.isNotEmpty()) {
                warnings.add(
                    "Anthropic API supports JPEG, PNG, GIF, and WebP images. ${unsupportedAttachments.size} attachment(s) use another format and cannot be forwarded to Claude."
                )
            }
        }
        if (systemPrompt.isNotBlank() && !targetModel.supportsSystemPrompt) {
            warnings.add("${targetModel.displayName} may not support system instructions.")
        }
        return PreservedContext(
            systemPrompt = systemPrompt,
            messages = messages.filter { it.content.isNotBlank() || it.attachments.isNotEmpty() },
            compatibilityWarnings = warnings,
        )
    }

    fun handleFailure(
        profile: ProviderProfile,
        error: AIError,
        attempt: Int,
        settings: AppSettings,
        nowMs: Long = clockMs(),
    ): FailureDecision {
        // Strictly never circumvent authentication, billing, quota, permission, or invalid request errors.
        if (!error.isRetryable && !error.isFailoverEligible) {
            val status = when (error) {
                is AIError.NoInternet, is AIError.Cancelled -> profile.connectionStatus
                else -> ConnectionStatus.ERROR
            }
            return FailureDecision(
                shouldRetrySameProvider = false,
                shouldFailoverToAnother = false,
                retryDelayMs = 0L,
                cooldownUntilMs = 0L,
                updatedStatus = status,
            )
        }

        val retryAfterMs = error.retryAfterSeconds?.times(1000L)
        val exponentialBackoffMs = min(
            (settings.baseRetryDelayMs * 2.0.pow(attempt.toDouble())).toLong(),
            MAX_BACKOFF_MS,
        )
        val effectiveDelayMs = maxOf(retryAfterMs ?: 0L, exponentialBackoffMs)

        // If Retry-After is long (> 5s) and failover is enabled, prefer failing over to an available provider
        // instead of stalling the user, while placing this profile in respectful cooldown.
        val cooldownMs = maxOf(retryAfterMs ?: DEFAULT_COOLDOWN_MS, DEFAULT_COOLDOWN_MS)
        val cooldownUntil = nowMs + cooldownMs

        val canRetrySame = error.isRetryable && attempt < settings.maxRetries && (retryAfterMs == null || retryAfterMs <= 5_000L)
        val canFailover = settings.autoFailoverEnabled && error.isFailoverEligible

        return FailureDecision(
            shouldRetrySameProvider = canRetrySame,
            shouldFailoverToAnother = canFailover,
            retryDelayMs = effectiveDelayMs,
            cooldownUntilMs = cooldownUntil,
            updatedStatus = if (error is AIError.RateLimited) ConnectionStatus.COOLDOWN else ConnectionStatus.DEGRADED,
        )
    }

    fun switchProvider(
        currentProfile: ProviderProfile,
        allProfiles: List<ProviderProfile>,
        attemptedProfileIds: Set<String>,
        nowMs: Long = clockMs(),
        preferSameProvider: Boolean = true,
    ): ProviderProfile? {
        val candidates = allProfiles
            .asSequence()
            .filter { it.id != currentProfile.id && it.id !in attemptedProfileIds && it.isEnabled }
            .sortedWith(compareBy<ProviderProfile> { it.priority }.thenBy { it.createdAt })
            .toList()

        if (preferSameProvider) {
            val sameProviderMatch = candidates
                .firstOrNull { it.providerType == currentProfile.providerType && checkAvailability(it, nowMs).isAvailable }
            if (sameProviderMatch != null) return sameProviderMatch
        }

        return candidates.firstOrNull { checkAvailability(it, nowMs).isAvailable }
    }

    fun executeRequest(
        requestId: String,
        preferredProfileId: String?,
        modelOverrideId: String?,
        systemPrompt: String,
        messages: List<ChatMessage>,
        resolvedAttachments: Map<String, List<ResolvedAttachment>>,
        allProfiles: List<ProviderProfile>,
        settings: AppSettings,
        callbacks: OrchestratorCallbacks? = null,
    ): Flow<OrchestratorEvent> = flow {
        if (!activeRequestIds.add(requestId)) {
            callbacks?.onDiagnostic("Orchestrator", "Blocked duplicate request submission ($requestId).", isError = false)
            return@flow
        }

        try {
            if (!networkMonitor.isOnline()) {
                val err = AIError.NoInternet()
                callbacks?.onDiagnostic("Network", "Request blocked: device offline.", isError = true)
                emit(OrchestratorEvent.Failed(err, null))
                return@flow
            }

            var currentProfile = selectProvider(allProfiles, preferredProfileId)
            if (currentProfile == null) {
                val err = AIError.InvalidApiKey(
                    "No enabled AI account found. Connect a Google Gemini, Claude, or ChatGPT account in Accounts."
                )
                emit(OrchestratorEvent.Failed(err, null))
                return@flow
            }

            val attemptedIds = mutableSetOf<String>()
            var switchedFromName: String? = null

            while (currentProfile != null) {
                val profile = currentProfile
                attemptedIds.add(profile.id)

                val apiKey = apiKeyLookup(profile.id).orEmpty()
                if (profile.authMode == AuthMode.API_KEY_OPTIONAL && apiKey.isBlank()) {
                    val err = AIError.InvalidApiKey("Optional API key is missing for account '${profile.name}'.")
                    callbacks?.onProfileFailure(profile, err, ConnectionStatus.ERROR, 0L)
                    emit(OrchestratorEvent.Failed(err, profile))
                    return@flow
                }

                val provider = providers[profile.providerType]
                if (provider == null) {
                    val err = AIError.ProviderUnavailable(503)
                    emit(OrchestratorEvent.Failed(err, profile))
                    return@flow
                }

                val modelId = if (profile.id == preferredProfileId && !modelOverrideId.isNullOrBlank()) {
                    modelOverrideId
                } else {
                    profile.selectedModelId
                }

                val modelInfo = ModelCatalog.findModel(profile.providerType, modelId)
                val preserved = preserveConversation(messages, systemPrompt, modelInfo)
                preserved.compatibilityWarnings.forEach { warning ->
                    emit(OrchestratorEvent.CompatibilityWarning(warning))
                }

                emit(OrchestratorEvent.ProviderSelected(profile, modelId))
                callbacks?.onDiagnostic(
                    "Orchestrator",
                    "Dispatching req=${requestId.take(8)} via ${profile.providerType.shortName} (${profile.name}) model=$modelId"
                )

                var attempt = 0

                while (true) {
                    val chatReq = ChatRequest(
                        requestId = requestId,
                        profile = profile,
                        apiKey = apiKey,
                        modelId = modelId,
                        systemPrompt = preserved.systemPrompt,
                        messages = preserved.messages,
                        resolvedAttachments = resolvedAttachments,
                    )

                    try {
                        val contentBuilder = StringBuilder()
                        var inputTokens = 0
                        var outputTokens = 0
                        var remReq: Int? = null
                        var remTok: Int? = null
                        var resetAt: String? = null

                        if (settings.streamingEnabled && modelInfo.supportsStreaming) {
                            provider.streamMessage(chatReq).collect { chunk ->
                                when (chunk) {
                                    is StreamChunk.TextDelta -> {
                                        contentBuilder.append(chunk.text)
                                        emit(OrchestratorEvent.TextDelta(chunk.text))
                                    }
                                    is StreamChunk.Metadata -> {
                                        if (chunk.inputTokens > 0) inputTokens = chunk.inputTokens
                                        if (chunk.outputTokens > 0) outputTokens = chunk.outputTokens
                                        if (chunk.rateLimitRemainingRequests != null) remReq = chunk.rateLimitRemainingRequests
                                        if (chunk.rateLimitRemainingTokens != null) remTok = chunk.rateLimitRemainingTokens
                                        if (chunk.rateLimitResetAt != null) resetAt = chunk.rateLimitResetAt
                                    }
                                    StreamChunk.Completed -> Unit
                                }
                            }
                        } else {
                            val response = provider.sendMessage(chatReq)
                            contentBuilder.append(response.content)
                            inputTokens = response.inputTokens
                            outputTokens = response.outputTokens
                            remReq = response.rateLimitRemainingRequests
                            remTok = response.rateLimitRemainingTokens
                            resetAt = response.rateLimitResetAt
                            if (response.content.isNotEmpty()) {
                                emit(OrchestratorEvent.TextDelta(response.content))
                            }
                        }

                        callbacks?.onProfileSuccess(profile, inputTokens, outputTokens, remReq, remTok, resetAt)
                        callbacks?.onDiagnostic(
                            "Orchestrator",
                            "Completed req=${requestId.take(8)} via ${profile.name} (in=$inputTokens, out=$outputTokens)"
                        )
                        emit(
                            OrchestratorEvent.Completed(
                                profile = profile,
                                modelId = modelId,
                                fullContent = contentBuilder.toString(),
                                inputTokens = inputTokens,
                                outputTokens = outputTokens,
                                switchedFromProviderName = switchedFromName,
                                rateLimitRemainingRequests = remReq,
                                rateLimitRemainingTokens = remTok,
                                rateLimitResetAt = resetAt,
                            )
                        )
                        return@flow
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: ProviderException) {
                        val err = e.aiError
                        val decision = handleFailure(profile, err, attempt, settings)
                        callbacks?.onProfileFailure(profile, err, decision.updatedStatus, decision.cooldownUntilMs)
                        callbacks?.onDiagnostic(
                            "Orchestrator",
                            "Provider ${profile.name} failed with ${err.code} (attempt ${attempt + 1}).",
                            isError = true,
                        )

                        if (decision.shouldRetrySameProvider) {
                            attempt += 1
                            emit(
                                OrchestratorEvent.Retrying(
                                    profile = profile,
                                    attempt = attempt,
                                    maxRetries = settings.maxRetries,
                                    delayMs = decision.retryDelayMs,
                                    reason = err.userMessage,
                                )
                            )
                            sleeper(decision.retryDelayMs)
                            continue
                        }

                        if (decision.shouldFailoverToAnother) {
                            val fallback = switchProvider(
                                currentProfile = profile,
                                allProfiles = allProfiles,
                                attemptedProfileIds = attemptedIds,
                                preferSameProvider = settings.preferSameProviderSwitching,
                            )
                            if (fallback != null) {
                                if (switchedFromName == null) switchedFromName = profile.name
                                callbacks?.onDiagnostic(
                                    "Failover",
                                    "Switching from ${profile.name} to ${fallback.name} due to ${err.code}"
                                )
                                emit(
                                    OrchestratorEvent.SwitchedProvider(
                                        fromProfile = profile,
                                        toProfile = fallback,
                                        reason = err.userMessage,
                                    )
                                )
                                currentProfile = fallback
                                break
                            }
                        }
                        emit(OrchestratorEvent.Failed(err, profile))
                        return@flow
                    }
                }
            }
        } finally {
            activeRequestIds.remove(requestId)
        }
    }

    companion object {
        private const val MAX_BACKOFF_MS = 12_000L
        private const val DEFAULT_COOLDOWN_MS = 15_000L
    }
}
