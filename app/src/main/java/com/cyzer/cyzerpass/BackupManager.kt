package com.cyzer.cyzerpass

import android.content.Context
import android.util.Log
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest

/**
 * Packs the vault's encrypted database together with the KDF salt, iteration
 * count, scheme version, and non-secret verifier into a single self-contained
 * archive, so a backup file alone (without any prior on-device state) is
 * enough to restore and unlock the vault on a fresh install.
 *
 * v2 layout:
 *   MAGIC(4) | VERSION(1) | kdfVersion(1) |
 *   saltLen(1)+salt | iterations(4) |
 *   verifierLen(1)+verifier |
 *   payloadLen(4)+payload | sha256(32)
 *
 * The v2 verifier is the second half of the PBKDF2 output. It is NOT the AES
 * encryption key, so holding a backup no longer lets anyone decrypt it without
 * the master password. A SHA-256 trailer detects truncation/corruption.
 *
 * v1 backups (legacy) are still readable, but their header contains the raw
 * AES key by design. They are migrated to the v2 in-memory scheme on unlock.
 */
object BackupManager {
    private val MAGIC = "CPBK".toByteArray(Charsets.US_ASCII)
    private const val VERSION_LEGACY = 1
    private const val VERSION_CURRENT = 2
    private const val VAULT_FILE_NAME = "passwords.enc"
    private const val CHECKSUM_LENGTH = 32
    private const val MAX_FIELD_LENGTH = 64
    private const val MAX_PAYLOAD_BYTES = 64 * 1024 * 1024

    class InvalidBackupException(message: String) : Exception(message)

    fun createBackup(context: Context): ByteArray? {
        val vaultFile = File(context.filesDir, VAULT_FILE_NAME)
        if (!vaultFile.exists()) return null
        val salt = SecurePrefs.getSalt(context) ?: return null
        val verifier = SecurePrefs.getVerifier(context) ?: return null
        val iterations = SecurePrefs.getIterations(context)
        val kdfVersion = SecurePrefs.getKdfVersion(context)
        // A legacy vault stores the AES key itself as the verifier. Embedding
        // that in a backup would recreate the original key-leak bug, so refuse
        // until the vault has been migrated by a password unlock.
        if (kdfVersion < CryptoManager.KDF_VERSION_CURRENT) return null
        if (vaultFile.length() > MAX_PAYLOAD_BYTES) return null
        val payload = vaultFile.readBytes()

        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { dos ->
            dos.write(MAGIC)
            dos.writeByte(VERSION_CURRENT)
            dos.writeByte(kdfVersion)
            dos.writeByte(salt.size)
            dos.write(salt)
            dos.writeInt(iterations)
            dos.writeByte(verifier.size)
            dos.write(verifier)
            dos.writeInt(payload.size)
            dos.write(payload)
        }
        val body = out.toByteArray()
        val checksum = MessageDigest.getInstance("SHA-256").digest(body)
        return body + checksum
    }

