package ru.roamiiing.atsserver

import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.Response.Status
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.DataInputStream
import java.io.IOException

@Serializable
internal data class TvInfo(val id: String, val name: String, val port: Int, val apiVersion: Int)

internal class TvHttpServer(
    private val info: TvInfo,
    private val launch: (IntentDto) -> Boolean
) : NanoHTTPD(info.port) {
    init {
        setAsyncRunner(object : DefaultAsyncRunner() {
            override fun exec(client: ClientHandler) {
                if (running.size >= 8) client.close() else super.exec(client)
            }
        })
    }

    override fun serve(session: IHTTPSession): Response {
        val expected = when (session.uri) {
            "/health", "/info" -> Method.GET
            "/intent" -> Method.POST
            else -> return error(Status.NOT_FOUND, "not_found")
        }
        if (session.method != expected) {
            return error(Status.METHOD_NOT_ALLOWED, "method_not_allowed").apply {
                addHeader("Allow", expected.name)
            }
        }
        return when (session.uri) {
            "/health" -> json(Status.OK, """{"status":"ok"}""")
            "/info" -> json(Status.OK, Json.encodeToString(info))
            else -> handleIntent(session)
        }
    }

    private fun handleIntent(session: IHTTPSession): Response {
        val headers = session.headers
        val type = headers["content-type"]?.substringBefore(';')?.trim()
        if (!type.equals("application/json", ignoreCase = true)) {
            return error(Status.UNSUPPORTED_MEDIA_TYPE, "expected_json")
        }
        if ("transfer-encoding" in headers || "content-length" !in headers) {
            return error(Status.LENGTH_REQUIRED, "content_length_required")
        }
        val size = headers["content-length"]?.toLongOrNull() ?: 0
        if (size <= 0) return error(Status.BAD_REQUEST, "invalid_length")
        if (size > 16 * 1024) return error(Status.PAYLOAD_TOO_LARGE, "body_too_large")

        val body = ByteArray(size.toInt())
        val dto = try {
            DataInputStream(session.inputStream).readFully(body)
            Json.decodeFromString<IntentDto>(body.decodeToString(throwOnInvalidSequence = true))
        } catch (_: IOException) {
            return error(Status.BAD_REQUEST, "invalid_body")
        } catch (_: IllegalArgumentException) {
            return error(Status.BAD_REQUEST, "invalid_json")
        }
        if (dto.action.isNullOrBlank() && dto.data.isNullOrBlank()) {
            return error(Status.BAD_REQUEST, "missing_action_or_data")
        }
        return if (launch(dto)) json(Status.ACCEPTED, """{"status":"accepted"}""")
        else error(Status.FORBIDDEN, "intent_rejected")
    }

    private fun error(status: Status, code: String) = json(status, """{"error":"$code"}""")

    private fun json(status: Status, body: String) =
        newFixedLengthResponse(status, "application/json; charset=utf-8", body).apply {
            closeConnection(true)
            addHeader("Cache-Control", "no-store")
        }
}
