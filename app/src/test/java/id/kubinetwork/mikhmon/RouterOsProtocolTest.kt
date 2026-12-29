package id.kubinetwork.mikhmon.routeros

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class RouterOsProtocolTest {
    @Test
    fun lengthEncodingRoundTripsAcrossRouterOsBoundaries() {
        listOf(0, 1, 127, 128, 16_383, 16_384, 2_097_151, 2_097_152, 268_435_455).forEach { expected ->
            val output = ByteArrayOutputStream()
            RouterOsProtocol.writeLength(output, expected)
            assertEquals(expected, RouterOsProtocol.readLength(ByteArrayInputStream(output.toByteArray())))
        }
    }

    @Test
    fun sentenceRoundTripsAndParsesAttributes() {
        val output = ByteArrayOutputStream()
        RouterOsProtocol.writeSentence(output, listOf("/system/resource/print", "=.proplist=version,uptime", "=comment=Router utama"))
        val words = RouterOsProtocol.readSentence(ByteArrayInputStream(output.toByteArray()))!!
        val sentence = RouterOsProtocol.parseSentence(words)
        assertEquals("/system/resource/print", sentence.type)
        assertEquals("version,uptime", sentence.attributes[".proplist"])
        assertEquals("Router utama", sentence.attributes["comment"])
        assertTrue(sentence.attributes.size == 2)
    }

    @Test
    fun clientReconnectsOnceAfterTransportFailure() = kotlinx.coroutines.runBlocking {
        var connects = 0
        var requests = 0
        val client = RouterOsClient {
            object : RouterOsTransport {
                override fun connect(profile: RouterProfile) { connects++ }
                override fun request(words: List<String>): RouterOsResponse {
                    requests++
                    if (requests == 1) throw java.io.IOException("offline")
                    return RouterOsResponse(listOf(RouterOsSentence("!done")))
                }
                override fun close() = Unit
            }
        }
        client.connect(RouterProfile("r1", "Router", "127.0.0.1", 8729, "admin", "secret"))
        val result = client.execute(listOf("/system/resource/print"))
        assertTrue(result.done)
        assertEquals(2, connects)
        assertEquals(2, requests)
    }
}

