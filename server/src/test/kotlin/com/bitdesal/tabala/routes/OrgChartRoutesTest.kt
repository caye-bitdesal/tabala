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
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.JsonObject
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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val PRESIDENCY = "00000000-0000-7000-8201-000000000001"
private const val JUNTA = "00000000-0000-7000-8100-000000000001"

class OrgChartRoutesTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `public chart is cached and omits private holders`() = testApplication {
        val config = testEnvConfig(dbPath = temp.root.resolve("org.db").path, filesDir = temp.root.path)
        val db = openDatabaseAccess(config.dbPath)
        val clock = Clock.fixed(Instant.parse("2026-06-15T10:00:00Z"), ZoneOffset.UTC)
        val sessions = SessionService(db, clock)
        val jwt = JwtService(config, clock)
        val now = "2026-06-15T10:00:00Z"
        val tokens = AccountRole.entries.associateWith { role ->
            val id = role.name.lowercase()
            db.writeTransaction { driver ->
                val q = TabalaDatabase(driver).authQueries
                q.insertMinimalUser(id, id, "$id@example.org", null, now, now)
                q.insertUserAccount(id, role.name.lowercase(), "$id@example.org", "active", now, now)
                driver.execute(null, "UPDATE users SET consent_data_processing = 1 WHERE id = '$id'", 0)
            }
            jwt.issue(id, role, sessions.createSession(id, AuthClientType.WEB, "Test").sessionId).token
        }
        db.writeTransaction { driver ->
            driver.execute(
                null,
                """
                INSERT INTO users(id, name, birth_date, status, consent_public_profile, consent_data_processing, created_at, updated_at)
                VALUES
                  ('visible', 'Visible', '1990-01-01', 'active', 1, 1, '$now', '$now'),
                  ('hidden', 'Hidden', '1991-01-01', 'active', 0, 1, '$now', '$now'),
                  ('minor', 'Minor', '2015-01-01', 'active', 1, 1, '$now', '$now')
                """.trimIndent(),
                0,
            )
            driver.execute(
                null,
                """
                INSERT INTO org_role_holders(org_role_id, user_id) VALUES
                  ('$PRESIDENCY', 'visible'),
                  ('$PRESIDENCY', 'hidden'),
                  ('$PRESIDENCY', 'minor')
                """.trimIndent(),
                0,
            )
        }
        application { module(config, db, clock) }

        val publicResponse = client.get("/api/v1/public/org-chart")
        assertEquals(200, publicResponse.status.value)
        assertEquals("public, max-age=300", publicResponse.headers[HttpHeaders.CacheControl])
        val publicJson = publicResponse.bodyAsText()
        val publicHolders = holdersNamed(TabalaJson.parseToJsonElement(publicJson).jsonObject, "Presidència")
        assertEquals(listOf("Visible"), publicHolders)
        assertFalse(publicJson.contains("vacant"))
        assertFalse(publicJson.contains("\"notes\""))
        assertFalse(publicJson.contains("Minor"))
        assertFalse(publicJson.contains("Hidden"))
        assertEquals(8, TabalaJson.parseToJsonElement(publicJson).jsonObject["areas"]!!.jsonArray.size)

        val member = client.get("/api/v1/org-chart") { bearerAuth(tokens.getValue(AccountRole.MEMBER)) }
        assertEquals(200, member.status.value)
        val memberBody = TabalaJson.parseToJsonElement(member.bodyAsText()).jsonObject
        assertEquals(listOf("Hidden", "Minor", "Visible"), holdersNamed(memberBody, "Presidència"))
        assertFalse(member.bodyAsText().contains("\"notes\""))

