package com.cyzer.cyzerpass

import kotlin.math.log2

/**
 * Lightweight, fully offline strength hint.
 */
enum class PasswordStrength {
    WEAK, FAIR, GOOD, STRONG
}

/**
 * Estimates password strength the same way Cyzer Gen does, so a password shows the same rating
 * in both apps:
 *
 * - A passphrase (2+ words of 3–8 letters joined by `-`, `_`, space, `.` or `+`) is worth
 *   11 bits per word, matching Gen's 2,053-word list (`log2(2053) ≈ 11.0`). This is why
 *   3 words (≈ 33 bits) is Weak and 5 words (≈ 55 bits) is Fair in both apps.
 * - Any other password is worth `length × log2(pool)`, where the pool is the character classes
 *   present (lowercase 26, uppercase 26, digits 10, symbols 28 — Gen's pool sizes).
 * - Shared thresholds: below 40 bits Weak, below 60 Fair, below 80 Good, otherwise Strong.
 *   Gen's four levels map one-to-one (its "Strong" is Pass's "Good"; its "Very Strong" is
 *   Pass's "Strong").
 */
object PasswordStrengthMeter {
    private const val BITS_PER_WORD = 11.0
    private const val LOWER_POOL = 26
    private const val UPPER_POOL = 26
    private const val DIGIT_POOL = 10
    private const val SYMBOL_POOL = 28
    private const val MIN_WORD_LENGTH = 3
    private val passphraseSeparators = charArrayOf('-', '_', ' ', '.', '+')

    private val commonPasswords = setOf(
        "password", "123456", "12345678", "qwerty", "111111", "letmein",
        "welcome", "admin", "abc123", "iloveyou", "senha", "senha123"
    )

    /** Estimated entropy in bits, mirroring Cyzer Gen's model. */
    internal fun estimateBits(password: String): Double {
        if (password.isEmpty()) return 0.0
        val words = passphraseWords(password)
        if (words >= 2) return words * BITS_PER_WORD

        var pool = 0
        if (password.any { it in 'a'..'z' }) pool += LOWER_POOL
        if (password.any { it in 'A'..'Z' }) pool += UPPER_POOL
        if (password.any { it in '0'..'9' }) pool += DIGIT_POOL
        if (password.any { !it.isLetterOrDigit() }) pool += SYMBOL_POOL
        if (pool == 0) return 0.0
        return password.length * log2(pool.toDouble())
    }

    /**
     * Counts separator-joined alphabetic words of at least three letters. A passphrase such as
     * "Correct-Horse-Battery" yields 3; a random password containing digits or symbols yields 0.
     */
    private fun passphraseWords(password: String): Int {
        val parts = password.split(*passphraseSeparators).filter { it.isNotEmpty() }
        if (parts.size < 2) return 0
        if (parts.any { part -> part.length < MIN_WORD_LENGTH || !part.all { it.isLetter() } }) return 0
        return parts.size
    }

    fun evaluate(password: String): PasswordStrength {
        if (password.isEmpty()) return PasswordStrength.WEAK
        if (password.lowercase() in commonPasswords) return PasswordStrength.WEAK

        val bits = estimateBits(password)
        return when {
            bits < 40.0 -> PasswordStrength.WEAK
            bits < 60.0 -> PasswordStrength.FAIR
            bits < 80.0 -> PasswordStrength.GOOD
            else -> PasswordStrength.STRONG
        }
    }
}

object PasswordPolicy {
    const val MIN_LENGTH = 8

    fun meetsMinimum(password: String): Boolean = password.length >= MIN_LENGTH
}
