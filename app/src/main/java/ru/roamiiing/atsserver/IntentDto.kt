package ru.roamiiing.atsserver

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class IntentDto(
    val action: String? = null,
    val data: String? = null,
    val pkg: String? = null,
    val type: String? = null,
    val extras: JsonObject = JsonObject(emptyMap())
)
