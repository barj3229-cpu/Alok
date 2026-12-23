package com.example.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinSecurityManagerTest {

    @Test
    fun pinFormatValidation() {
        assertTrue(PinSecurityManager.validatePinFormat("1234"))
        assertTrue(PinSecurityManager.validatePinFormat("987654"))
        assertTrue(PinSecurityManager.validatePinFormat("123456789012"))
        assertFalse(PinSecurityManager.validatePinFormat("123"))
        assertFalse(PinSecurityManager.validatePinFormat("12ab"))
        assertFalse(PinSecurityManager.validatePinFormat("1234567890123"))
    }

    @Test
    fun saltedPbkdf2ProducesUniqueHashesAndVerifiesCorrectly() {
        val h1 = PinSecurityManager.hashPin("482910")
        val h2 = PinSecurityManager.hashPin("482910")
        assertNotEquals(h1.saltBase64, h2.saltBase64)
        assertNotEquals(h1.hashBase64, h2.hashBase64)
        assertTrue(PinSecurityManager.verifyPin("482910", h1))
        assertTrue(PinSecurityManager.verifyPin("482910", h2))
        assertFalse(PinSecurityManager.verifyPin("482911", h1))
    }

    @Test
    fun evaluatesMainDecoyAndRateLimiting() {
        val main = PinSecurityManager.hashPin("112233")
        val decoy = PinSecurityManager.hashPin("998877")

        assertEquals(
            PinCheckResult.MatchMain,
            PinSecurityManager.evaluateAttempt("112233", main, decoy, 0, 0L, 1_000L)
        )
        assertEquals(
            PinCheckResult.MatchDecoy,
            PinSecurityManager.evaluateAttempt("998877", main, decoy, 0, 0L, 1_000L)
        )

        val fifthFail = PinSecurityManager.evaluateAttempt("000000", main, decoy, 4, 0L, 1_000L)
        assertTrue(fifthFail is PinCheckResult.Mismatch)
        assertEquals(5_000L, (fifthFail as PinCheckResult.Mismatch).lockoutMs)

        val blocked = PinSecurityManager.evaluateAttempt("112233", main, decoy, 5, 10_000L, 5_000L)
        assertTrue(blocked is PinCheckResult.LockedOut)
        assertEquals(5_000L, (blocked as PinCheckResult.LockedOut).remainingMs)
    }
}
