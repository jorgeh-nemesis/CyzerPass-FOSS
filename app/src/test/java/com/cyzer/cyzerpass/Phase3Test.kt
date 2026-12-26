package com.cyzer.cyzerpass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.security.MessageDigest

class EntryOrganizationTest {
    private val entries = listOf(
        PasswordEntry(id = 1, title = "Zulu", notes = "contains needle", lastUsedAt = 50, updatedAt = 10, createdAt = 5),
        PasswordEntry(id = 2, title = "alpha", lastUsedAt = 0, updatedAt = 30, createdAt = 20),
        PasswordEntry(id = 3, title = "Bravo", lastUsedAt = 90, updatedAt = 0, createdAt = 40),
        PasswordEntry(
            id = 4,
            title = "Mail",
            category = VaultCategories.IDENTITIES,
            fullName = "Ada Lovelace",
            notes = "second needle",
            lastUsedAt = 0,
            updatedAt = 0,
            createdAt = 1
        )
    )

    @Test
    fun searchCoversNotes() {
        assertEquals(listOf(1L, 4L), entries.filter { EntryOrganization.matchesQuery(it, "needle") }.map { it.id })
        assertTrue(EntryOrganization.matchesQuery(entries[3], "lovelace"))
        assertFalse(EntryOrganization.matchesQuery(entries[1], "needle"))
    }

    @Test
    fun searchIgnoresSecretCustomFieldValues() {
        val entry = PasswordEntry(
            id = 9,
            title = "T",
            customFields = listOf(
                CustomField("Token", "hidden-value", isSecret = true),
                CustomField("Recovery", "public-value", isSecret = false)
            )
        )
        assertTrue(EntryOrganization.matchesQuery(entry, "token"))
        assertTrue(EntryOrganization.matchesQuery(entry, "public-value"))
        assertFalse(EntryOrganization.matchesQuery(entry, "hidden-value"))
    }

    @Test
    fun manualSortKeepsStoredOrder() {
        assertEquals(listOf(1L, 2L, 3L, 4L), EntryOrganization.sort(entries, EntrySort.MANUAL).map { it.id })
    }

    @Test
    fun nameSortIsCaseInsensitive() {
        assertEquals(
            listOf(2L, 3L, 4L, 1L),
            EntryOrganization.sort(entries, EntrySort.NAME_AZ).map { it.id }
        )
    }

    @Test
    fun recentlyUsedSortPutsMostRecentlyUsedFirst() {
        assertEquals(
            listOf(3L, 1L, 2L, 4L),
            EntryOrganization.sort(entries, EntrySort.RECENTLY_USED).map { it.id }
        )
    }

    @Test
    fun recentlyEditedSortFallsBackToCreatedAtWhenNeverEdited() {
        // edited: 1 (10), 2 (30), 3 (createdAt 40), 4 (createdAt default? explicit below)
        val list = listOf(
            PasswordEntry(id = 1, title = "A", updatedAt = 10, createdAt = 1),
            PasswordEntry(id = 2, title = "B", updatedAt = 30, createdAt = 2),
            PasswordEntry(id = 3, title = "C", updatedAt = 0, createdAt = 40),
            PasswordEntry(id = 4, title = "D", updatedAt = 50, createdAt = 3)
        )
        assertEquals(
            listOf(4L, 3L, 2L, 1L),
            EntryOrganization.sort(list, EntrySort.RECENTLY_EDITED).map { it.id }
        )
    }

    @Test
    fun mergeKeepsOnlyEntriesMissingFromCurrentVault() {
        val current = listOf(PasswordEntry(id = 1, title = "current"))
        val incoming = listOf(
            PasswordEntry(id = 1, title = "old copy"),
            PasswordEntry(id = 2, title = "new")
        )
        val missing = EntryOrganization.entriesMissingFrom(current, incoming)
        assertEquals(listOf(2L), missing.map { it.id })
        assertEquals("new", missing.single().title)
    }
}

