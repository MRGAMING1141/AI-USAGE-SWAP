package com.example

import com.example.data.update.ApkUpdateManager
import com.example.security.HttpsEnforcementInterceptor
import com.example.security.InMemoryAesCredentialVault
import com.example.security.SecretRedactor
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests for Release APK Update version comparison, repo slug sanitization,
 * AES-GCM credential encryption, secret redaction, and HTTPS enforcement.
 */
class ApkUpdateAndSecurityTest {

    @Test
    fun `ApkUpdateManager compares semantic versions accurately`() {
        assertTrue(ApkUpdateManager.isNewerVersion("1.0", "1.1"))
        assertTrue(ApkUpdateManager.isNewerVersion("1.0.0", "v1.0.1"))
        assertTrue(ApkUpdateManager.isNewerVersion("1.9.9", "2.0.0"))
        assertFalse(ApkUpdateManager.isNewerVersion("1.2.0", "1.2.0"))
        assertFalse(ApkUpdateManager.isNewerVersion("2.0", "1.9.5"))
        assertFalse(ApkUpdateManager.isNewerVersion("1.0", "v1.0.0"))
    }

    @Test
    fun `ApkUpdateManager sanitizes valid GitHub repository slugs and rejects malformed input`() {
        assertEquals(
            "example-owner/example-repo",
            ApkUpdateManager.sanitizeRepoSlug("https://github.com/example-owner/example-repo/")
        )
        assertEquals(
            "example-owner/example-repo",
            ApkUpdateManager.sanitizeRepoSlug("https://www.github.com/example-owner/example-repo/releases/latest")
        )
        assertEquals(
            "example-owner/example-repo",
            ApkUpdateManager.sanitizeRepoSlug("https://github.com/example-owner/example-repo.git")
        )
        assertEquals(
            "example-owner/example-repo",
            ApkUpdateManager.sanitizeRepoSlug("example-owner/example-repo")
        )
        assertNull(ApkUpdateManager.sanitizeRepoSlug(""))
        assertNull(ApkUpdateManager.sanitizeRepoSlug("invalid-no-slash"))
        assertNull(ApkUpdateManager.sanitizeRepoSlug("owner/repo/extra"))
        assertNull(ApkUpdateManager.sanitizeRepoSlug("owner/bad slug!"))
        assertNull(ApkUpdateManager.releasesPageUrl(""))
        assertEquals("ClaudeSwitch-v1.0.apk", ApkUpdateManager.localReleaseApkFileName("1.0"))
    }

    @Test
    fun `AES-GCM encryption, deletion, secret redaction, and HTTPS enforcement work on JVM`() {
        val vault = InMemoryAesCredentialVault()
        val rawKey = "AIzaSyD9876543210FakeTestKey9999"
        vault.saveApiKey("profile-1", rawKey)

        val cipher = vault.getRawCiphertextForTest("profile-1")
        assertNotNull(cipher)
        assertFalse(cipher!!.contains(rawKey))
        assertNotEquals(rawKey, cipher)
        assertEquals(rawKey, vault.getApiKey("profile-1"))

        vault.deleteApiKey("profile-1")
        assertNull(vault.getApiKey("profile-1"))
        assertFalse(vault.hasApiKey("profile-1"))

        val leaked = "Err ?key=AIzaSyD9876543210FakeTestKey9999 sk-ant-api03-secretvalue12345 Bearer eyJhbGciOiJIUzI1NiJ9"
        val safe = SecretRedactor.redact(leaked)
        assertFalse(safe.contains("AIzaSyD9876543210"))
        assertFalse(safe.contains("sk-ant-api03"))
        assertFalse(safe.contains("eyJhbGciOiJIUzI1NiJ9"))

        val client = OkHttpClient.Builder()
            .addInterceptor(HttpsEnforcementInterceptor())
            .build()
        val cleartextReq = Request.Builder().url("http://api.github.com/repos/a/b/releases/latest").build()
        var blocked = false
        try {
            client.newCall(cleartextReq).execute()
        } catch (_: SecurityException) {
            blocked = true
        }
        assertTrue("Expected HttpsEnforcementInterceptor to block cleartext HTTP", blocked)
    }
}
