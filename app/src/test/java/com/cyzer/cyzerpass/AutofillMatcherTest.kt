package com.cyzer.cyzerpass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutofillMatcherTest {

    private fun login(title: String = "Anything", website: String) =
        PasswordEntry(
            title = title,
            username = "u",
            password = "p",
            websites = listOfNotNull(website.takeIf { it.isNotBlank() })
        )

    @Test
    fun exactDomainAndRealSubdomainsMatch() {
        val entry = login(website = "example.com")
        assertTrue(AutofillMatcher.matches(entry, "example.com", null))
        assertTrue(AutofillMatcher.matches(entry, "login.example.com", null))
        assertTrue(AutofillMatcher.matches(entry, "WWW.Example.COM", null))
    }

    @Test
    fun lookAlikeDomainsDoNotMatch() {
        val entry = login(website = "example.com")
        assertFalse(AutofillMatcher.matches(entry, "notexample.com", null))
        assertFalse(AutofillMatcher.matches(entry, "example.com.evil.net", null))
        assertFalse(AutofillMatcher.matches(entry, "evil-example.com", null))
        assertFalse(AutofillMatcher.matches(entry, "example.org", null))
    }

    @Test
    fun theTitleIsNeverUsedForMatching() {
        // The old matcher accepted any entry whose title was contained in the host (or vice
        // versa), so a short title like "a" matched nearly everything.
        val shortTitle = login(title = "a", website = "")
        assertFalse(AutofillMatcher.matches(shortTitle, "paypal.com", null))
        val bankTitle = login(title = "bank", website = "")
        assertFalse(AutofillMatcher.matches(bankTitle, "bank-login.evil.net", null))
        val titled = login(title = "paypal", website = "paypal.com")
        assertFalse(AutofillMatcher.matches(titled, "paypal.evil.net", null))
    }

    @Test
    fun entriesWithoutAWebsiteNeverMatch() {
        assertFalse(AutofillMatcher.matches(login(website = ""), "example.com", null))
        assertFalse(AutofillMatcher.matches(login(website = "   "), "example.com", "com.example.app"))
    }

    @Test
    fun appRequestsNeedAnExactPackageId() {
        val entry = login(website = "com.example.app")
        assertTrue(AutofillMatcher.matches(entry, null, "com.example.app"))
        assertFalse(AutofillMatcher.matches(entry, null, "com.example.app.evil"))
        assertFalse(AutofillMatcher.matches(entry, null, "com.example"))
        assertFalse(AutofillMatcher.matches(entry, null, null))
    }

    @Test
    fun aDomainEntryDoesNotMatchAnAppRequest() {
        val entry = login(website = "example.com")
        assertFalse(AutofillMatcher.matches(entry, null, "com.attacker.app"))
    }

    @Test
    fun cardsNeverAutofillLoginForms() {
        val card = PasswordEntry(title = "Visa", category = VaultCategories.CARDS, websites = listOf("example.com"))
        assertFalse(AutofillMatcher.matches(card, "example.com", null))
    }

    @Test
    fun normalizeStripsSchemePathPortAndWww() {
        assertEquals("example.com", AutofillMatcher.normalizeSite("https://www.Example.com:8443/login?x=1#top"))
        assertEquals("example.com", AutofillMatcher.normalizeSite("  example.com/ "))
        assertEquals("", AutofillMatcher.normalizeSite("my bank"))
        assertEquals("", AutofillMatcher.normalizeSite(null))
    }

    @Test
    fun migrationOnlyInfersWebsitesFromTitlesThatAreDomains() {
        assertEquals("github.com", AutofillMatcher.inferWebsiteFromTitle("GitHub.com"))
        assertEquals("example.org", AutofillMatcher.inferWebsiteFromTitle("https://example.org/login"))
        assertEquals("", AutofillMatcher.inferWebsiteFromTitle("GitHub"))
        assertEquals("", AutofillMatcher.inferWebsiteFromTitle("Work email"))
    }

    @Test
    fun multipleLinkedSitesAllMatch() {
        val entry = login(website = "example.com").copy(websites = listOf("example.com", "example.org", "com.example.app"))
        assertTrue(AutofillMatcher.matches(entry, "login.example.com", null))
        assertTrue(AutofillMatcher.matches(entry, "example.org", null))
        assertTrue(AutofillMatcher.matches(entry, null, "com.example.app"))
        assertFalse(AutofillMatcher.matches(entry, "example.net", null))
    }

    @Test
    fun hiddenEntriesNeverAutofill() {
        val entry = login(website = "example.com").copy(hideFromAutofill = true)
        assertFalse(AutofillMatcher.matches(entry, "example.com", null))
        assertFalse(AutofillMatcher.matches(entry, null, "com.example.app"))
    }

    @Test
    fun identitiesNeverAutofill() {
        val identity = PasswordEntry(title = "Me", category = VaultCategories.IDENTITIES, websites = listOf("example.com"))
        assertFalse(AutofillMatcher.matches(identity, "example.com", null))
    }

    @Test
    fun saveRequestsStoreTheWebDomainOrPackage() {
        assertEquals("example.com", AutofillMatcher.siteForRequest("www.example.com", "com.browser"))
        assertEquals("com.example.app", AutofillMatcher.siteForRequest(null, "com.example.app"))
        assertEquals("", AutofillMatcher.siteForRequest(null, null))
    }
}
