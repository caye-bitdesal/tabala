package com.bitdesal.tabala.api.client

import com.bitdesal.tabala.api.ApiErrorDetail
import com.bitdesal.tabala.api.ApiErrorResponse
import com.bitdesal.tabala.api.AuthClientType
import com.bitdesal.tabala.api.AuthConfigResponse
import com.bitdesal.tabala.api.AuthTokenResponse
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.GoogleAuthRequest
import com.bitdesal.tabala.api.HealthResponse
import com.bitdesal.tabala.api.MeExportResponse
import com.bitdesal.tabala.api.MeResponse
import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.api.Permission
import com.bitdesal.tabala.api.RefreshRequest
import com.bitdesal.tabala.api.SessionSummary
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.model.FileRef
import com.bitdesal.tabala.model.UserPatchMe
import com.bitdesal.tabala.model.UserSelf
import com.bitdesal.tabala.model.enums.MemberStatus
import com.bitdesal.tabala.model.enums.PreferredLocale
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class MuixerangaApiTest {

    private val jsonHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
    private val now = Instant.parse("2026-08-15T18:00:00Z")
    private val sampleUser = UserSelf(
        id = "u-1",
        name = "Toni",
        status = MemberStatus.ACTIVE,
        preferredLocale = PreferredLocale.CA,
        version = 1,
        createdAt = now,
        updatedAt = now,
    )

    @Test
    fun `health, authConfig, authGoogle, authRefresh, logout, and me endpoints hit expected paths and payloads`() = runTest {
        val seenRequests = mutableListOf<Pair<HttpMethod, String>>()
        val engine = MockEngine { request ->
            seenRequests += request.method to request.url.encodedPath
            when (request.url.encodedPath) {
                "/api/health" -> respond(
                    TabalaJson.encodeToString(HealthResponse("ok", "1.0.0", "ok")),
                    HttpStatusCode.OK,
                    jsonHeaders,
                )
                "/api/v1/auth/config" -> respond(
                    TabalaJson.encodeToString(AuthConfigResponse("client-123")),
                    HttpStatusCode.OK,
                    jsonHeaders,
                )
                "/api/v1/auth/google" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    respond(
                        TabalaJson.encodeToString(AuthTokenResponse("access-1", 900L, sampleUser)),
                        HttpStatusCode.OK,
                        jsonHeaders,
                    )
                }
                "/api/v1/auth/refresh" -> respond(
                    TabalaJson.encodeToString(AuthTokenResponse("access-2", 900L, sampleUser, "refresh-2")),
                    HttpStatusCode.OK,
                    jsonHeaders,
                )
                "/api/v1/auth/logout", "/api/v1/auth/logout-all" -> respond("", HttpStatusCode.NoContent)
                "/api/v1/me" -> {
                    assertEquals("Bearer token-xyz", request.headers[HttpHeaders.Authorization])
                    if (request.method == HttpMethod.Get) {
                        respond(
                            TabalaJson.encodeToString(MeResponse(sampleUser, listOf(Permission.ORG_CHART_READ))),
                            HttpStatusCode.OK,
                            jsonHeaders,
                        )
                    } else {
                        assertEquals(HttpMethod.Patch, request.method)
                        val bodyText = request.body.toByteArray().decodeToString()
                        assertTrue(bodyText.contains(""""nickname":null"""))
                        assertTrue(bodyText.contains(""""preferredLocale":"es""""))
                        respond(
                            TabalaJson.encodeToString(sampleUser.copy(preferredLocale = PreferredLocale.ES, version = 2)),
                            HttpStatusCode.OK,
                            jsonHeaders,
                        )
                    }
                }
                "/api/v1/me/sessions" -> {
                    assertEquals("Bearer token-xyz", request.headers[HttpHeaders.Authorization])
                    respond(
                        TabalaJson.encodeToString(
                            listOf(
                                SessionSummary(
                                    id = "sid-1",
                                    clientType = AuthClientType.WEB,
                                    createdAt = now,
                                    lastUsedAt = now,
                                    expiresAt = now,
                                    current = true,
                                ),
                            ),
                        ),
                        HttpStatusCode.OK,
                        jsonHeaders,
                    )
                }
                "/api/v1/me/sessions/sid-1" -> {
                    assertEquals(HttpMethod.Delete, request.method)
                    assertEquals("Bearer token-xyz", request.headers[HttpHeaders.Authorization])
                    respond("", HttpStatusCode.NoContent)
                }
                else -> error("Unexpected path: ${request.url.encodedPath}")
            }
        }

        val api = MuixerangaApi(
            baseUrl = "https://api.muixerangadelx.com/",
            httpClient = createTabalaHttpClient(engine),
            accessTokenProvider = { "token-xyz" },
        )

        assertEquals("ok", api.health().status)
        assertEquals("client-123", api.authConfig().googleClientId)

        val googleTokens = api.authGoogle(GoogleAuthRequest(idToken = "id-tok", client = AuthClientType.WEB))
        assertEquals("access-1", googleTokens.accessToken)
        assertNull(googleTokens.refreshToken)

        val refreshed = api.authRefresh(RefreshRequest("refresh-1"))
        assertEquals("access-2", refreshed.accessToken)
        assertEquals("refresh-2", refreshed.refreshToken)

        val me = api.getMe()
        assertEquals(sampleUser, me.user)
        assertEquals(listOf(Permission.ORG_CHART_READ), me.permissions)

        val patched = api.patchMe(
            UserPatchMe(
                version = 1,
                nickname = PatchField.Null,
                preferredLocale = PatchField.Value(PreferredLocale.ES),
            ),
        )
        assertEquals(2, patched.version)
        assertEquals(PreferredLocale.ES, patched.preferredLocale)

        val sessions = api.getMeSessions()
        assertEquals(1, sessions.size)
        api.deleteMeSession("sid-1")
        api.authLogout()
        api.authLogoutAll()

        assertEquals(10, seenRequests.size)
    }

    @Test
    fun `non-2xx response decodes ApiErrorResponse into ApiClientException`() = runTest {
        val envelope = ApiErrorResponse(
            ApiErrorDetail(
                code = ErrorCodes.VALIDATION_FAILED,
                message = "Hi ha camps amb errors.",
                fields = mapOf("guardians" to "required_for_minor"),
            ),
        )
        val engine = MockEngine {
            respond(
                content = TabalaJson.encodeToString(envelope),
                status = HttpStatusCode.UnprocessableEntity,
                headers = jsonHeaders,
            )
        }
        val api = MuixerangaApi(
            baseUrl = "https://api.muixerangadelx.com",
            httpClient = createTabalaHttpClient(engine),
        )

        val ex = assertFailsWith<ApiClientException> {
            api.patchMe(UserPatchMe(version = 1))
        }
        assertEquals(HttpStatusCode.UnprocessableEntity, ex.status)
        assertEquals(ErrorCodes.VALIDATION_FAILED, ex.errorResponse.code)
        assertEquals("required_for_minor", ex.errorResponse.fields?.get("guardians"))
    }

    @Test
    fun `non-JSON error body produces fallback ApiClientException without crashing`() = runTest {
        val engine = MockEngine {
            respond(
                content = "Bad Gateway",
                status = HttpStatusCode.BadGateway,
            )
        }
        val api = MuixerangaApi(
            baseUrl = "https://api.muixerangadelx.com",
            httpClient = createTabalaHttpClient(engine),
        )

        val ex = assertFailsWith<ApiClientException> {
            api.health()
        }
        assertEquals(HttpStatusCode.BadGateway, ex.status)
        assertEquals(ErrorCodes.INTERNAL_ERROR, ex.errorResponse.code)
        assertEquals("Bad Gateway", ex.errorResponse.message)
    }

    @Test
    fun `uploadMyAvatar and deleteMyAvatar call me avatar endpoint with Bearer auth`() = runTest {
        val expectedRef = FileRef(
            id = "file-1",
            url = "https://api.muixerangadelx.com/api/v1/files/file-1/photo.png",
            thumbUrl = "https://api.muixerangadelx.com/api/v1/files/file-1/thumb/photo.png",
            contentType = "image/png",
            size = 1234L,
        )
        val seenMethods = mutableListOf<HttpMethod>()
        val engine = MockEngine { request ->
            assertEquals("/api/v1/me/avatar", request.url.encodedPath)
            assertEquals("Bearer token-xyz", request.headers[HttpHeaders.Authorization])
            seenMethods += request.method
            when (request.method) {
                HttpMethod.Put -> {
                    val bodyText = request.body.toByteArray().decodeToString()
                    assertTrue(bodyText.contains("name=file") || bodyText.contains("name=\"file\""))
                    assertTrue(bodyText.contains("photo.png"))
                    respond(
                        TabalaJson.encodeToString(expectedRef),
                        HttpStatusCode.OK,
                        jsonHeaders,
                    )
                }
                HttpMethod.Delete -> respond("", HttpStatusCode.NoContent)
                else -> error("Unexpected method ${request.method}")
            }
        }
        val api = MuixerangaApi(
            baseUrl = "https://api.muixerangadelx.com",
            httpClient = createTabalaHttpClient(engine),
            accessTokenProvider = { "token-xyz" },
        )

        val uploaded = api.uploadMyAvatar(
            bytes = byteArrayOf(1, 2, 3, 4),
            filename = "photo.png",
            contentType = "image/png",
        )
        assertEquals(expectedRef, uploaded)
        api.deleteMyAvatar()
        assertEquals(listOf(HttpMethod.Put, HttpMethod.Delete), seenMethods)
    }

    @Test
    fun `exportMe calls GET me export with Bearer auth and decodes MeExportResponse`() = runTest {
        val expected = MeExportResponse(
            exportedAt = now,
            user = sampleUser,
            sessions = listOf(
                SessionSummary(
                    id = "sid-1",
                    clientType = AuthClientType.WEB,
                    createdAt = now,
                    lastUsedAt = now,
                    expiresAt = now,
                    current = true,
                ),
            ),
        )
        val engine = MockEngine { request ->
            assertEquals(HttpMethod.Get, request.method)
            assertEquals("/api/v1/me/export", request.url.encodedPath)
            assertEquals("Bearer token-xyz", request.headers[HttpHeaders.Authorization])
            respond(
                TabalaJson.encodeToString(expected),
                HttpStatusCode.OK,
                jsonHeaders,
            )
        }
        val api = MuixerangaApi(
            baseUrl = "https://api.muixerangadelx.com",
            httpClient = createTabalaHttpClient(engine),
            accessTokenProvider = { "token-xyz" },
        )

        val actual = api.exportMe()
        assertEquals(1, actual.formatVersion)
        assertEquals(expected, actual)
    }
}
