package com.bitdesal.tabala.routes

import com.bitdesal.tabala.api.AuthClientType
import com.bitdesal.tabala.api.ME_EXPORT_FORMAT_VERSION
import com.bitdesal.tabala.api.MeExportResponse
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.auth.JwtService
import com.bitdesal.tabala.auth.SessionService
import com.bitdesal.tabala.database.openDatabaseAccess
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.model.enums.AttendanceStatus
import com.bitdesal.tabala.model.enums.DocumentKind
import com.bitdesal.tabala.module
import com.bitdesal.tabala.testEnvConfig
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MeExportRoutesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `exportMe returns RGPD payload before consent and omits secrets`() =
        testApplication {
            val fixedInstant = Instant.parse("2026-08-15T18:00:00Z")
            val clock = Clock.fixed(fixedInstant, ZoneOffset.UTC)
            val config = testEnvConfig(tempFolder.root.resolve("me-export.db").path)
            val dbAccess = openDatabaseAccess(config.dbPath)
            val jwtService = JwtService(config, clock)
            val sessionService = SessionService(dbAccess, clock)
            val ts = "2026-08-15T18:00:00.000Z"

            dbAccess.writeTransaction { driver ->
                // Minor user with consent_data_processing = 0
                driver.execute(
                    null,
                    """
                    INSERT INTO users (
                        id, name, last_names, nickname, birth_date, document_id, email, member_number,
                        emergency_contact_name, emergency_contact_relationship, emergency_contact_phone,
                        notes, consent_data_processing, version, created_at, updated_at
                    ) VALUES (
                        'u-minor', 'Pau', 'Vidal', 'Pauet', '2012-05-10', '98765432Z', 'pau@example.com', 77,
                        'Maria Vidal', 'mother', '+34600000010',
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
                    VALUES ('u-minor', 'super-secret-google-sub-12345', '$ts')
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

                // Another user to verify strict isolation
                driver.execute(
                    null,
                    """
                    INSERT INTO users (id, name, version, created_at, updated_at)
                    VALUES ('u-other', 'Altra Persona', 1, '$ts', '$ts')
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

                // Org role for u-minor (using seeded 'Caps de bases i pinya' role in 'Tècnica' area)
                driver.execute(
                    null,
                    """
                    INSERT INTO org_role_holders (org_role_id, user_id)
                    VALUES ('00000000-0000-7000-8202-000000000003', 'u-minor')
                    """.trimIndent(),
                    0,
                )

                // Figure + position for u-minor and u-other (using seeded 'bases' position type)
                driver.execute(
                    null,
                    """
                    INSERT INTO figures (id, name, version, created_at, updated_at)
                    VALUES ('fig-1', 'Alta de 4', 1, '$ts', '$ts')
                    """.trimIndent(),
                    0,
                )
                driver.execute(
                    null,
                    """
                    INSERT INTO figure_templates (id, name, version, created_at, updated_at)
                    VALUES ('tpl-1', 'Alta de 4', 1, '$ts', '$ts')
                    """.trimIndent(),
                    0,
                )
                driver.execute(
                    null,
                    """
                    UPDATE figures SET default_template_id = 'tpl-1' WHERE id = 'fig-1'
                    """.trimIndent(),
                    0,
                )

                // Event + attendance for u-minor and u-other
                driver.execute(
                    null,
                    """
                    INSERT INTO events (id, name, date, type, category, status, version, created_at, updated_at)
                    VALUES ('ev-1', 'Assaig general', '2026-08-20T18:00:00.000Z', 'assaig', 'assaig', 'confirmed', 1, '$ts', '$ts')
                    """.trimIndent(),
                    0,
                )
                driver.execute(
                    null,
                    """
                    INSERT INTO lineups (id, event_id, figure_id, template_id, version, created_at, updated_at)
                    VALUES ('lu-1', 'ev-1', 'fig-1', 'tpl-1', 1, '$ts', '$ts')
                    """.trimIndent(),
                    0,
                )
                driver.execute(
                    null,
                    """
                    INSERT INTO lineup_positions (id, lineup_id, position_type_id, user_id, x, y, z, created_at, updated_at)
                    VALUES
                        ('pos-minor', 'lu-1', 'bases', 'u-minor', 0, 0, 0, '$ts', '$ts'),
                        ('pos-other', 'lu-1', 'bases', 'u-other', 1, 0, 0, '$ts', '$ts')
                    """.trimIndent(),
                    0,
                )
                driver.execute(
                    null,
                    """
                    INSERT INTO attendance (id, event_id, user_id, status, comment, answered_at, created_at, updated_at)
                    VALUES
                        ('att-minor', 'ev-1', 'u-minor', 'yes', 'Arribe puntual', '$ts', '$ts', '$ts'),
                        ('att-other', 'ev-1', 'u-other', 'no', 'Secret other comment', '$ts', '$ts', '$ts')
                    """.trimIndent(),
                    0,
                )

                // Stored files & documents: own doc, other user's doc, and unlinked colla doc
                driver.execute(
                    null,
                    """
                    INSERT INTO stored_files (id, owner_type, owner_id, field, original_name, storage_key, content_type, size, protected, created_at)
                    VALUES
                        ('sf-own', 'document', 'doc-own', 'file', 'consentiment-pau.pdf', 'docs/own-key.pdf', 'application/pdf', 2048, 1, '$ts'),
                        ('sf-other', 'document', 'doc-other', 'file', 'other-consent.pdf', 'docs/other-key.pdf', 'application/pdf', 1024, 1, '$ts'),
                        ('sf-colla', 'document', 'doc-colla', 'file', 'estatuts.pdf', 'docs/colla-key.pdf', 'application/pdf', 4096, 1, '$ts')
                    """.trimIndent(),
                    0,
                )
                driver.execute(
                    null,
                    """
                    INSERT INTO documents (id, title, kind, date, file_id, user_id, notes, version, created_at, updated_at)
                    VALUES
                        ('doc-own', 'Consentiment signat Pau', 'consent', '2026-08-15', 'sf-own', 'u-minor', 'Signat per la mare', 1, '$ts', '$ts'),
                        ('doc-other', 'Consentiment Altra Persona', 'consent', '2026-08-15', 'sf-other', 'u-other', 'No ha de sortir', 1, '$ts', '$ts'),
                        ('doc-colla', 'Estatuts de la colla', 'statutes', '2020-01-01', 'sf-colla', NULL, 'Document general', 1, '$ts', '$ts')
                    """.trimIndent(),
                    0,
                )
            }

            val minorSession = sessionService.createSession("u-minor", AuthClientType.WEB, "TabalaWebTest/1.0")
            val revokedSession = sessionService.createSession("u-minor", AuthClientType.NATIVE, "OldPhone/1.0")
            sessionService.revokeSession(revokedSession.sessionId)
            sessionService.createSession("u-other", AuthClientType.WEB, "OtherBrowser/1.0")

            val refreshHashInDb = dbAccess.read { driver ->
                var found: String? = null
                driver.executeQuery(
                    null,
                    "SELECT token_hash FROM refresh_tokens WHERE session_id = '${minorSession.sessionId}' LIMIT 1",
                    { cursor ->
                        if (cursor.next().value) {
                            found = cursor.getString(0)
                        }
                        app.cash.sqldelight.db.QueryResult.Value(Unit)
                    },
                    0,
                )
                found
            }
            assertTrue(!refreshHashInDb.isNullOrBlank())

            val minorJwt = jwtService.issue("u-minor", AccountRole.MEMBER, minorSession.sessionId).token

            application {
                module(config, dbAccess, clock)
            }

            // Unauthenticated request returns 401
            val unauth = client.get("/api/v1/me/export")
            assertEquals(HttpStatusCode.Unauthorized, unauth.status)

            // Authenticated request works even while consent.dataProcessing == false
            val res = client.get("/api/v1/me/export") {
                header(HttpHeaders.Authorization, "Bearer $minorJwt")
            }
            assertEquals(HttpStatusCode.OK, res.status)
            assertEquals(ContentType.Application.Json, res.contentType()?.withoutParameters())
            assertEquals(
                """attachment; filename="muixeranga-dades-2026-08-15.json"""",
                res.headers[HttpHeaders.ContentDisposition],
            )
            assertEquals("private, no-store", res.headers[HttpHeaders.CacheControl])

            val rawJson = res.bodyAsText()

            // Secrets & board-only fields & other users' data must NEVER appear in the export
            assertFalse(rawJson.contains("super-secret-google-sub-12345"), "googleSub must never appear")
            assertFalse(rawJson.contains(refreshHashInDb), "refresh token hash must never appear")
            assertFalse(rawJson.contains(minorSession.refreshToken), "raw refresh token must never appear")
            assertFalse(rawJson.contains("98765432Z"), "board-only documentId must never appear")
            assertFalse(rawJson.contains("2012-05-10"), "board-only birthDate must never appear")
            assertFalse(rawJson.contains("doc-other"), "other user document must never appear")
            assertFalse(rawJson.contains("doc-colla"), "unlinked document must never appear")
            assertFalse(rawJson.contains("att-other"), "other user attendance must never appear")
            assertFalse(rawJson.contains("pos-other"), "other user position must never appear")
            assertFalse(rawJson.contains("OtherBrowser/1.0"), "other user session must never appear")
            assertFalse(rawJson.contains("OldPhone/1.0"), "revoked session must never appear")

            val export = TabalaJson.decodeFromString(MeExportResponse.serializer(), rawJson)
            assertEquals(ME_EXPORT_FORMAT_VERSION, export.formatVersion)
            assertEquals("u-minor", export.user.id)
            assertFalse(export.user.consent.dataProcessing)
            assertTrue(export.user.isMinor)
            assertEquals("Al·lèrgia als fruits secs", export.user.notes)
            assertEquals("Maria Vidal", export.user.emergencyContact?.name)
            assertEquals(1, export.user.guardians.size)
            assertEquals("Maria Vidal", export.user.guardians.single().name)
            assertEquals(1, export.user.orgRoles.size)
            assertEquals("Caps de bases i pinya", export.user.orgRoles.single().name)

            assertEquals(1, export.positions.size)
            assertEquals("pos-minor", export.positions.single().positionId)
            assertEquals("bases", export.positions.single().positionTypeId)

            assertEquals(1, export.attendance.size)
            assertEquals("att-minor", export.attendance.single().id)
            assertEquals(AttendanceStatus.YES, export.attendance.single().status)
            assertEquals("Arribe puntual", export.attendance.single().comment)

            assertEquals(1, export.documents.size)
            val ownDoc = export.documents.single()
            assertEquals("doc-own", ownDoc.id)
            assertEquals("Consentiment signat Pau", ownDoc.title)
            assertEquals(DocumentKind.CONSENT, ownDoc.kind)
            assertEquals("sf-own", ownDoc.file.id)
            assertTrue(ownDoc.file.url.endsWith("/api/v1/files/sf-own/consentiment-pau.pdf"))

            assertEquals(1, export.sessions.size)
            assertEquals(minorSession.sessionId, export.sessions.single().id)
            assertTrue(export.sessions.single().current)
        }
}
