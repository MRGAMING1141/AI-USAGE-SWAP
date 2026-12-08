package com.example.domain.model

enum class AuthMode(val label: String, val badge: String) {
    ACCOUNT_SESSION("Google Account (No API Key)", "Account"),
    WEB_ACCOUNT_PORTAL("Official Account Session", "Web Account"),
    API_KEY_OPTIONAL("Optional API Key", "API Key"),
}

enum class ProviderType(
    val displayName: String,
    val shortName: String,
    val baseUrl: String,
    val webPortalUrl: String,
    val keyPrefixHint: String,
    val consoleUrl: String,
    val supportsFreeTier: Boolean,
    val supportsBuiltInAccountMode: Boolean,
) {
    GEMINI(
        displayName = "Google Gemini",
        shortName = "Gemini",
        baseUrl = "https://generativelanguage.googleapis.com/v1beta",
        webPortalUrl = "https://gemini.google.com",
        keyPrefixHint = "AIza...",
        consoleUrl = "https://aistudio.google.com/apikey",
        supportsFreeTier = true,
        supportsBuiltInAccountMode = true,
    ),
    CLAUDE_API(
        displayName = "Claude",
        shortName = "Claude",
        baseUrl = "https://api.anthropic.com/v1",
        webPortalUrl = "https://claude.ai",
        keyPrefixHint = "sk-ant-...",
        consoleUrl = "https://console.anthropic.com/settings/keys",
        supportsFreeTier = false,
        supportsBuiltInAccountMode = false,
    ),
    CHATGPT(
        displayName = "ChatGPT",
        shortName = "ChatGPT",
        baseUrl = "https://api.openai.com/v1",
        webPortalUrl = "https://chatgpt.com",
        keyPrefixHint = "sk-...",
        consoleUrl = "https://platform.openai.com/api-keys",
        supportsFreeTier = false,
        supportsBuiltInAccountMode = false,
    ),
}

enum class ConnectionStatus(val label: String) {
    UNTESTED("Untested"),
    CONNECTED("Ready"),
    DEGRADED("Degraded"),
    COOLDOWN("Limit Reached"),
    ERROR("Error"),
}

enum class MessageRole(val wireName: String) {
    USER("user"),
    ASSISTANT("assistant"),
    SYSTEM("system"),
}

