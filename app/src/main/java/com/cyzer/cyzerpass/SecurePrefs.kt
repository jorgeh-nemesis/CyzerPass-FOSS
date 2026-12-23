@file:Suppress("DEPRECATION")

package com.cyzer.cyzerpass

import android.content.Context
import android.util.Base64
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

object SecurePrefs {
    private const val PREFS_NAME = "secure_prefs"
    private const val KEY_SALT = "salt"
    private const val KEY_VERIFIER = "verifier"
    private const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
    private const val KEY_ENCRYPTED_KEY = "encrypted_key"
    private const val KEY_ITERATIONS = "kdf_iterations"
    private const val KEY_KDF_VERSION = "kdf_version"
    private const val KEY_FAILED_ATTEMPTS = "failed_attempts"
    private const val KEY_LOCKOUT_UNTIL = "lockout_until"
    private const val KEY_LOCKOUT_ELAPSED_UNTIL = "lockout_elapsed_until"
    private const val KEY_LOCKOUT_BOOT = "lockout_boot_count"

    @Suppress("DEPRECATION")
    private fun getPrefs(context: Context) = EncryptedSharedPreferences.create(
        context,
        PREFS_NAME,
        MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun saveSalt(context: Context, salt: ByteArray) {
        getPrefs(context).edit { putString(KEY_SALT, encodeBytes(salt)) }
    }

    fun getSalt(context: Context): ByteArray? {
        val saltStr = getPrefs(context).getString(KEY_SALT, null) ?: return null
        return decodeBytes(saltStr)
    }

    fun saveVerifier(context: Context, verifier: ByteArray) {
        getPrefs(context).edit { putString(KEY_VERIFIER, encodeBytes(verifier)) }
    }

    fun getVerifier(context: Context): ByteArray? {
        val verifierStr = getPrefs(context).getString(KEY_VERIFIER, null) ?: return null
        return decodeBytes(verifierStr)
    }

    fun saveIterations(context: Context, iterations: Int) {
        getPrefs(context).edit { putInt(KEY_ITERATIONS, iterations) }
    }

    // Vaults created before this field existed derived their key with
    // CryptoManager.LEGACY_ITERATIONS, so that's the safe fallback.
    fun getIterations(context: Context): Int {
        return getPrefs(context).getInt(KEY_ITERATIONS, CryptoManager.LEGACY_ITERATIONS)
    }

    // Missing means the vault predates the split key/verifier scheme. Those
    // vaults are migrated to the current scheme on the next successful unlock.
    fun getKdfVersion(context: Context): Int {
        return getPrefs(context).getInt(KEY_KDF_VERSION, CryptoManager.KDF_VERSION_LEGACY)
    }

    fun saveKdfVersion(context: Context, version: Int) {
        getPrefs(context).edit { putInt(KEY_KDF_VERSION, version) }
    }

    fun isBiometricEnabled(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_BIOMETRIC_ENABLED, false)
    }

    fun setBiometricEnabled(context: Context, enabled: Boolean) {
        getPrefs(context).edit { putBoolean(KEY_BIOMETRIC_ENABLED, enabled) }
    }

    fun saveEncryptedKey(context: Context, encryptedKey: ByteArray) {
        getPrefs(context).edit { putString(KEY_ENCRYPTED_KEY, encodeBytes(encryptedKey)) }
    }

    fun getEncryptedKey(context: Context): ByteArray? {
        val keyStr = getPrefs(context).getString(KEY_ENCRYPTED_KEY, null) ?: return null
        return decodeBytes(keyStr)
    }

    fun getFailedAttempts(context: Context): Int {
        return getPrefs(context).getInt(KEY_FAILED_ATTEMPTS, 0)
    }

    fun setFailedAttempts(context: Context, attempts: Int) {
        getPrefs(context).edit { putInt(KEY_FAILED_ATTEMPTS, attempts) }
    }

    fun getLockoutUntil(context: Context): Long {
        return getPrefs(context).getLong(KEY_LOCKOUT_UNTIL, 0L)
    }

    fun setLockoutUntil(context: Context, until: Long) {
        getPrefs(context).edit { putLong(KEY_LOCKOUT_UNTIL, until) }
    }

    fun getLockoutElapsedUntil(context: Context): Long {
        return getPrefs(context).getLong(KEY_LOCKOUT_ELAPSED_UNTIL, 0L)
    }

    fun setLockoutElapsedUntil(context: Context, until: Long) {
        getPrefs(context).edit { putLong(KEY_LOCKOUT_ELAPSED_UNTIL, until) }
    }

    fun getLockoutBootCount(context: Context): Int {
        return getPrefs(context).getInt(KEY_LOCKOUT_BOOT, 0)
    }

    fun setLockoutBootCount(context: Context, bootCount: Int) {
        getPrefs(context).edit { putInt(KEY_LOCKOUT_BOOT, bootCount) }
    }

    private fun encodeBytes(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    // Values are always written as Base64 (see encodeBytes). The pre-1.0.3 comma-joined decimal
    // format is no longer read; a value that is not valid Base64 fails loudly instead of being
    // reinterpreted.
    private fun decodeBytes(value: String): ByteArray = Base64.decode(value, Base64.NO_WRAP)
}