    /**
     * Restores salt/iterations/verifier and the encrypted payload from a backup
     * archive. Returns true on success. The caller is responsible for
     * re-locking the vault afterward since the currently held in-memory key
     * (if any) no longer matches the restored vault.
     */
    fun restoreBackup(context: Context, data: ByteArray): Boolean {
        return try {
            if (data.size < MAGIC.size + 1) {
                throw InvalidBackupException("Backup file is too small")
            }

            // Validate the v2 checksum before trusting any header value.
            val versionProbe = data[MAGIC.size].toInt()
            val body = if (versionProbe == VERSION_CURRENT) {
                if (data.size <= CHECKSUM_LENGTH) {
                    throw InvalidBackupException("Backup file is too small")
                }
                val bodyLength = data.size - CHECKSUM_LENGTH
                val expected = data.copyOfRange(bodyLength, data.size)
                val actual = MessageDigest.getInstance("SHA-256")
                    .digest(data.copyOfRange(0, bodyLength))
                if (!MessageDigest.isEqual(expected, actual)) {
                    throw InvalidBackupException("Backup checksum mismatch")
                }
                data.copyOfRange(0, bodyLength)
            } else {
                data
            }

            DataInputStream(ByteArrayInputStream(body)).use { input ->
                val magic = ByteArray(MAGIC.size)
                input.readFully(magic)
                if (!magic.contentEquals(MAGIC)) {
                    throw InvalidBackupException("Not a Cyzer Pass backup file")
                }
                val version = input.readByte().toInt()

                val salt: ByteArray
                val iterations: Int
                val verifier: ByteArray
                val payload: ByteArray
                val kdfVersion: Int

                when (version) {
                    VERSION_LEGACY -> {
                        kdfVersion = CryptoManager.KDF_VERSION_LEGACY
                        val saltLen = input.readUnsignedByte()
                        salt = readField(input, saltLen)
                        iterations = readIterations(input)
                        val verifierLen = input.readUnsignedByte()
                        verifier = readField(input, verifierLen)
                        payload = readPayload(input)
                    }
                    VERSION_CURRENT -> {
                        kdfVersion = input.readUnsignedByte()
                        if (kdfVersion != CryptoManager.KDF_VERSION_LEGACY &&
                            kdfVersion != CryptoManager.KDF_VERSION_CURRENT
                        ) {
                            throw InvalidBackupException("Unsupported KDF version: $kdfVersion")
                        }
                        val saltLen = input.readUnsignedByte()
                        salt = readField(input, saltLen)
                        iterations = readIterations(input)
                        val verifierLen = input.readUnsignedByte()
                        verifier = readField(input, verifierLen)
                        payload = readPayload(input)
                    }
                    else -> throw InvalidBackupException("Unsupported backup version: $version")
                }

                // Validate field sizes for the current scheme before touching
                // any persisted state.
                if (kdfVersion == CryptoManager.KDF_VERSION_CURRENT) {
                    if (salt.size != 16) throw InvalidBackupException("Invalid salt length")
                    if (verifier.size != CryptoManager.verifierLengthBytes()) {
                        throw InvalidBackupException("Invalid verifier length")
                    }
                }

                val vaultFile = File(context.filesDir, VAULT_FILE_NAME)
                val previousSalt = SecurePrefs.getSalt(context)
                val previousIterations = SecurePrefs.getIterations(context)
                val previousVerifier = SecurePrefs.getVerifier(context)
                val previousKdfVersion = SecurePrefs.getKdfVersion(context)
                val previousBiometric = SecurePrefs.isBiometricEnabled(context)
                val previousEncryptedKey = SecurePrefs.getEncryptedKey(context)

                try {
                    // Write the payload first; SecureFile keeps the previous
                    // vault as .bak until the new bytes are durable.
                    SecureFile.writeAtomic(vaultFile, payload)
                    SecurePrefs.saveSalt(context, salt)
                    SecurePrefs.saveIterations(context, iterations)
                    SecurePrefs.saveVerifier(context, verifier)
                    SecurePrefs.saveKdfVersion(context, kdfVersion)

                    // Any biometric-wrapped key was encrypted under the previous
                    // vault's key; it can't unwrap the restored vault's key.
                    SecurePrefs.setBiometricEnabled(context, false)
                    SecurityManager.deleteBiometricKey()
                    SecurePrefs.saveEncryptedKey(context, ByteArray(0))
                } catch (e: Exception) {
                    // Best-effort rollback so prefs and payload stay in sync
                    // with the vault we had before this restore.
                    runCatching {
                        File(context.filesDir, "$VAULT_FILE_NAME.bak").takeIf { it.exists() }?.let {
                            SecureFile.writeAtomic(vaultFile, it.readBytes())
                        }
                        previousSalt?.let { SecurePrefs.saveSalt(context, it) }
                        SecurePrefs.saveIterations(context, previousIterations)
                        previousVerifier?.let { SecurePrefs.saveVerifier(context, it) }
                        SecurePrefs.saveKdfVersion(context, previousKdfVersion)
                        SecurePrefs.setBiometricEnabled(context, previousBiometric)
                        previousEncryptedKey?.let { SecurePrefs.saveEncryptedKey(context, it) }
                    }
                    throw e
                }
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Restore failed (${e.javaClass.simpleName})")
            false
        }
    }

    private fun readField(input: DataInputStream, length: Int): ByteArray {
        if (length <= 0 || length > MAX_FIELD_LENGTH) {
            throw InvalidBackupException("Invalid field length: $length")
        }
        if (input.available() < length) {
            throw InvalidBackupException("Truncated backup header")
        }
        return ByteArray(length).also { input.readFully(it) }
    }

    private fun readIterations(input: DataInputStream): Int {
        val iterations = input.readInt()
        if (iterations <= 0 || iterations > 10_000_000) {
            throw InvalidBackupException("Invalid iteration count: $iterations")
        }
        return iterations
    }

    private fun readPayload(input: DataInputStream): ByteArray {
        val payloadLen = input.readInt()
        if (payloadLen <= 0 || payloadLen > MAX_PAYLOAD_BYTES) {
            throw InvalidBackupException("Invalid payload size: $payloadLen")
        }
        if (input.available() < payloadLen) {
            throw InvalidBackupException("Truncated backup payload")
        }
        return ByteArray(payloadLen).also { input.readFully(it) }
    }

    private const val TAG = "BackupManager"
}
