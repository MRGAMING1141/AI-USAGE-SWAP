package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import okhttp3.Interceptor
import okhttp3.Response
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object SecretRedactor {
    private val geminiKeyRegex = Regex("AIza[0-9A-Za-z\\-_]{16,}")
    private val anthropicKeyRegex = Regex("sk-ant-[0-9A-Za-z\\-_]{10,}")
    private val genericSecretKeyRegex = Regex("sk-[0-9A-Za-z\\-_]{16,}")
    private val bearerRegex = Regex("(?i)(Bearer\\s+)[0-9A-Za-z\\-._~+/]+=*")
    private val headerKeyRegex = Regex("(?i)((?:x-api-key|x-goog-api-key|api[_-]?key)\\s*[:=]\\s*)[^\\s,;\"'}]+")
    private val queryKeyRegex = Regex("(?i)([?&]key=)[^&\\s]+")

    fun redact(input: String): String {
        if (input.isBlank()) return input
        var sanitized = input
        sanitized = geminiKeyRegex.replace(sanitized, "[REDACTED_GEMINI_KEY]")
        sanitized = anthropicKeyRegex.replace(sanitized, "[REDACTED_CLAUDE_KEY]")
        sanitized = genericSecretKeyRegex.replace(sanitized, "[REDACTED_API_KEY]")
        sanitized = bearerRegex.replace(sanitized, "$1[REDACTED_TOKEN]")
        sanitized = headerKeyRegex.replace(sanitized, "$1[REDACTED]")
        sanitized = queryKeyRegex.replace(sanitized, "$1[REDACTED]")
        return sanitized
    }

    fun maskKeyForDisplay(rawKey: String): String {
        val trimmed = rawKey.trim()
        if (trimmed.length <= 8) return "••••••••"
        return "${trimmed.take(4)}••••••••${trimmed.takeLast(4)}"
    }
}

class HttpsEnforcementInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!request.url.isHttps) {
            throw SecurityException(
                "Blocked non-HTTPS request to ${request.url.host}. Claude Switch enforces HTTPS-only networking."
            )
        }
        return chain.proceed(request)
    }
}

interface CredentialVault {
    fun saveApiKey(profileId: String, apiKey: String)
    fun getApiKey(profileId: String): String?
    fun hasApiKey(profileId: String): Boolean
    fun deleteApiKey(profileId: String)
    fun clearAll()
    fun isKeystoreBacked(): Boolean
}

object AesGcmCryptoEngine {
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val IV_LENGTH_BYTES = 12
    private val secureRandom = SecureRandom()

    fun encrypt(plaintext: String, secretKey: SecretKey): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        // AndroidKeyStore keys generate their own random IV during init(ENCRYPT_MODE)
        val (iv, ciphertext) = try {
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            cipher.iv to cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        } catch (_: Exception) {
            val manualIv = ByteArray(IV_LENGTH_BYTES).also { secureRandom.nextBytes(it) }
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, manualIv))
            manualIv to cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        }
        val ivB64 = encodeBase64(iv)
        val ctB64 = encodeBase64(ciphertext)
        return "$ivB64:$ctB64"
    }

    fun decrypt(payload: String, secretKey: SecretKey): String? {
        val parts = payload.split(":")
        if (parts.size != 2) return null
        return try {
            val iv = decodeBase64(parts[0])
            val ciphertext = decodeBase64(parts[1])
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            val plainBytes = cipher.doFinal(ciphertext)
            String(plainBytes, StandardCharsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    private fun encodeBase64(bytes: ByteArray): String =
        try {
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (_: Throwable) {
            java.util.Base64.getEncoder().encodeToString(bytes)
        }

    private fun decodeBase64(encoded: String): ByteArray =
        try {
            Base64.decode(encoded, Base64.NO_WRAP)
        } catch (_: Throwable) {
            java.util.Base64.getDecoder().decode(encoded)
        }
}

class AndroidKeystoreCredentialVault(context: Context) : CredentialVault {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private var keystoreBacked: Boolean = false
    private val masterKey: SecretKey by lazy { loadOrCreateMasterKey() }

    override fun saveApiKey(profileId: String, apiKey: String) {
        val trimmed = apiKey.trim()
        require(profileId.isNotBlank()) { "Profile ID must not be blank" }
        require(trimmed.isNotBlank()) { "API key must not be blank" }
        val encrypted = AesGcmCryptoEngine.encrypt(trimmed, masterKey)
        prefs.edit().putString(keyFor(profileId), encrypted).apply()
    }

    override fun getApiKey(profileId: String): String? {
        val encrypted = prefs.getString(keyFor(profileId), null) ?: return null
        return AesGcmCryptoEngine.decrypt(encrypted, masterKey)
    }

    override fun hasApiKey(profileId: String): Boolean =
        prefs.contains(keyFor(profileId)) && !getApiKey(profileId).isNullOrBlank()

    override fun deleteApiKey(profileId: String) {
        prefs.edit().remove(keyFor(profileId)).apply()
    }

    override fun clearAll() {
        prefs.edit().clear().apply()
    }

    override fun isKeystoreBacked(): Boolean {
        // Trigger lazy initialization so status reflects actual KeyStore state
        masterKey
        return keystoreBacked
    }

    private fun keyFor(profileId: String): String = "enc_api_key_$profileId"

    private fun loadOrCreateMasterKey(): SecretKey {
        return try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) {
                keystoreBacked = true
                existing
            } else {
                val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
                val spec = KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setRandomizedEncryptionRequired(true)
                    .build()
                keyGen.init(spec)
                keystoreBacked = true
                keyGen.generateKey()
            }
        } catch (_: Exception) {
            // Only reached in JVM/Robolectric test environments lacking AndroidKeyStore provider
            keystoreBacked = false
            val keyGen = KeyGenerator.getInstance("AES")
            keyGen.init(256)
            keyGen.generateKey()
        }
    }

    companion object {
        const val PREFS_NAME = "claude_switch_secure_vault"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "claude_switch_master_aes_v1"
    }
}

class InMemoryAesCredentialVault : CredentialVault {
    private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val encryptedStore = mutableMapOf<String, String>()

    override fun saveApiKey(profileId: String, apiKey: String) {
        require(profileId.isNotBlank())
        require(apiKey.trim().isNotBlank())
        encryptedStore[profileId] = AesGcmCryptoEngine.encrypt(apiKey.trim(), key)
    }

    override fun getApiKey(profileId: String): String? {
        val raw = encryptedStore[profileId] ?: return null
        return AesGcmCryptoEngine.decrypt(raw, key)
    }

    override fun hasApiKey(profileId: String): Boolean = encryptedStore.containsKey(profileId)

    override fun deleteApiKey(profileId: String) {
        encryptedStore.remove(profileId)
    }

    override fun clearAll() {
        encryptedStore.clear()
    }

    override fun isKeystoreBacked(): Boolean = false

    fun getRawCiphertextForTest(profileId: String): String? = encryptedStore[profileId]
}
