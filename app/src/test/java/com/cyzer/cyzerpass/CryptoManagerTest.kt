package com.cyzer.cyzerpass

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.fail
import org.junit.Test
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class CryptoManagerTest {
    private val password = "correct horse battery staple".toCharArray()
    private fun salt() = ByteArray(16) { (it + 1).toByte() }

    @Test
    fun verifier_is_not_the_encryption_key() {
        val keys = CryptoManager.deriveKeys(password, salt(), 1_000)
        assertEquals(32, keys.encryptionKey.encoded.size)
        assertEquals(32, keys.verifier.size)
        assertFalse(keys.verifier.contentEquals(keys.encryptionKey.encoded))
    }

    @Test
    fun v2_encryption_key_matches_legacy_pbkdf2_first_half() {
        // Legacy vaults used a 256-bit PBKDF2 output as the AES key. The v2
        // scheme must keep that exact key so migration needs no re-encryption.
        val spec = PBEKeySpec(password, salt(), 1_000, 256)
        val legacy = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(spec).encoded
        spec.clearPassword()

        val keys = CryptoManager.deriveKeys(password, salt(), 1_000)
        assertArrayEquals(legacy, keys.encryptionKey.encoded)
    }

    @Test
    fun derivation_is_deterministic_and_salt_sensitive() {
        val first = CryptoManager.deriveKeys(password, salt(), 1_000)
        val second = CryptoManager.deriveKeys(password, salt(), 1_000)
        assertArrayEquals(first.encryptionKey.encoded, second.encryptionKey.encoded)
        assertArrayEquals(first.verifier, second.verifier)

        val otherSalt = salt().also { it[0] = (it[0] + 1).toByte() }
        val third = CryptoManager.deriveKeys(password, otherSalt, 1_000)
        assertNotEquals(
            first.encryptionKey.encoded.toList(),
            third.encryptionKey.encoded.toList()
        )
    }

    @Test
    fun encrypt_decrypt_round_trip() {
        val keys = CryptoManager.deriveKeys(password, salt(), 1_000)
        val plaintext = "{\"title\":\"example\"}".toByteArray()
        val encrypted = CryptoManager.encrypt(plaintext, keys.encryptionKey)
        assertFalse(encrypted.contentEquals(plaintext))
        assertArrayEquals(plaintext, CryptoManager.decrypt(encrypted, keys.encryptionKey))
    }

    @Test
    fun tampered_ciphertext_fails_authentication() {
        val keys = CryptoManager.deriveKeys(password, salt(), 1_000)
        val encrypted = CryptoManager.encrypt("secret".toByteArray(), keys.encryptionKey)
        encrypted[encrypted.size - 1] = (encrypted[encrypted.size - 1].toInt() xor 0x01).toByte()
        try {
            CryptoManager.decrypt(encrypted, keys.encryptionKey)
            fail("Tampered ciphertext should not decrypt")
        } catch (_: Exception) {
            // Expected: GCM tag verification fails.
        }
    }

    @Test
    fun too_short_input_is_rejected() {
        val keys = CryptoManager.deriveKeys(password, salt(), 1_000)
        try {
            CryptoManager.decrypt(ByteArray(4), keys.encryptionKey)
            fail("Short input should be rejected before decryption")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }
}
