package com.cyzer.cyzerpass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.google.gson.reflect.TypeToken

class VaultSchemaTest {

    @Test
    fun legacyNotesCategoryBecomesCustomTag() {
        val legacy = PasswordEntry(
            title = "Bank note",
            username = "",
            password = "",
            category = "Notes",
            schemaVersion = 0
        )
        val migrated = VaultSchema.migrate(listOf(legacy)).single()
        assertEquals(VaultCategories.LOGINS, migrated.category)
        assertEquals("Notes", migrated.customLabel)
        assertEquals(VaultSchema.CURRENT, migrated.schemaVersion)
    }

    @Test
    fun legacyCustomCategoryUsesExistingLabelWhenPresent() {
        val legacy = PasswordEntry(
            title = "Work",
            username = "u",
            password = "p",
            category = "Custom",
            customLabel = "Work Stuff",
            schemaVersion = 0
        )
        val migrated = VaultSchema.migrate(listOf(legacy)).single()
        assertEquals(VaultCategories.LOGINS, migrated.category)
        assertEquals("Work Stuff", migrated.customLabel)
    }

    @Test
    fun legacyFavoritesIsNotTurnedIntoTag() {
        val legacy = PasswordEntry(
            title = "Fav",
            username = "u",
            password = "p",
            category = "Favorites",
            isFavorite = true,
            schemaVersion = 0
        )
        val migrated = VaultSchema.migrate(listOf(legacy)).single()
        assertEquals(VaultCategories.LOGINS, migrated.category)
        assertNull(migrated.customLabel)
        assertTrue(migrated.isFavorite)
    }

    @Test
    fun knownCategoriesArePreserved() {
        val card = PasswordEntry(
            title = "Card",
            username = "",
            password = "",
            category = "Cards",
            schemaVersion = 0
        )
        val migrated = VaultSchema.migrate(listOf(card)).single()
        assertEquals(VaultCategories.CARDS, migrated.category)
        assertNull(migrated.customLabel)
    }

    @Test
    fun tagWhitespaceIsNormalized() {
        val legacy = PasswordEntry(
            title = "T",
            username = "",
            password = "",
            category = "Custom",
            customLabel = "  Work   Stuff  ",
            schemaVersion = 0
        )
        val migrated = VaultSchema.migrate(listOf(legacy)).single()
        assertEquals("Work Stuff", migrated.customLabel)
    }

    @Test
    fun filterCustomMatchesCaseInsensitively() {
        val entry = PasswordEntry(title = "t", customLabel = "Work")
        assertTrue(CategoryFilter.Custom("work").matches(entry))
        assertFalse(CategoryFilter.Custom("home").matches(entry))
    }

    @Test
    fun legacySingleWebsiteMigratesToLinkedSites() {
        val json = """[{"id":1,"title":"GitHub","username":"u","password":"p","website":"github.com","schemaVersion":4}]"""
        val type = object : TypeToken<List<PasswordEntry>>() {}.type
        val entries: List<PasswordEntry> = VaultSerialization.gson.fromJson(json, type)
        assertEquals(listOf("github.com"), entries.single().websites)
        val migrated = VaultSchema.migrate(entries).single()
        assertEquals(listOf("github.com"), migrated.websites)
        assertEquals(VaultSchema.CURRENT, migrated.schemaVersion)
    }

    @Test
    fun identitiesArePreservedAndNeverHaveLoginSecretsOrSites() {
        val identity = PasswordEntry(
            title = "Me",
            category = VaultCategories.IDENTITIES,
            fullName = "Ada",
            email = "ada@example.com",
            password = "should-drop",
            websites = listOf("example.com"),
            passwordHistory = listOf(PasswordHistoryItem("old", 1L)),
            schemaVersion = 4
        )
        val migrated = VaultSchema.migrate(listOf(identity)).single()
        assertEquals(VaultCategories.IDENTITIES, migrated.category)
        assertTrue(migrated.isIdentity)
        assertFalse(migrated.isLogin)
        assertFalse(migrated.isCard)
        assertEquals("Ada", migrated.fullName)
        assertEquals("", migrated.password)
        // Schema migration keeps login-only fields only for logins when normalizing.
        assertEquals(emptyList<String>(), migrated.websites)
        assertTrue(migrated.passwordHistory.isEmpty())
        assertTrue(CategoryFilter.Identities.matches(migrated))
        assertFalse(CategoryFilter.Logins.matches(migrated))
    }

