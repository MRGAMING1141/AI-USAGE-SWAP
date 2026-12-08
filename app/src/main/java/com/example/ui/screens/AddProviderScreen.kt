package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.domain.model.AIModelInfo
import com.example.domain.model.AuthMode
import com.example.domain.model.ConnectionTestResult
import com.example.domain.model.ProviderProfile
import com.example.domain.model.ProviderType
import com.example.domain.provider.ModelCatalog
import com.example.ui.theme.LocalExtendedColors
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddProviderScreen(
    existingProfile: ProviderProfile?,
    hasExistingKey: Boolean,
    defaultAccountEmail: String?,
    nextDefaultPriority: Int,
    discoveredModels: Map<ProviderType, List<AIModelInfo>>,
    isTesting: Boolean,
    lastTestResult: ConnectionTestResult?,
    onTestRawConnection: (ProviderProfile, String?) -> Unit,
    onRefreshModels: (ProviderType, String?) -> Unit,
    onSave: (
        existingId: String?,
        name: String,
        providerType: ProviderType,
        authMode: AuthMode,
        accountEmail: String?,
        apiKeyInput: String?,
        selectedModelId: String,
        priority: Int,
        isEnabled: Boolean,
        temperature: Float,
        topP: Float,
        maxOutputTokens: Int,
    ) -> Unit,
    onBack: () -> Unit,
) {
    var providerType by remember(existingProfile) {
        mutableStateOf(existingProfile?.providerType ?: ProviderType.GEMINI)
    }
    var authMode by remember(existingProfile) {
        mutableStateOf(
            existingProfile?.authMode
                ?: if (providerType == ProviderType.GEMINI) AuthMode.ACCOUNT_SESSION else AuthMode.WEB_ACCOUNT_PORTAL
        )
    }
    var name by remember(existingProfile) {
        mutableStateOf(existingProfile?.name ?: "Google Gemini Account")
    }
    var accountEmail by remember(existingProfile) {
        mutableStateOf(existingProfile?.accountEmail ?: defaultAccountEmail.orEmpty())
    }
    var apiKey by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    var selectedModelId by remember(existingProfile, providerType) {
        mutableStateOf(existingProfile?.selectedModelId ?: ModelCatalog.defaultModelId(providerType))
    }
    var priority by remember(existingProfile) {
        mutableIntStateOf(existingProfile?.priority ?: nextDefaultPriority)
    }
    var isEnabled by remember(existingProfile) {
        mutableStateOf(existingProfile?.isEnabled ?: true)
    }
    var temperature by remember(existingProfile) {
        mutableFloatStateOf(existingProfile?.temperature ?: 0.7f)
    }
    var topP by remember(existingProfile) {
        mutableFloatStateOf(existingProfile?.topP ?: 0.95f)
    }
    var maxTokens by remember(existingProfile) {
        mutableIntStateOf(existingProfile?.maxOutputTokens ?: 4096)
    }
    var modelDropdownExpanded by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val availableModels = discoveredModels[providerType] ?: ModelCatalog.defaultsFor(providerType)
    val extended = LocalExtendedColors.current

    val allowedModes = remember(providerType) {
        when (providerType) {
            ProviderType.GEMINI -> listOf(AuthMode.ACCOUNT_SESSION, AuthMode.API_KEY_OPTIONAL)
            ProviderType.CLAUDE_API -> listOf(AuthMode.WEB_ACCOUNT_PORTAL, AuthMode.API_KEY_OPTIONAL)
            ProviderType.CHATGPT -> listOf(AuthMode.WEB_ACCOUNT_PORTAL, AuthMode.API_KEY_OPTIONAL)
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("add_provider_screen"),
        topBar = {
            TopAppBar(
                title = { Text(if (existingProfile == null) "Connect AI Account" else "Edit Account") },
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
            Text("AI Provider", style = MaterialTheme.typography.titleSmall)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ProviderType.entries.forEach { type ->
                    FilterChip(
                        selected = providerType == type,
                        onClick = {
                            if (existingProfile == null) {
                                providerType = type
                                authMode = if (type == ProviderType.GEMINI) AuthMode.ACCOUNT_SESSION else AuthMode.WEB_ACCOUNT_PORTAL
                                selectedModelId = ModelCatalog.defaultModelId(type)
                                if (name in setOf("Google Gemini Account", "Claude Account", "ChatGPT Account", "Gemini Primary", "Claude API")) {
                                    name = when (type) {
                                        ProviderType.GEMINI -> "Google Gemini Account"
                                        ProviderType.CLAUDE_API -> "Claude Account"
                                        ProviderType.CHATGPT -> "ChatGPT Account"
                                    }
                                }
                                validationError = null
                            }
                        },
                        enabled = existingProfile == null || existingProfile.providerType == type,
                        label = { Text(type.displayName) },
                        modifier = Modifier.testTag("provider_type_${type.name.lowercase()}"),
                    )
                }
            }

            Text("Connection Mode (API Key Not Required)", style = MaterialTheme.typography.titleSmall)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                allowedModes.forEach { mode ->
                    FilterChip(
                        selected = authMode == mode,
                        onClick = {
                            authMode = mode
                            validationError = null
                        },
                        label = { Text(mode.label) },
                        modifier = Modifier.testTag("auth_mode_${mode.name.lowercase()}"),
                    )
                }
            }

            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth(),
            ) {
                val explanation = when {
                    providerType == ProviderType.GEMINI && authMode == AuthMode.ACCOUNT_SESSION ->
                        "Zero-API-key mode powered by Firebase AI Logic and your signed-in Google account. Works immediately with Gemini 4 Hydrogen and automatic fast fallback—no API key needed."
                    providerType == ProviderType.CLAUDE_API && authMode == AuthMode.WEB_ACCOUNT_PORTAL ->
                        "Uses your official Claude.ai account via 1-tap Official Account Portal handoff (copies conversation context cleanly and opens claude.ai). Never asks for passwords or scrapes cookies. Switch to Optional API Key mode only if you want direct in-app Anthropic API streaming."
                    providerType == ProviderType.CHATGPT && authMode == AuthMode.WEB_ACCOUNT_PORTAL ->
                        "Uses your official ChatGPT.com account via 1-tap Official Account Portal handoff (copies conversation context cleanly and opens chatgpt.com). Never asks for passwords or scrapes cookies. Switch to Optional API Key mode only if you want direct in-app OpenAI API streaming."
                    else ->
                        "Optional power-user API key mode for ${providerType.displayName}. Key is encrypted locally in Android Keystore and transmitted exclusively over HTTPS."
                }
                Text(
                    text = explanation,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(14.dp),
                )
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Account Label") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_name_input"),
            )

            OutlinedTextField(
                value = accountEmail,
                onValueChange = { accountEmail = it },
                label = { Text("Account Email (optional, helps identify multiple accounts)") },
                leadingIcon = { Icon(Icons.Outlined.AccountCircle, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_email_input"),
            )

            if (authMode == AuthMode.API_KEY_OPTIONAL) {
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = {
                        apiKey = it
                        validationError = null
                    },
                    label = {
                        Text(
                            if (hasExistingKey && existingProfile != null) "Replace Optional API Key (blank keeps saved)"
                            else "Optional API Key (${providerType.keyPrefixHint})"
                        )
                    },
                    leadingIcon = { Icon(Icons.Outlined.Key, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(
                                imageVector = if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (showKey) "Hide API key" else "Show API key",
                            )
                        }
                    },
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_api_key_input"),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ExposedDropdownMenuBox(
                    expanded = modelDropdownExpanded,
                    onExpandedChange = { modelDropdownExpanded = !modelDropdownExpanded },
                    modifier = Modifier.weight(1f),
                ) {
                    OutlinedTextField(
                        value = selectedModelId,
                        onValueChange = { selectedModelId = it },
                        label = { Text("Default Model") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = modelDropdownExpanded) },
                        singleLine = true,
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryEditable, enabled = true)
                            .fillMaxWidth()
                            .testTag("profile_model_input"),
                    )
                    ExposedDropdownMenu(
                        expanded = modelDropdownExpanded,
                        onDismissRequest = { modelDropdownExpanded = false },
                    ) {
                        availableModels.forEach { model ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(model.displayName, style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            text = "${model.id}${if (model.isFreeTierEligible) " • Free Eligible" else ""}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                },
                                onClick = {
                                    selectedModelId = model.id
                                    modelDropdownExpanded = false
                                },
                            )
                        }
                    }
                }

                IconButton(
                    onClick = { onRefreshModels(providerType, apiKey.takeIf { it.isNotBlank() }) },
                    modifier = Modifier.testTag("refresh_models_button"),
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Fetch live models")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Enable for Chat & Auto Account Switching", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Priority #$priority (same-provider accounts switch first when a limit is hit)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = isEnabled, onCheckedChange = { isEnabled = it })
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Generation Parameters", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "Temperature: ${String.format(Locale.US, "%.2f", temperature)}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Slider(
                        value = temperature,
                        onValueChange = { temperature = it },
                        valueRange = 0f..(if (providerType == ProviderType.CLAUDE_API) 1f else 2f),
                    )
                    Text(
                        text = "Top-P: ${String.format(Locale.US, "%.2f", topP)}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Slider(
                        value = topP,
                        onValueChange = { topP = it },
                        valueRange = 0.1f..1.0f,
                    )
                    Text(
                        text = "Max Output Tokens: $maxTokens",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Slider(
                        value = maxTokens.toFloat(),
                        onValueChange = { maxTokens = it.toInt() },
                        valueRange = 512f..16384f,
                    )
                }
            }

            if (validationError != null) {
                Text(
                    text = validationError!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            if (lastTestResult != null) {
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (lastTestResult.isSuccess) extended.success.copy(alpha = 0.12f)
                        else extended.danger.copy(alpha = 0.12f)
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = lastTestResult.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (lastTestResult.isSuccess) extended.success else extended.danger,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        val previewProfile = (existingProfile ?: ProviderProfile(
                            id = "preview_test",
                            name = name.ifBlank { providerType.displayName },
                            providerType = providerType,
                            authMode = authMode,
                            accountEmail = accountEmail.ifBlank { null },
                            selectedModelId = selectedModelId,
                            priority = priority,
                        )).copy(
                            name = name.ifBlank { providerType.displayName },
                            authMode = authMode,
                            accountEmail = accountEmail.ifBlank { null },
                            selectedModelId = selectedModelId,
                        )
                        onTestRawConnection(previewProfile, apiKey.takeIf { it.isNotBlank() })
                    },
                    enabled = !isTesting && (authMode != AuthMode.API_KEY_OPTIONAL || apiKey.isNotBlank() || hasExistingKey),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("test_provider_connection_button"),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Outlined.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("Test")
                }

                Button(
                    onClick = {
                        if (name.isBlank()) {
                            validationError = "Enter an account label."
                            return@Button
                        }
                        if (authMode == AuthMode.API_KEY_OPTIONAL && apiKey.isBlank() && !hasExistingKey) {
                            validationError = "Enter an API key or switch to Account / Official Web Portal mode (no API key required)."
                            return@Button
                        }
                        onSave(
                            existingProfile?.id,
                            name.trim(),
                            providerType,
                            authMode,
                            accountEmail.trim().ifBlank { null },
                            if (authMode == AuthMode.API_KEY_OPTIONAL) apiKey.takeIf { it.isNotBlank() } else null,
                            selectedModelId.trim().ifBlank { ModelCatalog.defaultModelId(providerType) },
                            priority,
                            isEnabled,
                            temperature,
                            topP,
                            maxTokens,
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("save_provider_button"),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text("Save Account")
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
