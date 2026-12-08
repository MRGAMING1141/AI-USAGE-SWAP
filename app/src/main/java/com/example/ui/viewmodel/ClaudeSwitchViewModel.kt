package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.provider.FirebaseAiGeminiProvider
import com.example.data.update.ApkUpdateManager
import com.example.di.AppContainer
import com.example.domain.model.AIError
import com.example.domain.model.AIModelInfo
import com.example.domain.model.AppSettings
import com.example.domain.model.AttachmentMeta
import com.example.domain.model.AuthMode
import com.example.domain.model.ChatMessage
import com.example.domain.model.ConnectionStatus
import com.example.domain.model.ConnectionTestResult
import com.example.domain.model.Conversation
import com.example.domain.model.DiagnosticEntry
import com.example.domain.model.DiagnosticLevel
import com.example.domain.model.FontSizeScale
import com.example.domain.model.MessageRole
import com.example.domain.model.MessageStatus
import com.example.domain.model.ProviderProfile
import com.example.domain.model.ProviderType
import com.example.domain.model.ReleaseInfo
import com.example.domain.model.ThemeMode
import com.example.domain.model.UpdateCheckState
import com.example.domain.model.UsageInfo
import com.example.domain.orchestrator.OrchestratorCallbacks
import com.example.domain.orchestrator.OrchestratorEvent
import com.example.domain.provider.ModelCatalog
import com.example.domain.provider.ResolvedAttachment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class ChatUiBanner(
    val message: String,
    val isWarning: Boolean = false,
    val isError: Boolean = false,
    val portalProviderType: ProviderType? = null,
)

