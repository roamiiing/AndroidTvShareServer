package ru.roamiiing.atsserver

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.*
import org.junit.Test

class KeySessionTest {
    private val events = mutableListOf<String>()
    private val session = KeySession({ code, start, now, up, repeat, cancelled ->
        events.add("$code $start $now $up $repeat $cancelled")
    }, 500, 50)

    @Test fun tapHasNoRepeat() {
        session.accept(KeySession.TAP, 20, 0, 100)
        session.tick(1300)
        assertEquals(listOf("20 100 100 false 0 false", "20 100 100 true 0 false"), events)
    }

    @Test fun heldCenterRepeatsWithOriginalDownTimeAndStopsOnRelease() {
        session.accept(KeySession.DOWN, 23, 12, 100)
        session.accept(KeySession.KEEP, 23, 12, 400)
        session.tick(599)
        session.tick(600)
        session.tick(650)
        session.accept(KeySession.UP, 23, 12, 660)
        session.tick(900)
        assertEquals(listOf("23 100 100 false 0 false", "23 100 600 false 1 false",
            "23 100 650 false 2 false", "23 100 660 true 0 false"), events)
    }

    @Test fun missingReleaseCancelsWithoutCreatingLongPress() {
        session.accept(KeySession.DOWN, 23, 44, 0)
        session.tick(500)
        session.tick(850)
        session.accept(KeySession.KEEP, 23, 44, 900)
        session.tick(1000)
        assertEquals(listOf("23 0 0 false 0 false", "23 0 850 true 0 true"), events)
    }

    @Test fun olderPointerCannotReleaseANewerOne() {
        session.accept(KeySession.DOWN, 19, 1, 0)
        session.accept(KeySession.DOWN, 19, 2, 20)
        session.accept(KeySession.UP, 19, 1, 30)
        session.accept(KeySession.KEEP, 19, 2, 270)
        session.tick(520)
        session.accept(KeySession.CANCEL, 19, 2, 530)
        assertEquals("19 0 20 true 0 true", events[1])
        assertEquals("19 20 520 false 1 false", events[3])
        assertEquals("19 20 530 true 0 true", events.last())
    }

    @Test fun framesOnlyAcceptKnownActionsAndKeys() {
        fun parse(json: String) = KeyCommand.parse(Json.decodeFromString<JsonObject>(json))
        assertEquals(KeySession.TAP, parse("""{"key":"DPAD_UP"}""").action)
        assertEquals(10, parse("""{"key":"BACK","action":"down","pressId":123}""").frame().size)
        for (input in listOf("""{"key":"POWER"}""", """{"key":"MENU","action":"other"}""",
            """{"key":"MENU","action":"up"}""", """{"key":"MENU","action":"down","pressId":0}""")) {
            assertThrows(ApiError::class.java) { parse(input) }
        }
        for (code in 0..255) assertEquals(code in listOf(3,4,19,20,21,22,23,82),KeyDaemon.allowed(code))
    }
}
