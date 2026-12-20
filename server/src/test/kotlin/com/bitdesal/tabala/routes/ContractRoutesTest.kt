package com.bitdesal.tabala.routes

import com.bitdesal.tabala.api.AuthClientType
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.auth.JwtService
import com.bitdesal.tabala.auth.SessionService
import com.bitdesal.tabala.database.openDatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.module
import com.bitdesal.tabala.testEnvConfig
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val CONTRACTS = "/api/v1/contracts"

class ContractRoutesTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `permission matrix summary dipu counts archive and create-event`() = testApplication {
        val config = testEnvConfig(dbPath = temp.root.resolve("contracts.db").path, filesDir = temp.newFolder("files").path)
        val db = openDatabaseAccess(config.dbPath)
        val clock = Clock.fixed(Instant.parse("2026-06-15T10:00:00Z"), ZoneOffset.UTC)
        val sessions = SessionService(db, clock)
        val jwt = JwtService(config, clock)
        val now = "2026-06-15T10:00:00Z"
        val tokens = AccountRole.entries.associateWith { role ->
            val id = role.name.lowercase()
            db.writeTransaction { driver ->
                val queries = TabalaDatabase(driver).authQueries
                queries.insertMinimalUser(id, id, "$id@example.org", null, now, now)
                queries.insertUserAccount(id, id, "$id@example.org", "active", now, now)
                driver.execute(null, "UPDATE users SET consent_data_processing = 1 WHERE id = '$id'", 0)
            }
            jwt.issue(id, role, sessions.createSession(id, AuthClientType.WEB, "Test").sessionId).token
        }
        application { module(config, db, clock) }

        suspend fun requestAs(
            role: AccountRole?,
            verb: String,
            path: String,
            json: String? = null,
            expected: Int,
        ): JsonElement {
            val result = client.request(CONTRACTS + path) {
                method = HttpMethod.parse(verb)
                role?.let { bearerAuth(tokens.getValue(it)) }
                if (json != null) {
                    contentType(ContentType.Application.Json)
                    setBody(json)
                }
            }
            assertEquals(expected, result.status.value, "$role $verb $path ${result.bodyAsText()}")
            if (expected == 204) return JsonNull
            val text = result.bodyAsText()
            if (text.isBlank()) return JsonNull
            return TabalaJson.parseToJsonElement(text)
        }

        val denied = listOf(
            "GET" to "",
            "GET" to "/summary",
            "GET" to "/missing",
            "POST" to "",
            "PATCH" to "/missing",
            "DELETE" to "/missing",
            "POST" to "/missing/advance",
            "POST" to "/missing/create-event",
        )
        for ((verb, path) in denied) {
            requestAs(null, verb, path, expected = 401)
            requestAs(AccountRole.MEMBER, verb, path, expected = 403)
            requestAs(AccountRole.TECHNICAL, verb, path, expected = 403)
        }
        requestAs(AccountRole.BOARD, "GET", "/missing", expected = 404)
        requestAs(AccountRole.BOARD, "DELETE", "/missing?hard=true", expected = 403)
        requestAs(AccountRole.ADMIN, "DELETE", "/missing?hard=true", expected = 404)
        val badSort = requestAs(AccountRole.BOARD, "GET", "?sort=nope", expected = 400).jsonObject
        assertEquals("invalid_parameter", badSort.getValue("error").jsonObject.getValue("code").jsonPrimitive.content)

        val created = client.request(CONTRACTS) {
            method = HttpMethod.Post
            bearerAuth(tokens.getValue(AccountRole.BOARD))
            contentType(ContentType.Application.Json)
            setBody(
                """
                {"title":"Novelda","type":"dipu_catalog","status":"confirmed","amount":20.00,
                 "performanceDate":"2026-09-01T16:00:00Z","client":{"municipality":"Novelda","address":"Plaça"}}
                """.trimIndent(),
            )
        }
        assertEquals(201, created.status.value)
        val confirmed = TabalaJson.parseToJsonElement(created.bodyAsText()).jsonObject
        val confirmedId = confirmed.getValue("id").jsonPrimitive.content
        assertTrue(created.headers[HttpHeaders.Location]!!.endsWith(confirmedId))

        val open = requestAs(
            AccountRole.ADMIN,
            "POST",
            "",
            """{"title":"Oberta","type":"direct","amount":5.00,"nextActionAt":"2026-06-14"}""",
            201,
        ).jsonObject
        val openId = open.getValue("id").jsonPrimitive.content
        assertEquals(true, open.getValue("overdue").jsonPrimitive.boolean)

