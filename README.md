# Claude Switch

**By MR_GAMING1141**

Native Android multi-account AI chat client built with Kotlin, Jetpack Compose, Material Design 3, Firebase AI Logic, Google Sign-In (Credential Manager), and Room SQLite.

## Key Capabilities

1. **Zero-API-Key Google Gemini (Account-Based AI)**
   - Sign in with your Google Account via Jetpack Credential Manager (`GetSignInWithGoogleOption`).
   - Chat immediately with **Google Gemini** (`gemini-4-hydrogen`, `gemini-3.5-flash-lite`, `gemini-3.8-flash`, `gemini-4-argon`) via **Firebase AI Logic** (`Firebase.ai` + App Check) with **no API key required**.
   - Automatic split-timeout fallback from `gemini-4-hydrogen` to `gemini-3.5-flash-lite` for reliable responsiveness.

2. **Automatic Multi-Account Switching (Same-Provider First)**
   - Connect multiple accounts across **Google Gemini**, **Claude**, and **ChatGPT**.
   - When an account reaches its usage or rate limit, `ProviderOrchestrator` automatically switches to another eligible connected account from the **same provider first** (and optionally across providers) while preserving full conversation history, system prompt, and attachments.
   - Respects provider `Retry-After` headers and cooldowns; never bypasses provider limits or claims to merge quotas.

3. **Official Provider Compliance (Gemini, Claude & ChatGPT)**
   - **Google Gemini**: Native zero-API-key Google Account mode via Firebase AI Logic, plus optional Google AI Studio API key mode.
   - **Claude**: Official Claude.ai Account Portal 1-tap handoff (copies conversation context cleanly and opens `https://claude.ai`), plus optional Anthropic Console API key streaming. Never collects Claude.ai passwords or extracts browser cookies.
   - **ChatGPT**: Official ChatGPT.com Account Portal 1-tap handoff (copies conversation context cleanly and opens `https://chatgpt.com`), plus optional OpenAI API key streaming. Never collects ChatGPT passwords or scrapes browser sessions.

4. **Save & Update Release APK in Settings (Login & In-App)**
   - Open **Settings** from either the Login screen or inside the app.
   - Tap **Save Release APK to Device** to export the app's `.apk` directly to your chosen device folder via Android SAF (`CreateDocument`) with live progress and zero `REQUEST_INSTALL_PACKAGES` permission.
   - Optionally enter a GitHub repository (`owner/repo`) to check and download newer official HTTPS GitHub Releases.

5. **Security & Local-First Privacy**
   - Local conversations stored privately in Room SQLite (`version = 2` with non-destructive `MIGRATION_1_2`) for offline browsing, search, rename, and JSON backup/restore (secrets excluded).
   - Optional API keys encrypted with AES-256-GCM backed by Android Keystore.
   - Strictly HTTPS-only networking (Network Security Config + OkHttp interceptor) and redacted diagnostic logs.
   - Owner-isolated Firebase Firestore security rules tested against the local Firestore emulator.
