package com.example.data.local

import com.example.domain.model.AttachmentMeta
import com.example.domain.model.AuthMode
import com.example.domain.model.ChatMessage
import com.example.domain.model.ConnectionStatus
import com.example.domain.model.Conversation
import com.example.domain.model.DiagnosticEntry
import com.example.domain.model.DiagnosticLevel
import com.example.domain.model.MessageRole
import com.example.domain.model.MessageStatus
import com.example.domain.model.ProviderProfile
import com.example.domain.model.ProviderType
import com.example.security.CredentialVault
import com.example.security.SecretRedactor
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

object LocalJson {
    val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val attachmentListType = Types.newParameterizedType(List::class.java, AttachmentMeta::class.java)
    val attachmentListAdapter = moshi.adapter<List<AttachmentMeta>>(attachmentListType)
}

fun ConversationEntity.toDomain(): Conversation = Conversation(
    id = id,
    title = title,
    systemPrompt = systemPrompt,
    selectedProfileId = selectedProfileId,
    selectedModelId = selectedModelId,
    createdAt = createdAt,
    updatedAt = updatedAt,
    lastMessagePreview = lastMessagePreview,
    messageCount = messageCount,
)

fun Conversation.toEntity(): ConversationEntity = ConversationEntity(
    id = id,
    title = title,
    systemPrompt = systemPrompt,
    selectedProfileId = selectedProfileId,
    selectedModelId = selectedModelId,
    createdAt = createdAt,
    updatedAt = updatedAt,
    lastMessagePreview = lastMessagePreview,
    messageCount = messageCount,
)

fun MessageEntity.toDomain(): ChatMessage {
    val parsedAttachments = runCatching {
        if (attachmentsJson.isBlank() || attachmentsJson == "[]") emptyList()
        else LocalJson.attachmentListAdapter.fromJson(attachmentsJson).orEmpty()
    }.getOrDefault(emptyList())

    return ChatMessage(
        id = id,
        conversationId = conversationId,
        role = runCatching { MessageRole.valueOf(role) }.getOrDefault(MessageRole.USER),
        content = content,
        timestamp = timestamp,
        attachments = parsedAttachments,
        providerProfileId = providerProfileId,
        providerType = providerType?.let { runCatching { ProviderType.valueOf(it) }.getOrNull() },
        providerDisplayName = providerDisplayName,
        modelId = modelId,
        status = runCatching { MessageStatus.valueOf(status) }.getOrDefault(MessageStatus.COMPLETE),
        errorMessage = errorMessage,
        inputTokens = inputTokens,
        outputTokens = outputTokens,
        switchedFromProviderName = switchedFromProviderName,
        requestId = requestId,
    )
}

fun ChatMessage.toEntity(): MessageEntity {
    val json = if (attachments.isEmpty()) "[]" else {
        runCatching { LocalJson.attachmentListAdapter.toJson(attachments) }.getOrDefault("[]")
    }
    return MessageEntity(
        id = id,
        conversationId = conversationId,
        role = role.name,
        content = content,
        timestamp = timestamp,
        attachmentsJson = json,
        providerProfileId = providerProfileId,
        providerType = providerType?.name,
        providerDisplayName = providerDisplayName,
        modelId = modelId,
        status = status.name,
        errorMessage = errorMessage,
        inputTokens = inputTokens,
        outputTokens = outputTokens,
        switchedFromProviderName = switchedFromProviderName,
        requestId = requestId,
    )
}

fun ProviderProfileEntity.toDomain(): ProviderProfile {
    val type = runCatching { ProviderType.valueOf(providerType) }.getOrDefault(ProviderType.GEMINI)
    val defaultMode = if (type == ProviderType.GEMINI) AuthMode.ACCOUNT_SESSION else AuthMode.WEB_ACCOUNT_PORTAL
    return ProviderProfile(
        id = id,
        name = name,
        providerType = type,
        authMode = runCatching { AuthMode.valueOf(authMode) }.getOrDefault(defaultMode),
        accountEmail = accountEmail,
        selectedModelId = selectedModelId,
        priority = priority,
        isEnabled = isEnabled,
        temperature = temperature,
        topP = topP,
        maxOutputTokens = maxOutputTokens,
        connectionStatus = runCatching { ConnectionStatus.valueOf(connectionStatus) }
            .getOrDefault(ConnectionStatus.UNTESTED),
        lastSuccessAt = lastSuccessAt,
        lastErrorMessage = lastErrorMessage,
        lastErrorCode = lastErrorCode,
        cooldownUntilMs = cooldownUntilMs,
        totalRequests = totalRequests,
        totalInputTokens = totalInputTokens,
        totalOutputTokens = totalOutputTokens,
        rateLimitRemainingRequests = rateLimitRemainingRequests,
        rateLimitRemainingTokens = rateLimitRemainingTokens,
        rateLimitResetAt = rateLimitResetAt,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )
}

