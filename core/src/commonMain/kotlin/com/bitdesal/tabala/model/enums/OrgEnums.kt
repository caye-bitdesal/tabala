package com.bitdesal.tabala.model.enums

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class AreaKind {
    @SerialName("board")
    BOARD,

    @SerialName("area")
    AREA,
}

@Serializable
enum class AreaStatus {
    @SerialName("active")
    ACTIVE,

    @SerialName("developing")
    DEVELOPING,

    @SerialName("inactive")
    INACTIVE,
}

@Serializable
enum class MeetingFrequency {
    @SerialName("weekly")
    WEEKLY,

    @SerialName("biweekly")
    BIWEEKLY,

    @SerialName("monthly")
    MONTHLY,

    @SerialName("as_needed")
    AS_NEEDED,
}
