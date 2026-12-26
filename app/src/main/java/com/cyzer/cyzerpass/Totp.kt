package com.cyzer.cyzerpass

import java.net.URLDecoder
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Parsed TOTP parameters. Never logged or persisted in plaintext outside the vault. */
data class TotpConfig(
    val secret: ByteArray,
    val algorithm: String = "SHA1",
    val digits: Int = 6,
    val period: Int = 30,
    val issuer: String = "",
    val account: String = ""
) {
    // ByteArray in a data class: compare content so equality behaves sensibly in tests.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TotpConfig) return false
        return secret.contentEquals(other.secret) &&
            algorithm == other.algorithm &&
            digits == other.digits &&
            period == other.period &&
            issuer == other.issuer &&
            account == other.account
    }

    override fun hashCode(): Int {
        var result = secret.contentHashCode()
        result = 31 * result + algorithm.hashCode()
        result = 31 * result + digits
        result = 31 * result + period
        result = 31 * result + issuer.hashCode()
        result = 31 * result + account.hashCode()
        return result
    }
}

data class TotpCode(
    val code: String,
    val remainingSeconds: Int,
    val periodSeconds: Int
) {
    /** Formatted for display: "123 456" for 6 digits, "1234 5678" for 8. */
    val display: String
        get() = if (code.length == 8) code.substring(0, 4) + " " + code.substring(4)
        else if (code.length == 6) code.substring(0, 3) + " " + code.substring(3)
        else code
}

/**
 * RFC 6238 TOTP over RFC 4226 HOTP. Pure Kotlin/JCA, no network, no extra dependency.
 * Accepts either a raw Base32 secret or a full `otpauth://totp/...` URI (which is how
 * QR codes and most managers hand over TOTP seeds).
 */
object Totp {
    private val BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".toCharArray()

