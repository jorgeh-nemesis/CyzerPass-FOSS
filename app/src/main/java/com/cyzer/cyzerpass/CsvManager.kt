package com.cyzer.cyzerpass

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Local-only CSV import/export for moving off (or onto) other password managers.
 * Nothing here touches the network; the plaintext export is written only to the
 * exact SAF destination the user picks.
 */
object Csv {

    /** RFC 4180 encoder: quotes fields containing separators, quotes or newlines. */
    fun encode(rows: List<List<String>>): String {
        val sb = StringBuilder()
        for (row in rows) {
            row.forEachIndexed { index, field ->
                if (index > 0) sb.append(',')
                val needsQuotes = field.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
                if (needsQuotes) {
                    sb.append('"').append(field.replace("\"", "\"\"")).append('"')
                } else {
                    sb.append(field)
                }
            }
            sb.append("\r\n")
        }
        return sb.toString()
    }

    /**
     * RFC 4180 decoder tolerant of CRLF/LF, a leading BOM, trailing blank lines and
     * unquoted fields. Quoted fields may contain commas, quotes ("") and newlines.
     */
    fun parse(text: String): List<List<String>> {
        val input = text.removePrefix("\uFEFF")
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        var fieldStarted = false

        fun endField() {
            row.add(field.toString())
            field.setLength(0)
            fieldStarted = false
        }

        fun endRow() {
            endField()
            if (row.any { it.isNotBlank() }) rows.add(row)
            row = ArrayList()
        }

        while (i < input.length) {
            val c = input[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < input.length && input[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(c)
                }
            } else {
                when (c) {
                    '"' -> {
                        if (!fieldStarted) {
                            inQuotes = true
                            fieldStarted = true
                        } else {
                            field.append(c)
                        }
                    }
                    ',' -> endField()
                    '\r' -> {
                        if (i + 1 < input.length && input[i + 1] == '\n') i++
                        endRow()
                    }
                    '\n' -> endRow()
                    else -> {
                        field.append(c)
                        fieldStarted = true
                    }
                }
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }
}

data class CsvImportPreview(
    val entries: List<PasswordEntry>,
    val skippedRows: Int,
    /** Rows whose title/username/site/password match an entry already in the vault. */
    val duplicateIndices: Set<Int>
) {
    val total: Int get() = entries.size
    val uniqueIndices: List<Int>
        get() = entries.indices.filter { it !in duplicateIndices }
}

object CsvManager {
    const val EXPORT_HEADER = "name,url,username,password,notes,totp,category,customLabel,cardHolder,cardNumber,cardExpiry,cardCvv"

    private val HEADER_ALIASES: Map<String, List<String>> = mapOf(
        "name" to listOf("name", "title", "account", "title/name"),
        "url" to listOf("url", "website", "login_uri", "login uri", "site", "web site"),
        "username" to listOf("username", "login_username", "user", "login", "login username"),
        "password" to listOf("password", "login_password", "pass", "login password"),
        "notes" to listOf("notes", "note", "comments", "comment"),
        "totp" to listOf("totp", "login_totp", "totp_secret", "otp", "2fa", "totp secret"),
        "category" to listOf("category", "type", "item type"),
        "customLabel" to listOf("customlabel", "custom_label", "custom label", "folder", "tag", "group", "collection"),
        "cardHolder" to listOf("cardholder", "card_holder", "card holder", "holder"),
        "cardNumber" to listOf("cardnumber", "card_number", "card number", "number"),
        "cardExpiry" to listOf("cardexpiry", "card_expiry", "card expiry", "expiry", "expiration"),
        "cardCvv" to listOf("cardcvv", "card_cvv", "card cvv", "cvv", "cvc", "security code")
    )

    /** Plaintext CSV. Callers must show an explicit warning before writing it out. */
    fun export(entries: List<PasswordEntry>): String {
        val rows = ArrayList<List<String>>(entries.size + 1)
        rows += EXPORT_HEADER.split(',')
        for (entry in entries) {
            rows += listOf(
                entry.title,
                entry.website,
                entry.username,
                entry.password,
                entry.notes,
                entry.totpSecret,
                entry.category,
                entry.customLabel.orEmpty(),
                entry.cardHolder,
                entry.cardNumber,
                entry.cardExpiry,
                entry.cardCvv
            )
        }
        return Csv.encode(rows)
    }

    fun suggestedFileName(now: Long = System.currentTimeMillis()): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))
        return "cyzerpass-plaintext-$stamp.csv"
    }

    /**
     * Parses Chrome/Google, Bitwarden and generic/KeePass CSV exports. Unknown columns
     * are ignored; rows without any usable secret material are skipped and counted.
     * [now] is injectable so ids/timestamps are deterministic in tests.
     */
    fun parseImport(
        text: String,
        existing: List<PasswordEntry> = emptyList(),
        now: Long = System.currentTimeMillis()
    ): CsvImportPreview {
        val rows = Csv.parse(text)
        if (rows.isEmpty()) return CsvImportPreview(emptyList(), 0, emptySet())

        val header = rows.first().map { normalizeHeader(it) }
        val columnOf = HashMap<String, Int>()
        for ((field, aliases) in HEADER_ALIASES) {
            val index = header.indexOfFirst { it in aliases }
            if (index >= 0) columnOf[field] = index
        }
        // A usable CSV must at least identify a password or card number.
        if ("password" !in columnOf && "cardNumber" !in columnOf) {
            return CsvImportPreview(emptyList(), rows.size - 1, emptySet())
        }

        val entries = ArrayList<PasswordEntry>()
        val duplicateIndices = HashSet<Int>()
        var skipped = 0
        var index = 0
        for (row in rows.drop(1)) {
            fun cell(field: String): String =
                columnOf[field]?.let { row.getOrNull(it) }?.trim().orEmpty()

            val rawType = cell("category").lowercase()
            val isCard = rawType == "card" || rawType == "credit card" || rawType == "cards" ||
                (rawType.isEmpty() && cell("cardNumber").isNotEmpty() && cell("password").isEmpty())
            // Bitwarden exports notes/identities too; Cyzer Pass doesn't store those as entries.
            if (rawType == "note" || rawType == "secure note" || rawType == "identity") {
                skipped++
                continue
            }

            val password = if (isCard) "" else cell("password")
            val cardNumber = if (isCard) cell("cardNumber").filterNot { it.isWhitespace() } else ""
            val username = if (isCard) "" else cell("username")
            var title = cell("name")
            val rawUrl = cell("url").substringBefore(',').trim()
            val website = if (isCard) "" else normalizeImportedSite(rawUrl)
            if (title.isBlank() && website.isNotBlank()) title = website
            if (title.isBlank() && username.isBlank() && password.isBlank() && cardNumber.isBlank()) {
                skipped++
                continue
            }
            if (!isCard && password.isBlank() && username.isBlank() && website.isBlank()) {
                skipped++
                continue
            }
            // Bitwarden stores card details in a generic `fields` column we don't parse;
            // an "empty card" from such an export isn't useful, so skip it.
            if (isCard && cardNumber.isBlank()) {
                skipped++
                continue
            }

            val rawTotp = if (isCard) "" else cell("totp")
            val totp = if (rawTotp.isNotEmpty() && Totp.isValid(rawTotp)) {
                Totp.normalizeForStorage(rawTotp)
            } else {
                ""
            }
            val tag = cell("customLabel").let(VaultTags::normalize).takeIf { it.isNotEmpty() }
            val entry = PasswordEntry(
                id = now + index,
                title = title.take(512),
                username = username,
                password = password,
                notes = cell("notes"),
                website = website,
                category = if (isCard) VaultCategories.CARDS else VaultCategories.LOGINS,
                customLabel = tag,
                cardHolder = if (isCard) cell("cardHolder") else "",
                cardNumber = cardNumber,
                cardExpiry = if (isCard) cell("cardExpiry") else "",
                cardCvv = if (isCard) cell("cardCvv") else "",
                totpSecret = totp,
                createdAt = now + index,
                schemaVersion = VaultSchema.CURRENT
            )
            val duplicate = existing.any { isDuplicate(it, entry) }
            if (duplicate) duplicateIndices += entries.size
            entries += entry
            index++
        }
        return CsvImportPreview(entries, skipped, duplicateIndices)
    }

    /** Conservative duplicate key: same title and username/website, or identical secret. */
    fun isDuplicate(existing: PasswordEntry, candidate: PasswordEntry): Boolean {
        if (existing.isCard != candidate.isCard) return false
        if (existing.isCard) {
            return candidate.cardNumber.isNotBlank() &&
                existing.cardNumber.filterNot { it.isWhitespace() } == candidate.cardNumber
        }
        if (existing.password.isNotBlank() && existing.password == candidate.password &&
            existing.username.equals(candidate.username, ignoreCase = true) &&
            existing.website.equals(candidate.website, ignoreCase = true)
        ) return true
        return existing.title.equals(candidate.title, ignoreCase = true) &&
            existing.username.equals(candidate.username, ignoreCase = true) &&
            existing.website.equals(candidate.website, ignoreCase = true)
    }

    private fun normalizeHeader(raw: String): String =
        raw.trim().trimStart('\uFEFF').lowercase().replace(Regex("\\s+"), " ")

    private fun normalizeImportedSite(raw: String): String {
        if (raw.isBlank()) return ""
        // Bitwarden uses androidapp://com.example for app-bound logins.
        if (raw.startsWith("androidapp://", ignoreCase = true)) {
            return AutofillMatcher.normalizeSite(raw.substringAfter("://"))
        }
        return AutofillMatcher.normalizeSite(raw)
    }
}
