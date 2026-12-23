package com.cyzer.cyzerpass

import com.google.gson.reflect.TypeToken
import javax.crypto.SecretKey

/** Result of decoding a vault, noting whether the previous-copy backup had to be used. */
internal data class DecodedVault<T>(val value: T, val recoveredFromBackup: Boolean)

internal object VaultRecovery {

    /** Decrypts and parses one vault file's bytes, applying the schema migration. */
    fun decodeVault(bytes: ByteArray, key: SecretKey): List<PasswordEntry> {
        val json = CryptoManager.decrypt(bytes, key).toString(Charsets.UTF_8)
        val type = object : TypeToken<List<PasswordEntry>>() {}.type
        val loaded = VaultSerialization.gson.fromJson<List<PasswordEntry>>(json, type) ?: emptyList()
        return VaultSchema.migrate(loaded)
    }

    /**
     * Decodes [primary]; if that fails and a [backup] (the previous copy kept by SecureFile) is
     * present and decodes, returns the backup instead. If both fail, the primary's error is
     * rethrown so callers report the real problem. A backup written under an older master
     * password can't be decrypted with the current key and is simply skipped.
     */
    fun <T> decodeWithFallback(
        primary: ByteArray,
        backup: ByteArray?,
        decode: (ByteArray) -> T
    ): DecodedVault<T> {
        try {
            return DecodedVault(decode(primary), recoveredFromBackup = false)
        } catch (primaryError: Exception) {
            if (backup == null) throw primaryError
            return try {
                DecodedVault(decode(backup), recoveredFromBackup = true)
            } catch (_: Exception) {
                throw primaryError
            }
        }
    }
}
