package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.update.ApkUpdateManager
import com.example.domain.model.AppSettings
import com.example.domain.model.FontSizeScale
import com.example.domain.model.ReleaseInfo
import com.example.domain.model.ThemeMode
import com.example.domain.model.UpdateCheckState
import com.example.ui.components.SwitchEmblemCanvas
import com.example.ui.components.SwitchHeroArtBanner
import com.example.ui.theme.LocalExtendedColors
import java.util.Locale

@Composable
fun AuthScreen(
    isLoading: Boolean,
    errorMessage: String?,
    onGoogleSignInClick: () -> Unit,
    onOpenSettings: () -> Unit = {},
) {
    val extended = LocalExtendedColors.current

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("auth_screen"),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .widthIn(max = 560.dp)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Top bar with version label and Settings button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Text(
                        text = "v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
                FilledTonalButton(
                    onClick = onOpenSettings,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("login_settings_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = "Settings",
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Settings")
                }
            }

            SwitchEmblemCanvas(size = 76.dp)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "Claude Switch",
                    style = MaterialTheme.typography.displaySmall,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "Sign in with Google to unlock instant AI chat — no API key required.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }

            SwitchHeroArtBanner(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
            )

            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AuthFeatureRow(
                        icon = Icons.Outlined.AutoAwesome,
                        title = "Zero-API-Key Google Gemini",
                        body = "Start chatting right away using your Google account via Firebase AI Logic without paying for API access.",
                    )
                    AuthFeatureRow(
                        icon = Icons.Outlined.SwapHoriz,
                        title = "Automatic Multi-Account Switching",
                        body = "Add multiple accounts for Gemini, Claude, and ChatGPT. Automatically switches to an eligible account when limits are reached without losing chat context.",
                    )
                    AuthFeatureRow(
                        icon = Icons.Outlined.VerifiedUser,
                        title = "Official Login & Privacy First",
                        body = "Uses official Google Sign-In and official web portals—never asks for consumer passwords or extracts browser cookies.",
                    )
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = extended.danger.copy(alpha = 0.14f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_error_banner"),
                ) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.danger,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }

            Button(
                onClick = onGoogleSignInClick,
                enabled = !isLoading,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("google_sign_in_button"),
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Signing in with Google...")
                } else {
                    Icon(Icons.Outlined.AccountCircle, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Continue with Google Account")
                }
            }

            Text(
                text = "By MR_GAMING1141 • Official Android Multi-Account AI Client",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginSettingsScreen(
    settings: AppSettings,
    updateState: UpdateCheckState,
    isSharingApk: Boolean = false,
    onSaveReleaseApkToDevice: () -> Unit,
    onShareApk: () -> Unit = {},
    onCheckUpdates: (String) -> Unit,
    onDownloadReleaseApk: (ReleaseInfo) -> Unit,
    onOpenReleasesPage: (String) -> Unit,
    onSetReleaseRepoSlug: (String) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetFontScale: (FontSizeScale) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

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
            .testTag("login_settings_screen"),
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("login_settings_back_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Login")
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
                .widthIn(max = 560.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // --- Save Release APK & Updates Card ---
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Release APK",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "Installed Version: v${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            val statusText = when (updateState) {
                                is UpdateCheckState.UpdateAvailable -> "Latest Available: v${updateState.release.versionName}"
                                is UpdateCheckState.UpToDate -> "Latest Available: v${updateState.latestVersion} (Up to date)"
                                is UpdateCheckState.Downloading -> "Saving ${updateState.release.apkFileName}..."
                                is UpdateCheckState.Downloaded -> "Saved ${updateState.fileName} to your device!"
                                is UpdateCheckState.Checking -> "Checking GitHub Releases..."
                                else -> "Save this Release APK directly to your device or download the latest release."
                            }
                            Text(
                                text = statusText,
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
                            modifier = Modifier.size(28.dp),
                        )
                    }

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
                                        text = "Saving ${updateState.release.apkFileName} — $pct% ($mbDone / $mbTotal MB)",
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                } else {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    Text(
                                        text = "Saving ${updateState.release.apkFileName}...",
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
                                    Icon(
                                        imageVector = Icons.Outlined.CheckCircle,
                                        contentDescription = null,
                                        tint = extended.success,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = "Saved ${updateState.fileName}! Open your device's Files or Downloads app and tap the saved .apk file anytime to share or install it.",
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
                            .height(50.dp)
                            .testTag("login_save_release_apk_button"),
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Save Release APK to Device")
                    }

                    FilledTonalButton(
                        onClick = onShareApk,
                        enabled = !isSharingApk && updateState !is UpdateCheckState.Checking && updateState !is UpdateCheckState.Downloading,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("login_share_apk_button"),
                    ) {
                        if (isSharingApk) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Preparing APK to Share...")
                        } else {
                            Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Share APK")
                        }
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
                            .testTag("login_release_repo_input"),
                    )

                    if (validRepoSlug != null || updateState is UpdateCheckState.UpdateAvailable || updateState is UpdateCheckState.UpToDate) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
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
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("login_check_updates_button"),
                            ) {
                                Text(
                                    if (updateState is UpdateCheckState.UpdateAvailable) {
                                        "Download v${updateState.release.versionName}"
                                    } else {
                                        "Check Updates"
                                    }
                                )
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
                                        .height(48.dp)
                                        .testTag("login_open_releases_page_button"),
                                ) {
                                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Releases Page")
                                }
                            }
                        }
                    }

                    Text(
                        text = "Uses Android's built-in file picker to save the .apk straight to your chosen folder (such as Downloads) with no intrusive permissions.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // --- Appearance Card ---
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Appearance", style = MaterialTheme.typography.titleMedium)

                    Text("Theme", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { onSetThemeMode(mode) },
                                label = {
                                    Text(
                                        when (mode) {
                                            ThemeMode.SYSTEM -> "System"
                                            ThemeMode.LIGHT -> "Light"
                                            ThemeMode.DARK -> "Dark"
                                        }
                                    )
                                },
                                modifier = Modifier.testTag("login_theme_${mode.name.lowercase()}"),
                            )
                        }
                    }

                    Text("Font Size", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FontSizeScale.entries.forEach { scale ->
                            FilterChip(
                                selected = settings.fontSizeScale == scale,
                                onClick = { onSetFontScale(scale) },
                                label = {
                                    Text(
                                        when (scale) {
                                            FontSizeScale.COMPACT -> "Small"
                                            FontSizeScale.STANDARD -> "Std"
                                            FontSizeScale.LARGE -> "Large"
                                            FontSizeScale.EXTRA_LARGE -> "XL"
                                        }
                                    )
                                },
                                modifier = Modifier.testTag("login_font_${scale.name.lowercase()}"),
                            )
                        }
                    }
                }
            }

            // --- About Card ---
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("Claude Switch", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "Built by MR_GAMING1141 • Version ${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Sign in with Google on the previous screen to access zero-API-key Gemini chat, automatic multi-account switching, and official Claude & ChatGPT portals.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun AuthFeatureRow(
    icon: ImageVector,
    title: String,
    body: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
