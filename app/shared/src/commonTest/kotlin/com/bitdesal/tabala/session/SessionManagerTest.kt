package com.bitdesal.tabala.session

import com.bitdesal.tabala.api.ApiErrorDetail
import com.bitdesal.tabala.api.ApiErrorResponse
import com.bitdesal.tabala.api.AuthTokenResponse
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.MeResponse
import com.bitdesal.tabala.api.Permission
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.api.client.ApiClientException
import com.bitdesal.tabala.di.ApiConfig
import com.bitdesal.tabala.model.UserSelf
import com.bitdesal.tabala.model.enums.MemberStatus
import com.bitdesal.tabala.model.enums.PreferredLocale
import com.bitdesal.tabala.platform.IncludeBrowserCredentialsKey
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class SessionManagerTest {

    private val jsonHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
    private val baseInstant = Instant.parse("2026-08-15T18:00:00Z")
    private val sampleUser = UserSelf(
        id = "u-1",
        name = "Toni",
        lastNames = "Pastor",
        status = MemberStatus.ACTIVE,
        preferredLocale = PreferredLocale.CA,
        version = 1,
        createdAt = baseInstant,
        updatedAt = baseInstant,
    )

    private class FakeClock(var current: Instant) : Clock {
        override fun now(): Instant = current
    }

    @Test
    fun `two concurrent 401 responses trigger only one refresh request and both succeed`() = runTest {
        var refreshCalls = 0
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/auth/refresh" -> {
                    refreshCalls += 1
                    delay(50)
                    respond(
                        content = TabalaJson.encodeToString(
                            AuthTokenResponse(
                                accessToken = "fresh-token",
                                expiresIn = 900L,
                                user = sampleUser,
                            ),
                        ),
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                "/api/v1/me" -> {
                    if (request.headers[HttpHeaders.Authorization] == "Bearer fresh-token") {
                        respond(
                            content = TabalaJson.encodeToString(
                                MeResponse(sampleUser, listOf(Permission.EVENTS_READ)),
                            ),
                            status = HttpStatusCode.OK,
                            headers = jsonHeaders,
                        )
                    } else {
                        respond(
                            content = TabalaJson.encodeToString(
                                ApiErrorResponse(ApiErrorDetail(ErrorCodes.UNAUTHENTICATED, "Expired")),
                            ),
                            status = HttpStatusCode.Unauthorized,
                            headers = jsonHeaders,
                        )
                    }
                }
                else -> error("Unexpected path: ${request.url.encodedPath}")
            }
        }

        val manager = SessionManager(
            apiConfig = ApiConfig("http://localhost:8080/api/v1"),
            engine = engine,
            clock = FakeClock(baseInstant),
        )
        manager.setAccessToken("stale-token", expiresInSeconds = 900L)

        val results = listOf(
            async { manager.api.getMe() },
            async { manager.api.getMe() },
        ).awaitAll()

        assertEquals(1, refreshCalls)
        assertEquals(2, results.size)
        assertEquals("u-1", results[0].user.id)
        assertEquals("u-1", results[1].user.id)
        assertEquals("fresh-token", manager.accessToken.value?.token)
    }

    @Test
    fun `401 retry succeeds once and clears session with SessionExpired event on second 401`() = runTest {
        var refreshCalls = 0
        var meCalls = 0
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/auth/refresh" -> {
                    refreshCalls += 1
                    respond(
                        content = TabalaJson.encodeToString(
                            AuthTokenResponse(
                                accessToken = "rotated-token",
                                expiresIn = 900L,
                                user = sampleUser,
                            ),
                        ),
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                "/api/v1/me" -> {
                    meCalls += 1
                    respond(
                        content = TabalaJson.encodeToString(
                            ApiErrorResponse(ApiErrorDetail(ErrorCodes.UNAUTHENTICATED, "Still unauthorized")),
                        ),
                        status = HttpStatusCode.Unauthorized,
                        headers = jsonHeaders,
                    )
                }
                else -> error("Unexpected path: ${request.url.encodedPath}")
            }
        }

        val manager = SessionManager(
            apiConfig = ApiConfig("http://localhost:8080/api/v1"),
            engine = engine,
            clock = FakeClock(baseInstant),
        )
        manager.setAccessToken("initial-token", expiresInSeconds = 900L)

        val events = mutableListOf<SessionEvent>()
        val collectJob = launch(start = CoroutineStart.UNDISPATCHED) {
            events += manager.events.first()
        }

        val ex = assertFailsWith<ApiClientException> {
            manager.api.getMe()
        }
        collectJob.join()

        assertEquals(HttpStatusCode.Unauthorized, ex.status)
        assertEquals(1, refreshCalls)
        assertEquals(2, meCalls)
        assertNull(manager.accessToken.value)
        assertEquals(listOf<SessionEvent>(SessionEvent.SessionExpired), events)
    }

    @Test
    fun `proactive refresh runs when access token is within 60 seconds of expiry`() = runTest {
        var refreshCalls = 0
        val clock = FakeClock(baseInstant)
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/auth/refresh" -> {
                    refreshCalls += 1
                    respond(
                        content = TabalaJson.encodeToString(
                            AuthTokenResponse(
                                accessToken = "proactive-token",
                                expiresIn = 900L,
                                user = sampleUser,
                            ),
                        ),
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                else -> error("Unexpected path: ${request.url.encodedPath}")
            }
        }

        val manager = SessionManager(
            apiConfig = ApiConfig("http://localhost:8080/api/v1"),
            engine = engine,
            clock = clock,
        )
        manager.setAccessToken("initial-token", expiresInSeconds = 900L)

        // 500s remaining -> no refresh
        clock.current = baseInstant + 400.seconds
        assertEquals("initial-token", manager.getValidAccessToken())
        assertEquals(0, refreshCalls)

        // 45s remaining (< 60s margin) -> proactive refresh
        clock.current = baseInstant + 855.seconds
        assertEquals("proactive-token", manager.getValidAccessToken())
        assertEquals(1, refreshCalls)
    }

    @Test
    fun `403 consent_required emits ConsentRequired event while preserving ApiClientException`() = runTest {
        val engine = MockEngine { request ->
            assertEquals("/api/v1/me/sessions", request.url.encodedPath)
            respond(
                content = TabalaJson.encodeToString(
                    ApiErrorResponse(ApiErrorDetail(ErrorCodes.CONSENT_REQUIRED, "Consent needed")),
                ),
                status = HttpStatusCode.Forbidden,
                headers = jsonHeaders,
            )
        }

        val manager = SessionManager(
            apiConfig = ApiConfig("http://localhost:8080/api/v1"),
            engine = engine,
            clock = FakeClock(baseInstant),
        )
        manager.setAccessToken("valid-token", expiresInSeconds = 900L)

        val events = mutableListOf<SessionEvent>()
        val collectJob = launch(start = CoroutineStart.UNDISPATCHED) {
            events += manager.events.first()
        }

        val ex = assertFailsWith<ApiClientException> {
            manager.api.getMeSessions()
        }
        collectJob.join()

        assertEquals(ErrorCodes.CONSENT_REQUIRED, ex.errorResponse.code)
        assertEquals(listOf<SessionEvent>(SessionEvent.ConsentRequired), events)
    }

    @Test
    fun `fetchAuthorizedBytes sends Bearer header and retries once after 401 refresh`() = runTest {
        val expectedBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A)
        var refreshCalls = 0
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/auth/refresh" -> {
                    refreshCalls += 1
                    respond(
                        content = TabalaJson.encodeToString(
                            AuthTokenResponse("new-file-token", 900L, sampleUser),
                        ),
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                "/api/v1/files/f-1/avatar.png" -> {
                    if (request.headers[HttpHeaders.Authorization] == "Bearer new-file-token") {
                        respond(
                            content = expectedBytes,
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "image/png"),
                        )
                    } else {
                        respond(
                            content = TabalaJson.encodeToString(
                                ApiErrorResponse(ApiErrorDetail(ErrorCodes.UNAUTHENTICATED, "Expired")),
                            ),
                            status = HttpStatusCode.Unauthorized,
                            headers = jsonHeaders,
                        )
                    }
                }
                else -> error("Unexpected path: ${request.url.encodedPath}")
            }
        }

        val manager = SessionManager(
            apiConfig = ApiConfig("http://localhost:8080/api/v1"),
            engine = engine,
            clock = FakeClock(baseInstant),
        )
        manager.setAccessToken("old-file-token", expiresInSeconds = 900L)

        val downloaded = manager.fetchAuthorizedBytes("/api/v1/files/f-1/avatar.png")
        assertEquals(1, refreshCalls)
        assertContentEquals(expectedBytes, downloaded)
    }

    @Test
    fun `auth endpoints include browser credentials attribute while non-auth endpoints do not`() = runTest {
        val credentialsByPath = mutableMapOf<String, Boolean>()
        val engine = MockEngine { request ->
            credentialsByPath[request.url.encodedPath] =
                request.attributes.getOrNull(IncludeBrowserCredentialsKey) == true
            when (request.url.encodedPath) {
                "/api/v1/auth/refresh" -> respond(
                    content = TabalaJson.encodeToString(AuthTokenResponse("tok", 900L, sampleUser)),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                "/api/v1/me" -> respond(
                    content = TabalaJson.encodeToString(MeResponse(sampleUser, listOf(Permission.EVENTS_READ))),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                else -> error("Unexpected path: ${request.url.encodedPath}")
            }
        }

        val manager = SessionManager(
            apiConfig = ApiConfig("http://localhost:8080/api/v1"),
            engine = engine,
            clock = FakeClock(baseInstant),
        )
        manager.refreshSession()
        manager.api.getMe()

        assertEquals(true, credentialsByPath["/api/v1/auth/refresh"])
        assertEquals(false, credentialsByPath["/api/v1/me"])
    }
}
