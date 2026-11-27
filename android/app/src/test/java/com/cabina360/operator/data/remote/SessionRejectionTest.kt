package com.cabina360.operator.data.remote

import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

class SessionRejectionTest {
    private fun http(code: Int) = HttpException(Response.error<Any>(code, "".toResponseBody()))

    @Test
    fun onlyExplicitServerRejectionClearsTheSession() {
        assertTrue(isSessionRejected(http(401)))
        assertTrue(isSessionRejected(http(400)))
    }

    @Test
    fun networkAndTemporaryErrorsKeepTheSession() {
        assertFalse(isSessionRejected(IOException("sin señal en el salón")))
        assertFalse(isSessionRejected(http(429)))
        assertFalse(isSessionRejected(http(503)))
    }
}
