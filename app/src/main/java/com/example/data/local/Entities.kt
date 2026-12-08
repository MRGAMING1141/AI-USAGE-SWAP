package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "conversations",
    indices = [Index(value = ["updatedAt"])]
)
data class ConversationEntity(
    @PrimaryKey val id: String,
    val title: String,
    val systemPrompt: String,
    val selectedProfileId: String?,
    val selectedModelId: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val lastMessagePreview: String,
    val messageCount: Int,
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["conversationId", "timestamp"]),
        Index(value = ["conversationId"])
    ]
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val role: String,
    val content: String,
    val timestamp: Long,
    val attachmentsJson: String,
    val providerProfileId: String?,
    val providerType: String?,
    val providerDisplayName: String?,
    val modelId: String?,
    val status: String,
    val errorMessage: String?,
    val inputTokens: Int,
    val outputTokens: Int,
    val switchedFromProviderName: String?,
    val requestId: String?,
)

@Entity(
    tableName = "provider_profiles",
    indices = [Index(value = ["priority"])]
)
data class ProviderProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val providerType: String,
    val authMode: String = "ACCOUNT_SESSION",
    val accountEmail: String? = null,
    val selectedModelId: String,
    val priority: Int,
    val isEnabled: Boolean,
    val temperature: Float,
    val topP: Float,
    val maxOutputTokens: Int,
    val connectionStatus: String,
    val lastSuccessAt: Long?,
    val lastErrorMessage: String?,
    val lastErrorCode: String?,
    val cooldownUntilMs: Long,
    val totalRequests: Int,
    val totalInputTokens: Long,
    val totalOutputTokens: Long,
    val rateLimitRemainingRequests: Int?,
    val rateLimitRemainingTokens: Int?,
    val rateLimitResetAt: String?,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "diagnostic_logs",
    indices = [Index(value = ["timestamp"])]
)
data class DiagnosticLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestamp: Long,
    val level: String,
    val category: String,
    val message: String,
)
