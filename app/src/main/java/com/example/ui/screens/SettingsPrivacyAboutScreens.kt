package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Https
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.update.ApkUpdateManager
import com.example.domain.model.AppSettings
import com.example.domain.model.DiagnosticEntry
import com.example.domain.model.DiagnosticLevel
import com.example.domain.model.FontSizeScale
import com.example.domain.model.ProviderProfile
import com.example.domain.model.ReleaseInfo
import com.example.domain.model.ThemeMode
import com.example.domain.model.UpdateCheckState
import com.example.ui.components.SwitchEmblemCanvas
import com.example.ui.theme.LocalExtendedColors
import com.example.ui.theme.MonoFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    profiles: List<ProviderProfile>,
    conversationCount: Int,
    updateState: UpdateCheckState,
    isSharingApk: Boolean = false,
    onCheckUpdates: (String) -> Unit,
    onDownloadReleaseApk: (ReleaseInfo) -> Unit,
    onSaveReleaseApkToDevice: () -> Unit,
    onShareApk: () -> Unit = {},
    onOpenReleasesPage: (String) -> Unit,
    onSetReleaseRepoSlug: (String) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetFontScale: (FontSizeScale) -> Unit,
    onSetDefaultProfile: (String?) -> Unit,
    onSetAutoFailover: (Boolean) -> Unit,
    onSetPreferSameProviderSwitching: (Boolean) -> Unit,
    onSetMaxRetries: (Int) -> Unit,
    onSetBaseRetryDelay: (Long) -> Unit,
    onSetStreaming: (Boolean) -> Unit,
    onSetAutoScroll: (Boolean) -> Unit,
    onOpenProviders: () -> Unit,
    onOpenModelSelection: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenAbout: () -> Unit,
    onExportAll: () -> Unit,
    onImportBackup: () -> Unit,
    onClearHistory: () -> Unit,
    onBack: () -> Unit,
) {
    var confirmClearHistory by remember { mutableStateOf(false) }
    var repoSlugDraft by rememberSaveable { mutableStateOf(settings.releaseRepoSlug) }
    LaunchedEffect(settings.releaseRepoSlug) {
        if (repoSlugDraft.isEmpty() && settings.releaseRepoSlug.isNotEmpty()) {
            repoSlugDraft = settings.releaseRepoSlug
        }
    }
    val validRepoSlug = remember(repoSlugDraft) { ApkUpdateManager.sanitizeRepoSlug(repoSlugDraft) }
    val extended = LocalExtendedColors.current

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_screen"),
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // --- Release APK Updates Card ---
            SettingsSectionCard(title = "App Updates — Latest Release APK") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(
                            text = "Installed Version: v${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = when (updateState) {
                                is UpdateCheckState.UpdateAvailable -> "Latest Available: v${updateState.release.versionName}"
                                is UpdateCheckState.UpToDate -> "Latest Available: v${updateState.latestVersion} (Up to date)"
                                is UpdateCheckState.Downloading -> "Saving ${updateState.release.apkFileName}..."
                                is UpdateCheckState.Downloaded -> "Saved ${updateState.fileName}"
                                is UpdateCheckState.Checking -> "Checking GitHub Releases..."
                                else -> "Save this Release APK directly to your device or enter a GitHub repo for online updates."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = when (updateState) {
                                is UpdateCheckState.UpdateAvailable, is UpdateCheckState.Downloaded -> extended.success
                                is UpdateCheckState.Error -> extended.danger
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    Icon(
                        imageVector = Icons.Outlined.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }

                OutlinedTextField(
                    value = repoSlugDraft,
                    onValueChange = {
                        repoSlugDraft = it
                        onSetReleaseRepoSlug(it)
                    },
                    label = { Text("GitHub Releases Repo (optional)") },
                    placeholder = { Text("owner/repository") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("release_repo_slug_input"),
                )

                when (updateState) {
                    is UpdateCheckState.Checking -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("Checking latest official APK release...", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    is UpdateCheckState.UpdateAvailable -> {
                        if (updateState.release.releaseNotes.isNotBlank()) {
                            Text(
                                text = updateState.release.releaseNotes.take(240),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    is UpdateCheckState.Downloading -> {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (updateState.totalBytes > 0L) {
                                LinearProgressIndicator(
                                    progress = { updateState.progress },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                val pct = (updateState.progress * 100).toInt()
                                val mbDone = String.format(Locale.US, "%.1f", updateState.bytesDownloaded / 1_048_576.0)
                                val mbTotal = String.format(Locale.US, "%.1f", updateState.totalBytes / 1_048_576.0)
                                Text(
                                    text = "Downloading ${updateState.release.apkFileName} — $pct% ($mbDone / $mbTotal MB)",
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                Text(
                                    text = "Downloading ${updateState.release.apkFileName}...",
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    }
                    is UpdateCheckState.Downloaded -> {
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = extended.success.copy(alpha = 0.12f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = extended.success, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "Saved ${updateState.fileName}! Installation guide: Open your Android Files/Downloads app, tap ${updateState.fileName}, and allow 'Install unknown apps' for your file manager if prompted.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                    is UpdateCheckState.Error -> {
                        Text(
                            text = updateState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.danger,
                        )
                    }
                    else -> Unit
                }

                Button(
                    onClick = onSaveReleaseApkToDevice,
                    enabled = !isSharingApk && updateState !is UpdateCheckState.Checking && updateState !is UpdateCheckState.Downloading,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("save_release_apk_to_device_button"),
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Save Release APK to Device (v${BuildConfig.VERSION_NAME})")
                }

                FilledTonalButton(
                    onClick = onShareApk,
                    enabled = !isSharingApk && updateState !is UpdateCheckState.Checking && updateState !is UpdateCheckState.Downloading,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("share_apk_button"),
                ) {
                    if (isSharingApk) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Preparing APK to Share...")
                    } else {
                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Share APK")
                    }
                }

                if (validRepoSlug != null || updateState is UpdateCheckState.UpdateAvailable || updateState is UpdateCheckState.UpToDate) {
                    OutlinedButton(
                        onClick = {
                            when (updateState) {
                                is UpdateCheckState.UpdateAvailable -> {
                                    if (updateState.release.apkDownloadUrl != null) {
                                        onDownloadReleaseApk(updateState.release)
                                    } else if (updateState.release.htmlReleaseUrl.isNotBlank()) {
                                        onOpenReleasesPage(updateState.release.htmlReleaseUrl)
                                    }
                                }
                                else -> validRepoSlug?.let(onCheckUpdates)
                            }
                        },
                        enabled = updateState !is UpdateCheckState.Checking && updateState !is UpdateCheckState.Downloading,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("download_latest_release_apk_button"),
                    ) {
                        Icon(Icons.Outlined.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            when (updateState) {
                                is UpdateCheckState.UpdateAvailable -> "Download Newer Release APK (v${updateState.release.versionName})"
                                is UpdateCheckState.Downloading -> "Saving / Downloading APK..."
                                else -> "Check & Download Latest Release"
                            }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { validRepoSlug?.let(onCheckUpdates) },
                            enabled = validRepoSlug != null && updateState !is UpdateCheckState.Checking && updateState !is UpdateCheckState.Downloading,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("check_apk_updates_button"),
                        ) {
                            Text("Check Updates")
                        }
                        val releasesUrl = when (updateState) {
                            is UpdateCheckState.UpdateAvailable -> updateState.release.htmlReleaseUrl.takeIf { it.isNotBlank() }
                            is UpdateCheckState.UpToDate -> updateState.htmlReleaseUrl.takeIf { it.isNotBlank() }
                            else -> validRepoSlug?.let { ApkUpdateManager.releasesPageUrl(it) }
                        }
                        if (releasesUrl != null) {
                            OutlinedButton(
                                onClick = { onOpenReleasesPage(releasesUrl) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("open_releases_page_button"),
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Releases Page")
                            }
                        }
                    }
                }

                Text(
                    text = "Installation guidance: Downloaded APKs are saved via Android's document picker with no intrusive install permissions. Tap the saved .apk in your Files app to install the update.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SettingsSectionCard(title = "Accounts & Auto-Switching") {
                if (profiles.isNotEmpty()) {
                    Text("Default Account", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        profiles.take(3).forEach { profile ->
                            FilterChip(
                                selected = settings.defaultProfileId == profile.id,
                                onClick = { onSetDefaultProfile(profile.id) },
                                label = { Text(profile.name, maxLines = 1) },
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(onClick = onOpenProviders, modifier = Modifier.weight(1f)) {
                        Text("Manage Accounts")
                    }
                    OutlinedButton(onClick = onOpenModelSelection, modifier = Modifier.weight(1f)) {
                        Text("Default Models")
                    }
                }
                SettingsToggleRow(
                    title = "Automatic Account Switching",
                    subtitle = "Automatically switch to another eligible connected account when usage/rate limits or temporary outages occur—without losing chat context.",
                    checked = settings.autoFailoverEnabled,
                    onCheckedChange = onSetAutoFailover,
                    tag = "toggle_auto_failover",
                )
                SettingsToggleRow(
                    title = "Prefer Same-Provider Accounts First",
                    subtitle = "When an account hits its limit, switch to another connected account from the same AI provider first before falling back across providers.",
                    checked = settings.preferSameProviderSwitching,
                    onCheckedChange = onSetPreferSameProviderSwitching,
                    tag = "toggle_same_provider_switching",
                )
                Text("Max Retries per Account: ${settings.maxRetries}", style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = settings.maxRetries.toFloat(),
                    onValueChange = { onSetMaxRetries(it.toInt()) },
                    valueRange = 0f..5f,
                    steps = 4,
                )
                Text(
                    "Base Exponential Backoff: ${settings.baseRetryDelayMs} ms (respects Retry-After headers)",
                    style = MaterialTheme.typography.bodySmall,
                )
                Slider(
                    value = settings.baseRetryDelayMs.toFloat(),
                    onValueChange = { onSetBaseRetryDelay(it.toLong()) },
                    valueRange = 500f..5000f,
                )
            }

            SettingsSectionCard(title = "Appearance & Typography") {
                Text("Theme", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { onSetThemeMode(mode) },
                            label = { Text(mode.label) },
                            modifier = Modifier.testTag("theme_chip_${mode.name.lowercase()}"),
                        )
                    }
                }
                Text("Font Size", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FontSizeScale.entries.forEach { scale ->
                        FilterChip(
                            selected = settings.fontSizeScale == scale,
                            onClick = { onSetFontScale(scale) },
                            label = { Text(scale.label) },
                        )
                    }
                }
            }

            SettingsSectionCard(title = "Chat Behavior") {
                SettingsToggleRow(
                    title = "Stream Responses Live",
                    subtitle = "Display tokens incrementally as the model generates.",
                    checked = settings.streamingEnabled,
                    onCheckedChange = onSetStreaming,
                    tag = "toggle_streaming",
                )
                SettingsToggleRow(
                    title = "Auto-Scroll During Streaming",
                    subtitle = "Keep the newest response visible while generating.",
                    checked = settings.autoScrollEnabled,
                    onCheckedChange = onSetAutoScroll,
                    tag = "toggle_autoscroll",
                )
            }

            SettingsSectionCard(title = "Local Storage & Backup") {
                Text(
                    text = "$conversationCount local conversations • ${profiles.size} connected AI account profiles stored locally.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onExportAll,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("export_backup_button"),
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export JSON")
                    }
                    OutlinedButton(
                        onClick = onImportBackup,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("import_backup_button"),
                    ) {
                        Icon(Icons.Outlined.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import JSON")
                    }
                }
                Text(
                    text = "Exports include conversations and non-secret account metadata. Optional encrypted API keys are NEVER exported.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = { confirmClearHistory = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("clear_history_button"),
                ) {
                    Icon(
                        Icons.Outlined.DeleteForever,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Clear All Conversation History", color = MaterialTheme.colorScheme.error)
                }
            }

            SettingsSectionCard(title = "Security & Information") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onOpenPrivacy,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("open_privacy_button"),
                    ) {
                        Icon(Icons.Outlined.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Privacy & Security")
                    }
                    OutlinedButton(
                        onClick = onOpenAbout,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("open_about_button"),
                    ) {
                        Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("About")
                    }
                }
                Text(
                    text = "Claude Switch v${BuildConfig.VERSION_NAME} • By MR_GAMING1141",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(20.dp))
        }
    }

    if (confirmClearHistory) {
        AlertDialog(
            onDismissRequest = { confirmClearHistory = false },
            title = { Text("Clear All Conversations?") },
            text = { Text("This permanently deletes all local chats and messages from Room SQLite. Your connected accounts remain untouched.") },
            confirmButton = {
                TextButton(onClick = {
                    onClearHistory()
                    confirmClearHistory = false
                }) {
                    Text("Clear All", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearHistory = false }) { Text("Cancel") }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacySecurityScreen(
    isKeystoreBacked: Boolean,
    saveDiagnosticLogs: Boolean,
    diagnosticLogs: List<DiagnosticEntry>,
    onToggleSaveDiagnostics: (Boolean) -> Unit,
    onClearDiagnostics: () -> Unit,
    onWipeAllKeys: () -> Unit,
    onBack: () -> Unit,
) {
    var confirmWipeKeys by remember { mutableStateOf(false) }
    val extended = LocalExtendedColors.current

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("privacy_security_screen"),
        topBar = {
            TopAppBar(
                title = { Text("Privacy & Security") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "security_guarantees") {
                SettingsSectionCard(title = "Verified Security Controls") {
                    SecurityCheckItem(
                        icon = Icons.Outlined.VerifiedUser,
                        title = "Official Google Sign-In & Firebase App Check",
                        detail = "Zero-API-key Google Gemini runs through Firebase AI Logic protected by App Check and Jetpack Credential Manager Google Sign-In.",
                        tint = extended.success,
                    )
                    SecurityCheckItem(
                        icon = Icons.Outlined.Key,
                        title = "AES-256-GCM Optional Key Vault",
                        detail = if (isKeystoreBacked) {
                            "Active and backed by Android Keystore hardware/system keystore. Any optional API keys are excluded from Android Auto Backup."
                        } else {
                            "AES-256-GCM encryption active for optional API keys."
                        },
                        tint = extended.success,
                    )
                    SecurityCheckItem(
                        icon = Icons.Outlined.Https,
                        title = "HTTPS-Only Network Enforcement",
                        detail = "Both Android Network Security Config and an OkHttp interceptor reject all cleartext HTTP traffic—including APK update checks.",
                        tint = extended.success,
                    )
                }
            }

            item(key = "key_management_controls") {
                SettingsSectionCard(title = "Credential Controls") {
                    SettingsToggleRow(
                        title = "Record Redacted Local Diagnostics",
                        subtitle = "Stores non-sensitive connection/switching events on-device for troubleshooting.",
                        checked = saveDiagnosticLogs,
                        onCheckedChange = onToggleSaveDiagnostics,
                        tag = "toggle_diagnostic_logs",
                    )
                    OutlinedButton(
                        onClick = { confirmWipeKeys = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("wipe_all_keys_button"),
                    ) {
                        Icon(
                            Icons.Outlined.DeleteForever,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Wipe All Optional Stored API Keys", color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            item(key = "diag_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Safe Local Debug Log (${diagnosticLogs.size})", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = onClearDiagnostics) { Text("Clear Log") }
                }
            }

            if (diagnosticLogs.isEmpty()) {
                item(key = "diag_empty") {
                    Text(
                        text = "No diagnostic events recorded yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(diagnosticLogs, key = { it.id }) { entry ->
                    val ts = remember(entry.timestamp) {
                        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(entry.timestamp))
                    }
                    val levelColor = when (entry.level) {
                        DiagnosticLevel.ERROR -> extended.danger
                        DiagnosticLevel.WARN -> extended.warning
                        DiagnosticLevel.INFO -> MaterialTheme.colorScheme.primary
                    }
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(ts, fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelSmall)
                                Text(entry.level.label, color = levelColor, style = MaterialTheme.typography.labelSmall)
                                Text(entry.category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(entry.message, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }

    if (confirmWipeKeys) {
        AlertDialog(
            onDismissRequest = { confirmWipeKeys = false },
            title = { Text("Wipe Optional Encrypted API Keys?") },
            text = { Text("This immediately deletes optional API keys stored in the local Android Keystore vault. Your zero-API-key Google Gemini account remains unaffected.") },
            confirmButton = {
                TextButton(onClick = {
                    onWipeAllKeys()
                    confirmWipeKeys = false
                }) {
                    Text("Wipe Keys", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmWipeKeys = false }) { Text("Cancel") }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onBack: () -> Unit,
) {
    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("about_screen"),
        topBar = {
            TopAppBar(
                title = { Text("About Claude Switch") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            SwitchEmblemCanvas(size = 80.dp)
            Text("Claude Switch", style = MaterialTheme.typography.headlineMedium)
            Text(
                text = "Version ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Developed by MR_GAMING1141",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )

            SettingsSectionCard(title = "Architecture & Philosophy") {
                Text(
                    text = "Claude Switch is a native Kotlin & Jetpack Compose multi-account AI client engineered with MVVM + Clean Architecture, zero-API-key Google Gemini via Firebase AI Logic, local-first Room SQLite persistence, and Android Keystore encryption.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    text = "Official Provider Compliance:\n" +
                        "• Google Gemini: Zero-API-key access via Google Account & Firebase AI Logic, plus optional Google AI Studio API key mode.\n" +
                        "• Claude: 1-tap Official Claude.ai Account Portal handoff with chat context copied, plus optional Anthropic Console API mode.\n" +
                        "• ChatGPT: 1-tap Official ChatGPT.com Account Portal handoff with chat context copied, plus optional OpenAI API mode.\n" +
                        "• Smart Account Switching: Prioritizes same-provider connected accounts when usage limits are reached while preserving full conversation history.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag),
        )
    }
}

@Composable
private fun SecurityCheckItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    detail: String,
    tint: androidx.compose.ui.graphics.Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