        requestAs(
            AccountRole.BOARD,
            "POST",
            "",
            """{"title":"No","type":"dipu_catalog","status":"discarded","discardReason":"Fora de termini","performanceDate":"2026-04-01T10:00:00Z"}""",
            201,
        )
        val rejectedGrant = requestAs(
            AccountRole.BOARD,
            "POST",
            "",
            """{"title":"Grant","type":"direct","grant":{"body":"Dipu"}}""",
            422,
        ).jsonObject
        assertEquals("only_when_type_grant", rejectedGrant.getValue("error").jsonObject.getValue("fields").jsonObject.getValue("grant").jsonPrimitive.content)

        val summary = requestAs(AccountRole.BOARD, "GET", "/summary?year=2026", expected = 200).jsonObject
        assertEquals(20.0, summary.getValue("confirmedIncome").jsonPrimitive.double)
        assertEquals(1, summary.getValue("openCount").jsonPrimitive.int)
        assertEquals(5.0, summary.getValue("openAmount").jsonPrimitive.double)
        assertEquals(1, summary.getValue("overdueCount").jsonPrimitive.int)
        val dipu = summary.getValue("dipuCatalog").jsonObject
        assertEquals(1, dipu.getValue("confirmed").jsonPrimitive.int)
        assertEquals(1, dipu.getValue("total").jsonPrimitive.int)
        assertEquals(5, dipu.getValue("limit").jsonPrimitive.int)
        assertEquals(1, summary.getValue("byStatus").jsonObject.getValue("confirmed").jsonObject.getValue("count").jsonPrimitive.int)

        val advanced = requestAs(
            AccountRole.BOARD,
            "POST",
            "/$openId/advance",
            """{"version":${open.getValue("version").jsonPrimitive.int}}""",
            200,
        ).jsonObject
        assertEquals("contacted", advanced.getValue("status").jsonPrimitive.content)

        val linked = requestAs(AccountRole.BOARD, "POST", "/$confirmedId/create-event", "{}", 200).jsonObject
        val event = linked.getValue("event").jsonObject
        assertEquals(event.getValue("id").jsonPrimitive.content, linked.getValue("contract").jsonObject.getValue("eventId").jsonPrimitive.content)
        assertEquals(confirmedId, event.getValue("contractId").jsonPrimitive.content)
        assertEquals("Novelda", event.getValue("name").jsonPrimitive.content)
        assertEquals("actuacio", event.getValue("category").jsonPrimitive.content)
        assertEquals(false, event.getValue("published").jsonPrimitive.boolean)
        val duplicate = requestAs(AccountRole.ADMIN, "POST", "/$confirmedId/create-event", "{}", 409).jsonObject
        assertEquals("already_exists", duplicate.getValue("error").jsonObject.getValue("code").jsonPrimitive.content)

        val undated = requestAs(AccountRole.BOARD, "POST", "", """{"title":"Sense data","type":"exchange"}""", 201).jsonObject
        val undatedId = undated.getValue("id").jsonPrimitive.content
        val missingDate = requestAs(AccountRole.BOARD, "POST", "/$undatedId/create-event", "{}", 422).jsonObject
        assertEquals("required", missingDate.getValue("error").jsonObject.getValue("fields").jsonObject.getValue("date").jsonPrimitive.content)
        requestAs(
            AccountRole.BOARD,
            "POST",
            "/$undatedId/create-event",
            """{"date":"2026-08-01T10:00:00Z","allDay":true}""",
            200,
        )

        requestAs(AccountRole.BOARD, "DELETE", "/$openId", expected = 204)
        val archived = requestAs(AccountRole.BOARD, "GET", "/$openId", expected = 200).jsonObject
        assertEquals(true, archived.getValue("archived").jsonPrimitive.boolean)
        val visible = requestAs(AccountRole.BOARD, "GET", "", expected = 200).jsonObject
        assertTrue(visible.getValue("items").jsonArray.none { it.jsonObject.getValue("id").jsonPrimitive.content == openId })
        requestAs(AccountRole.BOARD, "DELETE", "/$openId?hard=true", expected = 403)
        requestAs(AccountRole.ADMIN, "DELETE", "/$openId?hard=true", expected = 204)
        requestAs(AccountRole.ADMIN, "GET", "/$openId", expected = 404)

        val stale = requestAs(
            AccountRole.BOARD,
            "PATCH",
            "/$confirmedId",
            """{"version":1,"title":"Tard"}""",
            409,
        ).jsonObject
        assertEquals("version_conflict", stale.getValue("error").jsonObject.getValue("code").jsonPrimitive.content)
    }
}
