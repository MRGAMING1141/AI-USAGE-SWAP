package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.BuildConfig
import com.example.data.update.ApkUpdateManager
import com.example.domain.model.ProviderType
import com.example.domain.model.ReleaseInfo
import com.example.ui.components.SwitchEmblemCanvas
import com.example.ui.navigation.AppRoutes
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.AddProviderScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.ModelSelectionScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.PrivacySecurityScreen
import com.example.ui.screens.ProviderStatusScreen
import com.example.ui.screens.ProvidersScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.UsageScreen
import com.example.ui.theme.ClaudeSwitchTheme
import com.example.ui.viewmodel.ClaudeSwitchViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ClaudeSwitchApp(
    viewModel: ClaudeSwitchViewModel,
    startRoute: String = AppRoutes.SPLASH,
    onSwitchOrAddGoogleAccount: ((String?) -> Unit) -> Unit = {},
    onSignOut: () -> Unit = {},
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val conversations by viewModel.conversations.collectAsStateWithLifecycle()
    val activeConversation by viewModel.activeConversation.collectAsStateWithLifecycle()
    val activeMessages by viewModel.activeMessages.collectAsStateWithLifecycle()
    val draftSystemPrompt by viewModel.draftSystemPrompt.collectAsStateWithLifecycle()
    val pendingAttachments by viewModel.pendingAttachments.collectAsStateWithLifecycle()
    val generationState by viewModel.generationState.collectAsStateWithLifecycle()
    val banner by viewModel.banner.collectAsStateWithLifecycle()
    val discoveredModels by viewModel.discoveredModels.collectAsStateWithLifecycle()
    val testingIds by viewModel.testingProfileIds.collectAsStateWithLifecycle()
    val lastTestResult by viewModel.lastTestResult.collectAsStateWithLifecycle()
    val diagnosticLogs by viewModel.diagnosticLogs.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val selectedProfileIdOverride by viewModel.selectedProfileIdOverride.collectAsStateWithLifecycle()
    val selectedModelIdOverride by viewModel.selectedModelIdOverride.collectAsStateWithLifecycle()

    val selectedProfile = remember(profiles, selectedProfileIdOverride, activeConversation, settings.defaultProfileId) {
        viewModel.resolveCurrentProfile()
    }
    val effectiveModelId = selectedModelIdOverride ?: activeConversation?.selectedModelId ?: selectedProfile?.selectedModelId

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val navController = rememberNavController()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val navBackStack by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStack?.destination?.route

    var pendingExportConvId by remember { mutableStateOf<String?>(null) }
    var pendingReleaseDownload by remember { mutableStateOf<ReleaseInfo?>(null) }
    var isSharingApk by remember { mutableStateOf(false) }

    val exportDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val json = viewModel.exportBackupJson(pendingExportConvId)
                pendingExportConvId = null
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                        }
                    }.isSuccess
                }
                Toast.makeText(
                    context,
                    if (ok) "Backup exported (optional API keys excluded)." else "Export failed.",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    val importDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val raw = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    }.getOrNull()
                }
                if (raw == null) {
                    Toast.makeText(context, "Could not read backup file.", Toast.LENGTH_SHORT).show()
                } else {
                    val result = viewModel.importBackupJson(raw)
                    Toast.makeText(
                        context,
                        result.fold(
                            onSuccess = { "Imported $it conversation(s)." },
                            onFailure = { it.message ?: "Invalid backup JSON." },
                        ),
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }
    }

    val saveApkLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")
    ) { uri ->
        val release = pendingReleaseDownload
        pendingReleaseDownload = null
        if (uri != null && release != null) {
            viewModel.downloadReleaseApkToUri(context, release, uri)
        }
    }

    val saveLocalApkLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")
    ) { uri ->
        if (uri != null) {
            viewModel.saveInstalledApkToUri(context, uri)
        }
    }

    fun openExternalHttpsUrl(url: String) {
        if (!url.startsWith("https://", ignoreCase = true)) {
            Toast.makeText(context, "Only HTTPS links can be opened.", Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            Toast.makeText(context, "No browser available to open $url", Toast.LENGTH_SHORT).show()
        }
    }

    fun openOfficialPortalWithContext(providerType: ProviderType) {
        val summary = viewModel.buildPortalContextSummary()
        if (summary.isNotBlank()) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("Claude Switch Context", summary))
            Toast.makeText(
                context,
                "Conversation context copied! Opening official ${providerType.shortName}...",
                Toast.LENGTH_SHORT,
            ).show()
        }
        openExternalHttpsUrl(providerType.webPortalUrl)
    }

    fun navigateTopLevel(route: String) {
        scope.launch { drawerState.close() }
        if (currentRoute != route) {
            navController.navigate(route) {
                launchSingleTop = true
            }
        }
    }

    ClaudeSwitchTheme(
        themeMode = settings.themeMode,
        fontSizeScale = settings.fontSizeScale,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isExpandedScreen = maxWidth >= 840.dp
            val showNavigationChrome = currentRoute != AppRoutes.SPLASH && currentRoute != AppRoutes.ONBOARDING

            val contentHost: @Composable () -> Unit = {
                NavHost(
                    navController = navController,
                    startDestination = startRoute,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    composable(AppRoutes.SPLASH) {
                        SplashScreen(
                            hasCompletedOnboarding = settings.hasCompletedOnboarding,
                            onFinished = { completed ->
                                val target = if (completed) AppRoutes.CHAT else AppRoutes.ONBOARDING
                                navController.navigate(target) {
                                    popUpTo(AppRoutes.SPLASH) { inclusive = true }
                                }
                            },
                        )
                    }

                    composable(AppRoutes.ONBOARDING) {
                        OnboardingScreen(
                            onAddFirstProvider = {
                                viewModel.completeOnboarding()
                                navController.navigate(AppRoutes.CHAT) {
                                    popUpTo(AppRoutes.ONBOARDING) { inclusive = true }
                                }
                                navController.navigate(AppRoutes.ADD_PROVIDER)
                            },
                            onContinueToChat = {
                                viewModel.completeOnboarding()
                                navController.navigate(AppRoutes.CHAT) {
                                    popUpTo(AppRoutes.ONBOARDING) { inclusive = true }
                                }
                            },
                        )
                    }

                    composable(AppRoutes.CHAT) {
                        ChatScreen(
                            activeConversation = activeConversation,
                            messages = activeMessages,
                            profiles = profiles,
                            selectedProfile = selectedProfile,
                            selectedModelId = effectiveModelId,
                            draftSystemPrompt = draftSystemPrompt,
                            pendingAttachments = pendingAttachments,
                            generationState = generationState,
                            banner = banner,
                            settings = settings,
                            isOnline = isOnline,
                            showDrawerButton = !isExpandedScreen,
                            onOpenDrawer = { scope.launch { drawerState.open() } },
                            onNewChat = { viewModel.startNewConversation() },
                            onSelectProfile = { viewModel.selectActiveProfile(it) },
                            onOpenModelSelector = { navController.navigate(AppRoutes.MODEL_SELECTION) },
                            onOpenAddProvider = { navController.navigate(AppRoutes.ADD_PROVIDER) },
                            onUpdateSystemPrompt = { viewModel.updateSystemPrompt(it) },
                            onSendMessage = { viewModel.sendUserMessage(it) },
                            onStopGeneration = { viewModel.stopGeneration() },
                            onRegenerate = { viewModel.regenerateResponse(it) },
                            onRetryMessage = { viewModel.retryFailedMessage(it) },
                            onEditMessage = { msg, text -> viewModel.editUserMessageAndResend(msg, text) },
                            onAttachImageUri = { viewModel.addAttachmentUri(it) },
                            onRemoveAttachment = { viewModel.removePendingAttachment(it) },
                            onDismissBanner = { viewModel.dismissBanner() },
                            onOpenOfficialPortal = { openOfficialPortalWithContext(it) },
                        )
                    }

                    composable(AppRoutes.HISTORY) {
                        HistoryScreen(
                            conversations = conversations,
                            searchQuery = searchQuery,
                            onSearchQueryChange = { viewModel.setSearchQuery(it) },
                            onOpenConversation = { id ->
                                viewModel.openConversation(id)
                                navController.navigate(AppRoutes.CHAT) {
                                    popUpTo(AppRoutes.CHAT) { inclusive = false }
                                    launchSingleTop = true
                                }
                            },
                            onNewChat = {
                                viewModel.startNewConversation()
                                navController.navigate(AppRoutes.CHAT) { launchSingleTop = true }
                            },
                            onRenameConversation = { id, title -> viewModel.renameConversation(id, title) },
                            onDeleteConversation = { viewModel.deleteConversation(it) },
                            onExportConversation = { conv ->
                                pendingExportConvId = conv.id
                                exportDocumentLauncher.launch("claude-switch-${conv.id.take(8)}.json")
                            },
                            onBack = { navController.popBackStack() },
                        )
                    }

                    composable(AppRoutes.PROVIDERS) {
                        ProvidersScreen(
                            signedInEmail = viewModel.signedInEmail,
                            signedInDisplayName = viewModel.signedInDisplayName,
                            profiles = profiles,
                            testingIds = testingIds,
                            lastTestResult = lastTestResult,
                            hasStoredKey = { viewModel.hasStoredKey(it) },
                            onSwitchOrAddGoogleAccount = {
                                onSwitchOrAddGoogleAccount { feedback ->
                                    if (!feedback.isNullOrBlank()) {
                                        Toast.makeText(context, feedback, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            onSignOut = onSignOut,
                            onOpenOfficialPortal = { openOfficialPortalWithContext(it) },
                            onAddProvider = { navController.navigate(AppRoutes.ADD_PROVIDER) },
                            onEditProvider = { id -> navController.navigate(AppRoutes.editProvider(id)) },
                            onToggleEnabled = { p, en -> viewModel.toggleProfileEnabled(p, en) },
                            onMovePriority = { id, dir -> viewModel.moveProfilePriority(id, dir) },
                            onTestConnection = { viewModel.testProfileConnection(it) },
                            onDeleteProfile = { viewModel.deleteProfile(it) },
                            onBack = { navController.popBackStack() },
                        )
                    }

                    composable(AppRoutes.ADD_PROVIDER) {
                        val testKeyId = "preview_test"
                        AddProviderScreen(
                            existingProfile = null,
                            hasExistingKey = false,
                            defaultAccountEmail = viewModel.signedInEmail,
                            nextDefaultPriority = profiles.size + 1,
                            discoveredModels = discoveredModels,
                            isTesting = testKeyId in testingIds,
                            lastTestResult = lastTestResult?.takeIf { it.first == testKeyId }?.second,
                            onTestRawConnection = { p, rawKey -> viewModel.testProfileConnection(p, rawKey) },
                            onRefreshModels = { type, key -> viewModel.refreshModelsForProvider(type, null, key) },
                            onSave = { id, name, type, authMode, accountEmail, key, modelId, priority, enabled, temp, topP, maxTok ->
                                viewModel.saveProviderProfile(
                                    existingId = id,
                                    name = name,
                                    providerType = type,
                                    authMode = authMode,
                                    accountEmail = accountEmail,
                                    apiKeyInput = key,
                                    selectedModelId = modelId,
                                    priority = priority,
                                    isEnabled = enabled,
                                    temperature = temp,
                                    topP = topP,
                                    maxOutputTokens = maxTok,
                                ) {
                                    navController.popBackStack()
                                }
                            },
                            onBack = { navController.popBackStack() },
                        )
                    }

                    composable(
                        route = AppRoutes.EDIT_PROVIDER,
                        arguments = listOf(navArgument("profileId") { type = NavType.StringType }),
                    ) { entry ->
                        val profileId = entry.arguments?.getString("profileId")
                        val existing = profiles.firstOrNull { it.id == profileId }
                        AddProviderScreen(
                            existingProfile = existing,
                            hasExistingKey = existing?.let { viewModel.hasStoredKey(it.id) } ?: false,
                            defaultAccountEmail = viewModel.signedInEmail,
                            nextDefaultPriority = existing?.priority ?: (profiles.size + 1),
                            discoveredModels = discoveredModels,
                            isTesting = existing?.id in testingIds,
                            lastTestResult = lastTestResult?.takeIf { it.first == existing?.id }?.second,
                            onTestRawConnection = { p, rawKey -> viewModel.testProfileConnection(p, rawKey) },
                            onRefreshModels = { type, key -> viewModel.refreshModelsForProvider(type, existing?.id, key) },
                            onSave = { id, name, type, authMode, accountEmail, key, modelId, priority, enabled, temp, topP, maxTok ->
                                viewModel.saveProviderProfile(
                                    existingId = id,
                                    name = name,
                                    providerType = type,
                                    authMode = authMode,
                                    accountEmail = accountEmail,
                                    apiKeyInput = key,
                                    selectedModelId = modelId,
                                    priority = priority,
                                    isEnabled = enabled,
                                    temperature = temp,
                                    topP = topP,
                                    maxOutputTokens = maxTok,
                                ) {
                                    navController.popBackStack()
                                }
                            },
                            onBack = { navController.popBackStack() },
                        )
                    }

                    composable(AppRoutes.MODEL_SELECTION) {
                        ModelSelectionScreen(
                            discoveredModels = discoveredModels,
                            activeModelId = effectiveModelId,
                            activeProviderType = selectedProfile?.providerType,
                            onSelectModel = { model ->
                                viewModel.selectModelForActiveProfile(model)
                                navController.popBackStack()
                            },
                            onRefreshModels = { type -> viewModel.refreshModelsForProvider(type) },
                            onBack = { navController.popBackStack() },
                        )
                    }

                    composable(AppRoutes.PROVIDER_STATUS) {
                        ProviderStatusScreen(
                            profiles = profiles,
                            testingIds = testingIds,
                            isOnline = isOnline,
                            autoFailoverEnabled = settings.autoFailoverEnabled,
                            onTestAllEnabled = { viewModel.testAllEnabledProfiles() },
                            onTestSingle = { viewModel.testProfileConnection(it) },
                            onBack = { navController.popBackStack() },
                        )
                    }

                    composable(AppRoutes.USAGE) {
                        UsageScreen(
                            profiles = profiles,
                            onBack = { navController.popBackStack() },
                        )
                    }

                    composable(AppRoutes.SETTINGS) {
                        SettingsScreen(
                            settings = settings,
                            profiles = profiles,
                            conversationCount = conversations.size,
                            updateState = updateState,
                            isSharingApk = isSharingApk,
                            onCheckUpdates = { slug -> viewModel.checkForReleaseApkUpdate(slug) },
                            onDownloadReleaseApk = { release ->
                                pendingReleaseDownload = release
                                saveApkLauncher.launch(release.apkFileName)
                            },
                            onSaveReleaseApkToDevice = {
                                saveLocalApkLauncher.launch(
                                    ApkUpdateManager.localReleaseApkFileName(BuildConfig.VERSION_NAME)
                                )
                            },
                            onShareApk = {
                                if (!isSharingApk) {
                                    isSharingApk = true
                                    scope.launch {
                                        val res = viewModel.prepareShareApkIntent(context)
                                        isSharingApk = false
                                        res.fold(
                                            onSuccess = { chooser ->
                                                runCatching { context.startActivity(chooser) }.onFailure { err ->
                                                    Toast.makeText(
                                                        context,
                                                        "No app available to share APK: ${err.localizedMessage ?: "error"}",
                                                        Toast.LENGTH_SHORT,
                                                    ).show()
                                                }
                                            },
                                            onFailure = { err ->
                                                Toast.makeText(
                                                    context,
                                                    err.message ?: "Could not prepare APK for sharing.",
                                                    Toast.LENGTH_LONG,
                                                ).show()
                                            },
                                        )
                                    }
                                }
                            },
                            onOpenReleasesPage = { url -> openExternalHttpsUrl(url) },
                            onSetReleaseRepoSlug = { viewModel.setReleaseRepoSlug(it) },
                            onSetThemeMode = { viewModel.setThemeMode(it) },
                            onSetFontScale = { viewModel.setFontSizeScale(it) },
                            onSetDefaultProfile = { viewModel.setDefaultProfileId(it) },
                            onSetAutoFailover = { viewModel.setAutoFailover(it) },
                            onSetPreferSameProviderSwitching = { viewModel.setPreferSameProviderSwitching(it) },
                            onSetMaxRetries = { viewModel.setMaxRetries(it) },
                            onSetBaseRetryDelay = { viewModel.setBaseRetryDelayMs(it) },
                            onSetStreaming = { viewModel.setStreamingEnabled(it) },
                            onSetAutoScroll = { viewModel.setAutoScrollEnabled(it) },
                            onOpenProviders = { navController.navigate(AppRoutes.PROVIDERS) },
                            onOpenModelSelection = { navController.navigate(AppRoutes.MODEL_SELECTION) },
                            onOpenPrivacy = { navController.navigate(AppRoutes.PRIVACY_SECURITY) },
                            onOpenAbout = { navController.navigate(AppRoutes.ABOUT) },
                            onExportAll = {
                                pendingExportConvId = null
                                exportDocumentLauncher.launch("claude-switch-backup.json")
                            },
                            onImportBackup = { importDocumentLauncher.launch(arrayOf("application/json")) },
                            onClearHistory = { viewModel.clearAllConversations() },
                            onBack = { navController.popBackStack() },
                        )
                    }

                    composable(AppRoutes.PRIVACY_SECURITY) {
                        PrivacySecurityScreen(
                            isKeystoreBacked = viewModel.isKeystoreBacked(),
                            saveDiagnosticLogs = settings.saveDiagnosticLogs,
                            diagnosticLogs = diagnosticLogs,
                            onToggleSaveDiagnostics = { viewModel.setSaveDiagnosticLogs(it) },
                            onClearDiagnostics = { viewModel.clearDiagnosticLogs() },
                            onWipeAllKeys = { viewModel.wipeAllCredentials() },
                            onBack = { navController.popBackStack() },
                        )
                    }

                    composable(AppRoutes.ABOUT) {
                        AboutScreen(onBack = { navController.popBackStack() })
                    }
                }
            }

            if (isExpandedScreen && showNavigationChrome) {
                Row(modifier = Modifier.fillMaxSize()) {
                    NavigationRail(
                        modifier = Modifier
                            .fillMaxHeight()
                            .statusBarsPadding()
                            .navigationBarsPadding(),
                        header = {
                            SwitchEmblemCanvas(size = 38.dp, modifier = Modifier.padding(vertical = 8.dp))
                        },
                    ) {
                        NavigationRailItem(
                            selected = currentRoute == AppRoutes.CHAT,
                            onClick = { navigateTopLevel(AppRoutes.CHAT) },
                            icon = { Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = "Chat") },
                            label = { Text("Chat") },
                        )
                        NavigationRailItem(
                            selected = currentRoute == AppRoutes.HISTORY,
                            onClick = { navigateTopLevel(AppRoutes.HISTORY) },
                            icon = { Icon(Icons.Outlined.History, contentDescription = "History") },
                            label = { Text("History") },
                        )
                        NavigationRailItem(
                            selected = currentRoute == AppRoutes.PROVIDERS,
                            onClick = { navigateTopLevel(AppRoutes.PROVIDERS) },
                            icon = { Icon(Icons.Outlined.SmartToy, contentDescription = "Accounts") },
                            label = { Text("Accounts") },
                        )
                        NavigationRailItem(
                            selected = currentRoute == AppRoutes.PROVIDER_STATUS,
                            onClick = { navigateTopLevel(AppRoutes.PROVIDER_STATUS) },
                            icon = { Icon(Icons.Outlined.MonitorHeart, contentDescription = "Status") },
                            label = { Text("Status") },
                        )
                        NavigationRailItem(
                            selected = currentRoute == AppRoutes.USAGE,
                            onClick = { navigateTopLevel(AppRoutes.USAGE) },
                            icon = { Icon(Icons.Outlined.BarChart, contentDescription = "Usage") },
                            label = { Text("Usage") },
                        )
                        NavigationRailItem(
                            selected = currentRoute == AppRoutes.SETTINGS,
                            onClick = { navigateTopLevel(AppRoutes.SETTINGS) },
                            icon = { Icon(Icons.Outlined.Settings, contentDescription = "Settings") },
                            label = { Text("Settings") },
                        )
                    }
                    contentHost()
                }
            } else {
                ModalNavigationDrawer(
                    drawerState = drawerState,
                    gesturesEnabled = showNavigationChrome,
                    drawerContent = {
                        ModalDrawerSheet(
                            modifier = Modifier
                                .width(304.dp)
                                .testTag("navigation_drawer"),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .statusBarsPadding()
                                    .navigationBarsPadding(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    SwitchEmblemCanvas(size = 38.dp)
                                    Column {
                                        Text("Claude Switch", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            viewModel.signedInEmail ?: "By MR_GAMING1141",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }

                                NavigationDrawerItem(
                                    label = { Text("New Conversation") },
                                    selected = false,
                                    onClick = {
                                        viewModel.startNewConversation()
                                        navigateTopLevel(AppRoutes.CHAT)
                                    },
                                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                                    modifier = Modifier
                                        .padding(NavigationDrawerItemDefaults.ItemPadding)
                                        .testTag("drawer_new_chat"),
                                )

                                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                                Text(
                                    text = "RECENT CHATS",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
                                )

                                LazyColumn(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                ) {
                                    if (conversations.isEmpty()) {
                                        item {
                                            Text(
                                                text = "No saved conversations yet",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                                            )
                                        }
                                    } else {
                                        items(conversations.take(12), key = { it.id }) { conv ->
                                            NavigationDrawerItem(
                                                label = {
                                                    Text(
                                                        conv.title,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                },
                                                selected = activeConversation?.id == conv.id && currentRoute == AppRoutes.CHAT,
                                                onClick = {
                                                    viewModel.openConversation(conv.id)
                                                    navigateTopLevel(AppRoutes.CHAT)
                                                },
                                                icon = {
                                                    Icon(
                                                        Icons.Outlined.ChatBubbleOutline,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                },
                                                modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                                            )
                                        }
                                    }
                                }

                                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

                                DrawerNavItem("History & Search", Icons.Outlined.History, currentRoute == AppRoutes.HISTORY, "drawer_history") {
                                    navigateTopLevel(AppRoutes.HISTORY)
                                }
                                DrawerNavItem("Accounts (${profiles.size})", Icons.Outlined.SmartToy, currentRoute == AppRoutes.PROVIDERS, "drawer_providers") {
                                    navigateTopLevel(AppRoutes.PROVIDERS)
                                }
                                DrawerNavItem("Models", Icons.Outlined.Tune, currentRoute == AppRoutes.MODEL_SELECTION, "drawer_models") {
                                    navigateTopLevel(AppRoutes.MODEL_SELECTION)
                                }
                                DrawerNavItem("Account Status", Icons.Outlined.MonitorHeart, currentRoute == AppRoutes.PROVIDER_STATUS, "drawer_status") {
                                    navigateTopLevel(AppRoutes.PROVIDER_STATUS)
                                }
                                DrawerNavItem("Usage & Quotas", Icons.Outlined.BarChart, currentRoute == AppRoutes.USAGE, "drawer_usage") {
                                    navigateTopLevel(AppRoutes.USAGE)
                                }
                                DrawerNavItem("Settings & Updates", Icons.Outlined.Settings, currentRoute == AppRoutes.SETTINGS, "drawer_settings") {
                                    navigateTopLevel(AppRoutes.SETTINGS)
                                }
                                DrawerNavItem("Privacy & Security", Icons.Outlined.Security, currentRoute == AppRoutes.PRIVACY_SECURITY, "drawer_privacy") {
                                    navigateTopLevel(AppRoutes.PRIVACY_SECURITY)
                                }
                                DrawerNavItem("About", Icons.Outlined.Info, currentRoute == AppRoutes.ABOUT, "drawer_about") {
                                    navigateTopLevel(AppRoutes.ABOUT)
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                        }
                    },
                    content = contentHost,
                )
            }
        }
    }
}

@Composable
private fun DrawerNavItem(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    NavigationDrawerItem(
        label = { Text(label) },
        selected = selected,
        onClick = onClick,
        icon = { Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp)) },
        modifier = Modifier
            .padding(NavigationDrawerItemDefaults.ItemPadding)
            .testTag(tag),
    )
}
