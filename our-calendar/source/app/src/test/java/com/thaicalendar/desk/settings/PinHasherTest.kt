package com.thaicalendar.desk.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

class PinHasherTest {

    private val hasher = Pbkdf2PinHasher(SecureRandom())

    @Test
    fun hashAndVerify_roundTripAndUniqueSalt() {
        val h1 = hasher.hash("1234")
        val h2 = hasher.hash("1234")

        assertTrue(h1.startsWith("pbkdf2_sha256:10000:"))
        assertNotEquals("Each hash must use a fresh random salt", h1, h2)
        assertFalse("Hash must never contain plaintext PIN", h1.contains("1234"))
        assertTrue(hasher.verify("1234", h1))
        assertTrue(hasher.verify("1234", h2))
        assertFalse(hasher.verify("1235", h1))
        assertFalse(hasher.verify("", h1))
    }

    @Test
    fun verify_malformedHash_returnsFalse() {
        assertFalse(hasher.verify("1234", ""))
        assertFalse(hasher.verify("1234", "invalid"))
        assertFalse(hasher.verify("1234", "sha256:10000:AA==:BB=="))
        assertFalse(hasher.verify("1234", "pbkdf2_sha256:0:AA==:BB=="))
        assertFalse(hasher.verify("1234", "pbkdf2_sha256:10000:!!!:@@@"))
    }

    @Test
    fun recoveryCode_generates8DigitsAndFormatsWithSpace() {
        val code = hasher.generateRecoveryCode()
        assertEquals(8, code.length)
        assertTrue(code.all { it in '0'..'9' })

        val formatted = Pbkdf2PinHasher.formatRecoveryCode("12345678")
        assertEquals("1234 5678", formatted)
        assertEquals("12345678", Pbkdf2PinHasher.normalizeRecoveryCode("1234 5678"))
        assertTrue(Pbkdf2PinHasher.isValidRecoveryCode("1234 5678"))
        assertFalse(Pbkdf2PinHasher.isValidRecoveryCode("1234"))
    }

    @Test
    fun pinValidation_requiresExactly4AsciiDigits() {
        assertTrue(Pbkdf2PinHasher.isValidPin("0000"))
        assertTrue(Pbkdf2PinHasher.isValidPin("9876"))
        assertFalse(Pbkdf2PinHasher.isValidPin("123"))
        assertFalse(Pbkdf2PinHasher.isValidPin("12345"))
        assertFalse(Pbkdf2PinHasher.isValidPin("12a4"))
    }
}
