package com.bitdesal.tabala.model.enums

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class FigureStatus {
    @SerialName("learning")
    LEARNING,

    @SerialName("consolidated")
    CONSOLIDATED,

    @SerialName("retired")
    RETIRED,
}

@Serializable
enum class DocumentKind {
    @SerialName("minutes")
    MINUTES,

    @SerialName("invoice")
    INVOICE,

    @SerialName("contract")
    CONTRACT,

    @SerialName("grant")
    GRANT,

    @SerialName("statutes")
    STATUTES,

    @SerialName("insurance")
    INSURANCE,

    @SerialName("consent")
    CONSENT,

    @SerialName("other")
    OTHER,
}
