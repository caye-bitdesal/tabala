package com.bitdesal.tabala.api

import com.bitdesal.tabala.model.UserSelf
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
enum class AuthClientType {
    @SerialName("web")
    WEB,

    @SerialName("native")
    NATIVE,
}

@Serializable
data class AuthConfigResponse(
    val googleClientId: String,
)

@Serializable
data class GoogleAuthRequest(
    val idToken: String,
    val client: AuthClientType,
    val nonce: String? = null,
    val deviceName: String? = null,
)

@Serializable
data class RefreshRequest(
    val refreshToken: String? = null,
)

@Serializable
data class AuthTokenResponse(
    val accessToken: String,
    val expiresIn: Long,
    val user: UserSelf,
    val refreshToken: String? = null,
)

@Serializable
data class MeResponse(
    val user: UserSelf,
    val permissions: List<String>,
)

@Serializable
data class SessionSummary(
    val id: String,
    val clientType: AuthClientType,
    val userAgent: String? = null,
    val createdAt: Instant,
    val lastUsedAt: Instant,
    val expiresAt: Instant,
    val current: Boolean = false,
)
