package com.bitdesal.tabala.routes

import com.bitdesal.tabala.api.AuthClientType
import com.bitdesal.tabala.api.AuthConfigResponse
import com.bitdesal.tabala.api.AuthTokenResponse
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.GoogleAuthRequest
import com.bitdesal.tabala.api.RefreshRequest
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.auth.AccountLinkingService
import com.bitdesal.tabala.auth.BootstrapAdmin
import com.bitdesal.tabala.auth.JwksGoogleIdTokenService
import com.bitdesal.tabala.auth.JwtService
import com.bitdesal.tabala.auth.SessionService
import com.bitdesal.tabala.auth.SessionValidationResult
import com.bitdesal.tabala.auth.TestJwksServer
import com.bitdesal.tabala.auth.installJwtAuthentication
import com.bitdesal.tabala.config.EnvConfig
import com.bitdesal.tabala.database.openDatabaseAccess
import com.bitdesal.tabala.error.installErrorHandling
import com.bitdesal.tabala.http.TokenBucketStore
import com.bitdesal.tabala.http.TrustedProxyPlugin
import com.bitdesal.tabala.model.UserSelf
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.model.enums.MemberStatus
import com.bitdesal.tabala.testEnvConfig
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AuthRoutesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class MutableClock(var current: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId?): Clock = this
        override fun instant(): Instant = current
    }

    private fun stubUserSelf(userId: String) = UserSelf(
        id = userId,
        name = "Admin",
        status = MemberStatus.ACTIVE,
        version = 1,
        createdAt = kotlin.time.Instant.parse("2026-08-15T18:00:00Z"),
        updatedAt = kotlin.time.Instant.parse("2026-08-15T18:00:00Z"),
    )

    private fun configFor(
        jwksUrl: String,
        publicBaseUrl: String = "https://api.muixerangadelx.com",
        cookieDomain: String? = "api.muixerangadelx.com",
    ): EnvConfig = testEnvConfig(tempFolder.root.resolve("auth-routes.db").path).copy(
        googleJwksUrl = jwksUrl,
        publicBaseUrl = publicBaseUrl,
        cookieDomain = cookieDomain,
        corsOrigins = listOf("https://admin.muixerangadelx.com"),
        bootstrapAdminEmail = "admin@example.com",
    )

    @Test
    fun `web login sets strict HTTPS cookie and logout works after JWT expiry`() =
        TestJwksServer().use { jwks ->
            val clock = MutableClock(Instant.parse("2026-08-15T18:00:00Z"))
            val httpsConfig = configFor(jwks.jwksUrl)
            val dbAccess = openDatabaseAccess(httpsConfig.dbPath)
            runBlocking { BootstrapAdmin(dbAccess, clock).runIfNeeded(httpsConfig.bootstrapAdminEmail) }

            val jwtService = JwtService(httpsConfig, clock)
            val sessionService = SessionService(dbAccess, clock)
            val linkingService = AccountLinkingService(dbAccess, clock)
            val googleService = JwksGoogleIdTokenService(httpsConfig, clock)

            testApplication {
                application {
                    install(TrustedProxyPlugin)
                    install(ContentNegotiation) { json(TabalaJson) }
                    installErrorHandling()
                    installJwtAuthentication(jwtService, sessionService)
                    routing {
                        route("/api/v1") {
                            registerAuthRoutes(
                                config = httpsConfig,
                                googleIdTokenService = googleService,
                                accountLinkingService = linkingService,
                                sessionService = sessionService,
                                jwtService = jwtService,
                                userSelfLoader = UserSelfLoader { stubUserSelf(it) },
                                rateLimitStore = TokenBucketStore(clock),
                            )
                        }
                    }
                }

                // GET /auth/config returns first Google client ID.
                val cfgRes = client.get("/api/v1/auth/config")
                assertEquals(HttpStatusCode.OK, cfgRes.status)
                val cfg = TabalaJson.decodeFromString(AuthConfigResponse.serializer(), cfgRes.bodyAsText())
                assertEquals(httpsConfig.googleClientIds.first(), cfg.googleClientId)

                // POST /auth/google (web) with allowed Origin sets HttpOnly, SameSite=Strict, Path=/api/v1/auth, Secure, Domain.
                val idToken = jwks.signIdToken(
                    sub = "sub-admin",
                    email = "admin@example.com",
                    issuedAt = clock.current.minusSeconds(5),
                    expiresAt = clock.current.plusSeconds(300),
                )
                val loginRes = client.post("/api/v1/auth/google") {
                    header(HttpHeaders.Origin, "https://admin.muixerangadelx.com")
                    contentType(ContentType.Application.Json)
                    setBody(TabalaJson.encodeToString(GoogleAuthRequest.serializer(), GoogleAuthRequest(idToken, AuthClientType.WEB)))
                }
                assertEquals(HttpStatusCode.OK, loginRes.status)
                val loginBody = TabalaJson.decodeFromString(AuthTokenResponse.serializer(), loginRes.bodyAsText())
                assertNull(loginBody.refreshToken)
                assertEquals(900L, loginBody.expiresIn)

                val setCookie = loginRes.headers[HttpHeaders.SetCookie]
                assertNotNull(setCookie)
                assertTrue(setCookie.contains("mux_refresh="))
                assertTrue(setCookie.contains("HttpOnly"))
                assertTrue(setCookie.contains("SameSite=Strict"))
                assertTrue(setCookie.contains("Path=/api/v1/auth"))
                assertTrue(setCookie.contains("Secure"))
                assertTrue(setCookie.contains("Domain=api.muixerangadelx.com"))

                val cookieValue = setCookie.substringAfter("mux_refresh=").substringBefore(";")

                // Disallowed Origin on /auth/refresh returns 403 forbidden.
                val badOriginRes = client.post("/api/v1/auth/refresh") {
                    header(HttpHeaders.Origin, "https://evil.example.com")
                    header(HttpHeaders.Cookie, "mux_refresh=$cookieValue")
                }
                assertEquals(HttpStatusCode.Forbidden, badOriginRes.status)
                assertEquals(ErrorCodes.FORBIDDEN, extractErrorCode(badOriginRes.bodyAsText()))

                // Expire the 15-minute access token and verify logout still revokes session using cookie.
                val verified = jwtService.verify(loginBody.accessToken)!!
                clock.current = clock.current.plusSeconds(1_200)
                val logoutRes = client.post("/api/v1/auth/logout") {
                    header(HttpHeaders.Origin, "https://admin.muixerangadelx.com")
                    header(HttpHeaders.Authorization, "Bearer ${loginBody.accessToken}")
                    header(HttpHeaders.Cookie, "mux_refresh=$cookieValue")
                }
                assertEquals(HttpStatusCode.NoContent, logoutRes.status)
                val clearCookie = logoutRes.headers[HttpHeaders.SetCookie]
                assertNotNull(clearCookie)
                assertTrue(clearCookie.contains("Max-Age=0"))

                // Session is now revoked in DB & cache.
                assertEquals(
                    SessionValidationResult.Revoked,
                    sessionService.validate(verified.sessionId, verified.userId, AccountRole.ADMIN),
                )
            }
            dbAccess.close()
        }

    @Test
    fun `local HTTP omits Secure and Domain and enforces IP rate limits`() =
        TestJwksServer().use { jwks ->
            val clock = MutableClock(Instant.parse("2026-08-15T18:00:00Z"))
            val httpConfig = configFor(
                jwksUrl = jwks.jwksUrl,
                publicBaseUrl = "http://localhost:8080",
                cookieDomain = null,
            ).copy(corsOrigins = listOf("http://localhost:3000"))
            val dbAccess = openDatabaseAccess(httpConfig.dbPath)
            runBlocking { BootstrapAdmin(dbAccess, clock).runIfNeeded(httpConfig.bootstrapAdminEmail) }

            val jwtService = JwtService(httpConfig, clock)
            val sessionService = SessionService(dbAccess, clock)
            val linkingService = AccountLinkingService(dbAccess, clock)
            val googleService = JwksGoogleIdTokenService(httpConfig, clock)

            testApplication {
                application {
                    install(TrustedProxyPlugin)
                    install(ContentNegotiation) { json(TabalaJson) }
                    installErrorHandling()
                    installJwtAuthentication(jwtService, sessionService)
                    routing {
                        route("/api/v1") {
                            registerAuthRoutes(
                                config = httpConfig,
                                googleIdTokenService = googleService,
                                accountLinkingService = linkingService,
                                sessionService = sessionService,
                                jwtService = jwtService,
                                userSelfLoader = UserSelfLoader { stubUserSelf(it) },
                                rateLimitStore = TokenBucketStore(clock),
                            )
                        }
                    }
                }

                val idToken = jwks.signIdToken(
                    sub = "sub-local",
                    email = "admin@example.com",
                    issuedAt = clock.current.minusSeconds(5),
                    expiresAt = clock.current.plusSeconds(300),
                )
                val loginRes = client.post("/api/v1/auth/google") {
                    header(HttpHeaders.Origin, "http://localhost:3000")
                    header("X-Forwarded-For", "198.51.100.10")
                    contentType(ContentType.Application.Json)
                    setBody(TabalaJson.encodeToString(GoogleAuthRequest.serializer(), GoogleAuthRequest(idToken, AuthClientType.WEB)))
                }
                assertEquals(HttpStatusCode.OK, loginRes.status)
                val setCookie = loginRes.headers[HttpHeaders.SetCookie]!!
                assertFalse(setCookie.contains("Secure"))
                assertFalse(setCookie.contains("Domain="))
                assertTrue(setCookie.contains("SameSite=Strict"))

                // Exhaust 20/15min limit on /auth/google for a separate IP.
                repeat(20) {
                    val res = client.post("/api/v1/auth/google") {
                        header("X-Forwarded-For", "198.51.100.99")
                        contentType(ContentType.Application.Json)
                        setBody(TabalaJson.encodeToString(GoogleAuthRequest.serializer(), GoogleAuthRequest("bad", AuthClientType.NATIVE)))
                    }
                    assertEquals(HttpStatusCode.Unauthorized, res.status)
                }
                val limited = client.post("/api/v1/auth/google") {
                    header("X-Forwarded-For", "198.51.100.99")
                    contentType(ContentType.Application.Json)
                    setBody(TabalaJson.encodeToString(GoogleAuthRequest.serializer(), GoogleAuthRequest("bad", AuthClientType.NATIVE)))
                }
                assertEquals(HttpStatusCode.TooManyRequests, limited.status)
                assertNotNull(limited.headers[HttpHeaders.RetryAfter])
                assertEquals(ErrorCodes.RATE_LIMITED, extractErrorCode(limited.bodyAsText()))

                // Native refresh + logout-all
                val nativeLogin = client.post("/api/v1/auth/google") {
                    header("X-Forwarded-For", "198.51.100.20")
                    contentType(ContentType.Application.Json)
                    setBody(TabalaJson.encodeToString(GoogleAuthRequest.serializer(), GoogleAuthRequest(idToken, AuthClientType.NATIVE)))
                }
                assertEquals(HttpStatusCode.OK, nativeLogin.status)
                val nativeBody = TabalaJson.decodeFromString(AuthTokenResponse.serializer(), nativeLogin.bodyAsText())
                assertNotNull(nativeBody.refreshToken)

                val refreshRes = client.post("/api/v1/auth/refresh") {
                    header("X-Forwarded-For", "198.51.100.20")
                    contentType(ContentType.Application.Json)
                    setBody(TabalaJson.encodeToString(RefreshRequest.serializer(), RefreshRequest(nativeBody.refreshToken)))
                }
                assertEquals(HttpStatusCode.OK, refreshRes.status)
                val rotatedBody = TabalaJson.decodeFromString(AuthTokenResponse.serializer(), refreshRes.bodyAsText())
                assertNotNull(rotatedBody.refreshToken)

                val logoutAllRes = client.post("/api/v1/auth/logout-all") {
                    header(HttpHeaders.Authorization, "Bearer ${rotatedBody.accessToken}")
                }
                assertEquals(HttpStatusCode.NoContent, logoutAllRes.status)
            }
            dbAccess.close()
        }

    private fun extractErrorCode(body: String): String =
        Json.parseToJsonElement(body).jsonObject["error"]!!.jsonObject["code"]!!.jsonPrimitive.content
}