    @Test
    fun customFieldsAndHistorySurviveJsonRoundTrip() {
        val entry = PasswordEntry(
            title = "GitHub",
            username = "u",
            password = "new",
            websites = listOf("github.com"),
            customFields = listOf(CustomField("Recovery", "abc", isSecret = true)),
            passwordHistory = listOf(PasswordHistoryItem("old", 123L)),
            schemaVersion = VaultSchema.CURRENT
        )
        val json = VaultSerialization.gson.toJson(listOf(entry))
        val type = object : TypeToken<List<PasswordEntry>>() {}.type
        val decoded: List<PasswordEntry> = VaultSerialization.gson.fromJson(json, type)
        assertEquals(entry, decoded.single())
    }

    @Test
    fun legacyJsonWithoutNewFieldsDeserializesWithSafeDefaults() {
        // A v1 vault predates schemaVersion and all card fields. Gson's unsafe
        // instantiation would make the String fields null if we didn't use the
        // tolerant deserializer.
        val json = """[{"id":1,"title":"Old","username":"u","password":"p","category":"Logins"}]"""
        val type = object : TypeToken<List<PasswordEntry>>() {}.type
        val entries: List<PasswordEntry> = VaultSerialization.gson.fromJson(json, type)
        val entry = entries.single()
        assertEquals("", entry.cardNumber)
        assertEquals("", entry.cardHolder)
        assertEquals("", entry.cardCvv)
        assertEquals("", entry.totpSecret)
        assertEquals(0, entry.schemaVersion)
        assertTrue(entry.websites.isEmpty())
        assertFalse(entry.hideFromAutofill)
        assertTrue(entry.customFields.isEmpty())
        assertTrue(entry.passwordHistory.isEmpty())
        assertEquals("", entry.fullName)
        assertEquals("", entry.email)
        assertEquals("", entry.phone)
        assertEquals("", entry.company)
        assertEquals("", entry.addressLine1)
        assertEquals("", entry.addressLine2)
        assertEquals("", entry.city)
        assertEquals("", entry.state)
        assertEquals("", entry.postalCode)
        assertEquals("", entry.country)
        assertEquals(0L, entry.lastUsedAt)
        assertEquals(0L, entry.updatedAt)
    }

    @Test
    fun usageMetadataSurvivesRoundTripAndMigration() {
        val entry = PasswordEntry(
            title = "GitHub",
            password = "p",
            websites = listOf("github.com"),
            lastUsedAt = 1_700_000_000_000L,
            updatedAt = 1_700_000_000_500L,
            schemaVersion = VaultSchema.CURRENT
        )
        val json = VaultSerialization.gson.toJson(listOf(entry))
        val type = object : TypeToken<List<PasswordEntry>>() {}.type
        val decoded: List<PasswordEntry> = VaultSerialization.gson.fromJson(json, type)
        assertEquals(entry, decoded.single())
        assertEquals(6, VaultSchema.CURRENT)

        val migrated = VaultSchema.migrate(decoded).single()
        assertEquals(1_700_000_000_000L, migrated.lastUsedAt)
        assertEquals(1_700_000_000_500L, migrated.updatedAt)
    }
}

class PasswordHistoryTest {

    @Test
    fun changingPasswordPushesPreviousIntoHistory() {
        val existing = PasswordEntry(title = "t", password = "one")
        val updated = existing.copy(password = "two")
        val history = PasswordHistory.mergeForUpdate(existing, updated, now = 10L)
        assertEquals(listOf(PasswordHistoryItem("one", 10L)), history)
    }

    @Test
    fun unchangedPasswordDoesNotAddHistory() {
        val existing = PasswordEntry(title = "t", password = "one")
        assertTrue(PasswordHistory.mergeForUpdate(existing, existing.copy(notes = "x")).isEmpty())
    }

    @Test
    fun historyIsCappedAtFiveMostRecent() {
        val existing = PasswordEntry(
            title = "t",
            password = "p1",
            passwordHistory = listOf(
                PasswordHistoryItem("p0", 0L),
                PasswordHistoryItem("p-1", -1L),
                PasswordHistoryItem("p-2", -2L),
                PasswordHistoryItem("p-3", -3L)
            )
        )
        val merged = PasswordHistory.mergeForUpdate(existing, existing.copy(password = "p2"), now = 5L)
        assertEquals(5, merged.size)
        assertEquals("p1", merged.first().password)
        assertEquals(5L, merged.first().replacedAt)
        assertEquals("p-3", merged.last().password)

        val many = (1..8).map { PasswordHistoryItem("p$it", it.toLong()) }
        assertEquals(5, PasswordHistory.capped(many).size)
        assertEquals("p1", PasswordHistory.capped(many).first().password)
        assertEquals("p5", PasswordHistory.capped(many).last().password)
    }

