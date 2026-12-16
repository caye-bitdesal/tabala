package com.bitdesal.tabala.model.enums

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class AccountRole {
    @SerialName("member")
    MEMBER,

    @SerialName("technical")
    TECHNICAL,

    @SerialName("board")
    BOARD,

    @SerialName("admin")
    ADMIN,
}

@Serializable
enum class AccountStatus {
    @SerialName("invited")
    INVITED,

    @SerialName("active")
    ACTIVE,

    @SerialName("disabled")
    DISABLED,
}

@Serializable
enum class MemberStatus {
    @SerialName("active")
    ACTIVE,

    @SerialName("inactive")
    INACTIVE,

    @SerialName("on_leave")
    ON_LEAVE,

    @SerialName("deleted")
    DELETED,
}

@Serializable
enum class MembershipType {
    @SerialName("member")
    MEMBER,

    @SerialName("collaborator")
    COLLABORATOR,

    @SerialName("honorary")
    HONORARY,
}

@Serializable
enum class Relationship {
    @SerialName("mother")
    MOTHER,

    @SerialName("father")
    FATHER,

    @SerialName("legal_guardian")
    LEGAL_GUARDIAN,

    @SerialName("partner")
    PARTNER,

    @SerialName("sibling")
    SIBLING,

    @SerialName("grandparent")
    GRANDPARENT,

    @SerialName("friend")
    FRIEND,

    @SerialName("other")
    OTHER,
}

@Serializable
enum class ShirtSize {
    @SerialName("xs")
    XS,

    @SerialName("s")
    S,

    @SerialName("m")
    M,

    @SerialName("l")
    L,

    @SerialName("xl")
    XL,

    @SerialName("xxl")
    XXL,

    @SerialName("xxxl")
    XXXL,

    @SerialName("kids_4")
    KIDS_4,

    @SerialName("kids_6")
    KIDS_6,

    @SerialName("kids_8")
    KIDS_8,

    @SerialName("kids_10")
    KIDS_10,

    @SerialName("kids_12")
    KIDS_12,

    @SerialName("kids_14")
    KIDS_14,
}

@Serializable
enum class PreferredLocale {
    @SerialName("ca")
    CA,

    @SerialName("es")
    ES,

    @SerialName("en")
    EN,
}
