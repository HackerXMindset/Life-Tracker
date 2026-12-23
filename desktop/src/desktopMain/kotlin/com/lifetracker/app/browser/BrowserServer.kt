package com.lifetracker.app.browser

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import org.json.JSONObject

/**
 * The listener the browser extension talks to. Rules (docs/browser-extension-protocol.md):
 * - it listens on 127.0.0.1 only, never the network;
 * - every call needs "Authorization: Bearer <pairing code>";
 * - a call that carries a web page's Origin, or a Host header other than this computer, is refused (a website cannot reach it,
 *   even through a DNS trick);
 * - it sends no CORS headers.
 */
class BrowserServer(
    private val code: String,
    private val port: Int = DEFAULT_PORT,
    private val clock: () -> Long = System::currentTimeMillis,
    private val extensionVersion: () -> String? = { null },
    private val onHeartbeat: (Heartbeat) -> Unit,
) {
    companion object {
        const val DEFAULT_PORT = 47821
        const val MAX_BODY = 16 * 1024
        const val MAX_CLOCK_SKEW_MS = 5 * 60_000L
        private val LOOPBACK: InetAddress = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
    }

    private var server: HttpServer? = null

    /** The port actually in use (differs from the asked one when 0 was asked). Null while stopped. */
    val boundPort: Int? get() = server?.address?.port

    /** Starts listening. Returns false when the port is taken, so the app can tell the person instead of crashing. */
    @Synchronized
    fun start(): Boolean {
        if (server != null) return true
        return try {
            val s = HttpServer.create(InetSocketAddress(LOOPBACK, port), 0)
            s.createContext("/") { ex -> handle(ex) }
            s.executor = Executors.newFixedThreadPool(2) { r -> Thread(r, "kairos-browser-server").apply { isDaemon = true } }
            s.start()
            server = s
            true
        } catch (e: Exception) {
            false
        }
    }

    @Synchronized
    fun stop() {
        server?.stop(0)
        (server?.executor as? java.util.concurrent.ExecutorService)?.shutdownNow()
        server = null
    }

    private fun handle(ex: HttpExchange) {
        try {
            ex.use {
                val result = respond(it)
                it.sendResponseHeaders(result.first, if (result.second == null) -1 else result.second!!.size.toLong())
                result.second?.let { body -> it.responseBody.use { out -> out.write(body) } }
            }
        } catch (e: Exception) {
            // Never let one bad call take the listener down.
        }
    }

    private fun respond(ex: HttpExchange): Pair<Int, ByteArray?> {
        if (!hostIsThisComputer(ex.requestHeaders.getFirst("Host"))) return 403 to null
        val origin = ex.requestHeaders.getFirst("Origin")
        if (origin != null && (origin.startsWith("http://") || origin.startsWith("https://"))) return 403 to null
        val auth = ex.requestHeaders.getFirst("Authorization") ?: return 401 to null
        if (!auth.startsWith("Bearer ") || !PairingCode.matches(code, auth.removePrefix("Bearer ").trim())) return 401 to null

        return when (ex.requestURI.path) {
            "/v1/ping" -> if (ex.requestMethod == "GET") 200 to """{"app":"Kairos","protocol":${Heartbeat.PROTOCOL}}""".toByteArray() else 405 to null
            "/v1/heartbeat" -> if (ex.requestMethod == "POST") heartbeat(ex) else 405 to null
            else -> 404 to null
        }
    }

    private fun heartbeat(ex: HttpExchange): Pair<Int, ByteArray?> {
        val bytes = ex.requestBody.readNBytes(MAX_BODY + 1)
        if (bytes.size > MAX_BODY) return 413 to null
        val beat = Heartbeat.parse(String(bytes, Charsets.UTF_8)) ?: return 400 to null
        val now = clock()
        // A wrong clock in the browser must not put visits in the wrong day: use our own time if it is far off.
        val fixed = if (kotlin.math.abs(beat.ts - now) > MAX_CLOCK_SKEW_MS) beat.copy(ts = now) else beat
        onHeartbeat(fixed)
        val version = extensionVersion() ?: return 204 to null
        return 200 to JSONObject().put("extension", version).toString().toByteArray()
    }

    private fun hostIsThisComputer(host: String?): Boolean {
        if (host == null) return false
        val name = host.substringBefore(':').lowercase()
        return name == "127.0.0.1" || name == "localhost"
    }
}
