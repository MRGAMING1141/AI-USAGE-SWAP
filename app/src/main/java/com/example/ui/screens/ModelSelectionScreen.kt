package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import com.example.domain.model.AIModelInfo
import com.example.domain.model.ProviderType
import com.example.ui.components.ProviderPillBadge
import com.example.ui.theme.LocalExtendedColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelSelectionScreen(
    discoveredModels: Map<ProviderType, List<AIModelInfo>>,
    activeModelId: String?,
    activeProviderType: ProviderType?,
    onSelectModel: (AIModelInfo) -> Unit,
    onRefreshModels: (ProviderType) -> Unit,
    onBack: () -> Unit,
) {
    var filterProvider by remember { mutableStateOf(activeProviderType) }
    var search by remember { mutableStateOf("") }
    val extended = LocalExtendedColors.current

    val models = remember(discoveredModels, filterProvider, search) {
        val all = if (filterProvider != null) {
            discoveredModels[filterProvider].orEmpty()
        } else {
            discoveredModels.values.flatten()
        }
        if (search.isBlank()) all
        else all.filter {
            it.displayName.contains(search, ignoreCase = true) ||
                it.id.contains(search, ignoreCase = true)
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("model_selection_screen"),
        topBar = {
            TopAppBar(
                title = { Text("Model Selection") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            if (filterProvider != null) onRefreshModels(filterProvider!!)
                            else ProviderType.entries.forEach { onRefreshModels(it) }
                        }
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh live model list")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Filter models...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = filterProvider == null,
                    onClick = { filterProvider = null },
                    label = { Text("All") },
                )
                ProviderType.entries.forEach { type ->
                    FilterChip(
                        selected = filterProvider == type,
                        onClick = { filterProvider = type },
                        label = { Text(type.shortName) },
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(models, key = { "${it.providerType.name}_${it.id}" }) { model ->
                    val isSelected = model.id == activeModelId
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            else MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (isSelected) Modifier.border(
                                    1.5.dp,
                                    MaterialTheme.colorScheme.primary,
                                    RoundedCornerShape(16.dp),
                                ) else Modifier
                            )
                            .clickable { onSelectModel(model) }
                            .testTag("model_item_${model.id}"),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(model.displayName, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        model.id,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (isSelected) {
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = "Selected model",
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            Text(
                                text = model.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ProviderPillBadge(model.providerType)
                                if (model.isFreeTierEligible) {
                                    AssistChip(
                                        onClick = {},
                                        label = { Text("Free Tier Eligible", color = extended.success) },
                                    )
                                }
                            }
                            Text(
                                text = "Context: ${model.contextWindowTokens / 1000}K • Max out: ${model.maxOutputTokens / 1000}K" +
                                    "${if (model.supportsVision) " • Vision" else ""}" +
                                    "${if (model.supportsStreaming) " • Streaming" else ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