        val boardChart = client.get("/api/v1/org-chart") { bearerAuth(tokens.getValue(AccountRole.BOARD)) }
        val version = boardChart.bodyAsText().let {
            TabalaJson.parseToJsonElement(it).jsonObject["areas"]!!.jsonArray[0].jsonObject["version"]!!.jsonPrimitive.content
        }
        val patched = client.request("/api/v1/areas/$JUNTA") {
            method = HttpMethod.Patch
            bearerAuth(tokens.getValue(AccountRole.BOARD))
            header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
            setBody("""{"version":$version,"notes":"secret-notes"}""")
        }
        assertEquals(200, patched.status.value)
        val memberAfter = client.get("/api/v1/org-chart") { bearerAuth(tokens.getValue(AccountRole.MEMBER)) }
        assertFalse(memberAfter.bodyAsText().contains("secret-notes"))
        val boardAfter = client.get("/api/v1/org-chart") { bearerAuth(tokens.getValue(AccountRole.BOARD)) }
        assertTrue(boardAfter.bodyAsText().contains("secret-notes"))
    }

    @Test
    fun `permission matrix covers every role, notes, minors, and version conflicts`() = testApplication {
        val config = testEnvConfig(dbPath = temp.root.resolve("matrix.db").path, filesDir = temp.root.path)
        val db = openDatabaseAccess(config.dbPath)
        val clock = Clock.fixed(Instant.parse("2026-06-15T10:00:00Z"), ZoneOffset.UTC)
        val sessions = SessionService(db, clock)
        val jwt = JwtService(config, clock)
        val now = "2026-06-15T10:00:00Z"
        val tokens = AccountRole.entries.associateWith { role ->
            val id = role.name.lowercase()
            db.writeTransaction { driver ->
                val q = TabalaDatabase(driver).authQueries
                q.insertMinimalUser(id, id, "$id@example.org", null, now, now)
                q.insertUserAccount(id, role.name.lowercase(), "$id@example.org", "active", now, now)
                driver.execute(null, "UPDATE users SET consent_data_processing = 1 WHERE id = '$id'", 0)
            }
            jwt.issue(id, role, sessions.createSession(id, AuthClientType.WEB, "Test").sessionId).token
        }
        db.writeTransaction { driver ->
            driver.execute(
                null,
                """
                INSERT INTO users(id, name, birth_date, status, consent_public_profile, consent_data_processing, created_at, updated_at)
                VALUES
                  ('visible', 'Visible', '1990-01-01', 'active', 1, 1, '$now', '$now'),
                  ('hidden', 'Hidden', '1991-01-01', 'active', 0, 1, '$now', '$now'),
                  ('minor', 'Minor', '2015-01-01', 'active', 1, 1, '$now', '$now')
                """.trimIndent(),
                0,
            )
            driver.execute(
                null,
                """
                INSERT INTO org_role_holders(org_role_id, user_id) VALUES
                  ('$PRESIDENCY', 'visible'),
                  ('$PRESIDENCY', 'hidden'),
                  ('$PRESIDENCY', 'minor')
                """.trimIndent(),
                0,
            )
        }
        application { module(config, db, clock) }

        suspend fun call(role: AccountRole?, method: HttpMethod, path: String, body: String? = null): HttpResponse =
            client.request(path) {
                this.method = method
                role?.let { bearerAuth(tokens.getValue(it)) }
                if (body != null) {
                    header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    setBody(body)
                }
            }

        suspend fun expect(role: AccountRole?, method: HttpMethod, path: String, status: Int, body: String? = null) {
            assertEquals(status, call(role, method, path, body).status.value, "$role $method $path")
        }

        val reads = listOf(
            "/api/v1/org-chart",
            "/api/v1/areas",
            "/api/v1/areas/$JUNTA",
            "/api/v1/org-roles",
            "/api/v1/org-roles?areaId=$JUNTA",
            "/api/v1/org-roles/$PRESIDENCY",
        )
        for (path in reads) {
            expect(null, HttpMethod.Get, path, 401)
            AccountRole.entries.forEach { expect(it, HttpMethod.Get, path, 200) }
        }
        expect(null, HttpMethod.Get, "/api/v1/public/org-chart", 200)
        AccountRole.entries.forEach { expect(it, HttpMethod.Get, "/api/v1/public/org-chart", 200) }

        val deniedWrites = listOf(
            Triple(HttpMethod.Post, "/api/v1/areas", """{"name":"Blocked","slug":"blocked"}"""),
            Triple(HttpMethod.Patch, "/api/v1/areas/$JUNTA", """{"version":1,"notes":"nope"}"""),
            Triple(HttpMethod.Delete, "/api/v1/areas/$JUNTA", null),
            Triple(HttpMethod.Post, "/api/v1/org-roles", """{"areaId":"$JUNTA","name":"Blocked"}"""),
            Triple(HttpMethod.Patch, "/api/v1/org-roles/$PRESIDENCY", """{"version":1,"name":"Nope"}"""),
            Triple(HttpMethod.Delete, "/api/v1/org-roles/$PRESIDENCY", null),
            Triple(HttpMethod.Put, "/api/v1/org-roles/$PRESIDENCY/holders", """{"holderIds":[],"version":1}"""),
        )
        for ((method, path, body) in deniedWrites) {
            expect(null, method, path, 401, body)
            expect(AccountRole.MEMBER, method, path, 403, body)
            expect(AccountRole.TECHNICAL, method, path, 403, body)
        }

        val createdArea = call(
            AccountRole.BOARD,
            HttpMethod.Post,
            "/api/v1/areas",
            """{"name":"Extra","slug":"extra"}""",
        )
        assertEquals(201, createdArea.status.value)
        val extraAreaId = TabalaJson.parseToJsonElement(createdArea.bodyAsText()).jsonObject["id"]!!.jsonPrimitive.content
        expect(AccountRole.ADMIN, HttpMethod.Post, "/api/v1/areas", 201, """{"name":"Extra 2","slug":"extra-2"}""")
        expect(AccountRole.TECHNICAL, HttpMethod.Delete, "/api/v1/areas/$extraAreaId", 403)
        expect(AccountRole.BOARD, HttpMethod.Delete, "/api/v1/areas/$extraAreaId", 204)
        expect(AccountRole.ADMIN, HttpMethod.Delete, "/api/v1/areas/$JUNTA", 409)

        val notesPatch = call(
            AccountRole.BOARD,
            HttpMethod.Patch,
            "/api/v1/areas/$JUNTA",
            """{"version":1,"notes":"secret-notes"}""",
        )
        assertEquals(200, notesPatch.status.value)
        val staleArea = call(
            AccountRole.ADMIN,
            HttpMethod.Patch,
            "/api/v1/areas/$JUNTA",
            """{"version":1,"notes":"again"}""",
        )
        assertEquals(409, staleArea.status.value)
        assertEquals("version_conflict", errorCode(staleArea))

        for (role in listOf(AccountRole.MEMBER, AccountRole.TECHNICAL)) {
            val chart = call(role, HttpMethod.Get, "/api/v1/org-chart").bodyAsText()
            val area = call(role, HttpMethod.Get, "/api/v1/areas/$JUNTA").bodyAsText()
            assertFalse(chart.contains("secret-notes"), role.name)
            assertFalse(area.contains("secret-notes"), role.name)
            assertEquals(listOf("Hidden", "Minor", "Visible"), holdersNamed(TabalaJson.parseToJsonElement(chart).jsonObject, "Presidència"))
        }
        for (role in listOf(AccountRole.BOARD, AccountRole.ADMIN)) {
            assertTrue(call(role, HttpMethod.Get, "/api/v1/areas/$JUNTA").bodyAsText().contains("secret-notes"))
        }
        val publicBody = call(null, HttpMethod.Get, "/api/v1/public/org-chart").bodyAsText()
        assertEquals(listOf("Visible"), holdersNamed(TabalaJson.parseToJsonElement(publicBody).jsonObject, "Presidència"))
        assertFalse(publicBody.contains("Minor"))
        assertFalse(publicBody.contains("Hidden"))

        val createdRole = call(
            AccountRole.ADMIN,
            HttpMethod.Post,
            "/api/v1/org-roles",
            """{"areaId":"$JUNTA","name":"Vocalia"}""",
        )
        assertEquals(201, createdRole.status.value)
        val roleId = TabalaJson.parseToJsonElement(createdRole.bodyAsText()).jsonObject["id"]!!.jsonPrimitive.content
        expect(AccountRole.BOARD, HttpMethod.Patch, "/api/v1/org-roles/$roleId", 200, """{"version":1,"description":"Nova"}""")
        val staleRole = call(AccountRole.ADMIN, HttpMethod.Patch, "/api/v1/org-roles/$roleId", """{"version":1,"description":"Old"}""")
        assertEquals(409, staleRole.status.value)
        assertEquals("version_conflict", errorCode(staleRole))
        expect(AccountRole.MEMBER, HttpMethod.Delete, "/api/v1/org-roles/$roleId", 403)
        expect(AccountRole.ADMIN, HttpMethod.Delete, "/api/v1/org-roles/$roleId", 204)

        val replaced = call(
            AccountRole.BOARD,
            HttpMethod.Put,
            "/api/v1/org-roles/$PRESIDENCY/holders",
            """{"holderIds":["visible"],"version":1}""",
        )
        assertEquals(200, replaced.status.value)
        val staleHolders = call(
            AccountRole.ADMIN,
            HttpMethod.Put,
            "/api/v1/org-roles/$PRESIDENCY/holders",
            """{"holderIds":["visible"],"version":1}""",
        )
        assertEquals(409, staleHolders.status.value)
        assertEquals("version_conflict", errorCode(staleHolders))
    }
}

private fun holdersNamed(chart: JsonObject, roleName: String): List<String> =
    chart["areas"]!!.jsonArray.flatMap { area ->
        area.jsonObject["roles"]!!.jsonArray.map { it.jsonObject }
    }.first { it["name"]!!.jsonPrimitive.content == roleName }["holders"]!!.jsonArray.map {
        it.jsonObject["name"]!!.jsonPrimitive.content
    }

private suspend fun errorCode(response: HttpResponse): String =
    TabalaJson.parseToJsonElement(response.bodyAsText()).jsonObject["error"]!!.jsonObject["code"]!!.jsonPrimitive.content
