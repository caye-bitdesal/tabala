package com.bitdesal.tabala.model.enums

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class EventType {
    @SerialName("assaig")
    ASSAIG,

    @SerialName("actuacio")
    ACTUACIO,

    @SerialName("altre")
    ALTRE,
}

@Serializable
enum class EventCategory {
    @SerialName("actuacio")
    ACTUACIO,

    @SerialName("taller")
    TALLER,

    @SerialName("diada")
    DIADA,

    @SerialName("trobada")
    TROBADA,

    @SerialName("assaig")
    ASSAIG,

    @SerialName("reunio")
    REUNIO,

    @SerialName("termini")
    TERMINI,

    @SerialName("altre")
    ALTRE,
}

@Serializable
enum class EventStatus {
    @SerialName("planned")
    PLANNED,

    @SerialName("confirmed")
    CONFIRMED,

    @SerialName("done")
    DONE,

    @SerialName("cancelled")
    CANCELLED,
}

@Serializable
enum class DressCode {
    @SerialName("full")
    FULL,

    @SerialName("shirt")
    SHIRT,

    @SerialName("casual")
    CASUAL,

    @SerialName("none")
    NONE,
}

@Serializable
enum class AttendanceStatus {
    @SerialName("yes")
    YES,

    @SerialName("no")
    NO,

    @SerialName("maybe")
    MAYBE,

    @SerialName("attended")
    ATTENDED,

    @SerialName("absent")
    ABSENT,
}
