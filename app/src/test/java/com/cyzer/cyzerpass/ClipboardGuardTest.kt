package com.cyzer.cyzerpass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardGuardTest {
    private val digest = ClipboardGuard.sha256("hunter2-Correct")

    @Test
    fun unreadableClipboardIsClearedBecauseTheAppCannotVerifyIt() {
        assertTrue(ClipboardGuard.shouldClear(clipVisible = false, currentText = null, expectedDigest = digest))
    }

    @Test
    fun readableClipboardWithOurSecretIsCleared() {
        assertTrue(ClipboardGuard.shouldClear(true, "hunter2-Correct", digest))
    }

    @Test
    fun readableClipboardWithSomethingElseIsLeftAlone() {
        assertFalse(ClipboardGuard.shouldClear(true, "something copied later", digest))
        assertFalse(ClipboardGuard.shouldClear(true, null, digest))
    }
}
