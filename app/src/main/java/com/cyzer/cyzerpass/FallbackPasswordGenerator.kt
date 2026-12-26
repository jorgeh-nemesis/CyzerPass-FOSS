package com.cyzer.cyzerpass

import java.security.SecureRandom
import java.util.Random

/**
 * Tiny built-in fallback used only when Cyzer Gen is not installed (or not the official build).
 *
 * Cyzer Gen remains the full generator. This fallback is intentionally fixed-policy: 20
 * characters drawn from SecureRandom, at least one lowercase, uppercase, digit and symbol, with
 * visually ambiguous characters (i, l, 1, L, o, 0, O) excluded. It never touches the clipboard.
 */
object FallbackPasswordGenerator {
    const val LENGTH = 20

    private const val LOWER = "abcdefghjkmnpqrstuvwxyz"
    private const val UPPER = "ABCDEFGHJKMNPQRSTUVWXYZ"
    private const val DIGITS = "23456789"
    private const val SYMBOLS = "!@#$%^&*-_=+?"
    private const val ALL = LOWER + UPPER + DIGITS + SYMBOLS

    /** Generates a password of [length] (minimum 4) characters using [random]. */
    fun generate(random: Random = SecureRandom(), length: Int = LENGTH): String {
        require(length >= 4) { "length must be at least 4" }
        val chars = CharArray(length)
        chars[0] = LOWER[random.nextInt(LOWER.length)]
        chars[1] = UPPER[random.nextInt(UPPER.length)]
        chars[2] = DIGITS[random.nextInt(DIGITS.length)]
        chars[3] = SYMBOLS[random.nextInt(SYMBOLS.length)]
        for (index in 4 until length) {
            chars[index] = ALL[random.nextInt(ALL.length)]
        }
        // Fisher-Yates shuffle so the guaranteed classes are not at fixed positions.
        for (index in chars.lastIndex downTo 1) {
            val swapWith = random.nextInt(index + 1)
            val tmp = chars[index]
            chars[index] = chars[swapWith]
            chars[swapWith] = tmp
        }
        return String(chars)
    }
}
