package ru.roamiiing.atsserver

import kotlinx.serialization.Serializable

@Serializable
data class IntentDto (
    var action: String? = null,
    var data: String? = null,
    var pkg: String? = null,
)