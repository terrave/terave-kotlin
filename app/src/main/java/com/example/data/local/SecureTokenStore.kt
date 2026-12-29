package com.example.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts the bearer token using AndroidKeyStore AES-256-GCM and persists the
 * ciphertext in private SharedPreferences. Clears cleanly on logout or 401.
 */
class SecureTokenStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null)
        if (existing is SecretKey) return existing

        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(spec)
            generateKey()
        }
    }

    fun saveSession(token: String, email: String, organisationId: String? = null) {
        runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val encrypted = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
            val iv = cipher.iv
            val editor = prefs.edit()
                .putString(KEY_TOKEN_CT, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                .putString(KEY_TOKEN_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
                .putString(KEY_EMAIL, email)
            if (!organisationId.isNullOrBlank()) {
                editor.putString(KEY_ORG_ID, organisationId)
            } else {
                editor.remove(KEY_ORG_ID)
            }
            editor.apply()
        }.onFailure {
            prefs.edit().remove(KEY_TOKEN_CT).remove(KEY_TOKEN_IV).apply()
        }
    }

    fun readToken(): String? {
        val ctB64 = prefs.getString(KEY_TOKEN_CT, null) ?: return null
        val ivB64 = prefs.getString(KEY_TOKEN_IV, null) ?: return null
        return runCatching {
            val ct = Base64.decode(ctB64, Base64.NO_WRAP)
            val iv = Base64.decode(ivB64, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        }.getOrNull()
    }

    fun readEmail(): String? = prefs.getString(KEY_EMAIL, null)
    fun readOrganisationId(): String? = prefs.getString(KEY_ORG_ID, null)

    fun clear() {
        prefs.edit()
            .remove(KEY_TOKEN_CT)
            .remove(KEY_TOKEN_IV)
            .remove(KEY_EMAIL)
            .remove(KEY_ORG_ID)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "terrave_secure_session"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "terrave_bearer_token_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_TOKEN_CT = "token_ct"
        private const val KEY_TOKEN_IV = "token_iv"
        private const val KEY_EMAIL = "last_email"
        private const val KEY_ORG_ID = "organisation_id"
    }
}
