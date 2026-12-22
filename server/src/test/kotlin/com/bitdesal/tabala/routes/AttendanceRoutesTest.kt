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
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val EVENTS_BASE = "/api/v1/events"

class AttendanceRoutesTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `permission matrix, live event summary, and cutoffs across all roles`() = testApplication {
        val config = testEnvConfig(dbPath = temp.root.resolve("att-routes.db").path, filesDir = temp.root.path)
        val db = openDatabaseAccess(config.dbPath)
        // Fixed at 2026-06-15T17:00:00Z (19:00 Europe/Madrid CEST)
        val nowIso = "2026-06-15T17:00:00Z"
        val clock = Clock.fixed(Instant.parse(nowIso), ZoneOffset.UTC)
        val sessions = SessionService(db, clock)
        val jwt = JwtService(config, clock)
        val tokens = AccountRole.entries.associateWith { role ->
            val id = role.name.lowercase()
            db.writeTransaction { driver ->
                val q = TabalaDatabase(driver).authQueries
                q.insertMinimalUser(id, "Name $id", "$id@example.org", null, nowIso, nowIso)
                q.insertUserAccount(id, id, "$id@example.org", "active", nowIso, nowIso)
                driver.execute(null, "UPDATE users SET consent_data_processing = 1 WHERE id = '$id'", 0)
            }
            jwt.issue(id, role, sessions.createSession(id, AuthClientType.WEB, "Test").sessionId).token
        }
        // Extra member without an account (e.g. xicalla) and a deleted user for staff roll-call checks.
        db.writeTransaction { driver ->
            val q = TabalaDatabase(driver).authQueries
            q.insertMinimalUser("no-account", "Xicalla Kid", null, null, nowIso, nowIso)
            q.insertMinimalUser("deleted-user", "Removed Person", null, null, nowIso, nowIso)
            driver.execute(null, "UPDATE users SET status = 'deleted' WHERE id = 'deleted-user'", 0)
        }
        application { module(config, db, clock) }

        suspend fun callAs(
            role: AccountRole?,
            verb: String,
            path: String,
            json: String? = null,
            expected: Int,
        ): JsonElement {
            val res = client.request(EVENTS_BASE + path) {
                method = HttpMethod.parse(verb)
                role?.let { bearerAuth(tokens.getValue(it)) }
                if (json != null) {
                    contentType(ContentType.Application.Json)
                    setBody(json)
                }
            }
            assertEquals(expected, res.status.value, "$role $verb $path -> ${res.bodyAsText()}")
            val text = res.bodyAsText()
            return if (text.isBlank()) JsonNull else TabalaJson.parseToJsonElement(text)
        }

        // Create events: open future timed, closed future timed, started timed, allDay today (still open), allDay yesterday (closed)
        val openEventId = callAs(
            AccountRole.TECHNICAL,
            "POST",
            "",
            """{"name":"Assaig obert","category":"assaig","date":"2026-06-15T18:00:00Z","attendanceOpen":true}""",
            201,
        ).jsonObject.getValue("id").jsonPrimitive.content

        val closedEventId = callAs(
            AccountRole.TECHNICAL,
            "POST",
            "",
            """{"name":"Assaig tancat","category":"assaig","date":"2026-06-20T18:00:00Z","attendanceOpen":false}""",
            201,
        ).jsonObject.getValue("id").jsonPrimitive.content

        val startedEventId = callAs(
            AccountRole.TECHNICAL,
            "POST",
            "",
            """{"name":"Assaig passat","category":"assaig","date":"2026-06-15T17:00:00Z","attendanceOpen":true}""",
            201,
        ).jsonObject.getValue("id").jsonPrimitive.content

        // 2026-06-14T22:00:00Z == 2026-06-15T00:00:00+02:00 (allDay today in Europe/Madrid -> cutoff 2026-06-15T22:00:00Z)
        val allDayTodayId = callAs(
            AccountRole.TECHNICAL,
            "POST",
            "",
            """{"name":"Diada hui","category":"diada","date":"2026-06-14T22:00:00Z","allDay":true,"attendanceOpen":true}""",
            201,
        ).jsonObject.getValue("id").jsonPrimitive.content

        // 2026-06-13T22:00:00Z == 2026-06-14T00:00:00+02:00 (allDay yesterday -> cutoff 2026-06-14T22:00:00Z < now)
        val allDayYesterdayId = callAs(
            AccountRole.TECHNICAL,
            "POST",
            "",
            """{"name":"Diada ahir","category":"diada","date":"2026-06-13T22:00:00Z","allDay":true,"attendanceOpen":true}""",
            201,
        ).jsonObject.getValue("id").jsonPrimitive.content

        // Anonymous -> 401 on all 3 routes
        callAs(null, "GET", "/$openEventId/attendance", expected = 401)
        callAs(null, "PUT", "/$openEventId/attendance/me", """{"status":"yes"}""", expected = 401)
        callAs(null, "PUT", "/$openEventId/attendance/member", """{"status":"attended"}""", expected = 401)

        // Unknown event -> 404
        callAs(AccountRole.MEMBER, "GET", "/missing-event/attendance", expected = 404)
        callAs(AccountRole.MEMBER, "PUT", "/missing-event/attendance/me", """{"status":"yes"}""", expected = 404)
        callAs(AccountRole.TECHNICAL, "PUT", "/missing-event/attendance/member", """{"status":"attended"}""", expected = 404)

