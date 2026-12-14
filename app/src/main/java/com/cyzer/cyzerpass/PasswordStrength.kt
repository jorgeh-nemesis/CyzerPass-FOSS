package com.cyzer.cyzerpass

/**
 * Lightweight, fully offline strength hint. This is intentionally a visual
 * heuristic only - Cyzer Pass does not generate passwords (CyberGen owns that).
 */
enum class PasswordStrength {
    WEAK, FAIR, GOOD, STRONG
}

object PasswordStrengthMeter {
    private val commonPasswords = setOf(
        "password", "123456", "12345678", "qwerty", "111111", "letmein",
        "welcome", "admin", "abc123", "iloveyou", "senha", "senha123"
    )

    fun evaluate(password: String): PasswordStrength {
        if (password.isEmpty()) return PasswordStrength.WEAK
        if (password.lowercase() in commonPasswords) return PasswordStrength.WEAK

        var score = 0
        if (password.length >= PasswordPolicy.MIN_LENGTH) score += 2
        if (password.length >= 12) score++
        if (password.length >= 16) score++
        if (password.any { it.isLowerCase() }) score++
        if (password.any { it.isUpperCase() }) score++
        if (password.any { it.isDigit() }) score++
        if (password.any { !it.isLetterOrDigit() }) score++
        if (password.length >= 8 && password.toSet().size >= 6) score++

        return when {
            score <= 3 -> PasswordStrength.WEAK
            score <= 5 -> PasswordStrength.FAIR
            score <= 7 -> PasswordStrength.GOOD
            else -> PasswordStrength.STRONG
        }
    }
}

object PasswordPolicy {
    const val MIN_LENGTH = 8

    fun meetsMinimum(password: String): Boolean = password.length >= MIN_LENGTH
}
