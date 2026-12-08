package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.AppSettings
import com.example.domain.model.FontSizeScale
import com.example.domain.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "claude_switch_settings"
)

class AppSettingsRepository(context: Context) {
    private val dataStore = context.applicationContext.settingsDataStore

    val settingsFlow: Flow<AppSettings> = dataStore.data.map { prefs ->
        AppSettings(
            hasCompletedOnboarding = prefs[KEY_ONBOARDING_DONE] ?: false,
            themeMode = prefs[KEY_THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            fontSizeScale = prefs[KEY_FONT_SCALE]?.let { runCatching { FontSizeScale.valueOf(it) }.getOrNull() }
                ?: FontSizeScale.STANDARD,
            defaultProfileId = prefs[KEY_DEFAULT_PROFILE_ID],
            autoFailoverEnabled = prefs[KEY_AUTO_FAILOVER] ?: true,
            preferSameProviderSwitching = prefs[KEY_PREFER_SAME_PROVIDER] ?: true,
            maxRetries = (prefs[KEY_MAX_RETRIES] ?: 2).coerceIn(0, 5),
            baseRetryDelayMs = (prefs[KEY_BASE_RETRY_DELAY_MS] ?: 1200L).coerceIn(500L, 10000L),
            streamingEnabled = prefs[KEY_STREAMING] ?: true,
            autoScrollEnabled = prefs[KEY_AUTO_SCROLL] ?: true,
            saveDiagnosticLogs = prefs[KEY_SAVE_DIAGNOSTICS] ?: true,
            releaseRepoSlug = prefs[KEY_RELEASE_REPO_SLUG]
                ?.takeIf { it.isNotBlank() && !it.equals("MR-GAMING1141/claude-switch", ignoreCase = true) }
                ?: "",
        )
    }

    suspend fun getSnapshot(): AppSettings = settingsFlow.first()

    suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { it[KEY_ONBOARDING_DONE] = completed }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[KEY_THEME_MODE] = mode.name }
    }

    suspend fun setFontSizeScale(scale: FontSizeScale) {
        dataStore.edit { it[KEY_FONT_SCALE] = scale.name }
    }

    suspend fun setDefaultProfileId(profileId: String?) {
        dataStore.edit {
            if (profileId == null) it.remove(KEY_DEFAULT_PROFILE_ID)
            else it[KEY_DEFAULT_PROFILE_ID] = profileId
        }
    }

    suspend fun setAutoFailoverEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_AUTO_FAILOVER] = enabled }
    }

    suspend fun setPreferSameProviderSwitching(enabled: Boolean) {
        dataStore.edit { it[KEY_PREFER_SAME_PROVIDER] = enabled }
    }

    suspend fun setMaxRetries(retries: Int) {
        dataStore.edit { it[KEY_MAX_RETRIES] = retries.coerceIn(0, 5) }
    }

    suspend fun setBaseRetryDelayMs(delayMs: Long) {
        dataStore.edit { it[KEY_BASE_RETRY_DELAY_MS] = delayMs.coerceIn(500L, 10000L) }
    }

    suspend fun setStreamingEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_STREAMING] = enabled }
    }

    suspend fun setAutoScrollEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_AUTO_SCROLL] = enabled }
    }

    suspend fun setSaveDiagnosticLogs(enabled: Boolean) {
        dataStore.edit { it[KEY_SAVE_DIAGNOSTICS] = enabled }
    }

    suspend fun setReleaseRepoSlug(slug: String) {
        val clean = slug.trim().removePrefix("https://github.com/").trim('/')
        dataStore.edit {
            if (clean.isBlank()) it.remove(KEY_RELEASE_REPO_SLUG)
            else it[KEY_RELEASE_REPO_SLUG] = clean.take(120)
        }
    }

    companion object {
        private val KEY_ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_FONT_SCALE = stringPreferencesKey("font_scale")
        private val KEY_DEFAULT_PROFILE_ID = stringPreferencesKey("default_profile_id")
        private val KEY_AUTO_FAILOVER = booleanPreferencesKey("auto_failover")
        private val KEY_PREFER_SAME_PROVIDER = booleanPreferencesKey("prefer_same_provider_switching")
        private val KEY_MAX_RETRIES = intPreferencesKey("max_retries")
        private val KEY_BASE_RETRY_DELAY_MS = longPreferencesKey("base_retry_delay_ms")
        private val KEY_STREAMING = booleanPreferencesKey("streaming_enabled")
        private val KEY_AUTO_SCROLL = booleanPreferencesKey("auto_scroll_enabled")
        private val KEY_SAVE_DIAGNOSTICS = booleanPreferencesKey("save_diagnostics")
        private val KEY_RELEASE_REPO_SLUG = stringPreferencesKey("release_repo_slug")
    }
}
