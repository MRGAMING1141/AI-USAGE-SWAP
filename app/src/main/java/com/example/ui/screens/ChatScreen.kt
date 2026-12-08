package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.domain.model.AppSettings
import com.example.domain.model.AttachmentMeta
import com.example.domain.model.ChatMessage
import com.example.domain.model.Conversation
import com.example.domain.model.MessageRole
import com.example.domain.model.MessageStatus
import com.example.domain.model.ProviderProfile
import com.example.domain.model.ProviderType
import com.example.ui.components.MarkdownMessageText
import com.example.ui.components.ProviderPillBadge
import com.example.ui.components.SwitchEmblemCanvas
import com.example.ui.theme.LocalExtendedColors
import com.example.ui.viewmodel.ChatUiBanner
import com.example.ui.viewmodel.GenerationState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    activeConversation: Conversation?,
    messages: List<ChatMessage>,
    profiles: List<ProviderProfile>,
    selectedProfile: ProviderProfile?,
    selectedModelId: String?,
    draftSystemPrompt: String,
    pendingAttachments: List<AttachmentMeta>,
    generationState: GenerationState,
    banner: ChatUiBanner?,
    settings: AppSettings,
    isOnline: Boolean,
    showDrawerButton: Boolean,
    onOpenDrawer: () -> Unit,
    onNewChat: () -> Unit,
    onSelectProfile: (ProviderProfile) -> Unit,
    onOpenModelSelector: () -> Unit,
    onOpenAddProvider: () -> Unit,
    onUpdateSystemPrompt: (String) -> Unit,
    onSendMessage: (String) -> Unit,
    onStopGeneration: () -> Unit,
    onRegenerate: (ChatMessage) -> Unit,
    onRetryMessage: (ChatMessage) -> Unit,
    onEditMessage: (ChatMessage, String) -> Unit,
    onAttachImageUri: (Uri) -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onDismissBanner: () -> Unit,
    onOpenOfficialPortal: (ProviderType) -> Unit = {},
) {
    var composerText by remember { mutableStateOf("") }
    var showProfileMenu by remember { mutableStateOf(false) }
    var showSystemPromptSheet by remember { mutableStateOf(false) }
    var editingMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var editDraft by remember { mutableStateOf("") }

    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current

    // Zero-permission Android Photo Picker (Play Policy compliant)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onAttachImageUri(uri)
    }

    LaunchedEffect(messages.size, messages.lastOrNull()?.content?.length, settings.autoScrollEnabled) {
        if (settings.autoScrollEnabled && messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("chat_screen"),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                navigationIcon = {
                    if (showDrawerButton) {
                        IconButton(
                            onClick = onOpenDrawer,
                            modifier = Modifier.testTag("open_drawer_button"),
                        ) {
                            Icon(Icons.Default.Menu, contentDescription = "Open navigation menu")
                        }
                    }
                },
                title = {
                    Box {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .clickable { showProfileMenu = true }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                .testTag("active_provider_selector"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (selectedProfile != null) {
                                ProviderPillBadge(
                                    providerType = selectedProfile.providerType,
                                    label = selectedProfile.name,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Text(
                                    text = (selectedModelId ?: selectedProfile.selectedModelId)
                                        .removePrefix("models/")
                                        .take(18),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            } else {
                                Text(
                                    text = "No Provider Configured",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                imageVector = Icons.Outlined.KeyboardArrowDown,
                                contentDescription = "Switch active provider",
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        DropdownMenu(
                            expanded = showProfileMenu,
                            onDismissRequest = { showProfileMenu = false },
                        ) {
                            if (profiles.isEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("Add your first provider") },
                                    onClick = {
                                        showProfileMenu = false
                                        onOpenAddProvider()
                                    },
                                )
                            } else {
                                profiles.forEach { profile ->
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(
                                                    text = "${profile.name}${if (!profile.isEnabled) " (Disabled)" else ""}",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                )
                                                Text(
                                                    text = "${profile.providerType.shortName} • ${profile.selectedModelId}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        },
                                        onClick = {
                                            showProfileMenu = false
                                            onSelectProfile(profile)
                                        },
                                    )
                                }
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Select Model...") },
                                    onClick = {
                                        showProfileMenu = false
                                        onOpenModelSelector()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Add Provider Profile") },
                                    onClick = {
                                        showProfileMenu = false
                                        onOpenAddProvider()
                                    },
                                )
                            }
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showSystemPromptSheet = true },
                        modifier = Modifier.testTag("system_prompt_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Tune,
                            contentDescription = "Edit system prompt",
                            tint = if (draftSystemPrompt.isNotBlank()) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = onNewChat,
                        modifier = Modifier.testTag("new_chat_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Start new conversation",
                        )
                    }
                },
            )
        },
        bottomBar = {
            ChatComposerBar(
                text = composerText,
                onTextChange = { composerText = it },
                attachments = pendingAttachments,
                isGenerating = generationState.isGenerating,
                onAttachClick = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onRemoveAttachment = onRemoveAttachment,
                onSend = {
                    val toSend = composerText
                    composerText = ""
                    onSendMessage(toSend)
                },
                onStop = onStopGeneration,
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!isOnline) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CloudOff,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "Offline mode — saved conversations remain fully readable & searchable.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (banner != null) {
                ChatStatusBanner(
                    banner = banner,
                    onDismiss = onDismissBanner,
                    onOpenOfficialPortal = onOpenOfficialPortal,
                )
            }

            if (generationState.isGenerating && !generationState.statusDetail.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                    )
                    Text(
                        text = generationState.statusDetail,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (messages.isEmpty()) {
                NewConversationLanding(
                    selectedProfile = selectedProfile,
                    selectedModelId = selectedModelId,
                    hasSystemPrompt = draftSystemPrompt.isNotBlank(),
                    onOpenAddProvider = onOpenAddProvider,
                    onOpenSystemPrompt = { showSystemPromptSheet = true },
                    onPickStarterPrompt = { starter ->
                        composerText = starter
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .widthIn(max = 720.dp),
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .widthIn(max = 760.dp)
                        .testTag("chat_message_list"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(messages, key = { it.id }) { msg ->
                        ChatMessageBubble(
                            message = msg,
                            onCopy = { clipboard.setText(AnnotatedString(msg.content)) },
                            onEdit = if (msg.role == MessageRole.USER) {
                                {
                                    editingMessage = msg
                                    editDraft = msg.content
                                }
                            } else null,
                            onRegenerate = if (msg.role == MessageRole.ASSISTANT && !generationState.isGenerating) {
                                { onRegenerate(msg) }
                            } else null,
                            onRetry = if (msg.status == MessageStatus.ERROR && !generationState.isGenerating) {
                                { onRetryMessage(msg) }
                            } else null,
                        )
                    }
                }
            }
        }
    }

    if (showSystemPromptSheet) {
        var promptDraft by remember(draftSystemPrompt) { mutableStateOf(draftSystemPrompt) }
        ModalBottomSheet(onDismissRequest = { showSystemPromptSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("System Instructions", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "Preserved across both Google Gemini and Anthropic Claude whenever providers switch.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = promptDraft,
                    onValueChange = { promptDraft = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .testTag("system_prompt_input"),
                    placeholder = { Text("e.g., Be concise, prefer Kotlin examples, cite edge cases.") },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = {
                        promptDraft = ""
                        onUpdateSystemPrompt("")
                        showSystemPromptSheet = false
                    }) {
                        Text("Clear")
                    }
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = { showSystemPromptSheet = false }) {
                        Text("Cancel")
                    }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = {
                            onUpdateSystemPrompt(promptDraft)
                            showSystemPromptSheet = false
                        },
                        modifier = Modifier.testTag("save_system_prompt_button"),
                    ) {
                        Text("Save")
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    val msgBeingEdited = editingMessage
    if (msgBeingEdited != null) {
        AlertDialog(
            onDismissRequest = { editingMessage = null },
            title = { Text("Edit Message & Re-run") },
            text = {
                OutlinedTextField(
                    value = editDraft,
                    onValueChange = { editDraft = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_message_input"),
                    minLines = 3,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onEditMessage(msgBeingEdited, editDraft)
                        editingMessage = null
                    },
                    modifier = Modifier.testTag("confirm_edit_message_button"),
                ) {
                    Text("Update & Send")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingMessage = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun NewConversationLanding(
    selectedProfile: ProviderProfile?,
    selectedModelId: String?,
    hasSystemPrompt: Boolean,
    onOpenAddProvider: () -> Unit,
    onOpenSystemPrompt: () -> Unit,
    onPickStarterPrompt: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val starters = remember {
        listOf(
            "Explain Kotlin coroutines structured concurrency with a short code snippet",
            "Draft a crisp product launch checklist for an Android app",
            "Compare SQLite indexing strategies for mobile search performance",
            "Summarize best practices for Android Keystore encryption",
        )
    }

    Column(
        modifier = modifier
            .padding(horizontal = 24.dp, vertical = 20.dp)
            .testTag("new_conversation_view"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        SwitchEmblemCanvas(size = 64.dp)
        Spacer(Modifier.height(16.dp))
        Text(
            text = "What would you like to build?",
            style = MaterialTheme.typography.headlineMedium,
        )
        Spacer(Modifier.height(8.dp))

        if (selectedProfile == null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Connect an AI Account to Start",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "Use your Google Gemini account right away (no API key needed), or connect Claude and ChatGPT accounts for seamless multi-account switching.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = onOpenAddProvider,
                        modifier = Modifier.testTag("empty_state_add_provider_button"),
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add AI Account")
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ProviderPillBadge(
                    providerType = selectedProfile.providerType,
                    label = "${selectedProfile.name} • ${(selectedModelId ?: selectedProfile.selectedModelId)}",
                )
                AssistChip(
                    onClick = onOpenSystemPrompt,
                    label = { Text(if (hasSystemPrompt) "System Prompt On" else "System Prompt") },
                )
            }
        }

        Spacer(Modifier.height(20.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            starters.forEachIndexed { index, prompt ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(16.dp),
                        )
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onPickStarterPrompt(prompt) }
                        .testTag("starter_prompt_$index"),
                ) {
                    Text(
                        text = prompt,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatStatusBanner(
    banner: ChatUiBanner,
    onDismiss: () -> Unit,
    onOpenOfficialPortal: (ProviderType) -> Unit,
) {
    val extended = LocalExtendedColors.current
    val bg = when {
        banner.isError -> extended.danger.copy(alpha = 0.14f)
        banner.isWarning -> extended.warning.copy(alpha = 0.14f)
        else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
    }
    val tint = when {
        banner.isError -> extended.danger
        banner.isWarning -> extended.warning
        else -> MaterialTheme.colorScheme.primary
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(bg)
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .testTag("chat_status_banner"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = if (banner.isError) Icons.Outlined.ErrorOutline else Icons.Outlined.SwapHoriz,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = banner.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Dismiss banner", modifier = Modifier.size(16.dp))
            }
        }
        val portal = banner.portalProviderType
        if (portal != null) {
            OutlinedButton(
                onClick = { onOpenOfficialPortal(portal) },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier.testTag("banner_open_official_portal_button"),
            ) {
                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text("Copy Context & Open Official ${portal.shortName}", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun ChatMessageBubble(
    message: ChatMessage,
    onCopy: () -> Unit,
    onEdit: (() -> Unit)?,
    onRegenerate: (() -> Unit)?,
    onRetry: (() -> Unit)?,
) {
    val isUser = message.role == MessageRole.USER
    val extended = LocalExtendedColors.current
    val timeText = remember(message.timestamp) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestamp))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("message_item_${message.id}"),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
    ) {
        if (!isUser && message.providerType != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 5.dp),
            ) {
                ProviderPillBadge(
                    providerType = message.providerType,
                    label = message.providerDisplayName ?: message.providerType.shortName,
                )
                if (!message.modelId.isNullOrBlank()) {
                    Text(
                        text = message.modelId,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!message.switchedFromProviderName.isNullOrBlank()) {
                    Text(
                        text = "Switched from ${message.switchedFromProviderName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = extended.warning,
                    )
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 20.dp,
                bottomStart = if (isUser) 20.dp else 6.dp,
                bottomEnd = if (isUser) 6.dp else 20.dp,
            ),
            color = if (isUser) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
            modifier = Modifier
                .widthIn(max = 640.dp)
                .then(
                    if (!isUser) {
                        Modifier.border(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp),
                        )
                    } else Modifier
                ),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 15.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (message.attachments.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        message.attachments.forEach { att ->
                            AsyncImage(
                                model = Uri.parse(att.uri),
                                contentDescription = att.displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(88.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            )
                        }
                    }
                }

                if (message.content.isNotBlank()) {
                    if (isUser) {
                        Text(
                            text = message.content,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    } else {
                        MarkdownMessageText(
                            markdown = message.content,
                            textColor = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                } else if (message.status == MessageStatus.STREAMING) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(
                            text = "Thinking...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (message.status == MessageStatus.ERROR && !message.errorMessage.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = extended.danger,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = message.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.danger,
                        )
                    }
                }
            }
        }

        // Message footer: timestamp + actions
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(top = 3.dp, start = 4.dp, end = 4.dp),
        ) {
            Text(
                text = timeText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (message.outputTokens > 0) {
                Text(
                    text = "• ${message.inputTokens + message.outputTokens} tok",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (message.content.isNotBlank()) {
                IconButton(
                    onClick = onCopy,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = "Copy message",
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (onEdit != null) {
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = "Edit message",
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (onRetry != null) {
                TextButton(
                    onClick = onRetry,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.testTag("retry_message_button"),
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Retry", style = MaterialTheme.typography.labelMedium)
                }
            } else if (onRegenerate != null) {
                IconButton(
                    onClick = onRegenerate,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "Regenerate response",
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatComposerBar(
    text: String,
    onTextChange: (String) -> Unit,
    attachments: List<AttachmentMeta>,
    isGenerating: Boolean,
    onAttachClick: () -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .navigationBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (attachments.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    attachments.forEach { att ->
                        Box(modifier = Modifier.size(64.dp)) {
                            AsyncImage(
                                model = Uri.parse(att.uri),
                                contentDescription = att.displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            )
                            IconButton(
                                onClick = { onRemoveAttachment(att.uri) },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Remove attachment",
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(26.dp))
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                IconButton(
                    onClick = onAttachClick,
                    enabled = !isGenerating,
                    modifier = Modifier.testTag("attach_image_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AttachFile,
                        contentDescription = "Attach image",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                OutlinedTextField(
                    value = text,
                    onValueChange = onTextChange,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_composer_input"),
                    placeholder = { Text("Message Claude Switch...") },
                    maxLines = 5,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                        unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                        focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                        unfocusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                    ),
                )

                if (isGenerating) {
                    FilledIconButton(
                        onClick = onStop,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ),
                        modifier = Modifier
                            .padding(end = 4.dp, bottom = 4.dp)
                            .testTag("stop_generation_button"),
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = "Stop generation")
                    }
                } else {
                    val canSend = text.isNotBlank() || attachments.isNotEmpty()
                    FilledIconButton(
                        onClick = onSend,
                        enabled = canSend,
                        modifier = Modifier
                            .padding(end = 4.dp, bottom = 4.dp)
                            .testTag("send_message_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send message")
                    }
                }
            }
        }
    }
}