    @Test
    fun restoreDuringEditIsTrustedWithoutDuplicatingCurrent() {
        val existing = PasswordEntry(title = "t", password = "current")
        val restored = PasswordHistory.restore(
            PasswordEntry(title = "t", password = "current", passwordHistory = listOf(PasswordHistoryItem("old", 1L))),
            0,
            now = 7L
        )
        val merged = PasswordHistory.mergeForUpdate(existing, restored, now = 8L)
        assertEquals(listOf(PasswordHistoryItem("current", 7L)), merged)
    }

    @Test
    fun restoringHistorySwapsCurrentPasswordIn() {
        val entry = PasswordEntry(
            title = "t",
            password = "current",
            passwordHistory = listOf(
                PasswordHistoryItem("recent", 2L),
                PasswordHistoryItem("older", 1L)
            )
        )
        val restored = PasswordHistory.restore(entry, 1, now = 9L)
        assertEquals("older", restored.password)
        assertEquals(
            listOf(
                PasswordHistoryItem("current", 9L),
                PasswordHistoryItem("recent", 2L)
            ),
            restored.passwordHistory
        )
    }
}

class VaultTagsTest {

    @Test
    fun normalizeCollapsesWhitespaceAndTrims() {
        assertEquals("Work Stuff", VaultTags.normalize("  Work \t  Stuff "))
    }

    @Test
    fun keyIsCaseInsensitive() {
        assertEquals(VaultTags.key("WORK"), VaultTags.key("work"))
    }

    @Test
    fun oversizedTagsAreInvalid() {
        assertFalse(VaultTags.isValid("x".repeat(VaultTags.MAX_LENGTH + 1)))
        assertTrue(VaultTags.isValid("x".repeat(VaultTags.MAX_LENGTH)))
    }

    @Test
    fun blankTagsAreInvalid() {
        assertFalse(VaultTags.isValid("   "))
    }
}

class PasswordStrengthTest {

    @Test
    fun emptyIsWeak() {
        assertEquals(PasswordStrength.WEAK, PasswordStrengthMeter.evaluate(""))
    }

    @Test
    fun commonPasswordIsWeak() {
        assertEquals(PasswordStrength.WEAK, PasswordStrengthMeter.evaluate("password"))
    }

    @Test
    fun longMixedPasswordIsStrong() {
        assertEquals(
            PasswordStrength.STRONG,
            PasswordStrengthMeter.evaluate("correct-Horse-9-battery-staple")
        )
    }

    @Test
    fun passphrasesMatchCyzerGenEntropy() {
        // Gen: words x log2(2053) bits, with <40 Weak, <60 Fair, <80 Strong, else Very Strong.
        assertEquals(PasswordStrength.WEAK, PasswordStrengthMeter.evaluate("Correct-Horse-Battery"))
        assertEquals(PasswordStrength.WEAK, PasswordStrengthMeter.evaluate("apple-banana-cherry"))
        assertEquals(PasswordStrength.FAIR, PasswordStrengthMeter.evaluate("Correct-Horse-Battery-Staple"))
        assertEquals(PasswordStrength.FAIR, PasswordStrengthMeter.evaluate("apple-banana-cherry-grape-mango"))
        assertEquals(PasswordStrength.GOOD, PasswordStrengthMeter.evaluate("apple-banana-cherry-grape-mango-lemon"))
        assertEquals(
            PasswordStrength.STRONG,
            PasswordStrengthMeter.evaluate("apple-banana-cherry-grape-mango-lemon-peach-plum")
        )
        assertEquals(33.0, PasswordStrengthMeter.estimateBits("Correct-Horse-Battery"), 0.001)
        assertEquals(66.0, PasswordStrengthMeter.estimateBits("cat-dog-fox-owl-hen-cow"), 0.001)
    }

    @Test
    fun randomPasswordsUseLengthTimesLog2Pool() {
        // 8 lowercase: 8 * log2(26) = 37.6 bits -> Weak
        assertEquals(PasswordStrength.WEAK, PasswordStrengthMeter.evaluate("abcdefgh"))
        // 12 chars with lower + upper + digits: 12 * log2(62) = 71.4 bits -> Good
        assertEquals(PasswordStrength.GOOD, PasswordStrengthMeter.evaluate("Abcdefgh1234"))
        // 16 chars with all four classes: 16 * log2(90) = 103.9 bits -> Strong
        assertEquals(PasswordStrength.STRONG, PasswordStrengthMeter.evaluate("Abcdefgh1234!@#$"))
        assertEquals(16 * 6.491853, PasswordStrengthMeter.estimateBits("Abcdefgh1234!@#$"), 0.001)
    }

    @Test
    fun policyRequiresMinimumLength() {
        assertFalse(PasswordPolicy.meetsMinimum("short"))
        assertTrue(PasswordPolicy.meetsMinimum("longenough"))
    }
}
