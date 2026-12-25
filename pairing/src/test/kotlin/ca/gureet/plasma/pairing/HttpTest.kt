// SPDX-License-Identifier: GPL-3.0-or-later
package ca.gureet.plasma.pairing

import java.io.FilterInputStream
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** A phone's request, as it comes off the network. */
class HttpTest {
    /** [text] a few bytes at a time, as a slow connection hands it over. */
    private fun inPieces(text: String): InputStream = object : FilterInputStream(text.byteInputStream()) {
        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, minOf(len, 3))
    }

    private fun post(body: String, length: Int = body.toByteArray().size) =
        "POST /pair?code=7KQ4MZ HTTP/1.1\r\nHost: 192.168.1.42:8484\r\nContent-Type: application/x-www-form-urlencoded\r\nContent-Length: $length\r\n\r\n$body"

    @Test fun aBodyThatComesInPiecesIsReadWhole() {
        val request = Http.read(inPieces(post("name=Salon+T%C3%A9l%C3%A9&server=http%3A%2F%2Fexample.com")))!!

        assertEquals("POST", request.method)
        assertEquals("/pair", request.path)
        assertEquals(mapOf("code" to "7KQ4MZ"), request.query)
        assertEquals(mapOf("name" to "Salon Télé", "server" to "http://example.com"), request.form())
    }

    @Test fun aRequestWithoutABodyIsRead() {
        val request = Http.read("GET /pair HTTP/1.1\r\nHost: 192.168.1.42:8484\r\n\r\n".byteInputStream())!!

        assertEquals("/pair", request.path)
        assertEquals(0, request.body.size)
    }

    @Test fun aBodyCutShortIsNoRequest() {
        assertNull(Http.read(inPieces(post("name=Salon", length = 64))))
    }

    @Test fun aBodyBiggerThanAFormIsRefused() {
        assertThrows(TooLarge::class.java) { Http.read(post("", length = Http.MAX_BODY_BYTES + 1).byteInputStream()) }
    }
}
