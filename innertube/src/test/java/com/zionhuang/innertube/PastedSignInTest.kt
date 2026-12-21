package com.zionhuang.innertube

import io.ktor.client.request.HttpRequestBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A sign-in pasted by hand (Account, the token editor) from a text written on Windows ends in a carriage return, which no
 * header can hold.
 */
class PastedSignInTest {
    private val pasted = "SID=one; __Secure-3PAPISID=three; SAPISID=two\r"

    @Test
    fun `Ktor refuses a header with one, which is why it is never handed one`() {
        assertTrue(runCatching { HttpRequestBuilder().headers.append("cookie", pasted) }.isFailure)
    }

    @Test
    fun `a sign-in pasted with a carriage return signs in all the same, and makes a header`() {
        val client = InnerTube().apply { dataSyncId = "channel-1"; cookie = pasted }
        assertEquals("SID=one; __Secure-3PAPISID=three; SAPISID=two", client.cookie)
        // The account is named only while the cookie holds a sign-in.
        assertEquals("channel-1", client.accountId)
        HttpRequestBuilder().headers.append("cookie", client.cookie!!)
        // One with nothing to take out is as it was, and none is none.
        client.cookie = "SID=one; SAPISID=two"
        assertEquals("SID=one; SAPISID=two", client.cookie)
        client.cookie = null
        assertEquals(null, client.cookie)
    }
}
