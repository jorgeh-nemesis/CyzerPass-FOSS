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
            website = o.string("website").orEmpty(),
            category = o.string("category") ?: VaultCategories.LOGINS,
            customLabel = o.string("customLabel"),
            isFavorite = o.get("isFavorite")?.takeIf { !it.isJsonNull }?.asBoolean ?: false,
            cardHolder = o.string("cardHolder").orEmpty(),
            cardNumber = o.string("cardNumber").orEmpty(),
            cardExpiry = o.string("cardExpiry").orEmpty(),
            cardCvv = o.string("cardCvv").orEmpty(),
            totpSecret = o.string("totpSecret").orEmpty(),
            createdAt = o.string("createdAt")?.toLongOrNull() ?: now,
            schemaVersion = o.string("schemaVersion")?.toIntOrNull()
                ?: o.get("schemaVersion")?.takeIf { !it.isJsonNull }?.asInt
                ?: 0
        )
    }

    private fun JsonObject.string(name: String): String? =
        get(name)?.takeIf { !it.isJsonNull }?.asString
}
