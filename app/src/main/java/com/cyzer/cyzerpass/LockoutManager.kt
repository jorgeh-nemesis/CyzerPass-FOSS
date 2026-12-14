package com.cyzer.cyzerpass

import android.content.Context

/**
 * Persisted exponential backoff for master-password attempts. Shared by the
 * lock screen and the autofill unlock activity so an attacker cannot reset the
 * counter by switching entry points, and cannot bypass the delay by killing
 * the process (the state lives in SecurePrefs).
 */
object LockoutManager {
    /** Free attempts before any delay is applied. */
    const val FREE_ATTEMPTS = 5
    private const val BASE_DELAY_MILLIS = 30_000L
    private const val MAX_DELAY_MILLIS = 30 * 60_000L

    fun isLockedOut(context: Context): Boolean = remainingMillis(context) > 0

    fun remainingMillis(context: Context): Long {
        val until = SecurePrefs.getLockoutUntil(context)
        return (until - System.currentTimeMillis()).coerceAtLeast(0L)
    }

    fun registerFailure(context: Context) {
        val attempts = SecurePrefs.getFailedAttempts(context) + 1
        SecurePrefs.setFailedAttempts(context, attempts)
        val delay = delayForAttempts(attempts)
        if (delay > 0) {
            SecurePrefs.setLockoutUntil(context, System.currentTimeMillis() + delay)
        }
    }

    fun clear(context: Context) {
        SecurePrefs.setFailedAttempts(context, 0)
        SecurePrefs.setLockoutUntil(context, 0L)
    }

    private fun delayForAttempts(attempts: Int): Long {
        if (attempts <= FREE_ATTEMPTS) return 0L
        val exponent = (attempts - FREE_ATTEMPTS - 1).coerceAtMost(10)
        val delay = BASE_DELAY_MILLIS shl exponent
        return delay.coerceAtMost(MAX_DELAY_MILLIS)
    }
}
