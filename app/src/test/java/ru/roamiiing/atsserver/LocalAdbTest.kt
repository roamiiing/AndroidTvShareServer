package ru.roamiiing.atsserver

import org.junit.Assert.*
import org.junit.Test

class LocalAdbTest {
    @Test fun onlyKnownKeysMapToFixedCodes() {
        val codes = mapOf("DPAD_UP" to 19, "DPAD_DOWN" to 20, "DPAD_LEFT" to 21,
            "DPAD_RIGHT" to 22, "DPAD_CENTER" to 23, "HOME" to 3, "BACK" to 4, "MENU" to 82)
        codes.forEach { (name, code) -> assertEquals(code, LocalAdb.keyCode(name)) }
        for (invalid in listOf("19", "POWER", "DPAD_LEFT ", "DPAD_DOWN\n", "")) {
            assertNull(LocalAdb.keyCode(invalid))
        }
    }
}