fun ProviderProfile.toEntity(): ProviderProfileEntity = ProviderProfileEntity(
    id = id,
    name = name,
    providerType = providerType.name,
    authMode = authMode.name,
    accountEmail = accountEmail,
    selectedModelId = selectedModelId,
    priority = priority,
    isEnabled = isEnabled,
    temperature = temperature,
    topP = topP,
    maxOutputTokens = maxOutputTokens,
    connectionStatus = connectionStatus.name,
    lastSuccessAt = lastSuccessAt,
    lastErrorMessage = lastErrorMessage?.let { SecretRedactor.redact(it) },
    lastErrorCode = lastErrorCode,
    cooldownUntilMs = cooldownUntilMs,
    totalRequests = totalRequests,
    totalInputTokens = totalInputTokens,
    totalOutputTokens = totalOutputTokens,
    rateLimitRemainingRequests = rateLimitRemainingRequests,
    rateLimitRemainingTokens = rateLimitRemainingTokens,
    rateLimitResetAt = rateLimitResetAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

class ConversationRepository(
    private val conversationDao: ConversationDao,
    private val messageDao: MessageDao,
) {
    fun observeConversations(): Flow<List<Conversation>> =
        conversationDao.observeAll().map { list -> list.map { it.toDomain() } }

    fun searchConversations(rawQuery: String): Flow<List<Conversation>> {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return observeConversations()
        val escaped = trimmed
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
        return conversationDao.searchConversations(escaped).map { list -> list.map { it.toDomain() } }
    }

    fun observeConversation(conversationId: String): Flow<Conversation?> =
        conversationDao.observeById(conversationId).map { it?.toDomain() }

    fun observeMessages(conversationId: String): Flow<List<ChatMessage>> =
        messageDao.observeForConversation(conversationId).map { list -> list.map { it.toDomain() } }

    suspend fun getConversation(conversationId: String): Conversation? =
        conversationDao.getById(conversationId)?.toDomain()

    suspend fun getMessages(conversationId: String): List<ChatMessage> =
        messageDao.getForConversation(conversationId).map { it.toDomain() }

    suspend fun upsertConversation(conversation: Conversation) {
        conversationDao.upsert(conversation.toEntity())
    }

    suspend fun renameConversation(id: String, newTitle: String) {
        val clean = newTitle.trim().take(120)
        if (clean.isEmpty()) return
        conversationDao.rename(id, clean, System.currentTimeMillis())
    }

    suspend fun updateSystemPrompt(id: String, systemPrompt: String) {
        conversationDao.updateSystemPrompt(id, systemPrompt.trim().take(8000), System.currentTimeMillis())
    }

    suspend fun updateConversationSelection(id: String, profileId: String?, modelId: String?) {
        conversationDao.updateSelection(id, profileId, modelId, System.currentTimeMillis())
    }

    suspend fun deleteConversation(id: String) {
        conversationDao.deleteById(id)
    }

    suspend fun clearAllConversations() {
        conversationDao.deleteAll()
    }

    suspend fun saveMessage(message: ChatMessage) {
        messageDao.upsert(message.toEntity())
        refreshConversationSummary(message.conversationId)
    }

    suspend fun updateMessageGeneration(
        messageId: String,
        conversationId: String,
        content: String,
        status: MessageStatus,
        errorMessage: String? = null,
        inputTokens: Int = 0,
        outputTokens: Int = 0,
        profileId: String? = null,
        providerType: ProviderType? = null,
        providerName: String? = null,
        modelId: String? = null,
        switchedFrom: String? = null,
    ) {
        messageDao.updateGenerationState(
            id = messageId,
            content = content,
            status = status.name,
            errorMessage = errorMessage?.let { SecretRedactor.redact(it) },
            inputTokens = inputTokens,
            outputTokens = outputTokens,
            profileId = profileId,
            providerType = providerType?.name,
            providerName = providerName,
            modelId = modelId,
            switchedFrom = switchedFrom,
        )
        if (status != MessageStatus.STREAMING) {
            refreshConversationSummary(conversationId)
        }
    }

    suspend fun editMessageContent(messageId: String, conversationId: String, newContent: String) {
        messageDao.updateContent(messageId, newContent)
        refreshConversationSummary(conversationId)
    }

    suspend fun deleteMessage(messageId: String, conversationId: String) {
        messageDao.deleteById(messageId)
        refreshConversationSummary(conversationId)
    }

    suspend fun deleteMessagesAfter(conversationId: String, afterTimestamp: Long) {
        messageDao.deleteAfterTimestamp(conversationId, afterTimestamp)
        refreshConversationSummary(conversationId)
    }

    private suspend fun refreshConversationSummary(conversationId: String) {
        val conv = conversationDao.getById(conversationId) ?: return
        val msgs = messageDao.getForConversation(conversationId)
        val preview = msgs.lastOrNull { it.content.isNotBlank() }?.content
            ?.replace('\n', ' ')
            ?.trim()
            ?.take(120)
            .orEmpty()
        conversationDao.upsert(
            conv.copy(
                updatedAt = System.currentTimeMillis(),
                lastMessagePreview = preview,
                messageCount = msgs.size,
            )
        )
    }
}

class ProfileRepository(
    private val profileDao: ProviderProfileDao,
    private val credentialVault: CredentialVault,
) {
    fun observeProfiles(): Flow<List<ProviderProfile>> =
        profileDao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun getProfilesSnapshot(): List<ProviderProfile> =
        profileDao.getAllSnapshot().map { it.toDomain() }

    suspend fun getProfile(id: String): ProviderProfile? =
        profileDao.getById(id)?.toDomain()

    suspend fun saveProfile(profile: ProviderProfile, newApiKey: String? = null) {
        profileDao.upsert(profile.copy(updatedAt = System.currentTimeMillis()).toEntity())
        if (!newApiKey.isNullOrBlank()) {
            credentialVault.saveApiKey(profile.id, newApiKey.trim())
        }
    }

    fun getApiKey(profileId: String): String? = credentialVault.getApiKey(profileId)

    fun hasApiKey(profileId: String): Boolean = credentialVault.hasApiKey(profileId)

    fun isKeystoreBacked(): Boolean = credentialVault.isKeystoreBacked()

    suspend fun deleteProfile(profileId: String) {
        // Always remove encrypted credentials immediately when a profile is deleted
        credentialVault.deleteApiKey(profileId)
        profileDao.deleteById(profileId)
    }

    suspend fun reorderPriorities(orderedIds: List<String>) {
        val current = profileDao.getAllSnapshot().associateBy { it.id }
        val now = System.currentTimeMillis()
        val updated = orderedIds.mapIndexedNotNull { index, id ->
            current[id]?.copy(priority = index + 1, updatedAt = now)
        }
        if (updated.isNotEmpty()) {
            profileDao.updateAll(updated)
        }
    }

    suspend fun wipeAllCredentials() {
        credentialVault.clearAll()
        val profiles = profileDao.getAllSnapshot()
        val now = System.currentTimeMillis()
        profileDao.updateAll(
            profiles.map {
                it.copy(
                    connectionStatus = ConnectionStatus.UNTESTED.name,
                    lastErrorMessage = "Credentials cleared by user.",
                    updatedAt = now,
                )
            }
        )
    }
}

class DiagnosticLogRepository(
    private val dao: DiagnosticLogDao,
    private val settingsRepository: AppSettingsRepository? = null,
) {
    fun observeLogs(): Flow<List<DiagnosticEntry>> = dao.observeRecent().map { list ->
        list.map {
            DiagnosticEntry(
                id = it.id,
                timestamp = it.timestamp,
                level = runCatching { DiagnosticLevel.valueOf(it.level) }.getOrDefault(DiagnosticLevel.INFO),
                category = it.category,
                message = it.message,
            )
        }
    }

    suspend fun log(level: DiagnosticLevel, category: String, rawMessage: String) {
        val enabled = settingsRepository?.getSnapshot()?.saveDiagnosticLogs ?: true
        if (!enabled) return
        val safeMessage = SecretRedactor.redact(rawMessage).take(600)
        dao.insert(
            DiagnosticLogEntity(
                timestamp = System.currentTimeMillis(),
                level = level.name,
                category = category.take(40),
                message = safeMessage,
            )
        )
        dao.pruneOld()
    }

    suspend fun clear() {
        dao.clearAll()
    }
}

@JsonClass(generateAdapter = false)
data class ExportPayload(
    val schemaVersion: Int = 1,
    val exportedAt: Long = System.currentTimeMillis(),
    val app: String = "Claude Switch",
    val note: String = "API keys and credentials are never exported for security.",
    val conversations: List<ExportConversation>,
    val messages: List<ExportMessage>,
    val profileMetadata: List<ExportProfileMetadata>,
)

@JsonClass(generateAdapter = false)
data class ExportConversation(
    val id: String,
    val title: String,
    val systemPrompt: String,
    val selectedModelId: String?,
    val createdAt: Long,
    val updatedAt: Long,
)

@JsonClass(generateAdapter = false)
data class ExportMessage(
    val id: String,
    val conversationId: String,
    val role: String,
    val content: String,
    val timestamp: Long,
    val providerType: String?,
    val providerDisplayName: String?,
    val modelId: String?,
    val inputTokens: Int,
    val outputTokens: Int,
)

@JsonClass(generateAdapter = false)
data class ExportProfileMetadata(
    val id: String,
    val name: String,
    val providerType: String,
    val authMode: String = AuthMode.ACCOUNT_SESSION.name,
    val accountEmail: String? = null,
    val selectedModelId: String,
    val priority: Int,
    val isEnabled: Boolean,
    val temperature: Float,
    val topP: Float,
    val maxOutputTokens: Int,
)

class BackupManager(
    private val conversationDao: ConversationDao,
    private val messageDao: MessageDao,
    private val profileDao: ProviderProfileDao,
) {
    private val adapter = LocalJson.moshi.adapter(ExportPayload::class.java).indent("  ")

    suspend fun exportToJson(singleConversationId: String? = null): String {
        val conversations = if (singleConversationId != null) {
            listOfNotNull(conversationDao.getById(singleConversationId))
        } else {
            conversationDao.getAllSnapshot()
        }
        val convIds = conversations.map { it.id }.toSet()
        val messages = messageDao.getAllSnapshot().filter { it.conversationId in convIds }
        val profiles = if (singleConversationId != null) emptyList() else profileDao.getAllSnapshot()

        val payload = ExportPayload(
            conversations = conversations.map {
                ExportConversation(
                    id = it.id,
                    title = it.title,
                    systemPrompt = it.systemPrompt,
                    selectedModelId = it.selectedModelId,
                    createdAt = it.createdAt,
                    updatedAt = it.updatedAt,
                )
            },
            messages = messages.map {
                ExportMessage(
                    id = it.id,
                    conversationId = it.conversationId,
                    role = it.role,
                    content = it.content,
                    timestamp = it.timestamp,
                    providerType = it.providerType,
                    providerDisplayName = it.providerDisplayName,
                    modelId = it.modelId,
                    inputTokens = it.inputTokens,
                    outputTokens = it.outputTokens,
                )
            },
            // Explicitly NEVER includes API keys, secrets, or encrypted vault entries
            profileMetadata = profiles.map {
                ExportProfileMetadata(
                    id = it.id,
                    name = it.name,
                    providerType = it.providerType,
                    authMode = it.authMode,
                    accountEmail = it.accountEmail,
                    selectedModelId = it.selectedModelId,
                    priority = it.priority,
                    isEnabled = it.isEnabled,
                    temperature = it.temperature,
                    topP = it.topP,
                    maxOutputTokens = it.maxOutputTokens,
                )
            },
        )
        return adapter.toJson(payload)
    }

    suspend fun importFromJson(rawJson: String): Result<Int> {
        return runCatching {
            if (rawJson.length > 15_000_000) {
                error("Backup file is too large to import safely.")
            }
            val parsed = adapter.fromJson(rawJson) ?: error("Invalid Claude Switch backup file.")
            require(parsed.schemaVersion == 1) { "Unsupported backup schema version: ${parsed.schemaVersion}" }

            val messagesByConv = parsed.messages.groupBy { it.conversationId }
            parsed.conversations.forEach { conv ->
                val convMsgs = messagesByConv[conv.id].orEmpty().sortedBy { it.timestamp }
                val preview = convMsgs.lastOrNull()?.content?.replace('\n', ' ')?.take(120).orEmpty()
                conversationDao.upsert(
                    ConversationEntity(
                        id = conv.id,
                        title = conv.title.take(120).ifBlank { "Imported Chat" },
                        systemPrompt = conv.systemPrompt.take(8000),
                        selectedProfileId = null,
                        selectedModelId = conv.selectedModelId,
                        createdAt = conv.createdAt,
                        updatedAt = conv.updatedAt,
                        lastMessagePreview = preview,
                        messageCount = convMsgs.size,
                    )
                )
                messageDao.upsertAll(
                    convMsgs.map { msg ->
                        MessageEntity(
                            id = msg.id,
                            conversationId = conv.id,
                            role = runCatching { MessageRole.valueOf(msg.role).name }
                                .getOrDefault(MessageRole.USER.name),
                            content = msg.content,
                            timestamp = msg.timestamp,
                            attachmentsJson = "[]",
                            providerProfileId = null,
                            providerType = msg.providerType,
                            providerDisplayName = msg.providerDisplayName,
                            modelId = msg.modelId,
                            status = MessageStatus.COMPLETE.name,
                            errorMessage = null,
                            inputTokens = msg.inputTokens,
                            outputTokens = msg.outputTokens,
                            switchedFromProviderName = null,
                            requestId = null,
                        )
                    }
                )
            }
            parsed.conversations.size
        }
    }
}