class BackupFormatTest {
    private val password = "backup-secret".toCharArray()
    private val salt = ByteArray(16) { (it + 7).toByte() }
    private val derived = CryptoManager.deriveKeys(password, salt, 1_000)
    private val entries = listOf(
        PasswordEntry(id = 42, title = "GitHub", username = "u", password = "p", websites = listOf("github.com"))
    )
    private val payload = CryptoManager.encrypt(
        VaultSerialization.gson.toJson(entries).toByteArray(Charsets.UTF_8),
        derived.encryptionKey
    )

    @Test
    fun v3BackupCarriesTimestampAndRoundTrips() {
        val bytes = BackupManager.encodeBackup(
            kdfVersion = CryptoManager.KDF_VERSION_CURRENT,
            salt = salt,
            iterations = 1_000,
            verifier = derived.verifier,
            payload = payload,
            createdAt = 1_700_000_000_000L
        )
        val info = BackupManager.parseBackup(bytes)
        assertEquals(3, info.version)
        assertEquals(1_700_000_000_000L, info.createdAt)
        assertTrue(info.requiresPassword)
        assertEquals(entries, BackupManager.decryptEntries(info, password))
    }

    @Test
    fun wrongPasswordReturnsNull() {
        val bytes = BackupManager.encodeBackup(
            kdfVersion = CryptoManager.KDF_VERSION_CURRENT,
            salt = salt,
            iterations = 1_000,
            verifier = derived.verifier,
            payload = payload,
            createdAt = 1L
        )
        val info = BackupManager.parseBackup(bytes)
        assertNull(BackupManager.decryptEntries(info, "wrong".toCharArray()))
        assertNull(BackupManager.decryptEntries(info, null))
    }

    @Test
    fun tamperedBackupIsRejected() {
        val bytes = BackupManager.encodeBackup(
            kdfVersion = CryptoManager.KDF_VERSION_CURRENT,
            salt = salt,
            iterations = 1_000,
            verifier = derived.verifier,
            payload = payload,
            createdAt = 1L
        )
        val tampered = bytes.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        try {
            BackupManager.parseBackup(tampered)
            fail("Expected checksum failure")
        } catch (_: BackupManager.InvalidBackupException) {
        }
    }

    @Test
    fun v2BackupWithoutTimestampStillParsesAndDecrypts() {
        val body = ByteArrayOutputStream().also { out ->
            DataOutputStream(out).use { dos ->
                dos.write("CPBK".toByteArray(Charsets.US_ASCII))
                dos.writeByte(2)
                dos.writeByte(CryptoManager.KDF_VERSION_CURRENT)
                dos.writeByte(salt.size)
                dos.write(salt)
                dos.writeInt(1_000)
                dos.writeByte(derived.verifier.size)
                dos.write(derived.verifier)
                dos.writeInt(payload.size)
                dos.write(payload)
            }
        }.toByteArray()
        val checksum = MessageDigest.getInstance("SHA-256").digest(body)
        val info = BackupManager.parseBackup(body + checksum)
        assertEquals(2, info.version)
        assertNull(info.createdAt)
        assertTrue(info.requiresPassword)
        assertEquals(entries, BackupManager.decryptEntries(info, password))
    }

    @Test
    fun legacyV1BackupNeedsNoPasswordPrompt() {
        val legacyKey = CryptoManager.deriveKeys("legacy".toCharArray(), salt, 500).encryptionKey
        val legacyPayload = CryptoManager.encrypt(
            VaultSerialization.gson.toJson(entries).toByteArray(Charsets.UTF_8),
            legacyKey
        )
        val bytes = ByteArrayOutputStream().also { out ->
            DataOutputStream(out).use { dos ->
                dos.write("CPBK".toByteArray(Charsets.US_ASCII))
                dos.writeByte(1)
                dos.writeByte(salt.size)
                dos.write(salt)
                dos.writeInt(500)
                dos.writeByte(legacyKey.encoded.size)
                dos.write(legacyKey.encoded)
                dos.writeInt(legacyPayload.size)
                dos.write(legacyPayload)
            }
        }.toByteArray()
        val info = BackupManager.parseBackup(bytes)
        assertEquals(1, info.version)
        assertFalse(info.requiresPassword)
        assertNull(info.createdAt)
        assertNotNull(BackupManager.decryptEntries(info, null))
        assertEquals(entries, BackupManager.decryptEntries(info, null))
    }
}
