package com.bitdesal.tabala.feature.profile

import com.bitdesal.tabala.api.MeResponse
import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.api.Permission
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.di.ApiConfig
import com.bitdesal.tabala.model.UserPatchMe
import com.bitdesal.tabala.model.UserSelf
import com.bitdesal.tabala.model.enums.MemberStatus
import com.bitdesal.tabala.model.enums.PreferredLocale
import com.bitdesal.tabala.session.SessionManager
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class ProfileRepositoryTest {

    private val jsonHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
    private val now = Instant.parse("2026-08-15T18:00:00Z")

    private fun sampleUser(version: Int = 1): UserSelf = UserSelf(
        id = "u-1",
        name = "Toni",
        status = MemberStatus.ACTIVE,
        preferredLocale = PreferredLocale.CA,
        version = version,
        createdAt = now,
        updatedAt = now,
    )

    @Test
    fun `patchMe reuses last known permissions when getMe fails after patch`() = runTest {
        val permissions = listOf(Permission.EVENTS_READ, Permission.USERS_READ)
        val patchedUser = sampleUser(version = 2).copy(nickname = "Updated")
        val engine = MockEngine(
            MockEngineConfig().apply {
                addHandler { request ->
                    when {
                        request.url.encodedPath == "/api/v1/me" && request.method == HttpMethod.Patch -> respond(
                            TabalaJson.encodeToString(patchedUser),
                            HttpStatusCode.OK,
                            jsonHeaders,
                        )
                        request.url.encodedPath == "/api/v1/me" && request.method == HttpMethod.Get ->
                            error("simulated getMe failure")
                        else -> error("Unexpected request: ${request.method} ${request.url.encodedPath}")
                    }
                }
            },
        )

        val sessionManager = SessionManager(ApiConfig("http://localhost:8080/api/v1"), engine)
        sessionManager.setAccessToken("access-token", expiresInSeconds = 900L)
        sessionManager.notifyMeUpdated(MeResponse(sampleUser(), permissions))

        val repository = DefaultProfileRepository(sessionManager.api, sessionManager)
        val result = repository.patchMe(UserPatchMe(version = 1, nickname = PatchField.Value("Updated")))

        assertEquals(patchedUser.nickname, result.user.nickname)
        assertEquals(permissions, result.permissions)
    }
}