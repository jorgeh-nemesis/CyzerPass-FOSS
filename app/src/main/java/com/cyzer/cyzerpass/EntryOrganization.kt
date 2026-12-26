package com.cyzer.cyzerpass

/**
 * Pure search/sort rules for the vault list. Kept free of Android APIs so the
 * behaviour can be covered by plain JVM unit tests.
 */
object EntryOrganization {

    /** Matches the search box against every non-secret user-facing text field. */
    fun matchesQuery(entry: PasswordEntry, query: String): Boolean {
        if (query.isBlank()) return true
        return entry.title.contains(query, ignoreCase = true) ||
            entry.username.contains(query, ignoreCase = true) ||
            entry.notes.contains(query, ignoreCase = true) ||
            entry.customLabel?.contains(query, ignoreCase = true) == true ||
            entry.websites.any { it.contains(query, ignoreCase = true) } ||
            entry.fullName.contains(query, ignoreCase = true) ||
            entry.email.contains(query, ignoreCase = true) ||
            entry.phone.contains(query, ignoreCase = true) ||
            entry.company.contains(query, ignoreCase = true) ||
            entry.addressLine1.contains(query, ignoreCase = true) ||
            entry.addressLine2.contains(query, ignoreCase = true) ||
            entry.city.contains(query, ignoreCase = true) ||
            entry.state.contains(query, ignoreCase = true) ||
            entry.postalCode.contains(query, ignoreCase = true) ||
            entry.country.contains(query, ignoreCase = true) ||
            entry.customFields.any {
                it.label.contains(query, ignoreCase = true) ||
                    (!it.isSecret && it.value.contains(query, ignoreCase = true))
            }
    }

    /**
     * Entries from a backup that are not already present in [existing]. Entry ids are
     * stable across backups, so anything with a known id is kept as-is on this device.
     */
    fun entriesMissingFrom(existing: List<PasswordEntry>, incoming: List<PasswordEntry>): List<PasswordEntry> {
        val known = existing.mapTo(HashSet()) { it.id }
        return incoming.filter { known.add(it.id) }
    }

    fun sort(entries: List<PasswordEntry>, mode: EntrySort): List<PasswordEntry> = when (mode) {
        EntrySort.MANUAL -> entries
        EntrySort.NAME_AZ -> entries.sortedWith(
            compareBy<PasswordEntry> { it.title.lowercase() }.thenBy { it.id }
        )
        EntrySort.RECENTLY_USED -> entries.sortedWith(
            compareByDescending<PasswordEntry> { it.lastUsedAt }
                .thenByDescending { it.updatedAt.takeIf { t -> t > 0L } ?: it.createdAt }
                .thenBy { it.title.lowercase() }
        )
        EntrySort.RECENTLY_EDITED -> entries.sortedWith(
            compareByDescending<PasswordEntry> { it.updatedAt.takeIf { t -> t > 0L } ?: it.createdAt }
                .thenBy { it.title.lowercase() }
        )
    }
}
