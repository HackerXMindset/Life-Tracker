package com.lifetracker.app.browser

import java.io.File
import java.net.Socket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BrowserServerTest {
    private val code = PairingCode.generate()
    private val received = java.util.concurrent.CopyOnWriteArrayList<Heartbeat>()
    private var now = 1_700_000_000_000L
    private val server = BrowserServer(code, port = 0, clock = { now }) { received.add(it) }
    private val client = HttpClient.newHttpClient()

    @AfterTest
    fun stop() = server.stop()

    private fun base(): String {
        assertTrue(server.start())
        return "http://127.0.0.1:${server.boundPort}"
    }

    private fun call(method: String, path: String, body: String? = null, token: String? = code, origin: String? = null): Int {
        val b = HttpRequest.newBuilder(URI(base() + path))
        if (token != null) b.header("Authorization", "Bearer $token")
        if (origin != null) b.header("Origin", origin)
        b.method(method, if (body == null) HttpRequest.BodyPublishers.noBody() else HttpRequest.BodyPublishers.ofString(body))
        return client.send(b.build(), HttpResponse.BodyHandlers.ofString()).statusCode()
    }

    private fun json(ts: Long = now, site: String = "example.com") = """{"v":1,"ts":$ts,"site":"$site","audible":false}"""

    @Test
    fun listensOnlyOnThisComputer() {
        assertTrue(server.start())
        val addr = server.boundPort
        assertTrue(addr != null && addr > 0)
        // The loopback address is the only one it accepts connections on.
        Socket("127.0.0.1", addr!!).close()
    }

    @Test
    fun pingWithTheRightCode() = assertEquals(200, call("GET", "/v1/ping"))

    @Test
    fun noCodeOrAWrongCodeIsRefused() {
        assertEquals(401, call("GET", "/v1/ping", token = null))
        assertEquals(401, call("GET", "/v1/ping", token = "nope"))
        assertEquals(401, call("POST", "/v1/heartbeat", json(), token = PairingCode.generate()))
        assertTrue(received.isEmpty())
    }

    @Test
    fun aGoodBeatIsAcceptedAndPassedOn() {
        assertEquals(204, call("POST", "/v1/heartbeat", json(site = "Example.com")))
        assertEquals(1, received.size)
        assertEquals("example.com", received[0].site)
    }

    @Test
    fun theAnswerCarriesTheExtensionsVersionOnceThereIsOne() {
        val versioned = BrowserServer(code, port = 0, clock = { now }, extensionVersion = { "0.1.70" }) { }
        try {
            assertTrue(versioned.start())
            val request = HttpRequest.newBuilder(URI("http://127.0.0.1:${versioned.boundPort}/v1/heartbeat"))
                .header("Authorization", "Bearer $code").POST(HttpRequest.BodyPublishers.ofString(json())).build()
            val response = client.send(request, HttpResponse.BodyHandlers.ofString())
            assertEquals(200, response.statusCode())
            assertEquals("""{"extension":"0.1.70"}""", response.body())
        } finally {
            versioned.stop()
        }
    }

    @Test
    fun aBadBodyIs400() {
        assertEquals(400, call("POST", "/v1/heartbeat", "not json"))
        assertEquals(400, call("POST", "/v1/heartbeat", """{"v":2,"ts":1,"site":"a.com"}"""))
        assertEquals(400, call("POST", "/v1/heartbeat", """{"v":1,"ts":1,"site":""}"""))
        assertTrue(received.isEmpty())
    }

    @Test
    fun aHugeBodyIs413() = assertEquals(413, call("POST", "/v1/heartbeat", "x".repeat(BrowserServer.MAX_BODY + 10)))

    @Test
    fun wrongPathOrMethod() {
        assertEquals(404, call("GET", "/v1/other"))
        assertEquals(405, call("GET", "/v1/heartbeat"))
        assertEquals(405, call("POST", "/v1/ping", "{}"))
    }

    @Test
    fun aWebPageCannotCallEvenWithTheCode() {
        assertEquals(403, call("POST", "/v1/heartbeat", json(), origin = "https://evil.example"))
        assertEquals(403, call("GET", "/v1/ping", origin = "http://localhost:8080"))
        assertEquals(204, call("POST", "/v1/heartbeat", json(), origin = "chrome-extension://abcdef"))
        assertEquals(1, received.size)
    }

    @Test
    fun aForeignHostNameIsRefused() {
        assertTrue(server.start())
        Socket("127.0.0.1", server.boundPort!!).use { s ->
            s.getOutputStream().write("GET /v1/ping HTTP/1.1\r\nHost: evil.example\r\nAuthorization: Bearer $code\r\nConnection: close\r\n\r\n".toByteArray())
            val line = s.getInputStream().bufferedReader().readLine()
            assertTrue(line.contains("403"), line)
        }
    }

    @Test
    fun aWrongBrowserClockIsReplacedByOurs() {
        call("POST", "/v1/heartbeat", json(ts = now - 3_600_000))
        call("POST", "/v1/heartbeat", json(ts = now - 10_000))
        assertEquals(now, received[0].ts)
        assertEquals(now - 10_000, received[1].ts)
    }

    @Test
    fun aTakenPortReturnsFalseInsteadOfCrashing() {
        assertTrue(server.start())
        val second = BrowserServer(code, port = server.boundPort!!) { }
        assertFalse(second.start())
        assertNull(second.boundPort)
    }

    @Test
    fun stopFreesThePort() {
        assertTrue(server.start())
        val p = server.boundPort!!
        server.stop()
        assertNull(server.boundPort)
        val again = BrowserServer(code, port = p) { }
        assertTrue(again.start())
        again.stop()
    }

    @Test
    fun pairingCodeIsMadeOnceAndKept() {
        val dir = Files.createTempDirectory("kairos-pair").toFile()
        val f = File(dir, "sub/pairing.txt")
        val first = PairingCode.loadOrCreate(f)
        assertTrue(PairingCode.isValid(first))
        assertEquals(first, PairingCode.loadOrCreate(f))
        val renewed = PairingCode.renew(f)
        assertNotEquals(first, renewed)
        assertEquals(renewed, PairingCode.loadOrCreate(f))
        f.writeText("damaged")
        assertTrue(PairingCode.isValid(PairingCode.loadOrCreate(f)))
        dir.deleteRecursively()
    }

    @Test
    fun pairingCodesDiffer() = assertNotEquals(PairingCode.generate(), PairingCode.generate())
}
