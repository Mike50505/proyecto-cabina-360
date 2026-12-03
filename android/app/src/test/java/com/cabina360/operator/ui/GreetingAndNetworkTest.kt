package com.cabina360.operator.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class GreetingAndNetworkTest {
    @Test
    fun greetingChangesWithTheHour() {
        assertEquals("Buenas noches", greetingFor(0, english = false))
        assertEquals("Buenas noches", greetingFor(4, english = false))
        assertEquals("Buenos días", greetingFor(5, english = false))
        assertEquals("Buenos días", greetingFor(11, english = false))
        assertEquals("Buenas tardes", greetingFor(12, english = false))
        assertEquals("Buenas tardes", greetingFor(18, english = false))
        assertEquals("Buenas noches", greetingFor(19, english = false))
        assertEquals("Good morning", greetingFor(9, english = true))
    }

    @Test
    fun theThreeNetworkFailuresHaveDifferentMessages() {
        val timeout = SocketTimeoutException().networkProblem()
        val offline = UnknownHostException().networkProblem()
        val refused = ConnectException().networkProblem()
        val cut = java.io.IOException("reset").networkProblem()

        assertTrue(timeout!!.contains("tardó"))
        assertTrue(offline!!.contains("Sin conexión"))
        assertEquals(offline, refused)
        assertTrue(cut!!.contains("Se cortó"))
        assertNull(IllegalStateException("otro").networkProblem())
    }
}
