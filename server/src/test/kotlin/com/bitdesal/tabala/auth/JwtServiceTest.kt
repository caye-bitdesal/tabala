package com.bitdesal.tabala.auth

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.http.RequestUserIdKey
import com.bitdesal.tabala.model.enums.AccountRole
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.auth.authenticate
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private const val ISSUER = "https://api.muixerangadelx.com"
private const val SECRET_CURRENT = "current-secret-key-at-least-32-bytes-long!"
private const val SECRET_PREVIOUS = "previous-secret-key-at-least-32-bytes-long!"

class JwtServiceTest {

    private class MutableClock(var current: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId?): Clock = this
        override fun instant(): Instant = current
    }

    @Test
    fun `issues 15-minute HS256 token and verifies with 30s leeway and previous secret fallback`() {
        val clock = MutableClock(Instant.parse("2026-08-15T18:00:00Z"))
        val oldService = JwtService(
            issuer = ISSUER,
            primarySecret = SECRET_PREVIOUS,
            clock = clock,
        )
        val rotatedService = JwtService(
            issuer = ISSUER,
            primarySecret = SECRET_CURRENT,
            previousSecret = SECRET_PREVIOUS,
            clock = clock,
        )

        val currentIssued = rotatedService.issue("u-1", AccountRole.BOARD, "s-1")
        assertEquals(900L, currentIssued.expiresInSeconds)
        val verifiedCurrent = rotatedService.verify(currentIssued.token)
        assertNotNull(verifiedCurrent)
        assertEquals("u-1", verifiedCurrent.userId)
        assertEquals(AccountRole.BOARD, verifiedCurrent.role)
        assertEquals("s-1", verifiedCurrent.sessionId)

        // Token signed with JWT_SECRET_PREVIOUS validates during key rotation.
        val previousIssued = oldService.issue("u-2", AccountRole.ADMIN, "s-2")
        val verifiedPrevious = rotatedService.verify(previousIssued.token)
        assertNotNull(verifiedPrevious)
        assertEquals("u-2", verifiedPrevious.userId)
        assertEquals(AccountRole.ADMIN, verifiedPrevious.role)
        assertEquals("s-2", verifiedPrevious.sessionId)

        // Within 30s leeway after 15-minute expiry -> still valid.
        clock.current = clock.current.plusSeconds(925)
        assertNotNull(rotatedService.verify(currentIssued.token))

        // Past 30s leeway -> rejected.
        clock.current = clock.current.plusSeconds(10)
        assertNull(rotatedService.verify(currentIssued.token))
    }

    @Test
    fun `Ktor authentication plugin attaches AuthPrincipal and RequestUserIdKey and rejects invalid tokens`() =
        testApplication {
            val clock = MutableClock(Instant.parse("2026-08-15T18:00:00Z"))
            val jwtService = JwtService(
                issuer = ISSUER,
                primarySecret = SECRET_CURRENT,
                previousSecret = SECRET_PREVIOUS,
                clock = clock,
            )

            application {
                install(ContentNegotiation) { json() }
                installJwtAuthentication(jwtService)
                routing {
                    authenticate(AUTH_JWT_PROVIDER) {
                        get("/protected") {
                            val principal = call.requireAuthPrincipal()
                            val loggedUserId = call.attributes.getOrNull(RequestUserIdKey)
                            call.respondText("${principal.userId}:${principal.role}:${principal.sessionId}:$loggedUserId")
                        }
                    }
                }
            }

            // Missing Authorization header -> 401 unauthenticated
            val noAuth = client.get("/protected")
            assertEquals(HttpStatusCode.Unauthorized, noAuth.status)
            assertEquals(ErrorCodes.UNAUTHENTICATED, extractErrorCode(noAuth.bodyAsText()))

            // Tampered token -> 401 unauthenticated
            val validToken = jwtService.issue("u-1", AccountRole.MEMBER, "s-1").token
            val tampered = validToken.dropLast(4) + "AAAA"
            val tamperedRes = client.get("/protected") {
                header(HttpHeaders.Authorization, "Bearer $tampered")
            }
            assertEquals(HttpStatusCode.Unauthorized, tamperedRes.status)
            assertEquals(ErrorCodes.UNAUTHENTICATED, extractErrorCode(tamperedRes.bodyAsText()))

            // Valid token -> 200 and RequestUserIdKey populated
            val okRes = client.get("/protected") {
                header(HttpHeaders.Authorization, "Bearer $validToken")
            }
            assertEquals(HttpStatusCode.OK, okRes.status)
            assertEquals("u-1:MEMBER:s-1:u-1", okRes.bodyAsText())

            // Token signed with previous secret -> 200
            val prevToken = JwtService(ISSUER, SECRET_PREVIOUS, clock = clock)
                .issue("u-old", AccountRole.TECHNICAL, "s-old")
                .token
            val prevRes = client.get("/protected") {
                header(HttpHeaders.Authorization, "Bearer $prevToken")
            }
            assertEquals(HttpStatusCode.OK, prevRes.status)
            assertEquals("u-old:TECHNICAL:s-old:u-old", prevRes.bodyAsText())

            // Expired token -> 401 unauthenticated
            clock.current = clock.current.plusSeconds(1_000)
            val expiredRes = client.get("/protected") {
                header(HttpHeaders.Authorization, "Bearer $validToken")
            }
            assertEquals(HttpStatusCode.Unauthorized, expiredRes.status)
            assertEquals(ErrorCodes.UNAUTHENTICATED, extractErrorCode(expiredRes.bodyAsText()))
        }

    private fun extractErrorCode(body: String): String =
        Json.parseToJsonElement(body).jsonObject["error"]!!.jsonObject["code"]!!.jsonPrimitive.content
}