        // Member RSVP on open event succeeds with yes/no/maybe; rejects attended/absent and >200 char comments
        val memberRsvp = callAs(
            AccountRole.MEMBER,
            "PUT",
            "/$openEventId/attendance/me",
            """{"status":"yes","comment":"Porte faixa"}""",
            200,
        ).jsonObject
        assertEquals("yes", memberRsvp.getValue("status").jsonPrimitive.content)
        assertEquals("Porte faixa", memberRsvp.getValue("comment").jsonPrimitive.content)

        callAs(AccountRole.MEMBER, "PUT", "/$openEventId/attendance/me", """{"status":"attended"}""", 422)
        callAs(AccountRole.MEMBER, "PUT", "/$openEventId/attendance/me", """{"status":"absent"}""", 422)
        callAs(AccountRole.MEMBER, "PUT", "/$openEventId/attendance/me", """{"status":"yes","comment":"${"x".repeat(201)}"}""", 422)

        // Member cannot call staff roll-call endpoint -> 403
        callAs(AccountRole.MEMBER, "PUT", "/$openEventId/attendance/member", """{"status":"attended"}""", 403)
        callAs(AccountRole.MEMBER, "PUT", "/$openEventId/attendance/technical", """{"status":"attended"}""", 403)

        // Technical and board RSVP via /me as well
        callAs(AccountRole.TECHNICAL, "PUT", "/$openEventId/attendance/me", """{"status":"maybe","comment":"Tech note"}""", 200)
        callAs(AccountRole.BOARD, "PUT", "/$openEventId/attendance/me", """{"status":"no"}""", 200)

        // Audience filtering on GET: member sees ONLY own row; technical/board/admin see full roster with user summary + comment
        val memberList = callAs(AccountRole.MEMBER, "GET", "/$openEventId/attendance", expected = 200).jsonArray
        assertEquals(1, memberList.size)
        assertEquals("member", memberList.single().jsonObject.getValue("userId").jsonPrimitive.content)
        assertFalse(memberList.toString().contains("Tech note"))

        for (staffRole in listOf(AccountRole.TECHNICAL, AccountRole.BOARD, AccountRole.ADMIN)) {
            val roster = callAs(staffRole, "GET", "/$openEventId/attendance", expected = 200).jsonArray
            assertEquals(3, roster.size, "Full roster expected for $staffRole")
            assertTrue(roster.all { "user" in it.jsonObject.keys }, "User summary expected for $staffRole")
        }

        // Live Event.attendanceSummary sync check before roll-call
        val eventBefore = callAs(AccountRole.MEMBER, "GET", "/$openEventId", expected = 200).jsonObject
        val summaryBefore = eventBefore.getValue("attendanceSummary").jsonObject
        assertEquals(1, summaryBefore.getValue("yes").jsonPrimitive.int)
        assertEquals(1, summaryBefore.getValue("no").jsonPrimitive.int)
        assertEquals(1, summaryBefore.getValue("maybe").jsonPrimitive.int)
        assertEquals(0, summaryBefore.getValue("attended").jsonPrimitive.int)
        assertEquals(0, summaryBefore.getValue("absent").jsonPrimitive.int)

        // Staff roll-call by technical, board, and admin
        callAs(AccountRole.TECHNICAL, "PUT", "/$openEventId/attendance/member", """{"status":"attended","comment":"Porte faixa"}""", 200)
        callAs(AccountRole.BOARD, "PUT", "/$openEventId/attendance/no-account", """{"status":"absent"}""", 200)
        callAs(AccountRole.ADMIN, "PUT", "/$openEventId/attendance/admin", """{"status":"attended"}""", 200)

        // Unknown / deleted target user validation
        callAs(AccountRole.TECHNICAL, "PUT", "/$openEventId/attendance/unknown-id", """{"status":"attended"}""", 404)
        callAs(AccountRole.TECHNICAL, "PUT", "/$openEventId/attendance/deleted-user", """{"status":"attended"}""", 422)

        // Live Event.attendanceSummary sync check after roll-call
        val eventAfter = callAs(AccountRole.TECHNICAL, "GET", "/$openEventId", expected = 200).jsonObject
        val summaryAfter = eventAfter.getValue("attendanceSummary").jsonObject
        assertEquals(0, summaryAfter.getValue("yes").jsonPrimitive.int)
        assertEquals(1, summaryAfter.getValue("no").jsonPrimitive.int)
        assertEquals(1, summaryAfter.getValue("maybe").jsonPrimitive.int)
        assertEquals(2, summaryAfter.getValue("attended").jsonPrimitive.int)
        assertEquals(1, summaryAfter.getValue("absent").jsonPrimitive.int)

        // Cutoffs and attendanceOpen=false on /me vs staff roll-call
        callAs(AccountRole.MEMBER, "PUT", "/$closedEventId/attendance/me", """{"status":"yes"}""", 422)
        callAs(AccountRole.TECHNICAL, "PUT", "/$closedEventId/attendance/member", """{"status":"attended"}""", 200)
        callAs(AccountRole.MEMBER, "PUT", "/$startedEventId/attendance/me", """{"status":"yes"}""", 422)
        callAs(AccountRole.MEMBER, "PUT", "/$allDayTodayId/attendance/me", """{"status":"yes"}""", 200)
        callAs(AccountRole.MEMBER, "PUT", "/$allDayYesterdayId/attendance/me", """{"status":"yes"}""", 422)
    }
}
