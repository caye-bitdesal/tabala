package com.bitdesal.tabala.http

import com.bitdesal.tabala.api.ApiErrorResponse
import com.bitdesal.tabala.api.AuthClientType
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.GoogleAuthRequest
import com.bitdesal.tabala.api.RefreshRequest
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.auth.JwtService
import com.bitdesal.tabala.auth.SessionService
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.database.openDatabaseAccess
import com.bitdesal.tabala.error.installErrorHandling
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.module
import com.bitdesal.tabala.testEnvConfig
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private const val EXPECTED_RATE_LIMITED_MESSAGE = "Massa peticions. Torna-ho a provar en uns segons."
private const val SEED_TS = "2026-08-15T18:00:00.000Z"

class RateLimitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeClock(var current: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId?): Clock = this
        override fun instant(): Instant = current
        fun advanceSeconds(seconds: Long) {
            current = current.plusSeconds(seconds)
        }
    }

    @Test
    fun `public scope rejects 121st request with 429 rate_limited and Retry-After and resets after window`() =
        testApplication {
            val clock = FakeClock(Instant.parse("2026-08-15T18:00:00Z"))
            val dbPath = tempFolder.root.resolve("public-limit.db").path
            val config = testEnvConfig(dbPath)
            val dbAccess = openDatabaseAccess(dbPath)

            application {
                module(config = config, databaseAccess = dbAccess, clock = clock)
            }

            val clientIp = "203.0.113.10"
            repeat(120) {
                val res = client.get("/api/v1/public") {
                    header("X-Forwarded-For", clientIp)
                }
                assertEquals(HttpStatusCode.NoContent, res.status)
            }

            val limited = client.get("/api/v1/public") {
                header("X-Forwarded-For", clientIp)
            }
            assertRateLimited(limited, expectedRetryAfter = 60L)

            // Different IP still has its own quota.
            val otherIpRes = client.get("/api/v1/public") {
                header("X-Forwarded-For", "203.0.113.11")
            }
            assertEquals(HttpStatusCode.NoContent, otherIpRes.status)

            // Advancing the clock by 60 seconds resets the bucket.
            clock.advanceSeconds(60L)
            val afterReset = client.get("/api/v1/public") {
                header("X-Forwarded-For", clientIp)
            }
            assertEquals(HttpStatusCode.NoContent, afterReset.status)
        }

    @Test
    fun `openapi, docs, and anonymous files share public scope while health is exempt`() =
        testApplication {
            val clock = FakeClock(Instant.parse("2026-08-15T18:00:00Z"))
            val dbPath = tempFolder.root.resolve("docs-files-health.db").path
            val config = testEnvConfig(dbPath)
            val dbAccess = openDatabaseAccess(dbPath)

            application {
                module(config = config, databaseAccess = dbAccess, clock = clock)
            }

            val clientIp = "203.0.113.20"

            // /api/health is never rate-limited.
            repeat(150) {
                val res = client.get("/api/health") {
                    header("X-Forwarded-For", clientIp)
                }
                assertEquals(HttpStatusCode.OK, res.status)
            }

            // Mix /openapi.yaml (40), /docs (40), and anonymous /files/* (40) = 120 public requests.
            repeat(40) {
                val res = client.get("/api/v1/openapi.yaml") {
                    header("X-Forwarded-For", clientIp)
                }
                assertEquals(HttpStatusCode.OK, res.status)
            }
            repeat(40) {
                val res = client.get("/api/v1/docs") {
                    header("X-Forwarded-For", clientIp)
                }
                assertEquals(HttpStatusCode.OK, res.status)
            }
            repeat(40) {
                val res = client.get("/api/v1/files/missing-id/file.png") {
                    header("X-Forwarded-For", clientIp)
                }
                assertEquals(HttpStatusCode.NotFound, res.status)
            }

            // 121st anonymous file request hits 429.
            val limitedFile = client.get("/api/v1/files/missing-id/file.png") {
                header("X-Forwarded-For", clientIp)
            }
            assertRateLimited(limitedFile, expectedRetryAfter = 60L)

            // Authenticated file request from the same IP uses PRIVATE (userId) scope, not PUBLIC (IP).
            seedUserAccount(dbAccess, "u-files", "files@example.org", AccountRole.MEMBER)
            val jwtService = JwtService(config, clock)
            val sessionService = SessionService(dbAccess, clock)
            val token = issueToken(sessionService, jwtService, "u-files", AccountRole.MEMBER)
            val authFileRes = client.get("/api/v1/files/missing-id/file.png") {
                header("X-Forwarded-For", clientIp)
                header(HttpHeaders.Authorization, "Bearer $token")
            }
            assertEquals(HttpStatusCode.NotFound, authFileRes.status)
        }

    @Test
    fun `private scope limits authenticated routes to 300 per minute per userId`() =
        testApplication {
            val clock = FakeClock(Instant.parse("2026-08-15T18:00:00Z"))
            val dbPath = tempFolder.root.resolve("private-limit.db").path
            val config = testEnvConfig(dbPath)
            val dbAccess = openDatabaseAccess(dbPath)
            val jwtService = JwtService(config, clock)
            val sessionService = SessionService(dbAccess, clock)

            seedUserAccount(dbAccess, "u-one", "one@example.org", AccountRole.MEMBER)
            seedUserAccount(dbAccess, "u-two", "two@example.org", AccountRole.MEMBER)
            val tokenOne = issueToken(sessionService, jwtService, "u-one", AccountRole.MEMBER)
            val tokenTwo = issueToken(sessionService, jwtService, "u-two", AccountRole.MEMBER)

            application {
                module(config = config, databaseAccess = dbAccess, clock = clock)
            }

            repeat(300) {
                val res = client.get("/api/v1/me") {
                    header(HttpHeaders.Authorization, "Bearer $tokenOne")
                }
                assertEquals(HttpStatusCode.OK, res.status)
            }

            val limited = client.get("/api/v1/me") {
                header(HttpHeaders.Authorization, "Bearer $tokenOne")
            }
            assertRateLimited(limited, expectedRetryAfter = 60L)

            // Second user has an independent PRIVATE quota even from the same IP.
            val otherUserRes = client.get("/api/v1/me") {
                header(HttpHeaders.Authorization, "Bearer $tokenTwo")
            }
            assertEquals(HttpStatusCode.OK, otherUserRes.status)

            // Reset after 60s.
            clock.advanceSeconds(60L)
            val afterReset = client.get("/api/v1/me") {
                header(HttpHeaders.Authorization, "Bearer $tokenOne")
            }
            assertEquals(HttpStatusCode.OK, afterReset.status)
        }

    @Test
    fun `upload scope rejects 31st upload for the same user with 429`() =
        testApplication {
            val clock = FakeClock(Instant.parse("2026-08-15T18:00:00Z"))
            val dbPath = tempFolder.root.resolve("upload-limit.db").path
            val filesDir = tempFolder.root.resolve("files").path
            val config = testEnvConfig(dbPath = dbPath, filesDir = filesDir)
            val dbAccess = openDatabaseAccess(dbPath)
            val jwtService = JwtService(config, clock)
            val sessionService = SessionService(dbAccess, clock)

            seedUserAccount(dbAccess, "u-up1", "up1@example.org", AccountRole.MEMBER)
            seedUserAccount(dbAccess, "u-up2", "up2@example.org", AccountRole.MEMBER)
            val tokenOne = issueToken(sessionService, jwtService, "u-up1", AccountRole.MEMBER)
            val tokenTwo = issueToken(sessionService, jwtService, "u-up2", AccountRole.MEMBER)
            val pngBytes = encodeTinyPng()

            application {
                module(config = config, databaseAccess = dbAccess, clock = clock)
            }

            repeat(30) {
                val res = client.put("/api/v1/me/avatar") {
                    header(HttpHeaders.Authorization, "Bearer $tokenOne")
                    setBody(avatarMultipart(pngBytes))
                }
                assertEquals(HttpStatusCode.OK, res.status)
            }

            val limited = client.put("/api/v1/me/avatar") {
                header(HttpHeaders.Authorization, "Bearer $tokenOne")
                setBody(avatarMultipart(pngBytes))
            }
            assertRateLimited(limited, expectedRetryAfter = 60L)

            // Same user can still call non-upload private endpoints (31/300 used).
            val meRes = client.get("/api/v1/me") {
                header(HttpHeaders.Authorization, "Bearer $tokenOne")
            }
            assertEquals(HttpStatusCode.OK, meRes.status)

            // Different user can still upload.
            val otherUpload = client.put("/api/v1/me/avatar") {
                header(HttpHeaders.Authorization, "Bearer $tokenTwo")
                setBody(avatarMultipart(pngBytes))
            }
            assertEquals(HttpStatusCode.OK, otherUpload.status)

            // Advancing clock 60s resets the upload quota.
            clock.advanceSeconds(60L)
            val afterReset = client.put("/api/v1/me/avatar") {
                header(HttpHeaders.Authorization, "Bearer $tokenOne")
                setBody(avatarMultipart(pngBytes))
            }
            assertEquals(HttpStatusCode.OK, afterReset.status)
        }

    @Test
    fun `auth-google and auth-refresh scopes enforce 20 per 15 min and 60 per min limits`() =
        testApplication {
            val clock = FakeClock(Instant.parse("2026-08-15T18:00:00Z"))
            val dbPath = tempFolder.root.resolve("auth-limits.db").path
            val config = testEnvConfig(dbPath)
            val dbAccess = openDatabaseAccess(dbPath)

            application {
                module(config = config, databaseAccess = dbAccess, clock = clock)
            }

            val googleIp = "203.0.113.30"
            repeat(20) {
                val res = client.post("/api/v1/auth/google") {
                    header("X-Forwarded-For", googleIp)
                    contentType(ContentType.Application.Json)
                    setBody(
                        TabalaJson.encodeToString(
                            GoogleAuthRequest.serializer(),
                            GoogleAuthRequest("not-a-valid-jwt", AuthClientType.NATIVE),
                        ),
                    )
                }
                assertEquals(HttpStatusCode.Unauthorized, res.status)
            }
            val googleLimited = client.post("/api/v1/auth/google") {
                header("X-Forwarded-For", googleIp)
                contentType(ContentType.Application.Json)
                setBody(
                    TabalaJson.encodeToString(
                        GoogleAuthRequest.serializer(),
                        GoogleAuthRequest("not-a-valid-jwt", AuthClientType.NATIVE),
                    ),
                )
            }
            assertRateLimited(googleLimited, expectedRetryAfter = 900L)

            val refreshIp = "203.0.113.31"
            repeat(60) {
                val res = client.post("/api/v1/auth/refresh") {
                    header("X-Forwarded-For", refreshIp)
                    contentType(ContentType.Application.Json)
                    setBody(
                        TabalaJson.encodeToString(
                            RefreshRequest.serializer(),
                            RefreshRequest("invalid-refresh-token"),
                        ),
                    )
                }
                assertEquals(HttpStatusCode.Unauthorized, res.status)
            }
            val refreshLimited = client.post("/api/v1/auth/refresh") {
                header("X-Forwarded-For", refreshIp)
                contentType(ContentType.Application.Json)
                setBody(
                    TabalaJson.encodeToString(
                        RefreshRequest.serializer(),
                        RefreshRequest("invalid-refresh-token"),
                    ),
                )
            }
            assertRateLimited(refreshLimited, expectedRetryAfter = 60L)

            // Advancing 60s resets auth-refresh while auth-google is still within its 15 min window.
            clock.advanceSeconds(60L)
            val refreshAfterReset = client.post("/api/v1/auth/refresh") {
                header("X-Forwarded-For", refreshIp)
                contentType(ContentType.Application.Json)
                setBody(
                    TabalaJson.encodeToString(
                        RefreshRequest.serializer(),
                        RefreshRequest("invalid-refresh-token"),
                    ),
                )
            }
            assertEquals(HttpStatusCode.Unauthorized, refreshAfterReset.status)

            val googleStillLimited = client.post("/api/v1/auth/google") {
                header("X-Forwarded-For", googleIp)
                contentType(ContentType.Application.Json)
                setBody(
                    TabalaJson.encodeToString(
                        GoogleAuthRequest.serializer(),
                        GoogleAuthRequest("not-a-valid-jwt", AuthClientType.NATIVE),
                    ),
                )
            }
            assertRateLimited(googleStillLimited, expectedRetryAfter = 840L)
        }

    @Test
    fun `spoofed X-Forwarded-For from non-loopback peer cannot bypass IP rate limit`() =
        testApplication {
            val clock = FakeClock(Instant.parse("2026-08-15T18:00:00Z"))
            val store = TokenBucketStore(clock = clock)

            application {
                install(TrustedProxyPlugin) {
                    peerHostResolver = { "198.51.100.42" }
                }
                install(ContentNegotiation) { json(TabalaJson) }
                installErrorHandling()
                routing {
                    route("/api/v1/public") {
                        installRateLimit(RateLimitScope.PUBLIC, store)
                        get {
                            call.respond(HttpStatusCode.NoContent)
                        }
                    }
                }
            }

            // Attacker rotates X-Forwarded-For on every single request from a non-loopback TCP peer.
            repeat(120) { index ->
                val res = client.get("/api/v1/public") {
                    header("X-Forwarded-For", "203.0.113.${(index % 250) + 1}")
                }
                assertEquals(HttpStatusCode.NoContent, res.status)
            }

            // 121st request with a brand-new spoofed X-Forwarded-For is still rate-limited under 198.51.100.42.
            val limited = client.get("/api/v1/public") {
                header("X-Forwarded-For", "192.0.2.254")
            }
            assertRateLimited(limited, expectedRetryAfter = 60L)
            assertEquals(1, store.trackedKeyCount(RateLimitScope.PUBLIC))
        }

    @Test
    fun `spoofed left-hand X-Forwarded-For behind loopback proxy uses right-most untrusted IP`() =
        testApplication {
            val clock = FakeClock(Instant.parse("2026-08-15T18:00:00Z"))
            val dbPath = tempFolder.root.resolve("xff-rightmost.db").path
            val config = testEnvConfig(dbPath)
            val dbAccess = openDatabaseAccess(dbPath)

            application {
                module(config = config, databaseAccess = dbAccess, clock = clock)
            }

            // Client sends a fake first IP, Caddy appends the real client IP 203.0.113.77.
            repeat(120) { index ->
                val res = client.get("/api/v1/public") {
                    header("X-Forwarded-For", "192.0.2.${(index % 250) + 1}, 203.0.113.77")
                }
                assertEquals(HttpStatusCode.NoContent, res.status)
            }

            val limited = client.get("/api/v1/public") {
                header("X-Forwarded-For", "198.51.100.99, 203.0.113.77")
            }
            assertRateLimited(limited, expectedRetryAfter = 60L)
        }

    @Test
    fun `EnvConfig rateLimitingEnabled false disables enforcement for test isolation`() =
        testApplication {
            val clock = FakeClock(Instant.parse("2026-08-15T18:00:00Z"))
            val dbPath = tempFolder.root.resolve("disabled-limit.db").path
            val config = testEnvConfig(dbPath).copy(rateLimitingEnabled = false)
            val dbAccess = openDatabaseAccess(dbPath)

            application {
                module(config = config, databaseAccess = dbAccess, clock = clock)
            }

            repeat(130) {
                val res = client.get("/api/v1/public") {
                    header("X-Forwarded-For", "203.0.113.88")
                }
                assertEquals(HttpStatusCode.NoContent, res.status)
            }
        }

    private suspend fun assertRateLimited(
        response: HttpResponse,
        expectedRetryAfter: Long,
    ) {
        assertEquals(HttpStatusCode.TooManyRequests, response.status)
        val retryAfterHeader = assertNotNull(response.headers[HttpHeaders.RetryAfter])
        assertEquals(expectedRetryAfter, retryAfterHeader.toLong())

        val errorEnvelope = TabalaJson.decodeFromString(ApiErrorResponse.serializer(), response.bodyAsText())
        assertEquals(ErrorCodes.RATE_LIMITED, errorEnvelope.code)
        assertEquals(EXPECTED_RATE_LIMITED_MESSAGE, errorEnvelope.message)
        assertTrue(errorEnvelope.fields == null)
    }

    private suspend fun seedUserAccount(
        dbAccess: DatabaseAccess,
        userId: String,
        email: String,
        role: AccountRole,
    ) {
        val roleDb = when (role) {
            AccountRole.MEMBER -> "member"
            AccountRole.TECHNICAL -> "technical"
            AccountRole.BOARD -> "board"
            AccountRole.ADMIN -> "admin"
        }
        dbAccess.writeTransaction { driver ->
            driver.execute(
                null,
                """
                INSERT INTO users (
                    id, name, birth_date, email, status,
                    consent_data_processing, consent_public_profile,
                    version, created_at, updated_at
                ) VALUES (
                    '$userId', 'User $userId', '1990-01-01', '$email', 'active',
                    1, 1,
                    1, '$SEED_TS', '$SEED_TS'
                )
                """.trimIndent(),
                0,
            )
            driver.execute(
                null,
                """
                INSERT INTO user_accounts (user_id, role, login_email, status, invited_at, last_login_at)
                VALUES ('$userId', '$roleDb', '$email', 'active', '$SEED_TS', '$SEED_TS')
                """.trimIndent(),
                0,
            )
        }
    }

    private suspend fun issueToken(
        sessionService: SessionService,
        jwtService: JwtService,
        userId: String,
        role: AccountRole,
    ): String {
        val session = sessionService.createSession(userId, AuthClientType.WEB, "JUnit")
        return jwtService.issue(userId, role, session.sessionId).token
    }

    private fun avatarMultipart(bytes: ByteArray): MultiPartFormDataContent = MultiPartFormDataContent(
        formData {
            append(
                key = "file",
                value = bytes,
                headers = Headers.build {
                    append(HttpHeaders.ContentType, "image/png")
                    append(HttpHeaders.ContentDisposition, "filename=\"avatar.png\"")
                },
            )
        },
    )

    private fun encodeTinyPng(): ByteArray {
        val image = BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        try {
            g.color = Color(0xBB, 0x20, 0x29)
            g.fillRect(0, 0, 16, 16)
        } finally {
            g.dispose()
        }
        val out = ByteArrayOutputStream()
        ImageIO.write(image, "png", out)
        image.flush()
        return out.toByteArray()
    }
}
