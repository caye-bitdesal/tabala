package com.bitdesal.tabala.me

import com.bitdesal.tabala.api.AuthClientType
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.auth.JwtService
import com.bitdesal.tabala.auth.SessionService
import com.bitdesal.tabala.database.openDatabaseAccess
import com.bitdesal.tabala.model.UserConsentPatch
import com.bitdesal.tabala.model.UserSelf
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.module
import com.bitdesal.tabala.testEnvConfig
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ConsentRulesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `resolve enforces monotonic dataProcessing, required signedBy, and auto-stamps signedAt`() {
        val nowIso = "2026-08-15T18:00:00.000Z"
        val initial = ConsentState(
            dataProcessing = false,
            publicProfile = false,
            imageRights = false,
            whatsapp = false,
            signedAt = null,
            signedBy = null,
        )

        // Missing signedBy on false -> true is rejected
        val missingSigner = ConsentRules.resolve(
            current = initial,
            patch = PatchField.Value(UserConsentPatch(dataProcessing = PatchField.Value(true))),
            nowIso = nowIso,
        )
        assertIs<ConsentResolution.Invalid>(missingSigner)
        assertEquals("required", missingSigner.fields["consent.signedBy"])

        // Blank signedBy on false -> true is rejected
        val blankSigner = ConsentRules.resolve(
            current = initial,
            patch = PatchField.Value(
                UserConsentPatch(
                    dataProcessing = PatchField.Value(true),
                    signedBy = PatchField.Value("   "),
                ),
            ),
            nowIso = nowIso,
        )
        assertIs<ConsentResolution.Invalid>(blankSigner)
        assertEquals("required", blankSigner.fields["consent.signedBy"])

        // Valid false -> true auto-stamps signedAt when omitted
        val accepted = ConsentRules.resolve(
            current = initial,
            patch = PatchField.Value(
                UserConsentPatch(
                    dataProcessing = PatchField.Value(true),
                    publicProfile = PatchField.Value(true),
                    signedBy = PatchField.Value("  Toni Pastor  "),
                ),
            ),
            nowIso = nowIso,
        )
        assertIs<ConsentResolution.Valid>(accepted)
        assertTrue(accepted.state.dataProcessing)
        assertTrue(accepted.state.publicProfile)
        assertEquals("Toni Pastor", accepted.state.signedBy)
        assertEquals(nowIso, accepted.state.signedAt)

        // true -> false rejected
        val revoked = ConsentRules.resolve(
            current = accepted.state,
            patch = PatchField.Value(UserConsentPatch(dataProcessing = PatchField.Value(false))),
            nowIso = "2026-08-16T10:00:00.000Z",
        )
        assertIs<ConsentResolution.Invalid>(revoked)
        assertEquals("immutable", revoked.fields["consent.dataProcessing"])

        // Idempotent true -> true without re-sending signedBy succeeds and preserves signedAt
        val idempotent = ConsentRules.resolve(
            current = accepted.state,
            patch = PatchField.Value(UserConsentPatch(dataProcessing = PatchField.Value(true))),
            nowIso = "2026-08-16T10:00:00.000Z",
        )
        assertIs<ConsentResolution.Valid>(idempotent)
        assertEquals(nowIso, idempotent.state.signedAt)
        assertEquals("Toni Pastor", idempotent.state.signedBy)

        // Toggling another consent flag stamps new signedAt when omitted
        val toggled = ConsentRules.resolve(
            current = accepted.state,
            patch = PatchField.Value(UserConsentPatch(imageRights = PatchField.Value(true))),
            nowIso = "2026-08-16T10:00:00.000Z",
        )
        assertIs<ConsentResolution.Valid>(toggled)
        assertTrue(toggled.state.imageRights)
        assertEquals("2026-08-16T10:00:00.000Z", toggled.state.signedAt)
    }

    @Test
    fun `PATCH me enforces hardened consent rules and core field validation`() = testApplication {
        val fixedNow = Instant.parse("2026-08-15T18:00:00Z")
        val clock = Clock.fixed(fixedNow, ZoneOffset.UTC)
        val config = testEnvConfig(tempFolder.root.resolve("consent-rules.db").path)
        val dbAccess = openDatabaseAccess(config.dbPath)
        val jwtService = JwtService(config, clock)
        val sessionService = SessionService(dbAccess, clock)
        val ts = "2026-08-15T18:00:00.000Z"

        dbAccess.writeTransaction { driver ->
            driver.execute(
                null,
                """
                INSERT INTO users (id, name, consent_data_processing, version, created_at, updated_at)
                VALUES ('u-1', 'Toni', 0, 1, '$ts', '$ts')
                """.trimIndent(),
                0,
            )
            driver.execute(
                null,
                """
                INSERT INTO user_accounts (user_id, role, login_email, status, invited_at, last_login_at)
                VALUES ('u-1', 'member', 'toni@example.com', 'active', '$ts', '$ts')
                """.trimIndent(),
                0,
            )
        }

        val session = sessionService.createSession("u-1", AuthClientType.WEB, "TestBrowser")
        val jwt = jwtService.issue("u-1", AccountRole.MEMBER, session.sessionId).token

        application {
            module(config, dbAccess, clock)
        }

        // 1. Enabling dataProcessing=true without signedBy returns 422 validation_failed
        val noSigner = client.patch("/api/v1/me") {
            header(HttpHeaders.Authorization, "Bearer $jwt")
            contentType(ContentType.Application.Json)
            setBody("""{"version":1,"consent":{"dataProcessing":true}}""")
        }
        assertEquals(HttpStatusCode.UnprocessableEntity, noSigner.status)
        val noSignerErr = Json.parseToJsonElement(noSigner.bodyAsText()).jsonObject["error"]!!.jsonObject
        assertEquals(ErrorCodes.VALIDATION_FAILED, noSignerErr["code"]!!.jsonPrimitive.content)
        assertEquals("required", noSignerErr["fields"]!!.jsonObject["consent.signedBy"]!!.jsonPrimitive.content)

        // 2. Enabling dataProcessing=true with signedBy and omitted signedAt succeeds and stamps signedAt server-side
        val accepted = client.patch("/api/v1/me") {
            header(HttpHeaders.Authorization, "Bearer $jwt")
            contentType(ContentType.Application.Json)
            setBody("""{"version":1,"consent":{"dataProcessing":true,"signedBy":"Toni Pastor","whatsapp":true}}""")
        }
        assertEquals(HttpStatusCode.OK, accepted.status)
        val acceptedUser = TabalaJson.decodeFromString(UserSelf.serializer(), accepted.bodyAsText())
        assertEquals(2, acceptedUser.version)
        assertTrue(acceptedUser.consent.dataProcessing)
        assertTrue(acceptedUser.consent.whatsapp)
        assertEquals("Toni Pastor", acceptedUser.consent.signedBy)
        assertEquals(kotlin.time.Instant.parse("2026-08-15T18:00:00Z"), acceptedUser.consent.signedAt)

        // 3. Setting dataProcessing=false after true returns 422 validation_failed
        val revokeAttempt = client.patch("/api/v1/me") {
            header(HttpHeaders.Authorization, "Bearer $jwt")
            contentType(ContentType.Application.Json)
            setBody("""{"version":2,"consent":{"dataProcessing":false}}""")
        }
        assertEquals(HttpStatusCode.UnprocessableEntity, revokeAttempt.status)
        val revokeErr = Json.parseToJsonElement(revokeAttempt.bodyAsText()).jsonObject["error"]!!.jsonObject
        assertEquals(ErrorCodes.VALIDATION_FAILED, revokeErr["code"]!!.jsonPrimitive.content)
        assertEquals("immutable", revokeErr["fields"]!!.jsonObject["consent.dataProcessing"]!!.jsonPrimitive.content)

        // 4. Idempotent dataProcessing=true succeeds
        val idempotent = client.patch("/api/v1/me") {
            header(HttpHeaders.Authorization, "Bearer $jwt")
            contentType(ContentType.Application.Json)
            setBody("""{"version":2,"consent":{"dataProcessing":true,"imageRights":true}}""")
        }
        assertEquals(HttpStatusCode.OK, idempotent.status)
        val idempotentUser = TabalaJson.decodeFromString(UserSelf.serializer(), idempotent.bodyAsText())
        assertEquals(3, idempotentUser.version)
        assertTrue(idempotentUser.consent.dataProcessing)
        assertTrue(idempotentUser.consent.imageRights)
        assertEquals("Toni Pastor", idempotentUser.consent.signedBy)

        // 5. Invalid editable self fields rejected by :core validator with 422
        val invalidFields = client.patch("/api/v1/me") {
            header(HttpHeaders.Authorization, "Bearer $jwt")
            contentType(ContentType.Application.Json)
            setBody("""{"version":3,"phoneNumber":"not-a-phone","nickname":"${"a".repeat(61)}"}""")
        }
        assertEquals(HttpStatusCode.UnprocessableEntity, invalidFields.status)
        val invalidErr = Json.parseToJsonElement(invalidFields.bodyAsText()).jsonObject["error"]!!.jsonObject
        assertEquals(ErrorCodes.VALIDATION_FAILED, invalidErr["code"]!!.jsonPrimitive.content)
        assertEquals("invalid_phone", invalidErr["fields"]!!.jsonObject["phoneNumber"]!!.jsonPrimitive.content)
        assertEquals("max_length", invalidErr["fields"]!!.jsonObject["nickname"]!!.jsonPrimitive.content)
    }
}
