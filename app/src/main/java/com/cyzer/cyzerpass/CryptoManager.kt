package com.cyzer.cyzerpass

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.SecureRandom
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object CryptoManager {
    // Work factor for newly created or rotated vaults. Existing vaults keep the
    // iteration count they were created with (see SecurePrefs.getIterations) so
    // raising this constant never locks out installs created under an older value.
    const val ITERATIONS = 600_000

    // Legacy default for vaults created before iteration count was persisted.
    const val LEGACY_ITERATIONS = 100_000

    // KDF schemes:
    //  - v1 (legacy): PBKDF2 output was used directly as both the AES key and
    //    the stored verifier. That meant backups leaked the AES key.
    //  - v2 (current): PBKDF2 produces 64 bytes: the first 32 are the AES key,
    //    the last 32 are a verifier which is NOT the encryption key.
    // PBKDF2 is defined as a stream of blocks, so a v2 derivation's first 32
    // bytes are identical to a v1 derivation with the same salt/iterations.
    // This lets legacy vaults migrate their verifier without re-encrypting.
    const val KDF_VERSION_LEGACY = 1
    const val KDF_VERSION_CURRENT = 2

    private const val KEY_LENGTH_BITS = 256
    private const val VERIFIER_LENGTH_BYTES = 32
    private const val DERIVED_LENGTH_BYTES = 64
    private const val ALGORITHM = "AES"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val TAG_LENGTH = 128
    private const val IV_LENGTH = 12 // GCM recommended IV length

    /**
     * The AES key and the non-secret-derived verifier produced by one KDF run.
     * [verifier] is safe to persist (and to include in a backup header); it is
     * not sufficient to decrypt the vault.
     */
    data class DerivedKeys(
        val encryptionKey: SecretKey,
        val verifier: ByteArray
    )

    fun generateSalt(): ByteArray {
        val salt = ByteArray(16)
        SecureRandom().nextBytes(salt)
        return salt
    }

    fun deriveKeys(
        password: CharArray,
        salt: ByteArray,
        iterations: Int = ITERATIONS
    ): DerivedKeys {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(password, salt, iterations, DERIVED_LENGTH_BYTES * 8)
        try {
            val material = factory.generateSecret(spec).encoded
            try {
                return DerivedKeys(
                    encryptionKey = SecretKeySpec(
                        material.copyOfRange(0, KEY_LENGTH_BITS / 8),
                        ALGORITHM
                    ),
                    verifier = material.copyOfRange(
                        KEY_LENGTH_BITS / 8,
                        DERIVED_LENGTH_BYTES
                    )
                )
            } finally {
                material.fill(0)
            }
        } finally {
            spec.clearPassword()
        }
    }

    // At 600,000 iterations PBKDF2 takes anywhere from ~0.5s to a few seconds
    // on mobile CPUs - calling deriveKeys() straight from a UI callback blocks
    // the main thread long enough to trigger an ANR. Always derive through
    // this suspend wrapper from a coroutine instead.
    suspend fun deriveKeysSuspending(
        password: CharArray,
        salt: ByteArray,
        iterations: Int = ITERATIONS
    ): DerivedKeys = withContext(Dispatchers.Default) {
        deriveKeys(password, salt, iterations)
    }

    fun encryptionKeyLengthBytes(): Int = KEY_LENGTH_BITS / 8

    fun verifierLengthBytes(): Int = VERIFIER_LENGTH_BYTES

    fun encrypt(data: ByteArray, key: SecretKey): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val encrypted = cipher.doFinal(data)
        // Prepend IV to encrypted data
        return iv + encrypted
    }

    fun decrypt(encryptedData: ByteArray, key: SecretKey): ByteArray {
        require(encryptedData.size > IV_LENGTH) {
            "Encrypted data too short (${encryptedData.size} bytes) to contain a valid IV + ciphertext"
        }
        val iv = encryptedData.sliceArray(0 until IV_LENGTH)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val spec = GCMParameterSpec(TAG_LENGTH, iv)
        cipher.init(Cipher.DECRYPT_MODE, key, spec)
        return cipher.doFinal(encryptedData, IV_LENGTH, encryptedData.size - IV_LENGTH)
    }
}
