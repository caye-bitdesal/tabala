package com.bitdesal.tabala.auth

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.error.AppException
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import java.security.interfaces.RSAPrivateKey
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

private const val CLIENT_ID = "test-client.apps.googleusercontent.com"

class GoogleIdTokenServiceTest {

    private class MutableClock(var current: Instant) : Clock() {
        override fun getZone(): ZoneOffset = ZoneOffset.UTC
        override fun withZone(zone: java.time.ZoneId?): Clock = this
        override fun instant(): Instant = current
    }

    @Test
    fun `verifies valid RS256 Google ID token and respects JWKS Cache-Control`(): Unit = runBlocking {
        TestJwksServer(cacheControlHeader = "public, max-age=120").use { jwks ->
            val clock = MutableClock(Instant.parse("2026-08-15T18:00:00Z"))
            val service = JwksGoogleIdTokenService(
                jwksUrl = jwks.jwksUrl,
                allowedClientIds = setOf(CLIENT_ID),
                clock = clock,
            )

            val token1 = jwks.signIdToken(
                sub = "sub-1",
                email = "Laia@Example.COM",
                aud = CLIENT_ID,
                iss = "https://accounts.google.com",
                issuedAt = clock.current.minusSeconds(10),
                expiresAt = clock.current.plusSeconds(300),
                nonce = "nonce-abc",
            )
            val identity1 = service.verify(token1, expectedNonce = "nonce-abc")
            assertEquals("sub-1", identity1.googleSub)
            assertEquals("laia@example.com", identity1.email)
            assertEquals(1, jwks.requestCount)

            // Second verify within max-age reuses cached JWKS.
            clock.current = clock.current.plusSeconds(60)
            val token2 = jwks.signIdToken(
                sub = "sub-2",
                email = "marc@example.com",
                aud = CLIENT_ID,
                iss = "accounts.google.com",
                issuedAt = clock.current.minusSeconds(10),
                expiresAt = clock.current.plusSeconds(300),
            )
            val identity2 = service.verify(token2)
            assertEquals("sub-2", identity2.googleSub)
            assertEquals(1, jwks.requestCount)

            // After max-age expires, JWKS is re-fetched.
            clock.current = clock.current.plusSeconds(70)
            service.verify(token2)
            assertEquals(2, jwks.requestCount)
        }
    }

    @Test
    fun `rejects bad signature, expired token, future iat, wrong aud, wrong iss, unverified email, and mismatched nonce`(): Unit =
        runBlocking {
            TestJwksServer().use { jwks ->
                val now = Instant.parse("2026-08-15T18:00:00Z")
                val service = JwksGoogleIdTokenService(
                    jwksUrl = jwks.jwksUrl,
                    allowedClientIds = setOf(CLIENT_ID),
                    clock = MutableClock(now),
                )

                val otherKey = TestJwksServer.generateRsaKeyPair().private as RSAPrivateKey
                val cases = listOf(
                    // Bad signature (different RSA private key)
                    jwks.signIdToken(
                        issuedAt = now.minusSeconds(10),
                        expiresAt = now.plusSeconds(300),
                        signingPrivateKey = otherKey,
                    ) to null,
                    // Expired past 60s leeway
                    jwks.signIdToken(
                        issuedAt = now.minusSeconds(600),
                        expiresAt = now.minusSeconds(61),
                    ) to null,
                    // Issued in future past 60s leeway
                    jwks.signIdToken(
                        issuedAt = now.plusSeconds(61),
                        expiresAt = now.plusSeconds(600),
                    ) to null,
                    // Wrong audience
                    jwks.signIdToken(
                        aud = "other-client.apps.googleusercontent.com",
                        issuedAt = now.minusSeconds(10),
                        expiresAt = now.plusSeconds(300),
                    ) to null,
                    // Wrong issuer
                    jwks.signIdToken(
                        iss = "https://evil.example.com",
                        issuedAt = now.minusSeconds(10),
                        expiresAt = now.plusSeconds(300),
                    ) to null,
                    // Unverified email
                    jwks.signIdToken(
                        emailVerified = false,
                        issuedAt = now.minusSeconds(10),
                        expiresAt = now.plusSeconds(300),
                    ) to null,
                    // Mismatched nonce
                    jwks.signIdToken(
                        nonce = "actual-nonce",
                        issuedAt = now.minusSeconds(10),
                        expiresAt = now.plusSeconds(300),
                    ) to "expected-nonce",
                    // Missing nonce when expected
                    jwks.signIdToken(
                        nonce = null,
                        issuedAt = now.minusSeconds(10),
                        expiresAt = now.plusSeconds(300),
                    ) to "expected-nonce",
                )

                for ((token, expectedNonce) in cases) {
                    val ex = assertFailsWith<AppException> {
                        service.verify(token, expectedNonce)
                    }
                    assertEquals(HttpStatusCode.Unauthorized, ex.httpStatus)
                    assertEquals(ErrorCodes.INVALID_GOOGLE_TOKEN, ex.errorCode)
                }

                // Token within 60s exp/iat leeway is accepted.
                val withinLeeway = jwks.signIdToken(
                    issuedAt = now.plusSeconds(55),
                    expiresAt = now.minusSeconds(55),
                )
                assertEquals("google-sub-123", service.verify(withinLeeway).googleSub)
            }
        }

    @Test
    fun `enforces JWKS refresh cooldown when fetch fails after cache expiry`(): Unit = runBlocking {
        TestJwksServer(cacheControlHeader = "public, max-age=60").use { jwks ->
            val clock = MutableClock(Instant.parse("2026-08-15T18:00:00Z"))
            val service = JwksGoogleIdTokenService(
                jwksUrl = jwks.jwksUrl,
                allowedClientIds = setOf(CLIENT_ID),
                clock = clock,
            )

            val at = clock.current
            val token = jwks.signIdToken(
                issuedAt = at.minusSeconds(10),
                expiresAt = at.plusSeconds(600),
            )
            service.verify(token)
            assertEquals(1, jwks.requestCount)

            clock.current = clock.current.plusSeconds(61)
            jwks.respondWithError = true
            val unknownKidToken = jwks.signIdToken(
                keyId = "unknown-kid",
                issuedAt = clock.current.minusSeconds(10),
                expiresAt = clock.current.plusSeconds(600),
            )

            assertFailsWith<AppException> { service.verify(unknownKidToken) }
            assertEquals(2, jwks.requestCount)

            assertFailsWith<AppException> { service.verify(unknownKidToken) }
            assertEquals(2, jwks.requestCount)

            clock.current = clock.current.plusSeconds(REFRESH_COOLDOWN_SECONDS + 1)
            assertFailsWith<AppException> { service.verify(unknownKidToken) }
            assertEquals(3, jwks.requestCount)
        }
    }
}

private const val REFRESH_COOLDOWN_SECONDS = 5L
