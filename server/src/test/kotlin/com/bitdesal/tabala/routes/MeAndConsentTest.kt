package com.bitdesal.tabala.routes

import com.bitdesal.tabala.api.AuthClientType
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.MeResponse
import com.bitdesal.tabala.api.Permission
import com.bitdesal.tabala.api.SessionSummary
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.auth.AUTH_JWT_PROVIDER
import com.bitdesal.tabala.auth.JwtService
import com.bitdesal.tabala.auth.SessionService
import com.bitdesal.tabala.auth.installConsentRequired
import com.bitdesal.tabala.auth.installJwtAuthentication
import com.bitdesal.tabala.auth.requireRole
import com.bitdesal.tabala.database.openDatabaseAccess
import com.bitdesal.tabala.error.installErrorHandling
import com.bitdesal.tabala.mapping.UserSelfMapper
import com.bitdesal.tabala.model.UserSelf
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.model.enums.PreferredLocale
import com.bitdesal.tabala.testEnvConfig
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.auth.authenticate
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class MeAndConsentTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `me endpoints, patch rules, sessions, and consent guard work end to end`() =
        testApplication {
            val clock = Clock.fixed(Instant.parse("2026-08-15T18:00:00Z"), ZoneOffset.UTC)
            val config = testEnvConfig(tempFolder.root.resolve("me-routes.db").path)
            val dbAccess = openDatabaseAccess(config.dbPath)
            val jwtService = JwtService(config, clock)
            val sessionService = SessionService(dbAccess, clock)
            val mapper = UserSelfMapper(dbAccess, clock)

            // Seed a minor user with guardians, notes, emergency contact, org role, and active session.
            val ts = "2026-08-15T18:00:00.000Z"
            dbAccess.writeTransaction { driver ->
                    driver.execute(
                        null,
                        """
                        INSERT INTO users (
                            id, name, last_names, birth_date, document_id, email, member_number,
                            emergency_contact_name, emergency_contact_relationship, emergency_contact_phone,
                            notes, consent_data_processing, version, created_at, updated_at
                        ) VALUES (
                            'u-minor', 'Pau', 'Vidal', '2012-05-10', '12345678A', 'pau@example.com', 42,
                            'Maria', 'mother', '+34600000010',
                            'Al·lèrgia als fruits secs', 0, 1, '$ts', '$ts'
                        )
                        """.trimIndent(),
                        0,
                    )
                    driver.execute(
                        null,
                        """
                        INSERT INTO user_accounts (user_id, role, login_email, status, invited_at, last_login_at)
                        VALUES ('u-minor', 'member', 'pau@example.com', 'active', '$ts', '$ts')
                        """.trimIndent(),
                        0,
                    )
                    driver.execute(
                        null,
                        """
                        INSERT INTO google_identities (user_id, google_sub, linked_at)
                        VALUES ('u-minor', 'secret-google-sub-minor', '$ts')
                        """.trimIndent(),
                        0,
                    )
                    driver.execute(
                        null,
                        """
                        INSERT INTO user_guardians (user_id, name, relationship, phone, email)
                        VALUES ('u-minor', 'Maria Vidal', 'mother', '+34600000010', 'maria@example.com')
                        """.trimIndent(),
                        0,
                    )
                    // Second user to test session ownership isolation.
                    driver.execute(
                        null,
                        """
                        INSERT INTO users (id, name, version, created_at, updated_at)
                        VALUES ('u-other', 'Other', 1, '$ts', '$ts')
                        """.trimIndent(),
                        0,
                    )
                    driver.execute(
                        null,
                        """
                        INSERT INTO user_accounts (user_id, role, login_email, status, invited_at, last_login_at)
                        VALUES ('u-other', 'board', 'other@example.com', 'active', '$ts', '$ts')
                        """.trimIndent(),
                        0,
                    )
                }

            val minorSession = sessionService.createSession("u-minor", AuthClientType.WEB, "Chrome")
            val secondSession = sessionService.createSession("u-minor", AuthClientType.NATIVE, "Pixel")
            val otherSession = sessionService.createSession("u-other", AuthClientType.WEB, "Firefox")
            val minorJwt = jwtService.issue("u-minor", AccountRole.MEMBER, minorSession.sessionId).token

            application {
                install(ContentNegotiation) { json(TabalaJson) }
                installErrorHandling()
                installJwtAuthentication(jwtService, sessionService)
                routing {
                    route("/api/v1") {
                        installConsentRequired(dbAccess)
                        registerMeRoutes(dbAccess, mapper, sessionService, clock)
                        authenticate(AUTH_JWT_PROVIDER) {
                            get("/me/export") {
                                call.respondText("export-ok")
                            }
                            get("/probe") {
                                call.respondText("probe-ok")
                            }
                            get("/admin-only") {
                                call.requireRole(AccountRole.ADMIN)
                                call.respondText("admin-ok")
                            }
                        }
                    }
                }
            }

            // 1. GET /me returns UserSelf with emergencyContact, isMinor=true, notes, guardians, permissions; omits secret fields.
            val meRes = client.get("/api/v1/me") {
                header(HttpHeaders.Authorization, "Bearer $minorJwt")
            }
            assertEquals(HttpStatusCode.OK, meRes.status)
            val meText = meRes.bodyAsText()
            assertFalse(meText.contains("secret-google-sub-minor"))
            assertFalse(meText.contains("12345678A"))
            assertFalse(meText.contains("2012-05-10"))
            val me = TabalaJson.decodeFromString(MeResponse.serializer(), meText)
            assertTrue(me.user.isMinor)
            assertEquals("Maria", me.user.emergencyContact?.name)
            assertEquals("Al·lèrgia als fruits secs", me.user.notes)
            assertEquals(1, me.user.guardians.size)
            assertEquals("Maria Vidal", me.user.guardians.single().name)
            assertTrue(me.user.account?.googleLinked == true)
            assertTrue(Permission.EVENTS_READ in me.permissions)
            assertFalse(Permission.ACCOUNTS_ADMIN in me.permissions)

            // 2. While consent.dataProcessing=false: /probe is blocked with 403 consent_required,
            //    while /me, /me/export, and /me/sessions are allowed.
            val probeBlocked = client.get("/api/v1/probe") {
                header(HttpHeaders.Authorization, "Bearer $minorJwt")
            }
            assertEquals(HttpStatusCode.Forbidden, probeBlocked.status)
            assertEquals(ErrorCodes.CONSENT_REQUIRED, extractErrorCode(probeBlocked.bodyAsText()))

            val exportAllowed = client.get("/api/v1/me/export") {
                header(HttpHeaders.Authorization, "Bearer $minorJwt")
            }
            assertEquals(HttpStatusCode.OK, exportAllowed.status)

            // 3. PATCH /me with known non-editable fields returns 403 field_not_editable.
            val forbiddenPatch = client.patch("/api/v1/me") {
                header(HttpHeaders.Authorization, "Bearer $minorJwt")
                contentType(ContentType.Application.Json)
                setBody("""{"version":1,"status":"inactive","memberNumber":99}""")
            }
            assertEquals(HttpStatusCode.Forbidden, forbiddenPatch.status)
            assertEquals(ErrorCodes.FIELD_NOT_EDITABLE, extractErrorCode(forbiddenPatch.bodyAsText()))

            // 4. PATCH /me ignores unknown keys, updates allowed self fields + consent.dataProcessing=true.
            val okPatch = client.patch("/api/v1/me") {
                header(HttpHeaders.Authorization, "Bearer $minorJwt")
                contentType(ContentType.Application.Json)
                setBody(
                    """
                    {
                      "version": 1,
                      "unknownFutureField": "ignored",
                      "nickname": "Pauet",
                      "preferredLocale": "es",
                      "consent": {
                        "dataProcessing": true,
                        "signedAt": "2026-08-15T18:00:00Z",
                        "signedBy": "Maria Vidal"
                      }
                    }
                    """.trimIndent(),
                )
            }
            assertEquals(HttpStatusCode.OK, okPatch.status)
            val updated = TabalaJson.decodeFromString(UserSelf.serializer(), okPatch.bodyAsText())
            assertEquals(2, updated.version)
            assertEquals("Pauet", updated.nickname)
            assertEquals(PreferredLocale.ES, updated.preferredLocale)
            assertTrue(updated.consent.dataProcessing)

            // 5. After consent.dataProcessing=true, /probe succeeds, while /admin-only returns 403 forbidden.
            val probeAllowed = client.get("/api/v1/probe") {
                header(HttpHeaders.Authorization, "Bearer $minorJwt")
            }
            assertEquals(HttpStatusCode.OK, probeAllowed.status)

            val roleBlocked = client.get("/api/v1/admin-only") {
                header(HttpHeaders.Authorization, "Bearer $minorJwt")
            }
            assertEquals(HttpStatusCode.Forbidden, roleBlocked.status)
            assertEquals(ErrorCodes.FORBIDDEN, extractErrorCode(roleBlocked.bodyAsText()))

            // 6. Stale version returns 409 version_conflict with error.current.
            val conflictRes = client.patch("/api/v1/me") {
                header(HttpHeaders.Authorization, "Bearer $minorJwt")
                contentType(ContentType.Application.Json)
                setBody("""{"version":1,"nickname":"Stale"}""")
            }
            assertEquals(HttpStatusCode.Conflict, conflictRes.status)
            val conflictObj = Json.parseToJsonElement(conflictRes.bodyAsText()).jsonObject["error"]!!.jsonObject
            assertEquals(ErrorCodes.VERSION_CONFLICT, conflictObj["code"]!!.jsonPrimitive.content)
            assertNotNull(conflictObj["current"])
            assertEquals(2, conflictObj["current"]!!.jsonObject["version"]!!.jsonPrimitive.int)

            // 7. GET /me/sessions and DELETE /me/sessions/{id} (404 for another user's session).
            val sessionsRes = client.get("/api/v1/me/sessions") {
                header(HttpHeaders.Authorization, "Bearer $minorJwt")
            }
            assertEquals(HttpStatusCode.OK, sessionsRes.status)
            val sessions = TabalaJson.decodeFromString(ListSerializer(SessionSummary.serializer()), sessionsRes.bodyAsText())
            assertEquals(2, sessions.size)
            assertEquals(1, sessions.count { it.current })

            val notOwnedDelete = client.delete("/api/v1/me/sessions/${otherSession.sessionId}") {
                header(HttpHeaders.Authorization, "Bearer $minorJwt")
            }
            assertEquals(HttpStatusCode.NotFound, notOwnedDelete.status)

            val ownedDelete = client.delete("/api/v1/me/sessions/${secondSession.sessionId}") {
                header(HttpHeaders.Authorization, "Bearer $minorJwt")
            }
            assertEquals(HttpStatusCode.NoContent, ownedDelete.status)

            dbAccess.close()
        }

    private fun extractErrorCode(body: String): String =
        Json.parseToJsonElement(body).jsonObject["error"]!!.jsonObject["code"]!!.jsonPrimitive.content
}