enum class MessageStatus {
    SENDING,
    STREAMING,
    COMPLETE,
    STOPPED,
    ERROR,
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

enum class FontSizeScale(val label: String, val multiplier: Float) {
    COMPACT("Compact", 0.90f),
    STANDARD("Standard", 1.00f),
    LARGE("Large", 1.12f),
    EXTRA_LARGE("Extra Large", 1.24f),
}

enum class DiagnosticLevel(val label: String) {
    INFO("INFO"),
    WARN("WARN"),
    ERROR("ERROR"),
}

data class AttachmentMeta(
    val uri: String,
    val mimeType: String,
    val displayName: String,
    val sizeBytes: Long = 0L,
)

data class AIModelInfo(
    val id: String,
    val displayName: String,
    val providerType: ProviderType,
    val contextWindowTokens: Int,
    val maxOutputTokens: Int,
    val supportsVision: Boolean,
    val supportsStreaming: Boolean,
    val supportsSystemPrompt: Boolean,
    val isFreeTierEligible: Boolean,
    val description: String,
)

data class ProviderProfile(
    val id: String,
    val name: String,
    val providerType: ProviderType,
    val authMode: AuthMode = if (providerType == ProviderType.GEMINI) AuthMode.ACCOUNT_SESSION else AuthMode.WEB_ACCOUNT_PORTAL,
    val accountEmail: String? = null,
    val selectedModelId: String,
    val priority: Int,
    val isEnabled: Boolean = true,
    val temperature: Float = 0.7f,
    val topP: Float = 0.95f,
    val maxOutputTokens: Int = 4096,
    val connectionStatus: ConnectionStatus = if (authMode == AuthMode.ACCOUNT_SESSION) ConnectionStatus.CONNECTED else ConnectionStatus.UNTESTED,
    val lastSuccessAt: Long? = null,
    val lastErrorMessage: String? = null,
    val lastErrorCode: String? = null,
    val cooldownUntilMs: Long = 0L,
    val totalRequests: Int = 0,
    val totalInputTokens: Long = 0L,
    val totalOutputTokens: Long = 0L,
    val rateLimitRemainingRequests: Int? = null,
    val rateLimitRemainingTokens: Int? = null,
    val rateLimitResetAt: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

data class Conversation(
    val id: String,
    val title: String,
    val systemPrompt: String = "",
    val selectedProfileId: String? = null,
    val selectedModelId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastMessagePreview: String = "",
    val messageCount: Int = 0,
)

data class ChatMessage(
    val id: String,
    val conversationId: String,
    val role: MessageRole,
    val content: String,
    val timestamp: Long = System.currentTimeMillis(),
    val attachments: List<AttachmentMeta> = emptyList(),
    val providerProfileId: String? = null,
    val providerType: ProviderType? = null,
    val providerDisplayName: String? = null,
    val modelId: String? = null,
    val status: MessageStatus = MessageStatus.COMPLETE,
    val errorMessage: String? = null,
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
    val switchedFromProviderName: String? = null,
    val requestId: String? = null,
)

data class DiagnosticEntry(
    val id: Long = 0L,
    val timestamp: Long = System.currentTimeMillis(),
    val level: DiagnosticLevel,
    val category: String,
    val message: String,
)

data class AppSettings(
    val hasCompletedOnboarding: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val fontSizeScale: FontSizeScale = FontSizeScale.STANDARD,
    val defaultProfileId: String? = null,
    val autoFailoverEnabled: Boolean = true,
    val preferSameProviderSwitching: Boolean = true,
    val maxRetries: Int = 2,
    val baseRetryDelayMs: Long = 1200L,
    val streamingEnabled: Boolean = true,
    val autoScrollEnabled: Boolean = true,
    val saveDiagnosticLogs: Boolean = true,
    val releaseRepoSlug: String = "",
)

data class UsageInfo(
    val profileId: String,
    val providerType: ProviderType,
    val localRequests: Int,
    val localInputTokens: Long,
    val localOutputTokens: Long,
    val officialRemainingRequests: Int? = null,
    val officialRemainingTokens: Int? = null,
    val officialResetTime: String? = null,
    val officialQuotaNote: String,
)

data class ConnectionTestResult(
    val isSuccess: Boolean,
    val latencyMs: Long,
    val discoveredModelCount: Int = 0,
    val message: String,
    val error: AIError? = null,
)

data class ReleaseInfo(
    val versionName: String,
    val tagName: String,
    val releaseNotes: String,
    val publishedAt: String,
    val apkDownloadUrl: String?,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val htmlReleaseUrl: String,
)

sealed class UpdateCheckState {
    data object Idle : UpdateCheckState()
    data object Checking : UpdateCheckState()
    data class UpToDate(
        val currentVersion: String,
        val latestVersion: String,
        val htmlReleaseUrl: String,
    ) : UpdateCheckState()
    data class UpdateAvailable(
        val currentVersion: String,
        val release: ReleaseInfo,
    ) : UpdateCheckState()
    data class Downloading(
        val release: ReleaseInfo,
        val bytesDownloaded: Long,
        val totalBytes: Long,
    ) : UpdateCheckState() {
        val progress: Float
            get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    }
    data class Downloaded(
        val release: ReleaseInfo,
        val fileName: String,
    ) : UpdateCheckState()
    data class Error(val message: String) : UpdateCheckState()
}

sealed class AIError(
    val code: String,
    val userMessage: String,
    val isRetryable: Boolean,
    val isFailoverEligible: Boolean,
    val retryAfterSeconds: Long? = null,
) {
    class NoInternet : AIError(
        code = "NO_INTERNET",
        userMessage = "No internet connection. Your saved conversations remain readable offline.",
        isRetryable = false,
        isFailoverEligible = false,
    )

    class InvalidApiKey(detail: String? = null) : AIError(
        code = "INVALID_API_KEY",
        userMessage = detail ?: "Authentication failed. Check your account connection or optional API key in Accounts.",
        isRetryable = false,
        isFailoverEligible = false,
    )

    class ExpiredAuthorization : AIError(
        code = "EXPIRED_AUTH",
        userMessage = "Your account session or credentials have expired. Reconnect to continue.",
        isRetryable = false,
        isFailoverEligible = false,
    )

    class UnsupportedLogin(detail: String? = null) : AIError(
        code = "UNSUPPORTED_LOGIN",
        userMessage = detail ?: "This provider does not offer an official third-party native consumer OAuth API. Tap 'Open Official Account' to continue with your conversation context copied, or attach an optional API key.",
        isRetryable = false,
        isFailoverEligible = false,
    )

    class BillingRequired(detail: String? = null) : AIError(
        code = "BILLING_REQUIRED",
        userMessage = detail ?: "Provider requires active credits or plan access. Claude Switch never bypasses provider billing controls.",
        isRetryable = false,
        isFailoverEligible = false,
    )

    class RateLimited(retryAfterSec: Long? = null, detail: String? = null) : AIError(
        code = "RATE_LIMITED",
        userMessage = detail ?: if (retryAfterSec != null) {
            "Usage limit reached on this account. Retry permitted after ${retryAfterSec}s."
        } else {
            "Usage limit reached on this account."
        },
        isRetryable = true,
        isFailoverEligible = true,
        retryAfterSeconds = retryAfterSec,
    )

    class QuotaExhausted(detail: String? = null) : AIError(
        code = "QUOTA_EXHAUSTED",
        userMessage = detail ?: "Account quota reached. Claude Switch can switch to another connected account if configured, without merging quotas.",
        isRetryable = false,
        isFailoverEligible = true,
        retryAfterSeconds = 60L,
    )

    class ProviderUnavailable(statusCode: Int = 503, retryAfterSec: Long? = null) : AIError(
        code = "PROVIDER_UNAVAILABLE_$statusCode",
        userMessage = "Provider service is temporarily unavailable (HTTP $statusCode).",
        isRetryable = true,
        isFailoverEligible = true,
        retryAfterSeconds = retryAfterSec,
    )

    class UnsupportedModel(modelId: String) : AIError(
        code = "UNSUPPORTED_MODEL",
        userMessage = "Model '$modelId' is unavailable for this account.",
        isRetryable = false,
        isFailoverEligible = false,
    )

    class MalformedResponse(detail: String? = null) : AIError(
        code = "MALFORMED_RESPONSE",
        userMessage = detail ?: "The provider returned an unexpected response.",
        isRetryable = false,
        isFailoverEligible = false,
    )

    class ContextTooLong : AIError(
        code = "CONTEXT_TOO_LONG",
        userMessage = "This conversation exceeds the model's context window. Start a new chat or shorten earlier messages.",
        isRetryable = false,
        isFailoverEligible = false,
    )

    class RequestTimeout : AIError(
        code = "REQUEST_TIMEOUT",
        userMessage = "The provider took too long to respond and timed out.",
        isRetryable = true,
        isFailoverEligible = true,
    )

    class InvalidRequest(detail: String? = null) : AIError(
        code = "INVALID_REQUEST",
        userMessage = detail ?: "The provider rejected this request as invalid.",
        isRetryable = false,
        isFailoverEligible = false,
    )

    class Cancelled : AIError(
        code = "CANCELLED",
        userMessage = "Generation stopped.",
        isRetryable = false,
        isFailoverEligible = false,
    )
}
