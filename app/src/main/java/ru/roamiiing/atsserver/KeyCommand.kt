package ru.roamiiing.atsserver

import kotlinx.serialization.json.JsonObject
import java.nio.ByteBuffer

internal data class KeyCommand(val key: String, val code: Int, val action: Int, val press: Long) {
    fun frame(): ByteArray = ByteBuffer.allocate(10)
        .put(action.toByte()).put(code.toByte()).putLong(press).array()

    companion object {
        fun parse(params: JsonObject): KeyCommand {
            val name = params.string("key")
            val code = LocalAdb.keyCode(name) ?: invalid("invalid_key")
            val action = when (if ("action" in params) params.string("action") else "tap") {
                "tap" -> KeySession.TAP
                "down" -> KeySession.DOWN
                "keep" -> KeySession.KEEP
                "up" -> KeySession.UP
                "cancel" -> KeySession.CANCEL
                else -> invalid("invalid_action")
            }
            val press = if (action == KeySession.TAP) 0L else params.number("pressId").also {
                if (it !in 1L..4294967295L) invalid("invalid_pressId")
            }
            return KeyCommand(name, code, action, press)
        }
    }
}
