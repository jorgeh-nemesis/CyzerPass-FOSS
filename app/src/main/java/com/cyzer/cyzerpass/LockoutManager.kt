package com.cyzer.cyzerpass

import android.content.Context
import android.os.SystemClock
import android.provider.Settings

/**
 * Persisted exponential backoff for master-password attempts. Shared by the
 * lock screen and the autofill unlock activity so an attacker cannot reset the
 * counter by switching entry points, and cannot bypass the delay by killing
 * the process (the state lives in SecurePrefs). The backoff rules themselves
 * live in [LockoutPolicy].
 */
object LockoutManager {
    /** Free attempts before any delay is applied. */
    const val FREE_ATTEMPTS = LockoutPolicy.FREE_ATTEMPTS

    fun isLockedOut(context: Context): Boolean = policy(context).isLockedOut()

    fun remainingMillis(context: Context): Long = policy(context).remainingMillis()

    fun registerFailure(context: Context) {
        policy(context).recordFailure()
    }

    fun clear(context: Context) {
        policy(context).clear()
    }

    private fun policy(context: Context) =
        LockoutPolicy(PrefsLockoutStore(context.applicationContext), AndroidLockoutClock(context.applicationContext))
}

private class PrefsLockoutStore(private val context: Context) : LockoutStore {
    override var failedAttempts: Int
        get() = SecurePrefs.getFailedAttempts(context)
        set(value) = SecurePrefs.setFailedAttempts(context, value)

    override var wallDeadlineMs: Long
        get() = SecurePrefs.getLockoutUntil(context)
        set(value) = SecurePrefs.setLockoutUntil(context, value)

    override var elapsedDeadlineMs: Long
        get() = SecurePrefs.getLockoutElapsedUntil(context)
        set(value) = SecurePrefs.setLockoutElapsedUntil(context, value)

    override var bootCount: Int
        get() = SecurePrefs.getLockoutBootCount(context)
        set(value) = SecurePrefs.setLockoutBootCount(context, value)
}

private class AndroidLockoutClock(context: Context) : LockoutClock {
    private val resolver = context.contentResolver

    override fun wallMs(): Long = System.currentTimeMillis()

    override fun elapsedMs(): Long = SystemClock.elapsedRealtime()

    override fun bootCount(): Int =
        runCatching { Settings.Global.getInt(resolver, Settings.Global.BOOT_COUNT, 0) }.getOrDefault(0)
}
