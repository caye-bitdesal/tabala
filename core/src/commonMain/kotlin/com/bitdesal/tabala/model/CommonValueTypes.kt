package com.bitdesal.tabala.model

import kotlinx.serialization.Serializable

@Serializable
data class FileRef(
    val id: String,
    val url: String,
    val thumbUrl: String? = null,
    val contentType: String,
    val size: Long,
)

@Serializable
data class GeoPoint(
    val latitude: Double,
    val longitude: Double,
)

@Serializable
data class PostalAddress(
    val street: String? = null,
    val postalCode: String? = null,
    val city: String? = null,
    val province: String? = null,
)

@Serializable
data class SocialLinks(
    val instagram: String? = null,
    val facebook: String? = null,
    val x: String? = null,
    val youtube: String? = null,
)

@Serializable
data class AttendanceSummary(
    val yes: Int = 0,
    val no: Int = 0,
    val maybe: Int = 0,
    val attended: Int = 0,
    val absent: Int = 0,
)
