package com.bitdesal.tabala.api

import kotlinx.serialization.Serializable

@Serializable
data class HealthResponse(
    val status: String,
    val version: String,
    val db: String,
)
