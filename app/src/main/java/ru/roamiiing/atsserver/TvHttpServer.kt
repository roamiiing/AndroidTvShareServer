package ru.roamiiing.atsserver

import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.Response.Status
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.io.DataInputStream
import java.io.IOException

@Serializable
internal data class TvInfo(val id: String, val name: String, val port: Int, val apiVersion: Int)

internal class ApiError(val status: Status, val code: String) : RuntimeException(code)
internal fun unavailable(code: String): Nothing = throw ApiError(Status.CONFLICT, code)
internal fun denied(code: String): Nothing = throw ApiError(Status.FORBIDDEN, code)
internal fun invalid(code: String): Nothing = throw ApiError(Status.BAD_REQUEST, code)

internal class TvHttpServer(
    private val info: TvInfo,
    private val control: (String, JsonObject) -> JsonElement? = { _, _ -> unavailable("unavailable") },
    private val launch: (IntentDto) -> Boolean
) : NanoHTTPD(info.port) {
    private val buttons = listOf("up", "down", "mute", "unmute", "toggle").map { "/volume/$it" } +
        listOf("play", "pause", "toggle", "stop", "next", "previous").map { "/media/$it" }

    private val routes = mapOf(
        "/health" to "GET", "/info" to "GET", "/capabilities" to "GET",
        "/apps" to "GET", "/apps/launch" to "POST", "/intent" to "POST",
        "/volume" to "GET, PUT", "/media" to "GET", "/media/seek" to "POST",
        "/remote/key" to "POST", "/remote/text" to "POST"
    ) + buttons.associateWith { "POST" }

    init {
        setAsyncRunner(object : DefaultAsyncRunner() {
            override fun exec(client: ClientHandler) {
                if (running.size >= 8) client.close() else super.exec(client)
            }
        })
    }

    override fun serve(session: IHTTPSession): Response {
        val origin = session.headers["origin"]
        if (origin != null && origin != REMOTE_ORIGIN) return error(Status.FORBIDDEN, "origin_denied")
        val response = if (session.method == Method.OPTIONS && origin == REMOTE_ORIGIN) {
            newFixedLengthResponse(Status.NO_CONTENT, "text/plain", "").apply {
                closeConnection(true)
                addHeader("Access-Control-Allow-Methods", "GET, POST, PUT, OPTIONS")
                addHeader("Access-Control-Allow-Headers", "Content-Type")
                addHeader("Access-Control-Allow-Private-Network", "true")
                addHeader("Access-Control-Max-Age", "600")
            }
        } else handle(session)
        response.addHeader("Vary", "Origin")
        if (origin == REMOTE_ORIGIN) response.addHeader("Access-Control-Allow-Origin", REMOTE_ORIGIN)
        return response
    }

    private fun handle(session: IHTTPSession): Response {
        val path = session.uri
        val methods = routes[path] ?: return error(Status.NOT_FOUND, "not_found")
        if (session.method.name !in methods.split(", ")) {
            return error(Status.METHOD_NOT_ALLOWED, "method_not_allowed").apply { addHeader("Allow", methods) }
        }
        return try {
            val params = if (session.method == Method.GET) JsonObject(emptyMap()) else readBody(session)
            val result = when (path) {
                "/health" -> buildJsonObject { put("status", "ok") }
                "/info" -> Json.encodeToJsonElement(info)
                "/intent" -> {
                    val dto = Json.decodeFromJsonElement<IntentDto>(params)
                    if (dto.action.isNullOrBlank() && dto.data.isNullOrBlank()) invalid("missing_action_or_data")
                    if (dto.extras.values.any { it !is JsonPrimitive || it is JsonNull }) invalid("invalid_extra")
                    if (!launch(dto)) denied("intent_rejected")
                    null
                }
                else -> control(if (session.method == Method.PUT) "/volume/set" else path, params)
            }
            if (result == null) json(Status.ACCEPTED, """{"status":"accepted"}""")
            else json(Status.OK, result.toString())
        } catch (e: ApiError) {
            error(e.status, e.code)
        } catch (_: IOException) {
            error(Status.BAD_REQUEST, "invalid_body")
        } catch (_: IllegalArgumentException) {
            error(Status.BAD_REQUEST, "invalid_json")
        } catch (_: SecurityException) {
            error(Status.FORBIDDEN, "permission_denied")
        } catch (_: RuntimeException) {
            error(Status.INTERNAL_ERROR, "command_failed")
        }
    }

    private fun readBody(session: IHTTPSession): JsonObject {
        val headers = session.headers
        // Простая кнопка без тела. Не принимаем отправку формы со сторонней веб-страницы.
        if (session.uri in buttons && "transfer-encoding" !in headers &&
            (headers["content-length"] ?: "0") == "0" && "origin" !in headers) {
            return JsonObject(emptyMap())
        }
        if ("transfer-encoding" in headers || "content-length" !in headers) {
            throw ApiError(Status.LENGTH_REQUIRED, "content_length_required")
        }
        val type = headers["content-type"]?.substringBefore(';')?.trim()
        if (!type.equals("application/json", ignoreCase = true)) {
            throw ApiError(Status.UNSUPPORTED_MEDIA_TYPE, "expected_json")
        }
        val size = headers["content-length"]?.toLongOrNull() ?: 0
        if (size <= 0) invalid("invalid_length")
        if (size > 16 * 1024) throw ApiError(Status.PAYLOAD_TOO_LARGE, "body_too_large")
        val body = ByteArray(size.toInt())
        DataInputStream(session.inputStream).readFully(body)
        return Json.decodeFromString<JsonObject>(body.decodeToString(throwOnInvalidSequence = true))
    }

    private fun error(status: Status, code: String) = json(status, """{"error":"$code"}""")

    private fun json(status: Status, body: String) =
        newFixedLengthResponse(status, "application/json; charset=utf-8", body).apply {
            closeConnection(true)
            addHeader("Cache-Control", "no-store")
        }
}