data class GenerationState(
    val isGenerating: Boolean = false,
    val activeProfileName: String? = null,
    val activeProviderType: ProviderType? = null,
    val activeModelId: String? = null,
    val statusDetail: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ClaudeSwitchViewModel(
    private val container: AppContainer,
    val signedInUserId: String? = null,
    val signedInEmail: String? = null,
    val signedInDisplayName: String? = null,
) : ViewModel() {

    val settings: StateFlow<AppSettings> = container.settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    val profiles: StateFlow<List<ProviderProfile>> = container.profileRepository.observeProfiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val diagnosticLogs: StateFlow<List<DiagnosticEntry>> = container.diagnosticLogRepository.observeLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val conversations: StateFlow<List<Conversation>> = _searchQuery
        .flatMapLatest { query ->
            if (query.isBlank()) container.conversationRepository.observeConversations()
            else container.conversationRepository.searchConversations(query)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _activeConversationId = MutableStateFlow<String?>(null)
    val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    val activeConversation: StateFlow<Conversation?> = _activeConversationId
        .flatMapLatest { id ->
            if (id == null) flowOf(null)
            else container.conversationRepository.observeConversation(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val activeMessages: StateFlow<List<ChatMessage>> = _activeConversationId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList())
            else container.conversationRepository.observeMessages(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _draftSystemPrompt = MutableStateFlow("")
    val draftSystemPrompt: StateFlow<String> = _draftSystemPrompt.asStateFlow()

    private val _selectedProfileIdOverride = MutableStateFlow<String?>(null)
    val selectedProfileIdOverride: StateFlow<String?> = _selectedProfileIdOverride.asStateFlow()

    private val _selectedModelIdOverride = MutableStateFlow<String?>(null)
    val selectedModelIdOverride: StateFlow<String?> = _selectedModelIdOverride.asStateFlow()

    private val _pendingAttachments = MutableStateFlow<List<AttachmentMeta>>(emptyList())
    val pendingAttachments: StateFlow<List<AttachmentMeta>> = _pendingAttachments.asStateFlow()

    private val _generationState = MutableStateFlow(GenerationState())
    val generationState: StateFlow<GenerationState> = _generationState.asStateFlow()

    private val _banner = MutableStateFlow<ChatUiBanner?>(null)
    val banner: StateFlow<ChatUiBanner?> = _banner.asStateFlow()

    private val _discoveredModels = MutableStateFlow<Map<ProviderType, List<AIModelInfo>>>(
        mapOf(
            ProviderType.GEMINI to ModelCatalog.defaultGeminiModels,
            ProviderType.CLAUDE_API to ModelCatalog.defaultClaudeModels,
            ProviderType.CHATGPT to ModelCatalog.defaultChatGptModels,
        )
    )
    val discoveredModels: StateFlow<Map<ProviderType, List<AIModelInfo>>> = _discoveredModels.asStateFlow()

    private val _testingProfileIds = MutableStateFlow<Set<String>>(emptySet())
    val testingProfileIds: StateFlow<Set<String>> = _testingProfileIds.asStateFlow()

    private val _lastTestResult = MutableStateFlow<Pair<String, ConnectionTestResult>?>(null)
    val lastTestResult: StateFlow<Pair<String, ConnectionTestResult>?> = _lastTestResult.asStateFlow()

    private val _isOnline = MutableStateFlow(container.networkMonitor.isOnline())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val _updateState = MutableStateFlow<UpdateCheckState>(UpdateCheckState.Idle)
    val updateState: StateFlow<UpdateCheckState> = _updateState.asStateFlow()

    private var activeGenerationJob: Job? = null
    private var activeDownloadJob: Job? = null

    init {
        if (!signedInUserId.isNullOrBlank()) {
            bootstrapSignedInAccounts()
        }
    }

    private fun bootstrapSignedInAccounts() {
        viewModelScope.launch {
            // Ensure Firestore workspace document exists for this authenticated Google user.
            runCatching {
                container.cloudAccountRepository.ensureUserWorkspace(
                    displayName = signedInDisplayName ?: signedInEmail?.substringBefore('@') ?: "Claude Switch User",
                    email = signedInEmail,
                )
            }

            // Ensure at least one zero-API-key Google Gemini account profile is ready out of the box.
            val existing = container.profileRepository.getProfilesSnapshot()
            val hasAccountGemini = existing.any {
                it.providerType == ProviderType.GEMINI && it.authMode == AuthMode.ACCOUNT_SESSION
            }
            if (!hasAccountGemini) {
                val label = signedInEmail?.substringBefore('@')?.takeIf { it.isNotBlank() }
                    ?.let { "Gemini ($it)" }
                    ?: "Google Gemini Account"
                val defaultProfile = ProviderProfile(
                    id = "google_gemini_${signedInUserId?.take(12) ?: UUID.randomUUID().toString().take(8)}",
                    name = label,
                    providerType = ProviderType.GEMINI,
                    authMode = AuthMode.ACCOUNT_SESSION,
                    accountEmail = signedInEmail,
                    selectedModelId = FirebaseAiGeminiProvider.PRIMARY_MODEL_ID,
                    priority = 1,
                    isEnabled = true,
                    connectionStatus = ConnectionStatus.CONNECTED,
                )
                container.profileRepository.saveProfile(defaultProfile)
                if (container.settingsRepository.getSnapshot().defaultProfileId == null) {
                    container.settingsRepository.setDefaultProfileId(defaultProfile.id)
                }
                runCatching { container.cloudAccountRepository.syncAccountProfile(defaultProfile) }
                container.diagnosticLogRepository.log(
                    DiagnosticLevel.INFO,
                    "Accounts",
                    "Ready: Zero-API-key Google Gemini account initialized automatically."
                )
            }
        }
    }

    fun registerConnectedGoogleAccount(email: String?, displayName: String?) {
        viewModelScope.launch {
            val cleanEmail = email?.trim()?.takeIf { it.isNotBlank() }
            val existing = container.profileRepository.getProfilesSnapshot()
            if (cleanEmail != null && existing.any { it.accountEmail.equals(cleanEmail, ignoreCase = true) && it.providerType == ProviderType.GEMINI }) {
                return@launch
            }
            val label = cleanEmail?.substringBefore('@')?.let { "Gemini ($it)" }
                ?: displayName?.takeIf { it.isNotBlank() }?.let { "Gemini ($it)" }
                ?: "Google Gemini #${existing.count { it.providerType == ProviderType.GEMINI } + 1}"
            val newProfile = ProviderProfile(
                id = UUID.randomUUID().toString(),
                name = label,
                providerType = ProviderType.GEMINI,
                authMode = AuthMode.ACCOUNT_SESSION,
                accountEmail = cleanEmail,
                selectedModelId = FirebaseAiGeminiProvider.PRIMARY_MODEL_ID,
                priority = existing.size + 1,
                isEnabled = true,
                connectionStatus = ConnectionStatus.CONNECTED,
            )
            container.profileRepository.saveProfile(newProfile)
            if (!signedInUserId.isNullOrBlank()) {
                runCatching { container.cloudAccountRepository.syncAccountProfile(newProfile) }
            }
            container.diagnosticLogRepository.log(
                DiagnosticLevel.INFO,
                "Accounts",
                "Linked Google Gemini account '$label' (no API key required)."
            )
        }
    }

    fun refreshConnectivity() {
        _isOnline.value = container.networkMonitor.isOnline()
    }

    fun dismissBanner() {
        _banner.value = null
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            container.settingsRepository.setOnboardingCompleted(true)
        }
    }

    fun startNewConversation() {
        stopGeneration()
        _activeConversationId.value = null
        _draftSystemPrompt.value = ""
        _pendingAttachments.value = emptyList()
        _banner.value = null
    }

    fun openConversation(conversationId: String) {
        stopGeneration()
        _activeConversationId.value = conversationId
        _pendingAttachments.value = emptyList()
        _banner.value = null
        viewModelScope.launch {
            val conv = container.conversationRepository.getConversation(conversationId)
            if (conv != null) {
                _draftSystemPrompt.value = conv.systemPrompt
                if (conv.selectedProfileId != null) {
                    _selectedProfileIdOverride.value = conv.selectedProfileId
                }
                if (conv.selectedModelId != null) {
                    _selectedModelIdOverride.value = conv.selectedModelId
                }
            }
        }
    }

    fun selectActiveProfile(profile: ProviderProfile) {
        _selectedProfileIdOverride.value = profile.id
        _selectedModelIdOverride.value = profile.selectedModelId
        if (profile.authMode == AuthMode.WEB_ACCOUNT_PORTAL) {
            _banner.value = ChatUiBanner(
                message = "${profile.name} uses Official Web Account Portal (${profile.providerType.webPortalUrl}). Tap Open Official Account to continue there with your chat context copied, or attach an optional API key for in-app streaming.",
                isWarning = true,
                portalProviderType = profile.providerType,
            )
        } else {
            _banner.value = null
        }
        val convId = _activeConversationId.value
        if (convId != null) {
            viewModelScope.launch {
                container.conversationRepository.updateConversationSelection(convId, profile.id, profile.selectedModelId)
            }
        }
    }

    fun selectModelForActiveProfile(model: AIModelInfo) {
        _selectedModelIdOverride.value = model.id
        val currentProfile = resolveCurrentProfile()
        viewModelScope.launch {
            if (currentProfile != null && currentProfile.providerType == model.providerType) {
                val updated = currentProfile.copy(selectedModelId = model.id)
                container.profileRepository.saveProfile(updated)
                if (!signedInUserId.isNullOrBlank()) {
                    runCatching { container.cloudAccountRepository.syncAccountProfile(updated) }
                }
            }
            val convId = _activeConversationId.value
            if (convId != null) {
                container.conversationRepository.updateConversationSelection(convId, currentProfile?.id, model.id)
            }
        }
    }

    fun resolveCurrentProfile(): ProviderProfile? {
        val all = profiles.value
        if (all.isEmpty()) return null
        val overrideId = _selectedProfileIdOverride.value
            ?: activeConversation.value?.selectedProfileId
            ?: settings.value.defaultProfileId
        return container.orchestrator.selectProvider(all, overrideId)
    }

    fun buildPortalContextSummary(): String {
        val systemPrompt = _draftSystemPrompt.value.trim()
        val msgs = activeMessages.value.takeLast(12)
        if (msgs.isEmpty() && systemPrompt.isEmpty()) return ""
        val sb = StringBuilder()
        if (systemPrompt.isNotEmpty()) {
            sb.appendLine("System instructions: $systemPrompt")
            sb.appendLine()
        }
        msgs.forEach { msg ->
            val speaker = if (msg.role == MessageRole.USER) "User" else (msg.providerDisplayName ?: "Assistant")
            if (msg.content.isNotBlank()) {
                sb.appendLine("$speaker: ${msg.content}")
                sb.appendLine()
            }
        }
        return sb.toString().trim()
    }

    fun updateSystemPrompt(prompt: String) {
        _draftSystemPrompt.value = prompt
        val convId = _activeConversationId.value
        if (convId != null) {
            viewModelScope.launch {
                container.conversationRepository.updateSystemPrompt(convId, prompt)
            }
        }
    }

    fun addAttachmentUri(uri: Uri) {
        viewModelScope.launch {
            val meta = container.attachmentResolver.inspectUri(uri)
            if (meta == null) {
                _banner.value = ChatUiBanner("Only image attachments are supported right now.", isWarning = true)
            } else {
                _pendingAttachments.update { list -> (list + meta).take(4) }
            }
        }
    }

    fun removePendingAttachment(uri: String) {
        _pendingAttachments.update { list -> list.filterNot { it.uri == uri } }
    }

    fun renameConversation(id: String, newTitle: String) {
        viewModelScope.launch {
            container.conversationRepository.renameConversation(id, newTitle)
        }
    }

    fun deleteConversation(id: String) {
        viewModelScope.launch {
            if (_activeConversationId.value == id) {
                startNewConversation()
            }
            container.conversationRepository.deleteConversation(id)
        }
    }

    fun clearAllConversations() {
        viewModelScope.launch {
            startNewConversation()
            container.conversationRepository.clearAllConversations()
            container.diagnosticLogRepository.log(DiagnosticLevel.INFO, "Storage", "Cleared all local conversations.")
        }
    }

    fun sendUserMessage(rawText: String) {
        val text = rawText.trim()
        val attachments = _pendingAttachments.value
        if (text.isEmpty() && attachments.isEmpty()) return
        if (_generationState.value.isGenerating) return

        refreshConnectivity()
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val selectedProfile = resolveCurrentProfile()
            val modelId = _selectedModelIdOverride.value ?: selectedProfile?.selectedModelId

            val convId = _activeConversationId.value ?: UUID.randomUUID().toString().also { newId ->
                val title = text.ifBlank { "Image Conversation" }.replace('\n', ' ').take(48)
                container.conversationRepository.upsertConversation(
                    Conversation(
                        id = newId,
                        title = title,
                        systemPrompt = _draftSystemPrompt.value,
                        selectedProfileId = selectedProfile?.id,
                        selectedModelId = modelId,
                        createdAt = now,
                        updatedAt = now,
                        lastMessagePreview = title,
                        messageCount = 0,
                    )
                )
                _activeConversationId.value = newId
            }

            val userMsg = ChatMessage(
                id = UUID.randomUUID().toString(),
                conversationId = convId,
                role = MessageRole.USER,
                content = text,
                timestamp = now,
                attachments = attachments,
                status = MessageStatus.COMPLETE,
            )
            _pendingAttachments.value = emptyList()
            container.conversationRepository.saveMessage(userMsg)
            launchAssistantGeneration(convId)
        }
    }

    fun editUserMessageAndResend(message: ChatMessage, newContent: String) {
        val clean = newContent.trim()
        if (clean.isEmpty() || _generationState.value.isGenerating) return
        viewModelScope.launch {
            container.conversationRepository.editMessageContent(message.id, message.conversationId, clean)
            container.conversationRepository.deleteMessagesAfter(message.conversationId, message.timestamp)
            launchAssistantGeneration(message.conversationId)
        }
    }

    fun regenerateResponse(assistantMessage: ChatMessage) {
        if (_generationState.value.isGenerating) return
        viewModelScope.launch {
            container.conversationRepository.deleteMessage(assistantMessage.id, assistantMessage.conversationId)
            container.conversationRepository.deleteMessagesAfter(assistantMessage.conversationId, assistantMessage.timestamp)
            launchAssistantGeneration(assistantMessage.conversationId)
        }
    }

    fun retryFailedMessage(failedMessage: ChatMessage) {
        regenerateResponse(failedMessage)
    }

    fun stopGeneration() {
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        _generationState.value = GenerationState()
    }

    private fun launchAssistantGeneration(conversationId: String) {
        activeGenerationJob?.cancel()
        val requestId = UUID.randomUUID().toString()
        val assistantMsgId = UUID.randomUUID().toString()

        activeGenerationJob = viewModelScope.launch {
            val allProfiles = container.profileRepository.getProfilesSnapshot()
            val currentSettings = container.settingsRepository.getSnapshot()
            val conv = container.conversationRepository.getConversation(conversationId)
            val history = container.conversationRepository.getMessages(conversationId)
                .filter { it.status != MessageStatus.ERROR }

            val preferredId = _selectedProfileIdOverride.value
                ?: conv?.selectedProfileId
                ?: currentSettings.defaultProfileId

            val initialProfile = container.orchestrator.selectProvider(allProfiles, preferredId)
            val initialModel = _selectedModelIdOverride.value ?: initialProfile?.selectedModelId

            val placeholder = ChatMessage(
                id = assistantMsgId,
                conversationId = conversationId,
                role = MessageRole.ASSISTANT,
                content = "",
                timestamp = System.currentTimeMillis(),
                providerProfileId = initialProfile?.id,
                providerType = initialProfile?.providerType,
                providerDisplayName = initialProfile?.name,
                modelId = initialModel,
                status = MessageStatus.STREAMING,
                requestId = requestId,
            )
            container.conversationRepository.saveMessage(placeholder)

            val resolvedMap = mutableMapOf<String, List<ResolvedAttachment>>()
            history.filter { it.attachments.isNotEmpty() }.forEach { msg ->
                val resolved = container.attachmentResolver.resolveForSending(msg.attachments)
                if (resolved.isNotEmpty()) resolvedMap[msg.id] = resolved
            }

            _generationState.value = GenerationState(
                isGenerating = true,
                activeProfileName = initialProfile?.name,
                activeProviderType = initialProfile?.providerType,
                activeModelId = initialModel,
                statusDetail = "Connecting...",
            )
            _banner.value = null

            val buffer = StringBuilder()
            var lastDbFlush = 0L
            var currentProfile = initialProfile
            var currentModel = initialModel
            var switchedFrom: String? = null

            val callbacks = object : OrchestratorCallbacks {
                override suspend fun onProfileSuccess(
                    profile: ProviderProfile,
                    inputTokens: Int,
                    outputTokens: Int,
                    remainingRequests: Int?,
                    remainingTokens: Int?,
                    resetAt: String?,
                ) {
                    val fresh = container.profileRepository.getProfile(profile.id) ?: profile
                    container.profileRepository.saveProfile(
                        fresh.copy(
                            connectionStatus = ConnectionStatus.CONNECTED,
                            lastSuccessAt = System.currentTimeMillis(),
                            lastErrorMessage = null,
                            lastErrorCode = null,
                            cooldownUntilMs = 0L,
                            totalRequests = fresh.totalRequests + 1,
                            totalInputTokens = fresh.totalInputTokens + inputTokens,
                            totalOutputTokens = fresh.totalOutputTokens + outputTokens,
                            rateLimitRemainingRequests = remainingRequests ?: fresh.rateLimitRemainingRequests,
                            rateLimitRemainingTokens = remainingTokens ?: fresh.rateLimitRemainingTokens,
                            rateLimitResetAt = resetAt ?: fresh.rateLimitResetAt,
                        )
                    )
                }

                override suspend fun onProfileFailure(
                    profile: ProviderProfile,
                    error: AIError,
                    status: ConnectionStatus,
                    cooldownUntilMs: Long,
                ) {
                    val fresh = container.profileRepository.getProfile(profile.id) ?: profile
                    container.profileRepository.saveProfile(
                        fresh.copy(
                            connectionStatus = status,
                            lastErrorMessage = error.userMessage,
                            lastErrorCode = error.code,
                            cooldownUntilMs = cooldownUntilMs,
                        )
                    )
                }

                override suspend fun onDiagnostic(category: String, message: String, isError: Boolean) {
                    container.diagnosticLogRepository.log(
                        if (isError) DiagnosticLevel.ERROR else DiagnosticLevel.INFO,
                        category,
                        message,
                    )
                }
            }

            try {
                container.orchestrator.executeRequest(
                    requestId = requestId,
                    preferredProfileId = preferredId,
                    modelOverrideId = _selectedModelIdOverride.value,
                    systemPrompt = conv?.systemPrompt.orEmpty(),
                    messages = history,
                    resolvedAttachments = resolvedMap,
                    allProfiles = allProfiles,
                    settings = currentSettings,
                    callbacks = callbacks,
                ).collect { event ->
                    when (event) {
                        is OrchestratorEvent.ProviderSelected -> {
                            currentProfile = event.profile
                            currentModel = event.modelId
                            _generationState.value = GenerationState(
                                isGenerating = true,
                                activeProfileName = event.profile.name,
                                activeProviderType = event.profile.providerType,
                                activeModelId = event.modelId,
                                statusDetail = "Streaming from ${event.profile.name}",
                            )
                        }
                        is OrchestratorEvent.CompatibilityWarning -> {
                            _banner.value = ChatUiBanner(event.warning, isWarning = true)
                        }
                        is OrchestratorEvent.Retrying -> {
                            _generationState.update {
                                it.copy(statusDetail = "Retrying ${event.profile.name} (${event.attempt}/${event.maxRetries})...")
                            }
                        }
                        is OrchestratorEvent.SwitchedProvider -> {
                            switchedFrom = event.fromProfile.name
                            buffer.clear()
                            _banner.value = ChatUiBanner(
                                message = "Switched from ${event.fromProfile.name} to ${event.toProfile.name} while preserving full conversation context.",
                                isWarning = false,
                            )
                            _generationState.value = GenerationState(
                                isGenerating = true,
                                activeProfileName = event.toProfile.name,
                                activeProviderType = event.toProfile.providerType,
                                activeModelId = event.toProfile.selectedModelId,
                                statusDetail = "Switched to ${event.toProfile.name}",
                            )
                        }
                        is OrchestratorEvent.TextDelta -> {
                            buffer.append(event.text)
                            val now = System.currentTimeMillis()
                            if (now - lastDbFlush >= 90L) {
                                lastDbFlush = now
                                container.conversationRepository.updateMessageGeneration(
                                    messageId = assistantMsgId,
                                    conversationId = conversationId,
                                    content = buffer.toString(),
                                    status = MessageStatus.STREAMING,
                                    profileId = currentProfile?.id,
                                    providerType = currentProfile?.providerType,
                                    providerName = currentProfile?.name,
                                    modelId = currentModel,
                                    switchedFrom = switchedFrom,
                                )
                            }
                        }
                        is OrchestratorEvent.Completed -> {
                            container.conversationRepository.updateMessageGeneration(
                                messageId = assistantMsgId,
                                conversationId = conversationId,
                                content = event.fullContent,
                                status = MessageStatus.COMPLETE,
                                inputTokens = event.inputTokens,
                                outputTokens = event.outputTokens,
                                profileId = event.profile.id,
                                providerType = event.profile.providerType,
                                providerName = event.profile.name,
                                modelId = event.modelId,
                                switchedFrom = event.switchedFromProviderName,
                            )
                            _generationState.value = GenerationState()
                        }
                        is OrchestratorEvent.Failed -> {
                            container.conversationRepository.updateMessageGeneration(
                                messageId = assistantMsgId,
                                conversationId = conversationId,
                                content = buffer.toString(),
                                status = MessageStatus.ERROR,
                                errorMessage = event.error.userMessage,
                                profileId = event.lastProfile?.id ?: currentProfile?.id,
                                providerType = event.lastProfile?.providerType ?: currentProfile?.providerType,
                                providerName = event.lastProfile?.name ?: currentProfile?.name,
                                modelId = currentModel,
                                switchedFrom = switchedFrom,
                            )
                            val portalType = if (event.error is AIError.UnsupportedLogin) {
                                event.lastProfile?.providerType ?: currentProfile?.providerType
                            } else null
                            _banner.value = ChatUiBanner(
                                message = event.error.userMessage,
                                isError = true,
                                portalProviderType = portalType,
                            )
                            _generationState.value = GenerationState()
                        }
                    }
                }
            } catch (_: CancellationException) {
                val partial = buffer.toString()
                container.conversationRepository.updateMessageGeneration(
                    messageId = assistantMsgId,
                    conversationId = conversationId,
                    content = partial.ifBlank { "(Generation stopped)" },
                    status = MessageStatus.STOPPED,
                    profileId = currentProfile?.id,
                    providerType = currentProfile?.providerType,
                    providerName = currentProfile?.name,
                    modelId = currentModel,
                    switchedFrom = switchedFrom,
                )
                _generationState.value = GenerationState()
            }
        }
    }

    // --- Account & Provider Profile Management ---

    fun saveProviderProfile(
        existingId: String?,
        name: String,
        providerType: ProviderType,
        authMode: AuthMode,
        accountEmail: String?,
        apiKeyInput: String?,
        selectedModelId: String,
        priority: Int,
        isEnabled: Boolean,
        temperature: Float,
        topP: Float,
        maxOutputTokens: Int,
        onSaved: (ProviderProfile) -> Unit = {},
    ) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val existing = existingId?.let { container.profileRepository.getProfile(it) }
            val id = existing?.id ?: UUID.randomUUID().toString()
            val profile = (existing ?: ProviderProfile(
                id = id,
                name = name.trim(),
                providerType = providerType,
                authMode = authMode,
                accountEmail = accountEmail?.trim()?.ifBlank { null },
                selectedModelId = selectedModelId,
                priority = priority,
                isEnabled = isEnabled,
                createdAt = now,
            )).copy(
                name = name.trim().ifBlank { providerType.displayName },
                providerType = providerType,
                authMode = authMode,
                accountEmail = accountEmail?.trim()?.ifBlank { null },
                selectedModelId = selectedModelId,
                priority = priority.coerceAtLeast(1),
                isEnabled = isEnabled,
                temperature = temperature.coerceIn(0f, 2f),
                topP = topP.coerceIn(0.05f, 1f),
                maxOutputTokens = maxOutputTokens.coerceIn(128, 65_536),
                connectionStatus = if (authMode == AuthMode.ACCOUNT_SESSION) ConnectionStatus.CONNECTED else (existing?.connectionStatus ?: ConnectionStatus.UNTESTED),
                updatedAt = now,
            )
            container.profileRepository.saveProfile(profile, newApiKey = apiKeyInput?.takeIf { it.isNotBlank() })
            if (!signedInUserId.isNullOrBlank()) {
                runCatching { container.cloudAccountRepository.syncAccountProfile(profile) }
            }

            if (settings.value.defaultProfileId == null) {
                container.settingsRepository.setDefaultProfileId(profile.id)
            }
            container.diagnosticLogRepository.log(
                DiagnosticLevel.INFO,
                "Accounts",
                "Saved ${profile.providerType.shortName} account '${profile.name}' (${profile.authMode.badge}, priority ${profile.priority})."
            )
            onSaved(profile)
        }
    }

    fun hasStoredKey(profileId: String): Boolean = container.profileRepository.hasApiKey(profileId)

    fun toggleProfileEnabled(profile: ProviderProfile, enabled: Boolean) {
        viewModelScope.launch {
            val updated = profile.copy(isEnabled = enabled)
            container.profileRepository.saveProfile(updated)
            if (!signedInUserId.isNullOrBlank()) {
                runCatching { container.cloudAccountRepository.syncAccountProfile(updated) }
            }
        }
    }

    fun moveProfilePriority(profileId: String, direction: Int) {
        viewModelScope.launch {
            val ordered = profiles.value.map { it.id }.toMutableList()
            val idx = ordered.indexOf(profileId)
            val targetIdx = idx + direction
            if (idx < 0 || targetIdx !in ordered.indices) return@launch
            ordered.removeAt(idx)
            ordered.add(targetIdx, profileId)
            container.profileRepository.reorderPriorities(ordered)
        }
    }

    fun deleteProfile(profileId: String) {
        viewModelScope.launch {
            container.profileRepository.deleteProfile(profileId)
            if (!signedInUserId.isNullOrBlank()) {
                runCatching { container.cloudAccountRepository.deleteAccountProfile(profileId) }
            }
            if (settings.value.defaultProfileId == profileId) {
                val next = container.profileRepository.getProfilesSnapshot().firstOrNull()?.id
                container.settingsRepository.setDefaultProfileId(next)
            }
            if (_selectedProfileIdOverride.value == profileId) {
                _selectedProfileIdOverride.value = null
            }
            container.diagnosticLogRepository.log(
                DiagnosticLevel.INFO,
                "Security",
                "Deleted account profile and removed any stored optional key from vault."
            )
        }
    }

    fun testProfileConnection(profile: ProviderProfile, rawKeyOverride: String? = null) {
        viewModelScope.launch {
            _testingProfileIds.update { it + profile.id }
            val key = rawKeyOverride?.takeIf { it.isNotBlank() } ?: container.profileRepository.getApiKey(profile.id).orEmpty()
            val provider = container.providers[profile.providerType]
            val result = if (provider != null) {
                provider.testConnection(profile, key)
            } else {
                ConnectionTestResult(false, 0L, 0, "Provider implementation unavailable.")
            }

            _lastTestResult.value = profile.id to result
            if (container.profileRepository.getProfile(profile.id) != null) {
                container.profileRepository.saveProfile(
                    profile.copy(
                        connectionStatus = if (result.isSuccess) ConnectionStatus.CONNECTED else ConnectionStatus.ERROR,
                        lastSuccessAt = if (result.isSuccess) System.currentTimeMillis() else profile.lastSuccessAt,
                        lastErrorMessage = if (result.isSuccess) null else result.message,
                        lastErrorCode = result.error?.code,
                    )
                )
            }
            if (result.isSuccess && provider != null) {
                val models = provider.getAvailableModels(profile, key)
                if (models.isNotEmpty()) {
                    _discoveredModels.update { it + (profile.providerType to models) }
                }
            }
            container.diagnosticLogRepository.log(
                if (result.isSuccess) DiagnosticLevel.INFO else DiagnosticLevel.WARN,
                "ConnectionTest",
                "${profile.name}: ${result.message}"
            )
            _testingProfileIds.update { it - profile.id }
        }
    }

    fun testAllEnabledProfiles() {
        profiles.value.filter { it.isEnabled }.forEach { profile ->
            testProfileConnection(profile)
        }
    }

    fun refreshModelsForProvider(providerType: ProviderType, profileId: String? = null, rawKey: String? = null) {
        viewModelScope.launch {
            val targetProfile = profileId?.let { id -> profiles.value.firstOrNull { it.id == id } }
                ?: profiles.value.firstOrNull { it.providerType == providerType }
                ?: ProviderProfile(
                    id = "temp",
                    name = providerType.displayName,
                    providerType = providerType,
                    selectedModelId = ModelCatalog.defaultModelId(providerType),
                    priority = 1,
                )
            val key = rawKey?.takeIf { it.isNotBlank() } ?: container.profileRepository.getApiKey(targetProfile.id)
            val provider = container.providers[providerType] ?: return@launch
            val models = provider.getAvailableModels(targetProfile, key)
            if (models.isNotEmpty()) {
                _discoveredModels.update { it + (providerType to models) }
            }
        }
    }

    suspend fun getUsageSummary(profile: ProviderProfile): UsageInfo {
        val provider = container.providers[profile.providerType]
        return provider?.getUsageIfSupported(profile) ?: UsageInfo(
            profileId = profile.id,
            providerType = profile.providerType,
            localRequests = profile.totalRequests,
            localInputTokens = profile.totalInputTokens,
            localOutputTokens = profile.totalOutputTokens,
            officialQuotaNote = "Local usage counters tracked on-device.",
        )
    }

    // --- Release APK Update Checker & Downloader ---

    fun checkForReleaseApkUpdate(repoSlugOverride: String? = null) {
        viewModelScope.launch {
            _updateState.value = UpdateCheckState.Checking
            val slug = repoSlugOverride ?: settings.value.releaseRepoSlug
            val result = container.apkUpdateManager.fetchLatestRelease(slug)
            result.fold(
                onSuccess = { release ->
                    val current = BuildConfig.VERSION_NAME
                    if (ApkUpdateManager.isNewerVersion(current, release.versionName)) {
                        _updateState.value = UpdateCheckState.UpdateAvailable(current, release)
                    } else {
                        _updateState.value = UpdateCheckState.UpToDate(
                            currentVersion = current,
                            latestVersion = release.versionName,
                            htmlReleaseUrl = release.htmlReleaseUrl,
                        )
                    }
                    container.diagnosticLogRepository.log(
                        DiagnosticLevel.INFO,
                        "Updater",
                        "Checked release APK: installed=$current, latest=${release.versionName}"
                    )
                },
                onFailure = { err ->
                    val msg = err.message ?: "Could not check for updates."
                    _updateState.value = UpdateCheckState.Error(msg)
                    container.diagnosticLogRepository.log(DiagnosticLevel.WARN, "Updater", msg)
                }
            )
        }
    }

    fun downloadReleaseApkToUri(context: Context, release: ReleaseInfo, destinationUri: Uri) {
        val url = release.apkDownloadUrl
        if (url.isNullOrBlank()) {
            _updateState.value = UpdateCheckState.Error("This release does not attach a direct .apk asset. Use 'Open Releases Page' instead.")
            return
        }
        activeDownloadJob?.cancel()
        activeDownloadJob = viewModelScope.launch {
            _updateState.value = UpdateCheckState.Downloading(release, 0L, release.apkSizeBytes)
            val outputStream = runCatching { context.contentResolver.openOutputStream(destinationUri) }.getOrNull()
            if (outputStream == null) {
                _updateState.value = UpdateCheckState.Error("Could not open the chosen file destination for saving the APK.")
                return@launch
            }
            val res = container.apkUpdateManager.downloadApkToStream(url, outputStream) { downloaded, total ->
                val effectiveTotal = if (total > 0L) total else release.apkSizeBytes
                _updateState.value = UpdateCheckState.Downloading(release, downloaded, effectiveTotal)
            }
            res.fold(
                onSuccess = {
                    _updateState.value = UpdateCheckState.Downloaded(release, release.apkFileName)
                    container.diagnosticLogRepository.log(
                        DiagnosticLevel.INFO,
                        "Updater",
                        "Downloaded ${release.apkFileName} (${release.tagName})."
                    )
                },
                onFailure = { err ->
                    _updateState.value = UpdateCheckState.Error(err.message ?: "APK download failed.")
                }
            )
        }
    }

    fun saveInstalledApkToUri(context: Context, destinationUri: Uri) {
        activeDownloadJob?.cancel()
        activeDownloadJob = viewModelScope.launch {
            val localRelease = ApkUpdateManager.buildLocalReleaseInfo(
                context = context,
                versionName = BuildConfig.VERSION_NAME,
                repoSlug = settings.value.releaseRepoSlug,
            )
            _updateState.value = UpdateCheckState.Downloading(localRelease, 0L, localRelease.apkSizeBytes)
            val outputStream = runCatching { context.contentResolver.openOutputStream(destinationUri) }.getOrNull()
            if (outputStream == null) {
                _updateState.value = UpdateCheckState.Error("Could not open the chosen file destination for saving the APK.")
                return@launch
            }
            val res = container.apkUpdateManager.exportInstalledApkToStream(context, outputStream) { copied, total ->
                val effectiveTotal = if (total > 0L) total else localRelease.apkSizeBytes
                _updateState.value = UpdateCheckState.Downloading(localRelease, copied, effectiveTotal)
            }
            res.fold(
                onSuccess = {
                    _updateState.value = UpdateCheckState.Downloaded(localRelease, localRelease.apkFileName)
                    container.diagnosticLogRepository.log(
                        DiagnosticLevel.INFO,
                        "Updater",
                        "Saved ${localRelease.apkFileName} directly to device storage."
                    )
                },
                onFailure = { err ->
                    _updateState.value = UpdateCheckState.Error(err.message ?: "Could not save APK to device.")
                }
            )
        }
    }

    suspend fun prepareShareApkIntent(context: Context): Result<android.content.Intent> {
        val uriResult = container.apkUpdateManager.prepareShareableApkUri(context, BuildConfig.VERSION_NAME)
        return uriResult.map { uri ->
            container.diagnosticLogRepository.log(
                DiagnosticLevel.INFO,
                "Updater",
                "Prepared ${ApkUpdateManager.localReleaseApkFileName(BuildConfig.VERSION_NAME)} for sharing."
            )
            ApkUpdateManager.buildShareApkIntent(context, uri, BuildConfig.VERSION_NAME)
        }
    }

    // --- Settings, Security & Backup ---

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { container.settingsRepository.setThemeMode(mode) }
    fun setFontSizeScale(scale: FontSizeScale) = viewModelScope.launch { container.settingsRepository.setFontSizeScale(scale) }
    fun setDefaultProfileId(id: String?) = viewModelScope.launch { container.settingsRepository.setDefaultProfileId(id) }
    fun setAutoFailover(enabled: Boolean) = viewModelScope.launch { container.settingsRepository.setAutoFailoverEnabled(enabled) }
    fun setPreferSameProviderSwitching(enabled: Boolean) = viewModelScope.launch { container.settingsRepository.setPreferSameProviderSwitching(enabled) }
    fun setMaxRetries(retries: Int) = viewModelScope.launch { container.settingsRepository.setMaxRetries(retries) }
    fun setBaseRetryDelayMs(delayMs: Long) = viewModelScope.launch { container.settingsRepository.setBaseRetryDelayMs(delayMs) }
    fun setStreamingEnabled(enabled: Boolean) = viewModelScope.launch { container.settingsRepository.setStreamingEnabled(enabled) }
    fun setAutoScrollEnabled(enabled: Boolean) = viewModelScope.launch { container.settingsRepository.setAutoScrollEnabled(enabled) }
    fun setSaveDiagnosticLogs(enabled: Boolean) = viewModelScope.launch { container.settingsRepository.setSaveDiagnosticLogs(enabled) }
    fun setReleaseRepoSlug(slug: String) = viewModelScope.launch { container.settingsRepository.setReleaseRepoSlug(slug) }

    fun isKeystoreBacked(): Boolean = container.profileRepository.isKeystoreBacked()

    fun wipeAllCredentials() {
        viewModelScope.launch {
            container.profileRepository.wipeAllCredentials()
            container.diagnosticLogRepository.log(
                DiagnosticLevel.WARN,
                "Security",
                "User wiped all optional encrypted API keys from local credential vault."
            )
        }
    }

    fun clearDiagnosticLogs() {
        viewModelScope.launch { container.diagnosticLogRepository.clear() }
    }

    suspend fun exportBackupJson(singleConversationId: String? = null): String =
        container.backupManager.exportToJson(singleConversationId)

    suspend fun importBackupJson(rawJson: String): Result<Int> {
        val res = container.backupManager.importFromJson(rawJson)
        res.onSuccess { count ->
            container.diagnosticLogRepository.log(DiagnosticLevel.INFO, "Backup", "Imported $count conversation(s) from JSON backup.")
        }.onFailure { err ->
            container.diagnosticLogRepository.log(DiagnosticLevel.ERROR, "Backup", "Import failed: ${err.message}")
        }
        return res
    }

    class Factory(
        private val container: AppContainer,
        private val userId: String? = null,
        private val userEmail: String? = null,
        private val userDisplayName: String? = null,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ClaudeSwitchViewModel(
                container = container,
                signedInUserId = userId,
                signedInEmail = userEmail,
                signedInDisplayName = userDisplayName,
            ) as T
        }
    }
}
