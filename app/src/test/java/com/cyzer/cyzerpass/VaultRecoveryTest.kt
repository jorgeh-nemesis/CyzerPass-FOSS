package com.cyzer.cyzerpass

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import javax.crypto.SecretKey

class VaultRecoveryTest {
    private val password = "correct horse battery staple".toCharArray()
    private val salt = ByteArray(16) { (it + 3).toByte() }
    private val key: SecretKey = CryptoManager.deriveKeys(password, salt, 1_000).encryptionKey

    private fun vault(vararg titles: String, key: SecretKey = this.key): ByteArray {
        val entries = titles.map { PasswordEntry(title = it, username = "u", password = "p") }
        val json = VaultSerialization.gson.toJson(entries)
        return CryptoManager.encrypt(json.toByteArray(Charsets.UTF_8), key)
    }

    private fun decode(bytes: ByteArray) = VaultRecovery.decodeVault(bytes, key)

    @Test
    fun healthyVaultLoadsWithoutTouchingTheBackup() {
        val result = VaultRecovery.decodeWithFallback(vault("new"), vault("old"), ::decode)
        assertFalse(result.recoveredFromBackup)
        assertEquals(listOf("new"), result.value.map { it.title })
    }

    @Test
    fun corruptPrimaryFallsBackToThePreviousCopy() {
        val corrupt = vault("new").also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        val result = VaultRecovery.decodeWithFallback(corrupt, vault("old"), ::decode)
        assertTrue(result.recoveredFromBackup)
        assertEquals(listOf("old"), result.value.map { it.title })
    }

    @Test
    fun truncatedPrimaryFallsBackToThePreviousCopy() {
        val truncated = vault("new").copyOf(10)
        val result = VaultRecovery.decodeWithFallback(truncated, vault("old"), ::decode)
        assertTrue(result.recoveredFromBackup)
    }

    @Test
    fun backupUnderAnOlderKeyIsSkippedAndThePrimaryErrorSurfaces() {
        val otherKey = CryptoManager.deriveKeys("old password".toCharArray(), salt, 1_000).encryptionKey
        val corrupt = vault("new").copyOf(10)
        try {
            VaultRecovery.decodeWithFallback(corrupt, vault("old", key = otherKey), ::decode)
            fail("Expected the primary failure to be rethrown")
        } catch (_: Exception) {
            // expected: neither copy is readable with the current key
        }
    }

    @Test
    fun missingBackupRethrowsThePrimaryError() {
        try {
            VaultRecovery.decodeWithFallback(vault("new").copyOf(10), null, ::decode)
            fail("Expected failure")
        } catch (_: Exception) {
        }
    }

    @Test
    fun wrongKeyOnAHealthyVaultIsStillAFailure() {
        val wrong = CryptoManager.deriveKeys("wrong".toCharArray(), salt, 1_000).encryptionKey
        try {
            VaultRecovery.decodeWithFallback(vault("new"), vault("old"), { VaultRecovery.decodeVault(it, wrong) })
            fail("Expected failure with the wrong key")
        } catch (_: Exception) {
        }
    }

    @Test
    fun websiteSurvivesAnEncryptedRoundTripAndOldVaultsGetNoneByDefault() {
        val withSite = PasswordEntry(title = "GitHub", username = "u", password = "p", websites = listOf("github.com"))
        val bytes = CryptoManager.encrypt(
            VaultSerialization.gson.toJson(listOf(withSite)).toByteArray(Charsets.UTF_8), key
        )
        assertEquals(listOf("github.com"), decode(bytes).single().websites)

        val legacyJson = """[{"id":1,"title":"Work email","username":"u","password":"p","schemaVersion":2}]"""
        val legacy = VaultSerialization.gson.fromJson(legacyJson, Array<PasswordEntry>::class.java).toList()
        assertEquals(emptyList<String>(), VaultSchema.migrate(legacy).single().websites)

        val domainTitle = """[{"id":2,"title":"github.com","username":"u","password":"p","schemaVersion":2}]"""
        val migrated = VaultSchema.migrate(
            VaultSerialization.gson.fromJson(domainTitle, Array<PasswordEntry>::class.java).toList()
        )
        assertEquals(listOf("github.com"), migrated.single().websites)
        assertEquals(VaultSchema.CURRENT, migrated.single().schemaVersion)
        assertArrayEquals(arrayOf("github.com"), migrated.flatMap { it.websites }.toTypedArray())
    }
}
