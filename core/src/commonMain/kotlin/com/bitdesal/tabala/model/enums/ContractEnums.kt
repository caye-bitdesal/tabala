package com.bitdesal.tabala.model.enums

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class ContractType {
    @SerialName("dipu_catalog")
    DIPU_CATALOG,

    @SerialName("grant")
    GRANT,

    @SerialName("direct")
    DIRECT,

    @SerialName("exchange")
    EXCHANGE,

    @SerialName("neighbourhood_party")
    NEIGHBOURHOOD_PARTY,

    @SerialName("other")
    OTHER,
}

@Serializable
enum class ContractStatus {
    @SerialName("to_contact")
    TO_CONTACT,

    @SerialName("contacted")
    CONTACTED,

    @SerialName("proposal_sent")
    PROPOSAL_SENT,

    @SerialName("negotiating")
    NEGOTIATING,

    @SerialName("confirmed")
    CONFIRMED,

    @SerialName("done")
    DONE,

    @SerialName("invoiced")
    INVOICED,

    @SerialName("paid")
    PAID,

    @SerialName("discarded")
    DISCARDED,
}

@Serializable
enum class PaymentMethod {
    @SerialName("transfer")
    TRANSFER,

    @SerialName("cash")
    CASH,

    @SerialName("bizum")
    BIZUM,

    @SerialName("other")
    OTHER,
}
