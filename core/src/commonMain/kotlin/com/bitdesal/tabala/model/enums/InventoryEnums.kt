package com.bitdesal.tabala.model.enums

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class InventoryCategory {
    @SerialName("merch")
    MERCH,

    @SerialName("clothing")
    CLOTHING,

    @SerialName("technical")
    TECHNICAL,

    @SerialName("other")
    OTHER,
}

@Serializable
enum class ItemCondition {
    @SerialName("new")
    NEW,

    @SerialName("good")
    GOOD,

    @SerialName("worn")
    WORN,

    @SerialName("broken")
    BROKEN,

    @SerialName("lost")
    LOST,
}
