package ru.roamiiing.atsserver

import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL

class TvHttpServerTest {
    private val intents = mutableListOf<IntentDto>()
    private val server = TvHttpServer(TvInfo("test-id", "TV", 0, 1)) {
        intents.add(it)
        it.action != "missing"
    }

    @Before fun start() = server.start(2000)
    @After fun stop() = server.stop()

    private fun request(path: String, status: Int, body: String? = null, type: String = "application/json"): String {
        val connection = URL("http://127.0.0.1:${server.listeningPort}/$path").openConnection() as HttpURLConnection
        try {
            connection.readTimeout = 3000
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
}
