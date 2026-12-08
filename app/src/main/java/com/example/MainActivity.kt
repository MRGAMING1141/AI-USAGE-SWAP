package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.update.ApkUpdateManager
import com.example.di.AppContainer
import com.example.domain.model.AppSettings
import com.example.domain.model.ReleaseInfo
import com.example.domain.model.UpdateCheckState
import com.example.security.GoogleAuthManager
import com.example.security.configureAppCheck
import com.example.ui.ClaudeSwitchApp
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.LoginSettingsScreen
import com.example.ui.theme.ClaudeSwitchTheme
import com.example.ui.viewmodel.ClaudeSwitchViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var appContainer: AppContainer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // CRITICAL: Initialize Firebase App Check FIRST before any ViewModel or Firebase AI / Firestore call.
        configureAppCheck(this, intent)
        enableEdgeToEdge()

        appContainer = AppContainer(applicationContext)

        setContent {
            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            val credentialManager = remember(context) { CredentialManager.create(context) }
            val appSettings by appContainer.settingsRepository.settingsFlow.collectAsStateWithLifecycle(
                initialValue = AppSettings()
            )

            var currentUser by remember { mutableStateOf<FirebaseUser?>(Firebase.auth.currentUser) }
            var isAuthLoading by remember { mutableStateOf(Firebase.auth.currentUser == null) }
            var authError by remember { mutableStateOf<String?>(null) }

            // Login-screen Settings & APK saver state (works without signing in)
            var showLoginSettings by remember { mutableStateOf(false) }
            var loginUpdateState by remember { mutableStateOf<UpdateCheckState>(UpdateCheckState.Idle) }
            var isSharingLoginApk by remember { mutableStateOf(false) }
            var pendingLoginRelease by remember { mutableStateOf<ReleaseInfo?>(null) }
            var activeLoginApkJob by remember { mutableStateOf<Job?>(null) }

            val saveLoginLocalApkLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")
            ) { uri ->
                if (uri != null) {
                    activeLoginApkJob?.cancel()
                    activeLoginApkJob = scope.launch {
                        val localRelease = ApkUpdateManager.buildLocalReleaseInfo(
                            context = context,
                            versionName = BuildConfig.VERSION_NAME,
                            repoSlug = appSettings.releaseRepoSlug,
                        )
                        loginUpdateState = UpdateCheckState.Downloading(localRelease, 0L, localRelease.apkSizeBytes)
                        val outputStream = runCatching { context.contentResolver.openOutputStream(uri) }.getOrNull()
                        if (outputStream == null) {
                            loginUpdateState = UpdateCheckState.Error("Could not open the chosen folder to save the APK.")
                            return@launch
                        }
                        val res = appContainer.apkUpdateManager.exportInstalledApkToStream(context, outputStream) { copied, total ->
                            val effectiveTotal = if (total > 0L) total else localRelease.apkSizeBytes
                            loginUpdateState = UpdateCheckState.Downloading(localRelease, copied, effectiveTotal)
                        }
                        res.fold(
                            onSuccess = {
                                loginUpdateState = UpdateCheckState.Downloaded(localRelease, localRelease.apkFileName)
                                Toast.makeText(
                                    context,
                                    "Saved ${localRelease.apkFileName} to your device!",
                                    Toast.LENGTH_LONG,
                                ).show()
                            },
                            onFailure = { err ->
                                loginUpdateState = UpdateCheckState.Error(err.message ?: "Could not save APK to device.")
                            },
                        )
                    }
                }
            }

            val downloadLoginReleaseLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")
            ) { uri ->
                val release = pendingLoginRelease
                pendingLoginRelease = null
                if (uri != null && release != null) {
                    val downloadUrl = release.apkDownloadUrl
                    if (downloadUrl.isNullOrBlank()) {
                        loginUpdateState = UpdateCheckState.Error("This release has no direct .apk asset. Use 'Releases Page' instead.")
                        return@rememberLauncherForActivityResult
                    }
                    activeLoginApkJob?.cancel()
                    activeLoginApkJob = scope.launch {
                        loginUpdateState = UpdateCheckState.Downloading(release, 0L, release.apkSizeBytes)
                        val outputStream = runCatching { context.contentResolver.openOutputStream(uri) }.getOrNull()
                        if (outputStream == null) {
                            loginUpdateState = UpdateCheckState.Error("Could not open the chosen folder to save the APK.")
                            return@launch
                        }
                        val res = appContainer.apkUpdateManager.downloadApkToStream(downloadUrl, outputStream) { downloaded, total ->
                            val effectiveTotal = if (total > 0L) total else release.apkSizeBytes
                            loginUpdateState = UpdateCheckState.Downloading(release, downloaded, effectiveTotal)
                        }
                        res.fold(
                            onSuccess = {
                                loginUpdateState = UpdateCheckState.Downloaded(release, release.apkFileName)
                                Toast.makeText(
                                    context,
                                    "Saved ${release.apkFileName} to your device!",
                                    Toast.LENGTH_LONG,
                                ).show()
                            },
                            onFailure = { err ->
                                loginUpdateState = UpdateCheckState.Error(err.message ?: "APK download failed.")
                            },
                        )
                    }
                }
            }

            DisposableEffect(Unit) {
                val listener = FirebaseAuth.AuthStateListener { auth ->
                    currentUser = auth.currentUser
                    if (auth.currentUser != null) {
                        isAuthLoading = false
                        authError = null
                        showLoginSettings = false
                    }
                }
                Firebase.auth.addAuthStateListener(listener)
                onDispose { Firebase.auth.removeAuthStateListener(listener) }
            }

            LaunchedEffect(Unit) {
                if (Firebase.auth.currentUser == null) {
                    GoogleAuthManager.attemptAutoSignIn(
                        context = context,
                        credentialManager = credentialManager,
                        onAuthSuccess = { user ->
                            currentUser = user
                            isAuthLoading = false
                            authError = null
                        },
                        onUnauthenticated = {
                            isAuthLoading = false
                        },
                        scope = scope,
                    )
                }
            }

            val user = currentUser
            if (user == null) {
                ClaudeSwitchTheme(
                    themeMode = appSettings.themeMode,
                    fontSizeScale = appSettings.fontSizeScale,
                ) {
                    if (showLoginSettings) {
                        LoginSettingsScreen(
                            settings = appSettings,
                            updateState = loginUpdateState,
                            isSharingApk = isSharingLoginApk,
                            onSaveReleaseApkToDevice = {
                                saveLoginLocalApkLauncher.launch(
                                    ApkUpdateManager.localReleaseApkFileName(BuildConfig.VERSION_NAME)
                                )
                            },
                            onShareApk = {
                                if (!isSharingLoginApk) {
                                    isSharingLoginApk = true
                                    scope.launch {
                                        val res = appContainer.apkUpdateManager.prepareShareableApkUri(
                                            context = context,
                                            versionName = BuildConfig.VERSION_NAME,
                                        )
                                        isSharingLoginApk = false
                                        res.fold(
                                            onSuccess = { uri ->
                                                val chooser = ApkUpdateManager.buildShareApkIntent(
                                                    context = context,
                                                    apkUri = uri,
                                                    versionName = BuildConfig.VERSION_NAME,
                                                )
                                                runCatching { context.startActivity(chooser) }.onFailure { err ->
                                                    Toast.makeText(
                                                        context,
                                                        "No app available to share APK: ${err.localizedMessage ?: "error"}",
                                                        Toast.LENGTH_SHORT,
                                                    ).show()
                                                }
                                            },
                                            onFailure = { err ->
                                                loginUpdateState = UpdateCheckState.Error(
                                                    err.message ?: "Could not prepare APK for sharing."
                                                )
                                            },
                                        )
                                    }
                                }
                            },
                            onCheckUpdates = { slug ->
                                scope.launch {
                                    val targetSlug = slug.trim().ifBlank { appSettings.releaseRepoSlug }
                                    appContainer.settingsRepository.setReleaseRepoSlug(targetSlug)
                                    loginUpdateState = UpdateCheckState.Checking
                                    val res = appContainer.apkUpdateManager.fetchLatestRelease(targetSlug)
                                    res.fold(
                                        onSuccess = { release ->
                                            val current = BuildConfig.VERSION_NAME
                                            loginUpdateState = if (ApkUpdateManager.isNewerVersion(current, release.versionName)) {
                                                UpdateCheckState.UpdateAvailable(current, release)
                                            } else {
                                                UpdateCheckState.UpToDate(
                                                    currentVersion = current,
                                                    latestVersion = release.versionName,
                                                    htmlReleaseUrl = release.htmlReleaseUrl,
                                                )
                                            }
                                        },
                                        onFailure = { err ->
                                            loginUpdateState = UpdateCheckState.Error(err.message ?: "Could not check for updates.")
                                        },
                                    )
                                }
                            },
                            onDownloadReleaseApk = { release ->
                                pendingLoginRelease = release
                                downloadLoginReleaseLauncher.launch(release.apkFileName)
                            },
                            onOpenReleasesPage = { url ->
                                if (url.startsWith("https://", ignoreCase = true)) {
                                    runCatching {
                                        val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        context.startActivity(viewIntent)
                                    }.onFailure {
                                        Toast.makeText(context, "No browser available to open $url", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            onSetReleaseRepoSlug = { slug ->
                                scope.launch { appContainer.settingsRepository.setReleaseRepoSlug(slug) }
                            },
                            onSetThemeMode = { mode ->
                                scope.launch { appContainer.settingsRepository.setThemeMode(mode) }
                            },
                            onSetFontScale = { scale ->
                                scope.launch { appContainer.settingsRepository.setFontSizeScale(scale) }
                            },
                            onBack = { showLoginSettings = false },
                        )
                    } else {
                        AuthScreen(
                            isLoading = isAuthLoading,
                            errorMessage = authError,
                            onGoogleSignInClick = {
                                isAuthLoading = true
                                authError = null
                                GoogleAuthManager.onGoogleSignInClicked(
                                    context = context,
                                    credentialManager = credentialManager,
                                    onAuthSuccess = { signedIn ->
                                        currentUser = signedIn
                                        isAuthLoading = false
                                        authError = null
                                    },
                                    onAuthError = { msg ->
                                        isAuthLoading = false
                                        authError = msg
                                    },
                                    scope = scope,
                                    onAuthCancelled = {
                                        isAuthLoading = false
                                    },
                                )
                            },
                            onOpenSettings = { showLoginSettings = true },
                        )
                    }
                }
            } else {
                key(user.uid) {
                    val userViewModel: ClaudeSwitchViewModel = viewModel(
                        key = user.uid,
                        factory = ClaudeSwitchViewModel.Factory(
                            container = appContainer,
                            userId = user.uid,
                            userEmail = user.email,
                            userDisplayName = user.displayName,
                        ),
                    )
                    ClaudeSwitchApp(
                        viewModel = userViewModel,
                        onSwitchOrAddGoogleAccount = { onResult ->
                            GoogleAuthManager.onGoogleSignInClicked(
                                context = context,
                                credentialManager = credentialManager,
                                onAuthSuccess = { signedIn ->
                                    if (signedIn != null) {
                                        currentUser = signedIn
                                        userViewModel.registerConnectedGoogleAccount(
                                            email = signedIn.email,
                                            displayName = signedIn.displayName,
                                        )
                                        onResult("Connected ${signedIn.email ?: "Google account"}.")
                                    }
                                },
                                onAuthError = { err -> onResult(err) },
                                scope = scope,
                                onAuthCancelled = { onResult(null) },
                            )
                        },
                        onSignOut = {
                            GoogleAuthManager.signOutGoogle(
                                credentialManager = credentialManager,
                                scope = scope,
                                onSignOutComplete = {
                                    currentUser = null
                                    isAuthLoading = false
                                },
                            )
                        },
                    )
                }
            }
        }
    }
}
