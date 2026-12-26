package com.cyzer.cyzerpass

// password is intentionally String, not CharArray. CharArray would let us
// explicitly wipe() plaintext after use, but String is the pragmatic choice
// here: PasswordEntry is serialized directly via Gson (would need a custom
// TypeAdapter<CharArray> kept in sync across PasswordRepository and
// MainViewModel.changeMasterPassword's separate Gson instances), Compose's
// OutlinedTextField only accepts String so EntryDialog/EntryCard would hold a
// String copy regardless, and a shared wipe() is unsafe unless every consumer
// (ClipboardGuard, autofill) is guaranteed to receive its own CharArray copy
// rather than the live array backing the entry in MainViewModel._entries -
// get that wrong and e.g. a clipboard copy zeroes the vault's in-memory
// password. See ClipboardGuard.copySensitive for the one real long-lived-
// plaintext exposure this audit found; everything else (autofill field
// parsing/save, load/save paths) only holds password strings in
// function/coroutine-local scope.
data class PasswordEntry(
    val id: Long = System.currentTimeMillis(),
    val title: String,
    val username: String = "",
    val password: String = "",
    val notes: String = "",
    // Domain (example.com) or Android package id (com.example.app) this login belongs to. Autofill
    // offers the entry only for an exact domain/subdomain or package match; empty means never.
    val website: String = "",
    val category: String = VaultCategories.LOGINS,
    // Free-text tag shown alongside the built-in Logins/Cards category. This is
    // what "custom category" means now: a tag, not a fourth built-in bucket.
    val customLabel: String? = null,
    val isFavorite: Boolean = false,
    // Card-only fields. Empty for non-card entries.
    val cardHolder: String = "",
    val cardNumber: String = "",
    val cardExpiry: String = "",
    val cardCvv: String = "",
    // TOTP seed for logins: either a Base32 secret or a full otpauth:// URI.
    // Stored only inside the encrypted vault; never sent anywhere.
    val totpSecret: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    // Bumped by VaultSchema.migrate when an entry is rewritten to the current
    // on-disk shape. Missing in pre-2 vaults, so Gson yields 0 and we migrate.
    val schemaVersion: Int = VaultSchema.CURRENT
) {
    val isCard: Boolean
        get() = category.equals(VaultCategories.CARDS, ignoreCase = true)

    val isLogin: Boolean
        get() = !isCard
}

object VaultCategories {
    const val LOGINS = "Logins"
    const val CARDS = "Cards"

    // Legacy category values. Kept so old vaults can be recognised and
    // migrated to tags instead of being silently reclassified.
    const val FAVORITES = "Favorites"
    const val CUSTOM = "Custom"
    const val NOTES = "Notes"

    /** Categories a user can pick directly; everything else is a tag. */
    val SELECTABLE = listOf(LOGINS, CARDS)
}

/** Normalisation and validation rules for custom-category tags. */
object VaultTags {
    const val MAX_LENGTH = 24

    /** Trim and collapse internal whitespace. */
    fun normalize(raw: String): String = raw.trim().replace(Regex("\\s+"), " ")

    /** Case-insensitive comparison key. */
    fun key(raw: String): String = normalize(raw).lowercase()

    fun isBlank(raw: String): Boolean = normalize(raw).isEmpty()

    fun isValid(raw: String): Boolean {
        val normalized = normalize(raw)
        return normalized.isNotEmpty() && normalized.length <= MAX_LENGTH
    }
}

data class CustomTag(
    val label: String,
    val count: Int
)

sealed class CategoryFilter {
    data object All : CategoryFilter()
    data object Logins : CategoryFilter()
    data object Cards : CategoryFilter()
    data object Favorites : CategoryFilter()
    data class Custom(val label: String) : CategoryFilter()

    fun matches(entry: PasswordEntry): Boolean = when (this) {
        All -> true
        Logins -> entry.isLogin
        Cards -> entry.isCard
        Favorites -> entry.isFavorite
        is Custom -> entry.customLabel?.equals(label, ignoreCase = true) == true
    }
}

/**
 * On-disk schema versioning and lazy migration. Vaults written before the
 * tag model stored custom/unknown values directly in [PasswordEntry.category].
 * Those are preserved as [PasswordEntry.customLabel] tags rather than being
 * discarded or silently turned into Logins.
 */
object VaultSchema {
    const val CURRENT = 4

    fun migrate(entries: List<PasswordEntry>): List<PasswordEntry> = entries.map { entry ->
        val normalizedCategory = when {
            entry.category.equals(VaultCategories.LOGINS, ignoreCase = true) -> VaultCategories.LOGINS
            entry.category.equals(VaultCategories.CARDS, ignoreCase = true) -> VaultCategories.CARDS
            else -> null
        }

        // Pre-3 entries had no website; keep autofill working for those whose title is plainly a domain.
        val website = entry.website.takeIf { it.isNotBlank() }
            ?: AutofillMatcher.inferWebsiteFromTitle(entry.title)

        if (normalizedCategory != null) {
            entry.copy(
                category = normalizedCategory,
                website = website,
                customLabel = entry.customLabel
                    ?.let(VaultTags::normalize)
                    ?.takeIf { it.isNotEmpty() },
                schemaVersion = CURRENT
            )
        } else {
            // Unknown legacy category (Notes, Custom, a user label, ...).
            // Preserve it as a tag when it carries information; Favorites is
            // represented by isFavorite and gets no synthetic tag.
            val legacyTag = entry.customLabel?.takeIf { it.isNotBlank() }
                ?: entry.category.takeIf {
                    it.isNotBlank() &&
                        !it.equals(VaultCategories.FAVORITES, ignoreCase = true) &&
                        !it.equals(VaultCategories.CUSTOM, ignoreCase = true)
                }
            entry.copy(
                category = VaultCategories.LOGINS,
                website = website,
                customLabel = legacyTag
                    ?.let(VaultTags::normalize)
                    ?.takeIf { it.isNotEmpty() },
                schemaVersion = CURRENT
            )
        }
    }
}
