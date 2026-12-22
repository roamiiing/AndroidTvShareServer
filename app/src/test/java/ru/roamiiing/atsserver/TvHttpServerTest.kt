package ru.roamiiing.atsserver

import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL

class TvHttpServerTest {
    private val intents = mutableListOf<IntentDto>()
    private val commands = mutableListOf<String>()
    private val server = TvHttpServer(TvInfo("test-id", "TV", 0, 1), { path, params ->
        commands.add(path)
        if (path == "/volume/set") params.number("level")
        if (path == "/remote/key") params.string("key")
        if (path == "/media") denied("notification_access_required")
        null
    }) {
        intents.add(it)
        it.action != "missing"
    }

    @Before fun start() = server.start(2000)
    @After fun stop() = server.stop()

    private fun request(path: String, status: Int, body: String? = null, type: String = "application/json", method: String? = null): String {
        val connection = URL("http://127.0.0.1:${server.listeningPort}/$path").openConnection() as HttpURLConnection
        try {
            connection.readTimeout = 3000
            if (method != null) connection.requestMethod = method
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", type)
                connection.outputStream.use { it.write(body.toByteArray()) }
            }
            assertEquals(status, connection.responseCode)
            val stream = if (status >= 400) connection.errorStream else connection.inputStream
            return stream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    @Test fun statusAndRoutes() {
        assertEquals("""{"status":"ok"}""", request("health", 200))
        assertTrue(request("info", 200).contains("test-id"))
        request("unknown", 404)
        request("intent", 405)
        request("info", 405, "{}")
        assertTrue(intents.isEmpty())
    }

    @Test fun acceptsUtf8AndReportsRejectedLaunch() {
        request("intent", 202, """{"data":"https://example.org/тест","pkg":"example"}""", "application/json; charset=utf-8")
        assertEquals(IntentDto(data = "https://example.org/тест", pkg = "example"), intents.single())
        request("intent", 403, """{"action":"missing"}""")
    }

    @Test fun invalidRequestsDoNotLaunchOrStopTheServer() {
        request("intent", 400, "{")
        request("intent", 400, "{}")
        request("intent", 415, """{"action":"open"}""", "text/plain")
        request("intent", 413, "x".repeat(16385))
        assertTrue(intents.isEmpty())
        request("health", 200)
    }

    @Test fun routesControlsAndValidatesParameters() {
        request("volume", 202, """{"level":4}""", method = "PUT")
        request("volume/up", 202, method = "POST")
        request("media/pause", 202, "{}")
        request("remote/key", 202, """{"key":"HOME"}""")
        assertEquals(listOf("/volume/set", "/volume/up", "/media/pause", "/remote/key"), commands)
        request("volume", 405, "{}")
        request("volume", 400, """{"level":"4"}""", method = "PUT")
        request("remote/key", 400, """{"key":5}""")
        request("media", 403)
        request("media/unknown", 404, "{}")
    }

    @Test fun supportsTypedExtrasAndRejectsNestedValues() {
        request("intent", 202, """{"data":"https://example.org","type":"video/mp4","extras":{"position":1000,"flag":true}}""")
        val dto = intents.single()
        assertEquals("video/mp4", dto.type)
        assertEquals(1000L, dto.extras.number("position"))
        request("intent", 400, """{"action":"open","extras":{"nested":{}}}""")
        assertEquals(1, intents.size)
    }

    @Test fun onlyPublishedRemoteCanUseBrowserApi() {
        fun send(method: String, origin: String): String =
            java.net.Socket("127.0.0.1", server.listeningPort).use { socket ->
                socket.soTimeout = 2000
                val headers = "$method /volume/up HTTP/1.1\r\nHost: tv\r\nOrigin: $origin\r\n" +
                    "Content-Type: application/json\r\nContent-Length: 2\r\nConnection: close\r\n\r\n{}"
                socket.getOutputStream().write(headers.toByteArray())
                socket.getInputStream().bufferedReader().readText()
            }
        val preflight = send("OPTIONS", REMOTE_ORIGIN)
        assertTrue(preflight.startsWith("HTTP/1.1 204"))
        assertTrue(preflight.contains("Access-Control-Allow-Origin: $REMOTE_ORIGIN"))
        assertTrue(preflight.contains("Access-Control-Allow-Private-Network: true"))
        val denied = send("POST", "$REMOTE_ORIGIN.example.org")
        assertTrue(denied.startsWith("HTTP/1.1 403"))
        assertFalse(denied.contains("Access-Control-Allow-Origin"))
        assertTrue(commands.isEmpty())
        assertTrue(send("POST", REMOTE_ORIGIN).contains("Access-Control-Allow-Origin: $REMOTE_ORIGIN"))
        assertEquals(listOf("/volume/up"), commands)
    }
}
