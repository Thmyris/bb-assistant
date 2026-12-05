package com.barkbark.assistant.voice

import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress
import java.net.ServerSocket

/** The voice client against a stand-in for the home PC's speech server on 127.0.0.1. */
class VoiceClientTest {
    private lateinit var server: HttpServer
    private var code = 200
    private var body = ""
    private var gotBody = ByteArray(0)
    private var gotKind: String? = null
    private var gotType: String? = null
    private val base get() = "http://127.0.0.1:${server.address.port}"

    @Before
    fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/") { ex ->
            gotBody = ex.requestBody.readBytes()
            gotKind = ex.requestHeaders.getFirst("X-List-Kind")
            gotType = ex.requestHeaders.getFirst("Content-Type")
            val bytes = body.toByteArray()
            ex.sendResponseHeaders(code, bytes.size.toLong().takeIf { it > 0 } ?: -1)
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
    }

    @After
    fun stop() = server.stop(0)

    @Test
    fun itemsSendsWavAndKindAndReadsItems() {
        body = """{"text":"milk eggs and bread","items":["milk"," eggs ","","bread"]}"""
        val audio = wav(ByteArray(3200) { it.toByte() })
        val r = VoiceClient(base).items(audio, "shopping")
        assertEquals(VoiceClient.Reply.Items(listOf("milk", "eggs", "bread"), "milk eggs and bread"), r)
        assertArrayEquals(audio, gotBody)
        assertEquals("shopping", gotKind)
        assertEquals("audio/wav", gotType)
    }

    @Test
    fun noItemsIsNothingHeard() {
        body = """{"text":"","items":[]}"""
        assertEquals(VoiceClient.Reply.Problem(VoiceClient.NOTHING), VoiceClient(base).items(wav(ByteArray(10)), "todo"))
    }

    @Test
    fun stillLoadingShowsTheServersWords() {
        code = 503; body = """{"error":"Still loading the speech model."}"""
        assertEquals(VoiceClient.Reply.Problem("Still loading the speech model."), VoiceClient(base).items(wav(ByteArray(10)), "todo"))
    }

    @Test
    fun refusedAndTooLong() {
        code = 403; body = """{"error":"nope"}"""
        assertEquals(VoiceClient.Reply.Problem(VoiceClient.REFUSED), VoiceClient(base).items(wav(ByteArray(10)), "todo"))
        code = 413; body = ""
        assertEquals(VoiceClient.Reply.Problem("That was too long. Keep it under a minute."), VoiceClient(base).items(wav(ByteArray(10)), "todo"))
    }

    @Test
    fun health() {
        body = """{"ok":true,"ready":true,"version":"1"}"""
        assertEquals(VoiceClient.Reply.Ready, VoiceClient(base).health())
        body = """{"ok":true,"ready":false}"""
        assertEquals(VoiceClient.Reply.Problem(VoiceClient.LOADING), VoiceClient(base).health())
    }

    @Test
    fun nobodyThereIsUnreachable() {
        val port = ServerSocket(0).use { it.localPort }   // free port, nothing listening
        assertEquals(VoiceClient.Reply.Problem(VoiceClient.UNREACHABLE), VoiceClient("http://127.0.0.1:$port").health())
        assertEquals(VoiceClient.Reply.Problem(VoiceClient.UNREACHABLE), VoiceClient("https://no-such-host.invalid").health())
    }

    @Test
    fun slowServerTimesOut() {
        server.removeContext("/v1/")
        server.createContext("/v1/") { ex -> Thread.sleep(1500); ex.sendResponseHeaders(200, -1); ex.close() }
        val r = VoiceClient(base, readTimeoutMs = 300).health()
        assertEquals(VoiceClient.Reply.Problem("The home PC took too long to answer."), r)
    }

    @Test
    fun normalizeAddress() {
        assertEquals("https://pc.tail1.ts.net", VoiceClient.normalizeAddress(" pc.tail1.ts.net/ "))
        assertEquals("http://127.0.0.1:8791", VoiceClient.normalizeAddress("http://127.0.0.1:8791"))
        assertNull(VoiceClient.normalizeAddress("  "))
    }

    @Test
    fun wavHeader() {
        val w = wav(ByteArray(32000), 16000)
        assertEquals(44 + 32000, w.size)
        assertEquals("RIFF", String(w, 0, 4))
        assertEquals("WAVE", String(w, 8, 4))
        fun le32(at: Int) = (0..3).sumOf { (w[at + it].toInt() and 0xFF) shl (8 * it) }
        fun le16(at: Int) = (w[at].toInt() and 0xFF) or ((w[at + 1].toInt() and 0xFF) shl 8)
        assertEquals(1, le16(20)); assertEquals(1, le16(22))
        assertEquals(16000, le32(24)); assertEquals(32000, le32(28)); assertEquals(16, le16(34))
        assertEquals(32000, le32(40))
    }
}
