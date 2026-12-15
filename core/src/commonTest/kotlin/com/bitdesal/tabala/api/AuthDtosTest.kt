package com.bitdesal.tabala.api

import com.bitdesal.tabala.model.UserAccount
import com.bitdesal.tabala.model.UserSelf
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.model.enums.AccountStatus
import com.bitdesal.tabala.model.enums.MemberStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class AuthDtosTest {

    private val now = Instant.parse("2026-08-15T18:00:00Z")
    private val sampleUser = UserSelf(
        id = "u-1",
        name = "Toni",
        status = MemberStatus.ACTIVE,
        account = UserAccount(
            role = AccountRole.BOARD,
            loginEmail = "toni@example.org",
            status = AccountStatus.ACTIVE,
            googleLinked = true,
        ),
        version = 1,
        createdAt = now,
        updatedAt = now,
    )

    @Test
    fun `AuthTokenResponse omits refreshToken in web cookie mode and preserves it in native mode`() {
        val webResponse = AuthTokenResponse(
            accessToken = "jwt-access",
            expiresIn = 900L,
            user = sampleUser,
            refreshToken = null,
        )
        val webJson = TabalaJson.encodeToString(webResponse)
        assertFalse(webJson.contains("refreshToken"))
        val decodedWeb = TabalaJson.decodeFromString<AuthTokenResponse>(webJson)
        assertNull(decodedWeb.refreshToken)
        assertEquals(webResponse, decodedWeb)

        val nativeResponse = webResponse.copy(refreshToken = "opaque-refresh")
        val nativeJson = TabalaJson.encodeToString(nativeResponse)
        assertTrue(nativeJson.contains(""""refreshToken":"opaque-refresh""""))
        assertEquals(nativeResponse, TabalaJson.decodeFromString<AuthTokenResponse>(nativeJson))
    }

    @Test
    fun `Auth request, config, MeResponse, and SessionSummary round-trip cleanly`() {
        val authReq = GoogleAuthRequest(
            idToken = "google-id-token",
            client = AuthClientType.WEB,
            nonce = "nonce-123",
        )
        val authReqJson = TabalaJson.encodeToString(authReq)
        assertTrue(authReqJson.contains(""""client":"web""""))
        assertEquals(authReq, TabalaJson.decodeFromString<GoogleAuthRequest>(authReqJson))

        val refreshReq = RefreshRequest(refreshToken = "token-abc")
        assertEquals(refreshReq, TabalaJson.decodeFromString<RefreshRequest>(TabalaJson.encodeToString(refreshReq)))

        val config = AuthConfigResponse(googleClientId = "123456.apps.googleusercontent.com")
        assertEquals(config, TabalaJson.decodeFromString<AuthConfigResponse>(TabalaJson.encodeToString(config)))

        val me = MeResponse(
            user = sampleUser,
            permissions = permissionsForRole(AccountRole.BOARD).toList(),
        )
        assertEquals(me, TabalaJson.decodeFromString<MeResponse>(TabalaJson.encodeToString(me)))

        val session = SessionSummary(
            id = "sid-1",
            clientType = AuthClientType.NATIVE,
            userAgent = "TabalaAndroid/1.0",
            createdAt = now,
            lastUsedAt = now,
            expiresAt = Instant.parse("2026-09-14T18:00:00Z"),
            current = true,
        )
        assertEquals(session, TabalaJson.decodeFromString<SessionSummary>(TabalaJson.encodeToString(session)))
    }
}
