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
    fun policyRequiresMinimumLength() {
        assertFalse(PasswordPolicy.meetsMinimum("short"))
        assertTrue(PasswordPolicy.meetsMinimum("longenough"))
    }
}
