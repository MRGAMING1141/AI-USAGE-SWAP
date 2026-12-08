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
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.model.ProviderProfile
import com.example.domain.model.ProviderType
import com.example.ui.components.ProviderPillBadge
import com.example.ui.components.StatusPillBadge
import com.example.ui.theme.LocalExtendedColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProviderStatusScreen(
    profiles: List<ProviderProfile>,
    testingIds: Set<String>,
    isOnline: Boolean,
    autoFailoverEnabled: Boolean,
    onTestAllEnabled: () -> Unit,
    onTestSingle: (ProviderProfile) -> Unit,
    onBack: () -> Unit,
) {
    val extended = LocalExtendedColors.current
    val now = System.currentTimeMillis()

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("provider_status_screen"),
        topBar = {
            TopAppBar(
                title = { Text("Provider Status & Failover") },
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
            item(key = "connectivity_summary") {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth(),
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
                                imageVector = if (isOnline) Icons.Outlined.CloudDone else Icons.Outlined.CloudOff,
                                contentDescription = null,
                                tint = if (isOnline) extended.success else extended.danger,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isOnline) "Network Online (HTTPS-Only)" else "Device Offline",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = if (autoFailoverEnabled) {
                                        "Automatic availability failover is ON (transient 429/503/529/timeout only)."
                                    } else {
                                        "Automatic failover is OFF (manual provider selection only)."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Button(
                            onClick = onTestAllEnabled,
                            enabled = profiles.any { it.isEnabled } && testingIds.isEmpty() && isOnline,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("test_all_providers_button"),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(Icons.Outlined.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Test All Enabled Providers")
                        }
                    }
                }
            }

            if (profiles.isEmpty()) {
                item(key = "no_status_profiles") {
                    Text(
                        text = "No provider profiles configured yet. Add a profile in Providers to monitor live health.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            } else {
                itemsIndexed(profiles, key = { _, p -> p.id }) { idx, profile ->
                    val isTesting = profile.id in testingIds
                    val lastSuccessLabel = remember(profile.lastSuccessAt) {
                        profile.lastSuccessAt?.let {
                            SimpleDateFormat("MMM d, HH:mm:ss", Locale.getDefault()).format(Date(it))
                        } ?: "Never"
                    }
                    val cooldownLeftSec = ((profile.cooldownUntilMs - now) / 1000L).coerceAtLeast(0L)

                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("Priority #${idx + 1} • ${profile.name}", style = MaterialTheme.typography.titleMedium)
                                StatusPillBadge(profile.connectionStatus)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ProviderPillBadge(profile.providerType)
                                Text(
                                    text = if (profile.isEnabled) "Enabled" else "Disabled",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = "Model: ${profile.selectedModelId}\nLast success: $lastSuccessLabel",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (cooldownLeftSec > 0L) {
                                Text(
                                    text = "Respecting provider Retry-After cooldown: ${cooldownLeftSec}s remaining",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.warning,
                                )
                            }
                            if (!profile.lastErrorMessage.isNullOrBlank()) {
                                Text(
                                    text = "Last error (${profile.lastErrorCode ?: "ERR"}): ${profile.lastErrorMessage}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.danger,
                                )
                            }
                            OutlinedButton(
                                onClick = { onTestSingle(profile) },
                                enabled = !isTesting && isOnline,
                            ) {
                                if (isTesting) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(if (isTesting) "Testing..." else "Run Live Test")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsageScreen(
    profiles: List<ProviderProfile>,
    onBack: () -> Unit,
) {
    val totalRequests = profiles.sumOf { it.totalRequests }
    val totalInput = profiles.sumOf { it.totalInputTokens }
    val totalOutput = profiles.sumOf { it.totalOutputTokens }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("usage_screen"),
        topBar = {
            TopAppBar(
                title = { Text("Usage & Quotas") },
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
            item(key = "quota_honesty_notice") {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Each profile tracks its own local device usage independently. Claude Switch never merges or circumvents provider quotas. Official remaining rate-limit counters are displayed whenever returned by the provider's API headers.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item(key = "usage_totals") {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        MetricStat("Requests", totalRequests.toString())
                        MetricStat("Input Tokens", formatTokens(totalInput))
                        MetricStat("Output Tokens", formatTokens(totalOutput))
                    }
                }
            }

            if (profiles.isEmpty()) {
                item(key = "empty_usage") {
                    Text(
                        text = "Configure a provider profile and send messages to see per-profile token and rate-limit telemetry.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                itemsIndexed(profiles, key = { _, p -> p.id }) { _, profile ->
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(profile.name, style = MaterialTheme.typography.titleMedium)
                                ProviderPillBadge(profile.providerType)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                MetricStat("Requests", profile.totalRequests.toString())
                                MetricStat("In Tokens", formatTokens(profile.totalInputTokens))
                                MetricStat("Out Tokens", formatTokens(profile.totalOutputTokens))
                            }
                            if (profile.rateLimitRemainingRequests != null || profile.rateLimitRemainingTokens != null) {
                                Text(
                                    text = "Official API Header Snapshot — Remaining req: ${profile.rateLimitRemainingRequests ?: "—"}, Remaining tokens: ${profile.rateLimitRemainingTokens ?: "—"}" +
                                        (profile.rateLimitResetAt?.let { "\nReset: $it" } ?: ""),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            } else {
                                Text(
                                    text = when (profile.providerType) {
                                        ProviderType.GEMINI ->
                                            "Google Gemini tracks requests locally per account on this device (zero-API-key Google Account mode via Firebase AI Logic or optional API key)."
                                        ProviderType.CLAUDE_API ->
                                            "Claude.ai web account usage is governed on claude.ai; optional Anthropic API headers populate automatically on API calls."
                                        ProviderType.CHATGPT ->
                                            "ChatGPT.com web account usage is governed on chatgpt.com; optional OpenAI API headers populate automatically on API calls."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(value, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(2.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun formatTokens(count: Long): String = when {
    count >= 1_000_000L -> String.format(Locale.US, "%.2fM", count / 1_000_000.0)
    count >= 1_000L -> String.format(Locale.US, "%.1fK", count / 1_000.0)
    else -> count.toString()
}
