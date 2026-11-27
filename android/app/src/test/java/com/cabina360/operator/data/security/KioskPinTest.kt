package com.cabina360.operator.data.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KioskPinTest {
    @Test
    fun verifiesOnlyTheOriginalPin() {
        val stored = KioskPin.hash("2580")
        assertTrue(KioskPin.verify("2580", stored))
        assertFalse(KioskPin.verify("2581", stored))
        assertFalse(KioskPin.verify("2580", null))
    }

    @Test
    fun neverStoresThePinInPlainTextAndUsesRandomSalt() {
        val first = KioskPin.hash("123456")
        val second = KioskPin.hash("123456")
        assertFalse(first.contains("123456"))
        assertNotEquals(first, second)
    }

    @Test
    fun rejectsInvalidPins() {
        assertFalse(KioskPin.isValid("12"))
        assertFalse(KioskPin.isValid("12ab"))
        assertFalse(KioskPin.isValid("123456789"))
        assertTrue(KioskPin.isValid("1234"))
    }
}
