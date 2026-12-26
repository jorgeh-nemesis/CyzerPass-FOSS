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
    const val EXPORT_HEADER = "name,url,username,password,notes,totp,category,customLabel,cardHolder,cardNumber,cardExpiry,cardCvv," +
        "fullName,email,phone,company,addressLine1,addressLine2,city,state,postalCode,country,customFields"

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
        "cardCvv" to listOf("cardcvv", "card_cvv", "card cvv", "cvv", "cvc", "security code"),
        "fullName" to listOf("fullname", "full_name", "full name", "identity_full_name"),
        "email" to listOf("email", "e-mail", "email address", "identity_email"),
        "phone" to listOf("phone", "telephone", "phone number", "mobile", "identity_phone"),
        "company" to listOf("company", "organization", "identity_company"),
        "addressLine1" to listOf("addressline1", "address_line1", "address line 1", "address1", "address", "identity_address1"),
        "addressLine2" to listOf("addressline2", "address_line2", "address line 2", "address2", "identity_address2"),
        "city" to listOf("city", "identity_city"),
        "state" to listOf("state", "province", "state/province", "identity_state"),
        "postalCode" to listOf("postalcode", "postal_code", "postal code", "zip", "zip code", "identity_postal_code"),
        "country" to listOf("country", "identity_country"),
        "customFields" to listOf("customfields", "custom_fields", "custom fields")
    )

    /** Plaintext CSV. Callers must show an explicit warning before writing it out. */
    fun export(entries: List<PasswordEntry>): String {
        val rows = ArrayList<List<String>>(entries.size + 1)
        rows += EXPORT_HEADER.split(',')
        for (entry in entries) {
            rows += listOf(
                entry.title,
                entry.websites.joinToString("\n"),
                entry.username,
                entry.password,
                entry.notes,
                entry.totpSecret,
                entry.category,
                entry.customLabel.orEmpty(),
                entry.cardHolder,
                entry.cardNumber,
                entry.cardExpiry,
                entry.cardCvv,
                entry.fullName,
                entry.email,
                entry.phone,
                entry.company,
                entry.addressLine1,
                entry.addressLine2,
                entry.city,
                entry.state,
                entry.postalCode,
                entry.country,
                if (entry.customFields.isEmpty()) "" else VaultSerialization.gson.toJson(entry.customFields)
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
        // A usable CSV must at least identify a password, card number or identity field.
        val hasIdentityColumns = listOf("fullName", "email", "phone", "company", "addressLine1")
            .any { it in columnOf }
        if ("password" !in columnOf && "cardNumber" !in columnOf && !hasIdentityColumns) {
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
            val isIdentity = rawType == "identity" || rawType == "identities"
            val isCard = !isIdentity && (rawType == "card" || rawType == "credit card" || rawType == "cards" ||
                (rawType.isEmpty() && cell("cardNumber").isNotEmpty() && cell("password").isEmpty()))
            // Bitwarden secure notes have no Cyzer Pass counterpart.
            if (rawType == "note" || rawType == "secure note") {
                skipped++
                continue
            }

            val password = if (isCard || isIdentity) "" else cell("password")
            val cardNumber = if (isCard) cell("cardNumber").filterNot { it.isWhitespace() } else ""
            val username = if (isCard || isIdentity) "" else cell("username")
            var title = cell("name")
            val rawUrl = cell("url").substringBefore(',').trim()
            val websites = if (isCard || isIdentity) emptyList() else normalizeImportedSites(rawUrl)
            val fullName = if (isIdentity) cell("fullName") else ""
            val email = if (isIdentity) cell("email") else ""
            val phone = if (isIdentity) cell("phone") else ""
            val company = if (isIdentity) cell("company") else ""
            val addressLine1 = if (isIdentity) cell("addressLine1") else ""
            val addressLine2 = if (isIdentity) cell("addressLine2") else ""
            val city = if (isIdentity) cell("city") else ""
            val state = if (isIdentity) cell("state") else ""
            val postalCode = if (isIdentity) cell("postalCode") else ""
            val country = if (isIdentity) cell("country") else ""
            if (title.isBlank() && websites.isNotEmpty()) title = websites.first()
            if (isIdentity && title.isBlank()) {
                title = fullName.ifBlank { email }.ifBlank { phone }.ifBlank { company }
            }
            if (title.isBlank() && username.isBlank() && password.isBlank() && cardNumber.isBlank()) {
                skipped++
                continue
            }
            if (!isCard && !isIdentity && password.isBlank() && username.isBlank() && websites.isEmpty()) {
                skipped++
                continue
            }
            if (isIdentity && title.isBlank() && email.isBlank() && phone.isBlank() &&
                fullName.isBlank() && company.isBlank() && addressLine1.isBlank()
            ) {
                skipped++
                continue
            }
            // Bitwarden stores card details in a generic `fields` column we don't parse;
            // an "empty card" from such an export isn't useful, so skip it.
            if (isCard && cardNumber.isBlank()) {
                skipped++
                continue
            }

            val rawTotp = if (isCard || isIdentity) "" else cell("totp")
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
                websites = websites,
                category = when {
                    isCard -> VaultCategories.CARDS
                    isIdentity -> VaultCategories.IDENTITIES
                    else -> VaultCategories.LOGINS
                },
                customLabel = tag,
                cardHolder = if (isCard) cell("cardHolder") else "",
                cardNumber = cardNumber,
                cardExpiry = if (isCard) cell("cardExpiry") else "",
                cardCvv = if (isCard) cell("cardCvv") else "",
                totpSecret = totp,
                customFields = parseCustomFields(cell("customFields")),
                fullName = fullName,
                email = email,
                phone = phone,
                company = company,
                addressLine1 = addressLine1,
                addressLine2 = addressLine2,
                city = city,
                state = state,
                postalCode = postalCode,
                country = country,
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

    /** Conservative duplicate key: same title and username/sites, or identical secret. */
    fun isDuplicate(existing: PasswordEntry, candidate: PasswordEntry): Boolean {
        if (existing.isCard != candidate.isCard || existing.isIdentity != candidate.isIdentity) return false
        if (existing.isCard) {
            return candidate.cardNumber.isNotBlank() &&
                existing.cardNumber.filterNot { it.isWhitespace() } == candidate.cardNumber
        }
        if (existing.isIdentity) {
            return existing.title.equals(candidate.title, ignoreCase = true) &&
                existing.email.equals(candidate.email, ignoreCase = true)
        }
        val sameSites = sitesKey(existing) == sitesKey(candidate)
        if (existing.password.isNotBlank() && existing.password == candidate.password &&
            existing.username.equals(candidate.username, ignoreCase = true) &&
            sameSites
        ) return true
        return existing.title.equals(candidate.title, ignoreCase = true) &&
            existing.username.equals(candidate.username, ignoreCase = true) &&
            sameSites
    }

    private fun sitesKey(entry: PasswordEntry): Set<String> =
        entry.websites.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()

    private fun parseCustomFields(raw: String): List<CustomField> {
        if (raw.isBlank()) return emptyList()
        val array = runCatching { com.google.gson.JsonParser.parseString(raw) }
            .getOrNull()
            ?.takeIf { it.isJsonArray }
            ?.asJsonArray
            ?: return emptyList()
        return array.mapNotNull { element ->
            val obj = element.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
            val label = obj.get("label")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
            if (label.isEmpty()) return@mapNotNull null
            val value = obj.get("value")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
            val secret = obj.get("isSecret")?.takeIf { it.isJsonPrimitive }?.asBoolean ?: false
            CustomField(label, value, secret)
        }
    }

    private fun normalizeHeader(raw: String): String =
        raw.trim().trimStart('\uFEFF').lowercase().replace(Regex("\\s+"), " ")

    private fun normalizeImportedSites(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        // Multiple linked sites are newline-separated in Cyzer Pass exports; Chrome uses commas.
        return raw.split('\n', ',').mapNotNull { part ->
            val value = part.trim()
            if (value.isEmpty()) return@mapNotNull null
            // Bitwarden uses androidapp://com.example for app-bound logins.
            val site = if (value.startsWith("androidapp://", ignoreCase = true)) {
                AutofillMatcher.normalizeSite(value.substringAfter("://"))
            } else {
                AutofillMatcher.normalizeSite(value)
            }
            site.takeIf { it.isNotEmpty() }
        }.distinct()
    }
}
