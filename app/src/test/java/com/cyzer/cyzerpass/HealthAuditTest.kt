package com.cyzer.cyzerpass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthAuditTest {

    private val strong = "correct-Horse-9-battery-staple"
    private val strong2 = "another-Fine-7-passphrase-here"
    private val totp = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"

    @Test
    fun cleanVaultHasNoFindings() {
        val entries = listOf(
            PasswordEntry(id = 1L, title = "A", username = "u", password = strong, totpSecret = totp),
            PasswordEntry(id = 2L, title = "B", username = "u", password = strong2, totpSecret = totp)
        )
        val report = HealthAudit.analyze(entries)
        assertTrue(report.isClean)
        assertEquals(2, report.totalLogins)
        assertEquals(0, report.totalIssues)
    }

    @Test
    fun flagsCommonPasswordsOnce() {
        val entries = listOf(
            PasswordEntry(id = 1L, title = "A", username = "u", password = "password", totpSecret = totp),
            PasswordEntry(id = 2L, title = "B", username = "u", password = "Senha123", totpSecret = totp)
        )
        val report = HealthAudit.analyze(entries)
        assertEquals(2, report.commonCount)
        assertEquals(0, report.weakCount)
        assertEquals(0, report.reusedCount)
        assertEquals(0, report.missing2faCount)
        assertEquals(2, report.totalIssues)
        assertTrue(report.findings.all { it.issues == listOf(HealthIssue.COMMON) })
    }

    @Test
    fun flagsWeakButNotCommonSeparately() {
        val entries = listOf(
            PasswordEntry(id = 1L, title = "A", username = "u", password = "abcdefg", totpSecret = totp)
        )
        val report = HealthAudit.analyze(entries)
        assertEquals(1, report.weakCount)
        assertEquals(0, report.commonCount)
        assertEquals(listOf(HealthIssue.WEAK), report.findings.single().issues)
    }

    @Test
    fun flagsReusedPasswordsAndMissingTwoFactor() {
        val entries = listOf(
            PasswordEntry(id = 1L, title = "A", username = "a", password = strong),
            PasswordEntry(id = 2L, title = "B", username = "b", password = strong, totpSecret = totp)
        )
        val report = HealthAudit.analyze(entries)
        assertEquals(2, report.reusedCount)
        assertEquals(1, report.missing2faCount)
        val findingA = report.findings.first { it.entry.id == 1L }
        assertEquals(listOf(HealthIssue.REUSED, HealthIssue.MISSING_2FA), findingA.issues)
        val findingB = report.findings.first { it.entry.id == 2L }
        assertEquals(listOf(HealthIssue.REUSED), findingB.issues)
    }

    @Test
    fun cardsAreNotAudited() {
        val entries = listOf(
            PasswordEntry(id = 1L, title = "Visa", category = VaultCategories.CARDS, cardNumber = "4111"),
            PasswordEntry(id = 2L, title = "Empty login", username = "u", password = "")
        )
        val report = HealthAudit.analyze(entries)
        assertEquals(0, report.totalLogins)
        assertTrue(report.isClean)
        assertEquals(0, report.missing2faCount)
    }

    @Test
    fun findingsSortBySeverityThenTitle() {
        val entries = listOf(
            PasswordEntry(id = 1L, title = "Zed", username = "u", password = strong),
            PasswordEntry(id = 2L, title = "Beta", username = "u", password = "password", totpSecret = totp),
            PasswordEntry(id = 3L, title = "Alpha", username = "u", password = strong)
        )
        val report = HealthAudit.analyze(entries)
        assertEquals("Beta", report.findings.first().entry.title)
        // Alpha and Zed only miss 2FA and are not reused, so they sort by title.
        assertEquals(listOf("Beta", "Alpha", "Zed"), report.findings.map { it.entry.title })
        assertFalse(report.isClean)
    }
}
