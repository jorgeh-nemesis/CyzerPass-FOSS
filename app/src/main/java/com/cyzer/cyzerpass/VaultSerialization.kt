package com.cyzer.cyzerpass

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import java.lang.reflect.Type

/**
 * Gson uses Unsafe to instantiate Kotlin data classes, so it does NOT apply
 * Kotlin default parameter values for fields missing from older JSON. That
 * would leave newly added non-null String fields (card number, etc.) as null
 * at runtime even though the type says otherwise.
 *
 * A tolerant deserializer reconstructs entries field-by-field and substitutes
 * safe defaults for anything absent from a legacy vault.
 */
object VaultSerialization {
    val gson: Gson = GsonBuilder()
        .registerTypeAdapter(PasswordEntry::class.java, PasswordEntryDeserializer())
        .create()
}

private class PasswordEntryDeserializer : JsonDeserializer<PasswordEntry> {
    override fun deserialize(
        json: JsonElement,
        typeOfT: Type,
        context: JsonDeserializationContext
    ): PasswordEntry {
        if (!json.isJsonObject) throw JsonParseException("Expected a JSON object entry")
        val o = json.asJsonObject
        val now = System.currentTimeMillis()
        return PasswordEntry(
            id = o.string("id")?.toLongOrNull() ?: now,
            title = o.string("title").orEmpty(),
            username = o.string("username").orEmpty(),
            password = o.string("password").orEmpty(),
            notes = o.string("notes").orEmpty(),
            websites = o.stringList("websites").ifEmpty {
                // Schema < 5 stored a single site in "website".
                listOfNotNull(o.string("website")?.takeIf { it.isNotBlank() })
            },
            hideFromAutofill = o.get("hideFromAutofill")?.takeIf { !it.isJsonNull }?.asBoolean ?: false,
            category = o.string("category") ?: VaultCategories.LOGINS,
            customLabel = o.string("customLabel"),
            isFavorite = o.get("isFavorite")?.takeIf { !it.isJsonNull }?.asBoolean ?: false,
            cardHolder = o.string("cardHolder").orEmpty(),
            cardNumber = o.string("cardNumber").orEmpty(),
            cardExpiry = o.string("cardExpiry").orEmpty(),
            cardCvv = o.string("cardCvv").orEmpty(),
            totpSecret = o.string("totpSecret").orEmpty(),
            customFields = o.customFields(),
            passwordHistory = o.passwordHistory(),
            fullName = o.string("fullName").orEmpty(),
            email = o.string("email").orEmpty(),
            phone = o.string("phone").orEmpty(),
            company = o.string("company").orEmpty(),
            addressLine1 = o.string("addressLine1").orEmpty(),
            addressLine2 = o.string("addressLine2").orEmpty(),
            city = o.string("city").orEmpty(),
            state = o.string("state").orEmpty(),
            postalCode = o.string("postalCode").orEmpty(),
            country = o.string("country").orEmpty(),
            lastUsedAt = o.long("lastUsedAt") ?: 0L,
            updatedAt = o.long("updatedAt") ?: 0L,
            createdAt = o.string("createdAt")?.toLongOrNull() ?: now,
            schemaVersion = o.string("schemaVersion")?.toIntOrNull()
                ?: o.get("schemaVersion")?.takeIf { !it.isJsonNull }?.asInt
                ?: 0
        )
    }

    private fun JsonObject.string(name: String): String? =
        get(name)?.takeIf { !it.isJsonNull }?.asString

    private fun JsonObject.long(name: String): Long? =
        get(name)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asLong }.getOrNull() }

    private fun JsonObject.stringList(name: String): List<String> {
        val array = get(name)?.takeIf { it.isJsonArray }?.asJsonArray ?: return emptyList()
        return array.mapNotNull { element ->
            element.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() }
        }
    }

    private fun JsonObject.customFields(): List<CustomField> {
        val array = get("customFields")?.takeIf { it.isJsonArray }?.asJsonArray ?: return emptyList()
        return array.mapNotNull { element ->
            val obj = element.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
            val label = obj.string("label").orEmpty()
            if (label.isBlank()) return@mapNotNull null
            CustomField(
                label = label,
                value = obj.string("value").orEmpty(),
                isSecret = obj.get("isSecret")?.takeIf { !it.isJsonNull }?.asBoolean ?: false
            )
        }
    }

    private fun JsonObject.passwordHistory(): List<PasswordHistoryItem> {
        val array = get("passwordHistory")?.takeIf { it.isJsonArray }?.asJsonArray ?: return emptyList()
        return array.mapNotNull { element ->
            val obj = element.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
            val password = obj.string("password").orEmpty()
            if (password.isEmpty()) return@mapNotNull null
            val replacedAt = obj.string("replacedAt")?.toLongOrNull()
                ?: obj.get("replacedAt")?.takeIf { it.isJsonPrimitive }?.asLong
                ?: 0L
            PasswordHistoryItem(password = password, replacedAt = replacedAt)
        }
    }
}
