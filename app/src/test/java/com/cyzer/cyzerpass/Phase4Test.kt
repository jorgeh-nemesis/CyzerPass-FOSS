package com.cyzer.cyzerpass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class PasswordGeneratorContractTest {

    @Test
    fun sha256HexMatchesKnownVector() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            sha256Hex("abc".toByteArray(Charsets.UTF_8))
        )
    }

    @Test
    fun onlyTheDeclaredResponseVersionIsAccepted() {
        assertTrue(PasswordGeneratorClient.isSupportedResponseVersion(PasswordGeneratorClient.CONTRACT_VERSION))
        assertFalse(PasswordGeneratorClient.isSupportedResponseVersion(0))
        assertFalse(PasswordGeneratorClient.isSupportedResponseVersion(PasswordGeneratorClient.CONTRACT_VERSION + 1))
        assertFalse(PasswordGeneratorClient.isSupportedResponseVersion(-1))
    }

    @Test
    fun contractTargetsCyzerGenAndPinsTheSuiteCertificate() {
        assertEquals("com.cyzer.cyzergen", PasswordGeneratorClient.GEN_PACKAGE)
        assertEquals("com.cyzer.cyzergen.action.GENERATE_PASSWORD", PasswordGeneratorClient.ACTION_GENERATE_PASSWORD)
        assertEquals(64, PasswordGeneratorClient.SUITE_CERT_SHA256.length)
        assertTrue(PasswordGeneratorClient.SUITE_CERT_SHA256.all { it in "0123456789abcdef" })
        assertEquals("unsupported_version", PasswordGeneratorClient.ERROR_UNSUPPORTED_VERSION)
    }
}

class FallbackPasswordGeneratorTest {
    private val allowed = "abcdefghjkmnpqrstuvwxyzABCDEFGHJKMNPQRSTUVWXYZ23456789!@#$%^&*-_=+?".toSet()
    private val ambiguous = setOf('i', 'l', '1', 'L', 'o', '0', 'O')

    @Test
    fun generatesTwentyCharactersWithEveryRequiredClass() {
        val generated = FallbackPasswordGenerator.generate(Random(42))
        assertEquals(FallbackPasswordGenerator.LENGTH, generated.length)
        assertTrue(generated.any { it in 'a'..'z' })
        assertTrue(generated.any { it in 'A'..'Z' })
        assertTrue(generated.any { it in '0'..'9' })
        assertTrue(generated.any { it in "!@#$%^&*-_=+?" })
    }

    @Test
    fun neverUsesAmbiguousOrUnexpectedCharacters() {
        repeat(50) {
            val generated = FallbackPasswordGenerator.generate(Random(it.toLong()))
            assertTrue(generated.all { char -> char in allowed })
            assertFalse(generated.any { char -> char in ambiguous })
        }
    }

    @Test
    fun honoursCustomLengthAndRejectsTooShortRequests() {
        val short = FallbackPasswordGenerator.generate(Random(7), length = 4)
        assertEquals(4, short.length)
        assertTrue(short.any { it in 'A'..'Z' })
        assertTrue(short.any { it in "!@#$%^&*-_=+?" })
        try {
            FallbackPasswordGenerator.generate(Random(7), length = 3)
            throw AssertionError("Expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun consecutiveCallsUseFreshRandomness() {
        assertNotEquals(
            FallbackPasswordGenerator.generate(),
            FallbackPasswordGenerator.generate()
        )
    }
}
