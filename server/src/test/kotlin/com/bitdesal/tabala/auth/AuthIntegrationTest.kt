package com.bitdesal.tabala.auth

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.bitdesal.tabala.api.AuthClientType
import com.bitdesal.tabala.api.AuthTokenResponse
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.GoogleAuthRequest
import com.bitdesal.tabala.api.MeResponse
import com.bitdesal.tabala.api.RefreshRequest
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.database.openDatabaseAccess
import com.bitdesal.tabala.module
import com.bitdesal.tabala.testEnvConfig
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.auth.authenticate
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.slf4j.LoggerFactory
import java.security.interfaces.RSAPrivateKey
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AuthIntegrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var logAppender: ListAppender<ILoggingEvent>

    private class MutableClock(var current: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId?): Clock = this
        override fun instant(): Instant = current
    }

    @Before
    fun attachLogCapture() {
        val logger = LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME) as Logger
        logAppender = ListAppender<ILoggingEvent>().also {
            it.start()
            logger.addAppender(it)
        }
    }

    @After
    fun detachLogCapture() {
        val logger = LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME) as Logger
        logger.detachAppender(logAppender)
    }

    @Test
    fun `full auth lifecycle, consent guard, security rules, and zero-secret logs`() =
        TestJwksServer().use { jwks ->
            val clock = MutableClock(Instant.parse("2026-08-15T18:00:00Z"))
            val dbPath = tempFolder.root.resolve("integration.db").path
            val config = testEnvConfig(dbPath).copy(
                googleJwksUrl = jwks.jwksUrl,
                publicBaseUrl = "https://api.muixerangadelx.com",
                cookieDomain = "api.muixerangadelx.com",
                corsOrigins = listOf("https://admin.muixerangadelx.com"),
                bootstrapAdminEmail = "admin@muixerangadelx.com",
                logLevel = "INFO",
            )
            val dbAccess = openDatabaseAccess(dbPath)

            val secretSub = "google-sub-secret-99887766"
            val capturedSecrets = mutableListOf(secretSub)

            testApplication {
                application {
                    module(config, dbAccess, clock)
                    routing {
                        route("/api/v1") {
                            authenticate(AUTH_JWT_PROVIDER) {
                                get("/test-protected-probe") {
                                    call.respondText("ok")
                                }
                                get("/me/export") {
                                    call.respondText("{}")
                                }
                            }
                        }
                    }
                }

                // 1. Invalid Google ID tokens -> 401 invalid_google_token
                val otherKey = TestJwksServer.generateRsaKeyPair().private as RSAPrivateKey
                val badTokens = listOf(
                    jwks.signIdToken(sub = "s", email = "admin@muixerangadelx.com", signingPrivateKey = otherKey, issuedAt = clock.current, expiresAt = clock.current.plusSeconds(300)),
                    jwks.signIdToken(sub = "s", email = "admin@muixerangadelx.com", issuedAt = clock.current.minusSeconds(600), expiresAt = clock.current.minusSeconds(120)),
                    jwks.signIdToken(sub = "s", email = "admin@muixerangadelx.com", aud = "wrong-client", issuedAt = clock.current, expiresAt = clock.current.plusSeconds(300)),
                    jwks.signIdToken(sub = "s", email = "admin@muixerangadelx.com", iss = "https://wrong.example", issuedAt = clock.current, expiresAt = clock.current.plusSeconds(300)),
                    jwks.signIdToken(sub = "s", email = "admin@muixerangadelx.com", emailVerified = false, issuedAt = clock.current, expiresAt = clock.current.plusSeconds(300)),
                )
                for (bad in badTokens) {
                    val res = client.post("/api/v1/auth/google") {
                        contentType(ContentType.Application.Json)
                        setBody(TabalaJson.encodeToString(GoogleAuthRequest.serializer(), GoogleAuthRequest(bad, AuthClientType.NATIVE)))
                    }
                    assertEquals(HttpStatusCode.Unauthorized, res.status)
                    assertEquals(ErrorCodes.INVALID_GOOGLE_TOKEN, extractErrorCode(res.bodyAsText()))
                }

                // 2. Non-invited email -> 403 not_invited
                val strangerToken = jwks.signIdToken(
                    sub = "sub-stranger",
                    email = "stranger@example.com",
                    issuedAt = clock.current,
                    expiresAt = clock.current.plusSeconds(300),
                )
                val strangerRes = client.post("/api/v1/auth/google") {
                    contentType(ContentType.Application.Json)
                    setBody(TabalaJson.encodeToString(GoogleAuthRequest.serializer(), GoogleAuthRequest(strangerToken, AuthClientType.NATIVE)))
                }
                assertEquals(HttpStatusCode.Forbidden, strangerRes.status)
                assertEquals(ErrorCodes.NOT_INVITED, extractErrorCode(strangerRes.bodyAsText()))

                // 3. Bootstrap admin first login (native) links googleSub and sets status=active
                val adminIdToken = jwks.signIdToken(
                    sub = secretSub,
                    email = "admin@muixerangadelx.com",
                    issuedAt = clock.current,
                    expiresAt = clock.current.plusSeconds(300),
                )
                capturedSecrets += adminIdToken
                val nativeLoginRes = client.post("/api/v1/auth/google") {
                    contentType(ContentType.Application.Json)
                    setBody(TabalaJson.encodeToString(GoogleAuthRequest.serializer(), GoogleAuthRequest(adminIdToken, AuthClientType.NATIVE)))
                }
                assertEquals(HttpStatusCode.OK, nativeLoginRes.status)
                val nativeLoginText = nativeLoginRes.bodyAsText()
                assertFalse(nativeLoginText.contains(secretSub))
                assertFalse(nativeLoginText.contains(adminIdToken))
                val nativeAuth = TabalaJson.decodeFromString(AuthTokenResponse.serializer(), nativeLoginText)
                val initialRefresh = nativeAuth.refreshToken!!
                capturedSecrets += initialRefresh

                // 4. Subsequent login matches by googleSub even when Google email changed
                val changedEmailToken = jwks.signIdToken(
                    sub = secretSub,
                    email = "new-personal-email@example.com",
                    issuedAt = clock.current,
                    expiresAt = clock.current.plusSeconds(300),
                )
                capturedSecrets += changedEmailToken
                val webLoginRes = client.post("/api/v1/auth/google") {
                    header(HttpHeaders.Origin, "https://admin.muixerangadelx.com")
                    contentType(ContentType.Application.Json)
                    setBody(TabalaJson.encodeToString(GoogleAuthRequest.serializer(), GoogleAuthRequest(changedEmailToken, AuthClientType.WEB)))
                }
                assertEquals(HttpStatusCode.OK, webLoginRes.status)
                val webAuth = TabalaJson.decodeFromString(AuthTokenResponse.serializer(), webLoginRes.bodyAsText())
                assertNull(webAuth.refreshToken)
                assertEquals("admin@muixerangadelx.com", webAuth.user.account?.loginEmail)
                val setCookie = webLoginRes.headers[HttpHeaders.SetCookie]!!
                assertTrue(setCookie.contains("HttpOnly"))
                assertTrue(setCookie.contains("Secure"))
                assertTrue(setCookie.contains("SameSite=Strict"))
                assertTrue(setCookie.contains("Path=/api/v1/auth"))
                val webCookieVal = setCookie.substringAfter("mux_refresh=").substringBefore(";")
                capturedSecrets += webCookieVal

                // 5. Consent guard blocks /test-protected-probe with 403 consent_required, allows /me and /me/export
                val blockedProbe = client.get("/api/v1/test-protected-probe") {
                    header(HttpHeaders.Authorization, "Bearer ${nativeAuth.accessToken}")
                }
                assertEquals(HttpStatusCode.Forbidden, blockedProbe.status)
                assertEquals(ErrorCodes.CONSENT_REQUIRED, extractErrorCode(blockedProbe.bodyAsText()))

                val allowedExport = client.get("/api/v1/me/export") {
                    header(HttpHeaders.Authorization, "Bearer ${nativeAuth.accessToken}")
                }
                assertEquals(HttpStatusCode.OK, allowedExport.status)

                val meRes = client.get("/api/v1/me") {
                    header(HttpHeaders.Authorization, "Bearer ${nativeAuth.accessToken}")
                }
                assertEquals(HttpStatusCode.OK, meRes.status)
                val me = TabalaJson.decodeFromString(MeResponse.serializer(), meRes.bodyAsText())
                assertEquals(1, me.user.version)

                // Accept consent via PATCH /me -> probe now succeeds
                val acceptRes = client.patch("/api/v1/me") {
                    header(HttpHeaders.Authorization, "Bearer ${nativeAuth.accessToken}")
                    contentType(ContentType.Application.Json)
                    setBody("""{"version":1,"consent":{"dataProcessing":true,"signedBy":"Admin"}}""")
                }
                assertEquals(HttpStatusCode.OK, acceptRes.status)

                val allowedProbe = client.get("/api/v1/test-protected-probe") {
                    header(HttpHeaders.Authorization, "Bearer ${nativeAuth.accessToken}")
                }
                assertEquals(HttpStatusCode.OK, allowedProbe.status)

                // 6. Disallowed Origin on /auth/refresh -> 403
                val badOrigin = client.post("/api/v1/auth/refresh") {
                    header(HttpHeaders.Origin, "https://attacker.example")
                    header(HttpHeaders.Cookie, "mux_refresh=$webCookieVal")
                }
                assertEquals(HttpStatusCode.Forbidden, badOrigin.status)

                // 7. Native refresh rotation + reuse detection revokes whole session
                val rotateRes = client.post("/api/v1/auth/refresh") {
                    contentType(ContentType.Application.Json)
                    setBody(TabalaJson.encodeToString(RefreshRequest.serializer(), RefreshRequest(initialRefresh)))
                }
                assertEquals(HttpStatusCode.OK, rotateRes.status)
                val rotated = TabalaJson.decodeFromString(AuthTokenResponse.serializer(), rotateRes.bodyAsText())
                val secondRefresh = rotated.refreshToken!!
                capturedSecrets += secondRefresh
                assertNotEquals(initialRefresh, secondRefresh)

                val reuseRes = client.post("/api/v1/auth/refresh") {
                    contentType(ContentType.Application.Json)
                    setBody(TabalaJson.encodeToString(RefreshRequest.serializer(), RefreshRequest(initialRefresh)))
                }
                assertEquals(HttpStatusCode.Unauthorized, reuseRes.status)
                assertEquals(ErrorCodes.SESSION_REVOKED, extractErrorCode(reuseRes.bodyAsText()))

                // Access token of revoked session is rejected immediately (cache invalidated)
                val revokedMe = client.get("/api/v1/me") {
                    header(HttpHeaders.Authorization, "Bearer ${rotated.accessToken}")
                }
                assertEquals(HttpStatusCode.Unauthorized, revokedMe.status)

                // 8. Web logout succeeds via cookie even after access token expired
                clock.current = clock.current.plusSeconds(1_200)
                val expiredMe = client.get("/api/v1/me") {
                    header(HttpHeaders.Authorization, "Bearer ${webAuth.accessToken}")
                }
                assertEquals(HttpStatusCode.Unauthorized, expiredMe.status)

                val logoutRes = client.post("/api/v1/auth/logout") {
                    header(HttpHeaders.Origin, "https://admin.muixerangadelx.com")
                    header(HttpHeaders.Authorization, "Bearer ${webAuth.accessToken}")
                    header(HttpHeaders.Cookie, "mux_refresh=$webCookieVal")
                }
                assertEquals(HttpStatusCode.NoContent, logoutRes.status)

                // 9. Disabled account -> 403 account_disabled
                dbAccess.writeTransaction { driver ->
                    driver.execute(
                        null,
                        "UPDATE user_accounts SET status = 'disabled' WHERE user_id = '${me.user.id}'",
                        0,
                    )
                }
                val freshTokenForDisabled = jwks.signIdToken(
                    sub = secretSub,
                    email = "admin@muixerangadelx.com",
                    issuedAt = clock.current,
                    expiresAt = clock.current.plusSeconds(300),
                )
                capturedSecrets += freshTokenForDisabled
                val disabledRes = client.post("/api/v1/auth/google") {
                    contentType(ContentType.Application.Json)
                    setBody(TabalaJson.encodeToString(GoogleAuthRequest.serializer(), GoogleAuthRequest(freshTokenForDisabled, AuthClientType.NATIVE)))
                }
                assertEquals(HttpStatusCode.Forbidden, disabledRes.status)
                assertEquals(ErrorCodes.ACCOUNT_DISABLED, extractErrorCode(disabledRes.bodyAsText()))

                // 10. Assert ZERO secrets/tokens appeared anywhere in captured log output!
                val allLogs = logAppender.list.joinToString("\n") { it.formattedMessage }
                for (secret in capturedSecrets) {
                    assertFalse(allLogs.contains(secret), "Sensitive auth secret leaked into logs!")
                }
            }
        }

    private fun extractErrorCode(body: String): String =
        Json.parseToJsonElement(body).jsonObject["error"]!!.jsonObject["code"]!!.jsonPrimitive.content
}
