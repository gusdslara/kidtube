package com.kidstv.core.datastore

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinHasherTest {
    @Test
    fun newPinsUsePbkdf2AndVerify() {
        val hashed = PinHasher.hash("4321")
        assertEquals(PinHasher.ALGO_PBKDF2, hashed.algorithm)
        assertTrue(PinHasher.verify("4321", hashed))
        assertTrue(PinHasher.verify(" 4321 ", hashed))
        assertFalse(PinHasher.verify("1234", hashed))
    }

    @Test
    fun saltsDiffer() {
        assertFalse(PinHasher.hash("4321").hash == PinHasher.hash("4321").hash)
    }

    @Test
    fun v1Sha256PinsStillVerify() {
        val salt = "c2FsdA=="
        val legacy = PinHasher.Hashed(PinHasher.ALGO_LEGACY_SHA256, salt, PinHasher.legacySha256("$salt:2468"))
        assertTrue(PinHasher.verify("2468", legacy))
        assertFalse(PinHasher.verify("2469", legacy))
    }

    @Test
    fun rejectsShortPins() {
        assertFalse(PinHasher.isValid("123"))
        assertTrue(PinHasher.isValid("1234"))
    }
}
