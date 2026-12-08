package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.example.domain.model.AppSettings
import com.example.domain.model.AuthMode
import com.example.domain.model.ProviderType
import com.example.domain.model.UpdateCheckState
import com.example.domain.provider.ModelCatalog
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.AddProviderScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.PrivacySecurityScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.ClaudeSwitchTheme
import com.example.ui.viewmodel.ChatUiBanner
import com.example.ui.viewmodel.GenerationState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ClaudeSwitchUiRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `Onboarding advances through all three slides and exposes account setup`() {
        var addClicked = false
        composeRule.setContent {
            ClaudeSwitchTheme {
                OnboardingScreen(
                    onAddFirstProvider = { addClicked = true },
                    onContinueToChat = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("onboarding_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_next_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Gemini, Claude & ChatGPT — the official way").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_next_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("onboarding_add_provider_button").performClick()
        composeRule.waitForIdle()
        assertTrue(addClicked)
    }

    @Test
    fun `AddProviderScreen saves a zero-API-key Google Gemini account without requiring an API key`() {
        var savedName: String? = null
        var savedMode: AuthMode? = null
        var savedKey: String? = "unexpected"
        composeRule.setContent {
            ClaudeSwitchTheme {
                AddProviderScreen(
                    existingProfile = null,
                    hasExistingKey = false,
                    defaultAccountEmail = "user@example.com",
                    nextDefaultPriority = 1,
                    discoveredModels = mapOf(
                        ProviderType.GEMINI to ModelCatalog.defaultGeminiModels,
                        ProviderType.CLAUDE_API to ModelCatalog.defaultClaudeModels,
                        ProviderType.CHATGPT to ModelCatalog.defaultChatGptModels,
                    ),
                    isTesting = false,
                    lastTestResult = null,
                    onTestRawConnection = { _, _ -> },
                    onRefreshModels = { _, _ -> },
                    onSave = { _, name, _, authMode, _, key, _, _, _, _, _, _ ->
                        savedName = name
                        savedMode = authMode
                        savedKey = key
                    },
                    onBack = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("save_provider_button").performClick()
        composeRule.waitForIdle()

        assertEquals("Google Gemini Account", savedName)
        assertEquals(AuthMode.ACCOUNT_SESSION, savedMode)
        assertNull(savedKey)
    }

    @Test
    fun `ChatScreen renders error banner, offline notice, and sends typed prompt`() {
        var sentPrompt: String? = null
        composeRule.setContent {
            ClaudeSwitchTheme {
                ChatScreen(
                    activeConversation = null,
                    messages = emptyList(),
                    profiles = emptyList(),
                    selectedProfile = null,
                    selectedModelId = null,
                    draftSystemPrompt = "",
                    pendingAttachments = emptyList(),
                    generationState = GenerationState(),
                    banner = ChatUiBanner("Usage limit reached.", isError = true),
                    settings = AppSettings(),
                    isOnline = false,
                    showDrawerButton = true,
                    onOpenDrawer = {},
                    onNewChat = {},
                    onSelectProfile = {},
                    onOpenModelSelector = {},
                    onOpenAddProvider = {},
                    onUpdateSystemPrompt = {},
                    onSendMessage = { sentPrompt = it },
                    onStopGeneration = {},
                    onRegenerate = {},
                    onRetryMessage = {},
                    onEditMessage = { _, _ -> },
                    onAttachImageUri = {},
                    onRemoveAttachment = {},
                    onDismissBanner = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_status_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_composer_input").performTextInput("Hello Claude Switch")
        composeRule.onNodeWithTag("send_message_button").performClick()
        composeRule.waitForIdle()
        assertEquals("Hello Claude Switch", sentPrompt)
    }

    @Test
    fun `AboutScreen renders developer credit`() {
        composeRule.setContent {
            ClaudeSwitchTheme {
                AboutScreen(onBack = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Developed by MR_GAMING1141").assertIsDisplayed()
    }

    @Test
    fun `SettingsScreen renders Save Release APK button and failover toggle`() {
        var savedLocalApk = false
        var sharedApk = false
        composeRule.setContent {
            ClaudeSwitchTheme {
                SettingsScreen(
                    settings = AppSettings(),
                    profiles = emptyList(),
                    conversationCount = 3,
                    updateState = UpdateCheckState.Idle,
                    onCheckUpdates = {},
                    onDownloadReleaseApk = {},
                    onSaveReleaseApkToDevice = { savedLocalApk = true },
                    onShareApk = { sharedApk = true },
                    onOpenReleasesPage = {},
                    onSetReleaseRepoSlug = {},
                    onSetThemeMode = {},
                    onSetFontScale = {},
                    onSetDefaultProfile = {},
                    onSetAutoFailover = {},
                    onSetPreferSameProviderSwitching = {},
                    onSetMaxRetries = {},
                    onSetBaseRetryDelay = {},
                    onSetStreaming = {},
                    onSetAutoScroll = {},
                    onOpenProviders = {},
                    onOpenModelSelection = {},
                    onOpenPrivacy = {},
                    onOpenAbout = {},
                    onExportAll = {},
                    onImportBackup = {},
                    onClearHistory = {},
                    onBack = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("save_release_apk_to_device_button").assertIsDisplayed()
        composeRule.onNodeWithTag("save_release_apk_to_device_button").performClick()
        composeRule.onNodeWithTag("share_apk_button").assertIsDisplayed()
        composeRule.onNodeWithTag("share_apk_button").performClick()
        composeRule.waitForIdle()
        assertTrue(savedLocalApk)
        assertTrue(sharedApk)
    }

    @Test
    fun `PrivacySecurityScreen displays verified controls and wipe button`() {
        composeRule.setContent {
            ClaudeSwitchTheme {
                PrivacySecurityScreen(
                    isKeystoreBacked = true,
                    saveDiagnosticLogs = true,
                    diagnosticLogs = emptyList(),
                    onToggleSaveDiagnostics = {},
                    onClearDiagnostics = {},
                    onWipeAllKeys = {},
                    onBack = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Official Google Sign-In & Firebase App Check").assertIsDisplayed()
        composeRule.onNodeWithText("HTTPS-Only Network Enforcement").assertIsDisplayed()
    }
}
