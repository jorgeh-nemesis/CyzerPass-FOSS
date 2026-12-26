package com.cyzer.cyzerpass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TotpTest {

    // RFC 6238 Appendix B seed: ASCII "12345678901234567890".
    private val rfcSeedBase32 = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"

    @Test
    fun matchesRfc6238Sha1Vectors() {
        val config = TotpConfig(
            secret = Totp.decodeBase32(rfcSeedBase32)!!,
            algorithm = "SHA1",
            digits = 8,
            period = 30
        )
        val vectors = mapOf(
            59L to "94287082",
            1111111109L to "07081804",
            1111111111L to "14050471",
            1234567890L to "89005924",
            2000000000L to "69279037",
            20000000000L to "65353130"
        )
        for ((epoch, expected) in vectors) {
            assertEquals("epoch $epoch", expected, Totp.codeAt(config, epoch))
        }
    }

    @Test
    fun parsesOtpauthUriWithIssuerAndAccount() {
        val uri = "otpauth://totp/ACME%20Co:john.doe@email.com?secret=$rfcSeedBase32" +
            "&issuer=ACME%20Co&algorithm=SHA1&digits=6&period=30"
        val config = Totp.parse(uri)
        assertNotNull(config)
        assertEquals("ACME Co", config!!.issuer)
        assertEquals("john.doe@email.com", config.account)
        assertEquals(6, config.digits)
        assertEquals(30, config.period)
        assertEquals(6, Totp.current(uri, 59000L)!!.code.length)
        // 6-digit truncation of the RFC 8-digit vector at T=59.
        assertEquals("287082", Totp.current(uri, 59000L)!!.code)
    }

    @Test
    fun acceptsRawSecretWithSpacesAndLowercase() {
        val messy = "  gezd gnbv gy3t qojq gezd gnbv gy3t qojq  "
        val config = Totp.parse(messy)
        assertNotNull(config)
        assertEquals("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", Totp.normalizeForStorage(messy))
    }

    @Test
    fun rejectsInvalidSecretsAndNonTotpHotpUris() {
        assertFalse(Totp.isValid(""))
        assertFalse(Totp.isValid("not base32 0189"))
        assertFalse(Totp.isValid("otpauth://hotp/Test?secret=$rfcSeedBase32&counter=1"))
        assertFalse(Totp.isValid("otpauth://totp/Test"))
        assertFalse(Totp.isValid("otpauth://totp/Test?secret=$rfcSeedBase32&algorithm=MD5"))
        assertFalse(Totp.isValid("otpauth://totp/Test?secret=$rfcSeedBase32&digits=3"))
        assertNull(Totp.current("not base32 0189"))
    }

    @Test
    fun remainingSecondsCountsDownWithinPeriod() {
        val now = 59_000L
        val code = Totp.current(rfcSeedBase32, now)!!
        assertEquals(1, code.remainingSeconds)
        assertEquals(30, code.periodSeconds)
        assertEquals(29, Totp.current(rfcSeedBase32, 61_000L)!!.remainingSeconds)
        assertEquals(30, Totp.current(rfcSeedBase32, 90_000L)!!.remainingSeconds)
    }

    @Test
    fun displayGroupsDigits() {
        assertEquals("287 082", TotpCode("287082", 10, 30).display)
        assertEquals("9428 7082", TotpCode("94287082", 10, 30).display)
    }

    @Test
    fun generatedSecretsAreValidAndRoundTripThroughUri() {
        val secret = Totp.generateSecret()
        assertTrue(Totp.isValid(secret))
        val config = Totp.parse(secret)!!
        val uri = Totp.toOtpauthUri(config.copy(issuer = "Cyzer", account = "me@example.com"))
        assertTrue(uri.startsWith("otpauth://totp/"))
        assertNotNull(Totp.parse(uri))
        assertEquals(Totp.current(secret, 1_700_000_000_000L)!!.code, Totp.current(uri, 1_700_000_000_000L)!!.code)
    }

    @Test
    fun uriNormalizationIsPreservedVerbatim() {
        val uri = "otpauth://totp/Test?secret=$rfcSeedBase32&digits=8"
        assertEquals(uri, Totp.normalizeForStorage("  $uri  "))
    }
}
