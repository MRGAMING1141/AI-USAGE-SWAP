package com.example.di

import android.content.Context
import com.example.data.local.AppSettingsRepository
import com.example.data.local.BackupManager
import com.example.data.local.ClaudeSwitchDatabase
import com.example.data.local.ConversationRepository
import com.example.data.local.DiagnosticLogRepository
import com.example.data.local.ProfileRepository
import com.example.data.provider.AndroidNetworkMonitor
import com.example.data.provider.AttachmentResolver
import com.example.data.provider.ClaudeProvider
import com.example.data.provider.FirebaseAiGeminiProvider
import com.example.data.provider.GeminiProvider
import com.example.data.provider.NetworkMonitor
import com.example.data.provider.OpenAiChatGptProvider
import com.example.data.remote.CloudAccountRepository
import com.example.data.update.ApkUpdateManager
import com.example.domain.model.ProviderType
import com.example.domain.orchestrator.ProviderOrchestrator
import com.example.domain.provider.AIProvider
import com.example.security.AndroidKeystoreCredentialVault
import com.example.security.CredentialVault
import com.example.security.HttpsEnforcementInterceptor
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: ClaudeSwitchDatabase = ClaudeSwitchDatabase.getInstance(appContext)
    val credentialVault: CredentialVault = AndroidKeystoreCredentialVault(appContext)
    val settingsRepository: AppSettingsRepository = AppSettingsRepository(appContext)

    val conversationRepository: ConversationRepository = ConversationRepository(
        conversationDao = database.conversationDao(),
        messageDao = database.messageDao(),
    )

    val profileRepository: ProfileRepository = ProfileRepository(
        profileDao = database.providerProfileDao(),
        credentialVault = credentialVault,
    )

    val diagnosticLogRepository: DiagnosticLogRepository = DiagnosticLogRepository(
        dao = database.diagnosticLogDao(),
        settingsRepository = settingsRepository,
    )

    val backupManager: BackupManager = BackupManager(
        conversationDao = database.conversationDao(),
        messageDao = database.messageDao(),
        profileDao = database.providerProfileDao(),
    )

    val cloudAccountRepository: CloudAccountRepository by lazy {
        CloudAccountRepository(appContext)
    }

    val networkMonitor: NetworkMonitor = AndroidNetworkMonitor(appContext)
    val attachmentResolver: AttachmentResolver = AttachmentResolver(appContext)

    // Strictly HTTPS-only OkHttpClient with zero credential-logging interceptors
    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(HttpsEnforcementInterceptor())
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false) // Handled explicitly by ProviderOrchestrator
        .build()

    val apkUpdateManager: ApkUpdateManager = ApkUpdateManager(httpClient)

    private val geminiRestProvider: GeminiProvider = GeminiProvider(httpClient)
    val geminiProvider: AIProvider = FirebaseAiGeminiProvider(geminiRestProvider)
    val claudeProvider: AIProvider = ClaudeProvider(httpClient)
    val chatGptProvider: AIProvider = OpenAiChatGptProvider(httpClient)

    val providers: Map<ProviderType, AIProvider> = mapOf(
        ProviderType.GEMINI to geminiProvider,
        ProviderType.CLAUDE_API to claudeProvider,
        ProviderType.CHATGPT to chatGptProvider,
    )

    val orchestrator: ProviderOrchestrator = ProviderOrchestrator(
        providers = providers,
        apiKeyLookup = { profileId -> profileRepository.getApiKey(profileId) },
        networkMonitor = networkMonitor,
    )
}
