package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.components.SwitchEmblemCanvas
import com.example.ui.components.SwitchHeroArtBanner
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(
    hasCompletedOnboarding: Boolean,
    onFinished: (Boolean) -> Unit,
) {
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(hasCompletedOnboarding) {
        visible = true
        delay(650)
        onFinished(hasCompletedOnboarding)
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("splash_screen"),
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedVisibility(visible = visible, enter = fadeIn()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    SwitchEmblemCanvas(size = 84.dp)
                    Text(
                        text = "Claude Switch",
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "Multi-Provider Native AI Client",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Text(
                text = "By MR_GAMING1141",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 16.dp),
            )
        }
    }
}

private data class OnboardingPage(
    val icon: ImageVector,
    val badge: String,
    val title: String,
    val body: String,
    val highlight: String,
)

@Composable
fun OnboardingScreen(
    onAddFirstProvider: () -> Unit,
    onContinueToChat: () -> Unit,
) {
    val pages = remember {
        listOf(
            OnboardingPage(
                icon = Icons.Outlined.SwapHoriz,
                badge = "ZERO API KEY REQUIRED",
                title = "Chat instantly with your Google account",
                body = "Start chatting with Google Gemini right away using your signed-in Google account—no API keys or paid API subscriptions required. Add multiple accounts for Gemini, Claude, and ChatGPT in one unified workspace.",
                highlight = "When an account hits a usage limit, Claude Switch automatically switches to another eligible connected account from the same provider without losing chat history.",
            ),
            OnboardingPage(
                icon = Icons.Outlined.VerifiedUser,
                badge = "OFFICIAL ACCOUNT COMPLIANCE",
                title = "Gemini, Claude & ChatGPT — the official way",
                body = "Google Gemini runs natively via your signed-in account. Because Anthropic and OpenAI do not publish third-party native consumer OAuth APIs for Claude.ai or ChatGPT.com, Claude Switch provides 1-tap Official Account Portal handoff with your conversation context copied—plus optional API key support for power users.",
                highlight = "Never asks for consumer passwords, never extracts cookies, and never bypasses provider limits.",
            ),
            OnboardingPage(
                icon = Icons.Outlined.Lock,
                badge = "PRIVATE HISTORY & APK UPDATES",
                title = "Local-first chats, encrypted vault & Release APK updates",
                body = "Your conversations live in a private on-device Room SQLite database so you can browse, search, rename, and export history offline. Check and download the latest Release APK right inside Settings.",
                highlight = "HTTPS-only networking. Optional API keys stay encrypted in Android Keystore and are never exported.",
            ),
        )
    }

    var pageIndex by remember { mutableIntStateOf(0) }
    val current = pages[pageIndex]

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("onboarding_screen"),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .widthIn(max = 600.dp)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SwitchEmblemCanvas(size = 34.dp)
                    Text(
                        text = "Claude Switch",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                TextButton(
                    onClick = onContinueToChat,
                    modifier = Modifier.testTag("onboarding_skip_button"),
                ) {
                    Text("Skip")
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(4.dp))
                SwitchHeroArtBanner(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(
                        imageVector = current.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = current.badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                Text(
                    text = current.title,
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                )

                Text(
                    text = current.body,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = current.highlight,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                pages.indices.forEach { idx ->
                    val active = idx == pageIndex
                    Box(
                        modifier = Modifier
                            .size(width = if (active) 24.dp else 8.dp, height = 8.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant
                            )
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            if (pageIndex < pages.lastIndex) {
                Button(
                    onClick = { pageIndex++ },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("onboarding_next_button"),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text("Continue")
                    Spacer(Modifier.size(8.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onAddFirstProvider,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("onboarding_add_provider_button"),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Text("Configure First Provider")
                    }
                    OutlinedButton(
                        onClick = onContinueToChat,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("onboarding_explore_button"),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Text("Open Workspace Offline")
                    }
                }
            }
        }
    }
}