    /**
     * Parses a raw secret or an otpauth URI. Returns null when the input is empty,
     * the URI is not a TOTP URI, parameters are unsupported, or the secret is invalid.
     */
    fun parse(raw: String): TotpConfig? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        return if (text.startsWith("otpauth://", ignoreCase = true)) parseUri(text) else parseSecret(text)
    }

    /** True when the stored value can produce codes. */
    fun isValid(raw: String): Boolean = parse(raw) != null

    /**
     * Normalises user input for storage: raw secrets are cleaned to bare Base32,
     * otpauth URIs are kept verbatim (trimmed) so non-default parameters survive.
     */
    fun normalizeForStorage(raw: String): String {
        val text = raw.trim()
        return if (text.startsWith("otpauth://", ignoreCase = true)) text else cleanSecret(text)
    }

    /** Current code for [raw] at [nowMillis], or null when the seed is unusable. */
    fun current(raw: String, nowMillis: Long = System.currentTimeMillis()): TotpCode? {
        val config = parse(raw) ?: return null
        val epochSeconds = Math.floorDiv(nowMillis, 1000L)
        val period = config.period.toLong()
        val remaining = (period - Math.floorMod(epochSeconds, period)).toInt()
        return TotpCode(
            code = codeAt(config, epochSeconds),
            remainingSeconds = remaining,
            periodSeconds = config.period
        )
    }

    /** RFC 4226/6238 code for a counter derived from [epochSeconds]. */
    fun codeAt(config: TotpConfig, epochSeconds: Long): String {
        val counter = Math.floorDiv(epochSeconds, config.period.toLong())
        val message = ByteBuffer.allocate(8).putLong(counter).array()
        val macName = "Hmac" + config.algorithm
        val mac = Mac.getInstance(macName)
        mac.init(SecretKeySpec(config.secret, macName))
        val hash = mac.doFinal(message)
        val offset = hash[hash.size - 1].toInt() and 0x0F
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)
        var modulus = 1
        repeat(config.digits) { modulus *= 10 }
        return (binary % modulus).toString().padStart(config.digits, '0')
    }

    /** Generates a fresh random Base32 seed (160 bits, the RFC-recommended SHA-1 size). */
    fun generateSecret(bytes: Int = 20, random: SecureRandom = SecureRandom()): String {
        val data = ByteArray(bytes)
        random.nextBytes(data)
        return base32Encode(data)
    }

    /** Canonical otpauth URI, useful when showing the seed as text. */
    fun toOtpauthUri(config: TotpConfig): String {
        val label = buildString {
            if (config.issuer.isNotBlank()) append(encode(config.issuer)).append(':')
            append(encode(config.account.ifBlank { "Cyzer Pass" }))
        }
        val params = buildList {
            add("secret=" + base32Encode(config.secret))
            if (config.issuer.isNotBlank()) add("issuer=" + encode(config.issuer))
            if (config.algorithm != "SHA1") add("algorithm=" + config.algorithm)
            if (config.digits != 6) add("digits=" + config.digits)
            if (config.period != 30) add("period=" + config.period)
        }.joinToString("&")
        return "otpauth://totp/$label?$params"
    }

    private fun parseSecret(raw: String): TotpConfig? {
        val secret = decodeBase32(raw) ?: return null
        if (secret.isEmpty()) return null
        return TotpConfig(secret = secret)
    }

    private fun parseUri(uri: String): TotpConfig? {
        val withoutScheme = uri.substringAfter("://", "")
        val type = withoutScheme.substringBefore('/', "").lowercase()
        if (type != "totp") return null
        val afterType = withoutScheme.substringAfter('/', "")
        val labelEncoded = afterType.substringBefore('?')
        val query = afterType.substringAfter('?', "")
        val params = HashMap<String, String>()
        if (query.isNotEmpty()) {
            for (pair in query.split('&')) {
                if (pair.isEmpty()) continue
                val key = decode(pair.substringBefore('=')).lowercase()
                val value = decode(pair.substringAfter('=', ""))
                params[key] = value
            }
        }
        val rawSecret = params["secret"] ?: return null
        val secret = decodeBase32(rawSecret) ?: return null
        if (secret.isEmpty()) return null

        val algorithm = when (params["algorithm"]?.uppercase()) {
            null, "", "SHA1" -> "SHA1"
            "SHA256" -> "SHA256"
            "SHA512" -> "SHA512"
            else -> return null
        }
        val digits = params["digits"]?.toIntOrNull() ?: 6
        if (digits !in 6..10) return null
        val period = params["period"]?.toIntOrNull() ?: 30
        if (period !in 1..300) return null

        val label = decode(labelEncoded).trim().trimStart('/')
        val labelIssuer = if (label.contains(':')) label.substringBefore(':').trim() else ""
        val labelAccount = if (label.contains(':')) label.substringAfter(':').trim() else label
        val issuer = params["issuer"]?.trim()?.takeIf { it.isNotEmpty() } ?: labelIssuer
        return TotpConfig(
            secret = secret,
            algorithm = algorithm,
            digits = digits,
            period = period,
            issuer = issuer,
            account = labelAccount
        )
    }

    /** Removes spaces, hyphens, padding and normalises to uppercase Base32. */
    fun cleanSecret(raw: String): String =
        raw.filterNot { it.isWhitespace() || it == '-' || it == '=' }.uppercase()

    fun decodeBase32(raw: String): ByteArray? {
        val cleaned = cleanSecret(raw)
        if (cleaned.isEmpty()) return null
        val out = java.io.ByteArrayOutputStream()
        var buffer = 0
        var bitsLeft = 0
        for (ch in cleaned) {
            val value = when (ch) {
                in 'A'..'Z' -> ch - 'A'
                in '2'..'7' -> ch - '2' + 26
                else -> return null
            }
            buffer = (buffer shl 5) or value
            bitsLeft += 5
            if (bitsLeft >= 8) {
                bitsLeft -= 8
                out.write((buffer shr bitsLeft) and 0xFF)
            }
        }
        return out.toByteArray()
    }

    private fun base32Encode(data: ByteArray): String {
        val sb = StringBuilder()
        var buffer = 0
        var bitsLeft = 0
        for (byte in data) {
            buffer = (buffer shl 8) or (byte.toInt() and 0xFF)
            bitsLeft += 8
            while (bitsLeft >= 5) {
                bitsLeft -= 5
                sb.append(BASE32[(buffer shr bitsLeft) and 0x1F])
            }
        }
        if (bitsLeft > 0) {
            sb.append(BASE32[(buffer shl (5 - bitsLeft)) and 0x1F])
        }
        return sb.toString()
    }

    private fun decode(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)

    private fun encode(value: String): String =
        java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
