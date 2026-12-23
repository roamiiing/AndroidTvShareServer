package ru.roamiiing.atsserver

import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class ControlsTest {
    private fun request(path: String, status: Int, json: String? = null): String {
        val body = json.orEmpty().toByteArray()
        val method = if (json == null) "GET" else "POST"
        val response = Socket("127.0.0.1", 8888).use { socket ->
            socket.soTimeout = 4000
            val out = socket.getOutputStream()
            out.write(("$method /$path HTTP/1.1\r\nHost: tv\r\nContent-Type: application/json\r\n" +
                "Content-Length: ${body.size}\r\n\r\n").toByteArray())
            out.write(body)
            socket.getInputStream().bufferedReader().readText()
        }
        assertTrue(response, response.startsWith("HTTP/1.1 $status "))
        return response.substringAfter("\r\n\r\n")
    }

    @Test fun controlsAndPermissions() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            instrumentation.waitForIdleSync()
            scenario.onActivity { activity ->
                assertTrue(activity.findViewById<android.view.View>(R.id.adb_settings).isShown)
            }
            var caps = request("capabilities", 200)
            if (InstrumentationRegistry.getArguments().getString("requireControls") == "true") {
                val deadline = android.os.SystemClock.elapsedRealtime() + 12000
                while (!caps.contains("\"textInput\":true") && android.os.SystemClock.elapsedRealtime() < deadline) {
                    Thread.sleep(250)
                    caps = request("capabilities", 200)
                }
                assertTrue(caps, caps.contains("\"textInput\":true"))
                assertTrue(caps, caps.contains("\"mediaSessions\":true"))
            }
            assertTrue(request("apps", 200).contains("ru.roamiiing.atsserver"))
            assertTrue(request("volume", 200).contains("\"current\""))
            request("apps/launch", 409, """{"package":"invalid.app.missing"}""")
            if (caps.contains("\"textInput\":true")) {
                lateinit var field: EditText
                scenario.onActivity { activity ->
                    field = EditText(activity)
                    field.showSoftInputOnFocus = false
                    activity.setContentView(field)
                    assertTrue(field.requestFocus())
                }
                instrumentation.waitForIdleSync()
                Thread.sleep(500)
                request("remote/text", 202, """{"text":"Поиск 123"}""")
                scenario.onActivity { assertEquals("Поиск 123", field.text.toString()) }
            } else {
                request("remote/text", 403, """{"text":"abc"}""")
            }
            if (caps.contains("\"mediaSessions\":true")) verifyMedia()
            else request("media", 403)
        }
    }

    private fun verifyMedia() {
        val session = MediaSession(InstrumentationRegistry.getInstrumentation().targetContext, "ATS test")
        val positions = LinkedBlockingQueue<Long>()
        try {
            session.setCallback(object : MediaSession.Callback() {
                override fun onSeekTo(pos: Long) { positions.offer(pos) }
            }, Handler(Looper.getMainLooper()))
            session.setMetadata(MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "Тестовое видео")
                .putLong(MediaMetadata.METADATA_KEY_DURATION, 60000).build())
            session.setPlaybackState(PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_PAUSE)
                .setState(PlaybackState.STATE_PLAYING, 1000, 1f).build())
            session.isActive = true
            val media = request("media", 200)
            assertTrue(media, media.contains("Тестовое видео"))
            request("media/seek", 400, """{"positionMs":60001}""")
            request("media/seek", 202, """{"positionMs":12000}""")
            assertEquals(12000L, positions.poll(3, TimeUnit.SECONDS))
        } finally {
            session.release()
        }
    }
}
