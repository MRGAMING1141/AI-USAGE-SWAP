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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.model.AuthMode
import com.example.domain.model.ConnectionTestResult
import com.example.domain.model.ProviderProfile
import com.example.domain.model.ProviderType
import com.example.ui.components.ProviderPillBadge
import com.example.ui.components.StatusPillBadge
import com.example.ui.theme.LocalExtendedColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProvidersScreen(
    signedInEmail: String?,
    signedInDisplayName: String?,
    profiles: List<ProviderProfile>,
    testingIds: Set<String>,
    lastTestResult: Pair<String, ConnectionTestResult>?,
    hasStoredKey: (String) -> Boolean,
    onSwitchOrAddGoogleAccount: () -> Unit,
    onSignOut: () -> Unit,
    onOpenOfficialPortal: (ProviderType) -> Unit,
    onAddProvider: () -> Unit,
    onEditProvider: (String) -> Unit,
    onToggleEnabled: (ProviderProfile, Boolean) -> Unit,
    onMovePriority: (String, Int) -> Unit,
    onTestConnection: (ProviderProfile) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onBack: () -> Unit,
) {
    var deletingProfile by remember { mutableStateOf<ProviderProfile?>(null) }
    val extended = LocalExtendedColors.current

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("providers_screen"),
        topBar = {
            TopAppBar(
                title = { Text("Connected Accounts") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAddProvider,
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Add Account") },
                modifier = Modifier.testTag("add_provider_fab"),
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "google_session_card") {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = extended.geminiContainer.copy(alpha = 0.55f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("google_account_header_card"),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AccountCircle,
                                contentDescription = null,
                                tint = extended.geminiAccent,
                                modifier = Modifier.size(28.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = signedInDisplayName?.takeIf { it.isNotBlank() } ?: "Google Account Active",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = signedInEmail ?: "Zero-API-key Gemini enabled",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = onSwitchOrAddGoogleAccount,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("switch_google_account_button"),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("Add / Switch Google Account", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = onSignOut,
                                modifier = Modifier.testTag("sign_out_button"),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = "Sign out", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            item(key = "account_transparency_card") {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = extended.claudeContainer.copy(alpha = 0.50f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("claude_auth_limitation_card"),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = null,
                                tint = extended.claudeAccent,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "Account-Based AI & Official Login Boundaries",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Text(
                            text = "Google Gemini works natively with zero API key via your Google Account. Anthropic (Claude.ai) and OpenAI (ChatGPT.com) do not provide third-party native consumer OAuth APIs—so Claude Switch uses 1-tap Official Account Portal handoff (with chat context copied) and never collects passwords or cookies. Optional API keys are also supported if you want direct in-app Claude or ChatGPT streaming.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (profiles.isEmpty()) {
                item(key = "empty_profiles") {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "No AI accounts configured yet",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "Connect Google Gemini (no API key required), Claude, or ChatGPT accounts. Claude Switch automatically switches to the next eligible account from the same provider when limits are reached.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedButton(
                                onClick = onAddProvider,
                                modifier = Modifier.testTag("providers_empty_add_button"),
                            ) {
                                Text("Add First Account")
                            }
                        }
                    }
                }
            } else {
                itemsIndexed(profiles, key = { _, p -> p.id }) { index, profile ->
                    val isTesting = profile.id in testingIds
                    val keyPresent = hasStoredKey(profile.id)
                    val testFeedback = lastTestResult?.takeIf { it.first == profile.id }?.second

                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("provider_card_${profile.id}"),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "#${index + 1}  ${profile.name}",
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    if (!profile.accountEmail.isNullOrBlank()) {
                                        Text(
                                            text = profile.accountEmail,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        ProviderPillBadge(profile.providerType)
                                        StatusPillBadge(profile.connectionStatus)
                                    }
                                }
                                Switch(
                                    checked = profile.isEnabled,
                                    onCheckedChange = { onToggleEnabled(profile, it) },
                                    modifier = Modifier.testTag("toggle_profile_${profile.id}"),
                                )
                            }

                            val authSummary = when (profile.authMode) {
                                AuthMode.ACCOUNT_SESSION -> "Google Account (No API Key)"
                                AuthMode.WEB_ACCOUNT_PORTAL -> "Official Web Portal (${profile.providerType.webPortalUrl.removePrefix("https://")})"
                                AuthMode.API_KEY_OPTIONAL -> if (keyPresent) "Optional API Key (Encrypted)" else "Optional API Key (Not Set)"
                            }
                            Text(
                                text = "Model: ${profile.selectedModelId} • Mode: $authSummary",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            if (profile.authMode == AuthMode.WEB_ACCOUNT_PORTAL) {
                                AssistChip(
                                    onClick = { onOpenOfficialPortal(profile.providerType) },
                                    label = { Text("Open Official ${profile.providerType.shortName} Account") },
                                    leadingIcon = {
                                        Icon(
                                            Icons.AutoMirrored.Outlined.OpenInNew,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    },
                                    modifier = Modifier.testTag("open_portal_${profile.id}"),
                                )
                            }

                            if (!profile.lastErrorMessage.isNullOrBlank()) {
                                Text(
                                    text = "Last status: ${profile.lastErrorMessage}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }

                            if (testFeedback != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (testFeedback.isSuccess) {
                                        Icon(
                                            Icons.Outlined.CheckCircle,
                                            contentDescription = null,
                                            tint = extended.success,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                    Text(
                                        text = testFeedback.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (testFeedback.isSuccess) extended.success else extended.danger,
                                    )
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    IconButton(
                                        onClick = { onMovePriority(profile.id, -1) },
                                        enabled = index > 0,
                                    ) {
                                        Icon(Icons.Outlined.ArrowUpward, contentDescription = "Increase priority")
                                    }
                                    IconButton(
                                        onClick = { onMovePriority(profile.id, 1) },
                                        enabled = index < profiles.lastIndex,
                                    ) {
                                        Icon(Icons.Outlined.ArrowDownward, contentDescription = "Decrease priority")
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = { onTestConnection(profile) },
                                        enabled = !isTesting,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    ) {
                                        if (isTesting) {
                                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                        } else {
                                            Icon(Icons.Outlined.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                                        }
                                        Spacer(Modifier.width(6.dp))
                                        Text("Test", style = MaterialTheme.typography.labelMedium)
                                    }
                                    IconButton(onClick = { onEditProvider(profile.id) }) {
                                        Icon(Icons.Outlined.Edit, contentDescription = "Edit account")
                                    }
                                    IconButton(onClick = { deletingProfile = profile }) {
                                        Icon(
                                            Icons.Outlined.Delete,
                                            contentDescription = "Delete account",
                                            tint = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val toDelete = deletingProfile
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { deletingProfile = null },
            title = { Text("Remove Account Profile?") },
            text = {
                Text("Removing '${toDelete.name}' deletes this account profile and erases any optional API key stored for it in Android Keystore.")
            },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteProfile(toDelete.id)
                    deletingProfile = null
                }) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingProfile = null }) { Text("Cancel") }
            },
        )
    }
}
