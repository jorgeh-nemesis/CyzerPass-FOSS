package com.cyzer.cyzerpass

/** Persistence for the master-password attempt counter and lockout deadline. */
interface LockoutStore {
    var failedAttempts: Int
    var wallDeadlineMs: Long
    var elapsedDeadlineMs: Long
    var bootCount: Int
}

/** Time sources, injectable so the policy can be unit-tested without Android. */
interface LockoutClock {
    fun wallMs(): Long
    fun elapsedMs(): Long

    /** Number of boots since factory reset, or 0 when the platform does not report it. */
    fun bootCount(): Int
}

/**
 * Persisted exponential backoff for master-password attempts.
 *
 * [FREE_ATTEMPTS] failures are free; every failure after that starts a lockout of
 * [BASE_DELAY_MS], doubling each time and capped at [MAX_DELAY_MS]. Within one boot the deadline is
 * measured on the monotonic clock, so moving the device clock forward does not shorten the wait;
 * across a reboot it falls back to the wall clock, and a rolled-back clock can never extend the
 * wait beyond [MAX_DELAY_MS].
 */
class LockoutPolicy(
    private val store: LockoutStore,
    private val clock: LockoutClock
) {
    val failedAttempts: Int get() = store.failedAttempts

    fun remainingMillis(): Long {
        if (store.failedAttempts <= FREE_ATTEMPTS) return 0L
        val sameBoot = store.bootCount != 0 && store.bootCount == clock.bootCount()
        val remaining = if (sameBoot) {
            store.elapsedDeadlineMs - clock.elapsedMs()
        } else {
            store.wallDeadlineMs - clock.wallMs()
        }
        return remaining.coerceIn(0L, MAX_DELAY_MS)
    }

    fun isLockedOut(): Boolean = remainingMillis() > 0L

    /** Records a wrong password and returns the lockout it triggered, in milliseconds (0 if none). */
    fun recordFailure(): Long {
        val attempts = store.failedAttempts + 1
        store.failedAttempts = attempts
        val delay = delayForAttempts(attempts)
        if (delay > 0L) {
            store.wallDeadlineMs = clock.wallMs() + delay
            store.elapsedDeadlineMs = clock.elapsedMs() + delay
            store.bootCount = clock.bootCount()
        }
        return delay
    }

    fun clear() {
        store.failedAttempts = 0
        store.wallDeadlineMs = 0L
        store.elapsedDeadlineMs = 0L
        store.bootCount = 0
    }

    companion object {
        /** Free attempts before any delay is applied. */
        const val FREE_ATTEMPTS = 5
        const val BASE_DELAY_MS = 30_000L
        const val MAX_DELAY_MS = 30 * 60_000L

        fun delayForAttempts(attempts: Int): Long {
            if (attempts <= FREE_ATTEMPTS) return 0L
            val exponent = (attempts - FREE_ATTEMPTS - 1).coerceAtMost(10)
            return (BASE_DELAY_MS shl exponent).coerceAtMost(MAX_DELAY_MS)
        }
    }
}
