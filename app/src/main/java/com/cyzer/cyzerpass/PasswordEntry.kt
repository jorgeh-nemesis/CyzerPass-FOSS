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
data class CustomField(
    val label: String,
    val value: String,
    val isSecret: Boolean = false
)

data class PasswordHistoryItem(
    val password: String,
    val replacedAt: Long
)

data class PasswordEntry(
    val id: Long = System.currentTimeMillis(),
    val title: String,
    val username: String = "",
    val password: String = "",
    val notes: String = "",
    // Linked domains (example.com) or Android package ids (com.example.app) for this login.
    // Autofill offers the entry only for an exact domain/subdomain or package match; empty
    // means never. Multiple sites let one login cover several related websites or apps.
    val websites: List<String> = emptyList(),
    // When true the entry is never offered in autofill, even if it has linked sites.
    val hideFromAutofill: Boolean = false,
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
    // Arbitrary label/value pairs for any entry type. Secret values are masked in the UI.
    val customFields: List<CustomField> = emptyList(),
    // Previous passwords for logins; newest first, capped at PasswordHistory.MAX_ITEMS.
    val passwordHistory: List<PasswordHistoryItem> = emptyList(),
    // Identity fields (used by the Identities item type).
    val fullName: String = "",
    val email: String = "",
    val phone: String = "",
    val company: String = "",
    val addressLine1: String = "",
    val addressLine2: String = "",
    val city: String = "",
    val state: String = "",
    val postalCode: String = "",
    val country: String = "",
    // Last time a credential from this entry was copied, filled, or otherwise used.
    // 0 means never used since this metadata was introduced (schema v6).
    val lastUsedAt: Long = 0L,
    // Last time the entry was edited by the user. 0 on entries created before v6.
    val updatedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    // Bumped by VaultSchema.migrate when an entry is rewritten to the current
    // on-disk shape. Missing in pre-2 vaults, so Gson yields 0 and we migrate.
    val schemaVersion: Int = VaultSchema.CURRENT
) {
    val isCard: Boolean
        get() = category.equals(VaultCategories.CARDS, ignoreCase = true)

    val isIdentity: Boolean
        get() = category.equals(VaultCategories.IDENTITIES, ignoreCase = true)

    val isLogin: Boolean
        get() = !isCard && !isIdentity
}

object PasswordHistory {
    const val MAX_ITEMS = 5

    fun capped(items: List<PasswordHistoryItem>): List<PasswordHistoryItem> =
        items.filter { it.password.isNotEmpty() }.take(MAX_ITEMS)

    /**
     * Appends [newPassword]'s predecessor to the history when the password actually changed.
     * When the editor already rewrote the history (for example via Restore), that history is
     * trusted instead of recording a duplicate.
     */
    fun mergeForUpdate(
        existing: PasswordEntry,
        updated: PasswordEntry,
        now: Long = System.currentTimeMillis()
    ): List<PasswordHistoryItem> {
        val incoming = capped(updated.passwordHistory)
        return when {
            updated.password == existing.password -> incoming
            incoming != existing.passwordHistory -> incoming
            existing.password.isEmpty() -> incoming
            else -> (listOf(PasswordHistoryItem(existing.password, now)) + incoming).take(MAX_ITEMS)
        }
    }

    /**
     * Restores the password at [index] in the history. The current password is pushed into
     * the history (newest first) so a restore can itself be undone.
     */
    fun restore(
        entry: PasswordEntry,
        index: Int,
        now: Long = System.currentTimeMillis()
    ): PasswordEntry {
        val item = entry.passwordHistory.getOrNull(index) ?: return entry
        val remaining = entry.passwordHistory.filterIndexed { i, _ -> i != index }
        val current = entry.password
            .takeIf { it.isNotEmpty() }
            ?.let { PasswordHistoryItem(it, now) }
        val history = (listOfNotNull(current) + remaining).take(MAX_ITEMS)
        return entry.copy(password = item.password, passwordHistory = history)
    }
}

object VaultCategories {
    const val LOGINS = "Logins"
    const val CARDS = "Cards"
    const val IDENTITIES = "Identities"

    // Legacy category values. Kept so old vaults can be recognised and
    // migrated to tags instead of being silently reclassified.
    const val FAVORITES = "Favorites"
    const val CUSTOM = "Custom"
    const val NOTES = "Notes"

    /** Categories a user can pick directly; everything else is a tag. */
    val SELECTABLE = listOf(LOGINS, CARDS, IDENTITIES)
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
    data object Identities : CategoryFilter()
    data object Favorites : CategoryFilter()
    data class Custom(val label: String) : CategoryFilter()

    fun matches(entry: PasswordEntry): Boolean = when (this) {
        All -> true
        Logins -> entry.isLogin
        Cards -> entry.isCard
        Identities -> entry.isIdentity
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
    const val CURRENT = 6

    fun migrate(entries: List<PasswordEntry>): List<PasswordEntry> = entries.map { entry ->
        val normalizedCategory = when {
            entry.category.equals(VaultCategories.LOGINS, ignoreCase = true) -> VaultCategories.LOGINS
            entry.category.equals(VaultCategories.CARDS, ignoreCase = true) -> VaultCategories.CARDS
            entry.category.equals(VaultCategories.IDENTITIES, ignoreCase = true) -> VaultCategories.IDENTITIES
            else -> null
        }

        val resolvedCategory = normalizedCategory ?: VaultCategories.LOGINS
        val isLogin = resolvedCategory == VaultCategories.LOGINS

        // Pre-3 entries had no website; keep autofill working for those whose title is plainly a domain.
        val migratedSites = entry.websites
            .mapNotNull { AutofillMatcher.normalizeSite(it).takeIf { site -> site.isNotEmpty() } }
            .distinct()
            .let { sites ->
                if (sites.isEmpty() && entry.schemaVersion < 3 && isLogin) {
                    listOfNotNull(AutofillMatcher.inferWebsiteFromTitle(entry.title).takeIf { it.isNotEmpty() })
                } else {
                    sites
                }
            }
        val websites = if (isLogin) migratedSites else emptyList()
        val customLabel = entry.customLabel
            ?.let(VaultTags::normalize)
            ?.takeIf { it.isNotEmpty() }
        val customFields = entry.customFields
            .map { it.copy(label = it.label.trim(), value = it.value) }
            .filter { it.label.isNotEmpty() }

        if (normalizedCategory != null) {
            entry.copy(
                category = normalizedCategory,
                username = if (isLogin) entry.username else "",
                password = if (isLogin) entry.password else "",
                totpSecret = if (isLogin) entry.totpSecret else "",
                websites = websites,
                hideFromAutofill = if (isLogin) entry.hideFromAutofill else false,
                customLabel = customLabel,
                customFields = customFields,
                passwordHistory = if (isLogin) PasswordHistory.capped(entry.passwordHistory) else emptyList(),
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
                websites = websites,
                hideFromAutofill = entry.hideFromAutofill,
                customLabel = legacyTag
                    ?.let(VaultTags::normalize)
                    ?.takeIf { it.isNotEmpty() },
                customFields = customFields,
                passwordHistory = PasswordHistory.capped(entry.passwordHistory),
                schemaVersion = CURRENT
            )
        }
    }
}
