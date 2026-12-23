package com.cyzer.cyzerpass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockoutPolicyTest {

    private class FakeStore : LockoutStore {
        override var failedAttempts = 0
        override var wallDeadlineMs = 0L
        override var elapsedDeadlineMs = 0L
        override var bootCount = 0
    }

    private class FakeClock(var wall: Long = 1_000_000L, var elapsed: Long = 5_000L, var boot: Int = 7) : LockoutClock {
        override fun wallMs() = wall
        override fun elapsedMs() = elapsed
        override fun bootCount() = boot
    }

    @Test
    fun fiveFreeAttemptsThenAThirtySecondLockout() {
        val p = LockoutPolicy(FakeStore(), FakeClock())
        repeat(5) { assertEquals(0L, p.recordFailure()) }
        assertFalse(p.isLockedOut())
        assertEquals(30_000L, p.recordFailure())
        assertTrue(p.isLockedOut())
    }

    @Test
    fun backoffDoublesAndIsCappedAtThirtyMinutes() {
        assertEquals(30_000L, LockoutPolicy.delayForAttempts(6))
        assertEquals(60_000L, LockoutPolicy.delayForAttempts(7))
        assertEquals(120_000L, LockoutPolicy.delayForAttempts(8))
        assertEquals(LockoutPolicy.MAX_DELAY_MS, LockoutPolicy.delayForAttempts(60))
    }

    @Test
    fun movingTheWallClockForwardDoesNotShortenTheWait() {
        val clock = FakeClock()
        val p = LockoutPolicy(FakeStore(), clock)
        repeat(6) { p.recordFailure() }
        clock.wall += 24 * 60 * 60 * 1000L
        assertTrue(p.isLockedOut())
        assertEquals(30_000L, p.remainingMillis())
        clock.elapsed += 30_000L
        assertFalse(p.isLockedOut())
    }

    @Test
    fun afterARebootTheWallClockDecidesAndARolledBackClockIsCapped() {
        val clock = FakeClock()
        val p = LockoutPolicy(FakeStore(), clock)
        repeat(6) { p.recordFailure() }
        clock.boot = 8
        clock.elapsed = 100L
        clock.wall += 10_000L
        assertEquals(20_000L, p.remainingMillis())
        clock.wall -= 365L * 24 * 60 * 60 * 1000L
        assertEquals(LockoutPolicy.MAX_DELAY_MS, p.remainingMillis())
    }

    @Test
    fun stateSurvivesARestartAndClearResetsIt() {
        val store = FakeStore()
        val clock = FakeClock()
        repeat(6) { LockoutPolicy(store, clock).recordFailure() }
        val restarted = LockoutPolicy(store, clock)
        assertEquals(6, restarted.failedAttempts)
        assertTrue(restarted.isLockedOut())
        restarted.clear()
        assertEquals(0, store.failedAttempts)
        assertFalse(restarted.isLockedOut())
    }
}
