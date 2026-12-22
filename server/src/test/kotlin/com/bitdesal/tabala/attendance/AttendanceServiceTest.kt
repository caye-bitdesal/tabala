package com.bitdesal.tabala.attendance

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.database.openDatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.model.AttendanceUpsertRequest
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.model.enums.AttendanceStatus
import com.bitdesal.tabala.testEnvConfig
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Instant as KInstant

class AttendanceServiceTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `self RSVP upserts yes no maybe while open and before timed start`() = runBlocking {
        val env = fixture("2026-06-10T17:59:59Z")
        env.insertEvent("ev-1", date = "2026-06-10T18:00:00Z", allDay = false, attendanceOpen = true)

        val first = env.service.upsertSelf(
            "ev-1",
            "member-1",
            AttendanceUpsertRequest(AttendanceStatus.YES, "  Arriving 10m late  "),
        )
        assertEquals(AttendanceStatus.YES, first.status)
        assertEquals("Arriving 10m late", first.comment)
        assertEquals(KInstant.parse("2026-06-10T17:59:59Z"), first.answeredAt)
        assertEquals("Member One", first.user?.name)

        val second = env.service.upsertSelf(
            "ev-1",
            "member-1",
            AttendanceUpsertRequest(AttendanceStatus.MAYBE, "   "),
        )
        assertEquals(first.id, second.id)
        assertEquals(AttendanceStatus.MAYBE, second.status)
        assertNull(second.comment)
    }

    @Test
    fun `self RSVP rejects closed event, started timed event, invalid statuses, and long comments`() = runBlocking {
        val env = fixture("2026-06-10T18:00:00Z")
        env.insertEvent("closed", date = "2026-06-20T18:00:00Z", allDay = false, attendanceOpen = false)
        env.insertEvent("started", date = "2026-06-10T18:00:00Z", allDay = false, attendanceOpen = true)
        env.insertEvent("open", date = "2026-06-20T18:00:00Z", allDay = false, attendanceOpen = true)

        val closedEx = assertFailsWith<AppException> {
            env.service.upsertSelf("closed", "member-1", AttendanceUpsertRequest(AttendanceStatus.YES))
        }
        assertEquals(HttpStatusCode.UnprocessableEntity, closedEx.httpStatus)
        assertEquals(ErrorCodes.VALIDATION_FAILED, closedEx.errorCode)

        val startedEx = assertFailsWith<AppException> {
            env.service.upsertSelf("started", "member-1", AttendanceUpsertRequest(AttendanceStatus.NO))
        }
        assertEquals(HttpStatusCode.UnprocessableEntity, startedEx.httpStatus)

        for (forbidden in listOf(AttendanceStatus.ATTENDED, AttendanceStatus.ABSENT)) {
            val statusEx = assertFailsWith<AppException> {
                env.service.upsertSelf("open", "member-1", AttendanceUpsertRequest(forbidden))
            }
            assertEquals(HttpStatusCode.UnprocessableEntity, statusEx.httpStatus)
            assertEquals("invalid_self_status", statusEx.fields?.get("status"))
        }

        val commentEx = assertFailsWith<AppException> {
            env.service.upsertSelf("open", "member-1", AttendanceUpsertRequest(AttendanceStatus.YES, "a".repeat(201)))
        }
        assertEquals(HttpStatusCode.UnprocessableEntity, commentEx.httpStatus)
        assertEquals("max_length", commentEx.fields?.get("comment"))
    }

    @Test
    fun `allDay event allows self RSVP until end of event day in Europe Madrid`() = runBlocking {
        // 2026-06-15 in Europe/Madrid (CEST = UTC+2) runs from 2026-06-14T22:00:00Z to 2026-06-15T22:00:00Z.
        val beforeEnd = fixture("2026-06-15T21:59:59Z")
        beforeEnd.insertEvent("day-ev", date = "2026-06-14T22:00:00Z", allDay = true, attendanceOpen = true)
        val ok = beforeEnd.service.upsertSelf("day-ev", "member-1", AttendanceUpsertRequest(AttendanceStatus.YES))
        assertEquals(AttendanceStatus.YES, ok.status)

        val atNextDay = AttendanceService(
            beforeEnd.db,
            beforeEnd.publicBaseUrl,
            Clock.fixed(Instant.parse("2026-06-15T22:00:00Z"), ZoneOffset.UTC),
        )
        val ex = assertFailsWith<AppException> {
            atNextDay.upsertSelf("day-ev", "member-1", AttendanceUpsertRequest(AttendanceStatus.NO))
        }
        assertEquals(HttpStatusCode.UnprocessableEntity, ex.httpStatus)
    }

    @Test
    fun `listForEvent filters by role and staff upsert preserves original answeredAt`() = runBlocking {
        val env = fixture("2026-06-01T10:00:00Z")
        env.insertEvent("ev-1", date = "2026-06-10T18:00:00Z", allDay = false, attendanceOpen = true)

        env.service.upsertSelf("ev-1", "member-1", AttendanceUpsertRequest(AttendanceStatus.YES, "Bringing faixa"))
        env.service.upsertSelf("ev-1", "member-2", AttendanceUpsertRequest(AttendanceStatus.NO, "Working"))

        val memberRows = env.service.listForEvent("ev-1", "member-1", AccountRole.MEMBER)
        assertEquals(1, memberRows.size)
        assertEquals("member-1", memberRows.single().userId)
        assertEquals("Bringing faixa", memberRows.single().comment)

        val staffRows = env.service.listForEvent("ev-1", "tech-1", AccountRole.TECHNICAL)
        assertEquals(2, staffRows.size)
        assertNotNull(staffRows.first().user)

        val laterStaffService = AttendanceService(
            env.db,
            env.publicBaseUrl,
            Clock.fixed(Instant.parse("2026-06-11T09:00:00Z"), ZoneOffset.UTC),
        )
        val rolled = laterStaffService.upsertStaff(
            "ev-1",
            "member-1",
            AttendanceUpsertRequest(AttendanceStatus.ATTENDED, "Bringing faixa"),
        )
        assertEquals(AttendanceStatus.ATTENDED, rolled.status)
        assertEquals(KInstant.parse("2026-06-01T10:00:00Z"), rolled.answeredAt)
        assertEquals(KInstant.parse("2026-06-11T09:00:00Z"), rolled.updatedAt)
        assertEquals("Member One", rolled.user?.name)

        // Staff can also roll-call a member who did not RSVP beforehand.
        val noRsvp = laterStaffService.upsertStaff(
            "ev-1",
            "tech-1",
            AttendanceUpsertRequest(AttendanceStatus.ABSENT),
        )
        assertEquals(AttendanceStatus.ABSENT, noRsvp.status)
        assertEquals(KInstant.parse("2026-06-11T09:00:00Z"), noRsvp.answeredAt)

        // Unknown user -> 404; deleted user -> 422
        val missingUserEx = assertFailsWith<AppException> {
            laterStaffService.upsertStaff("ev-1", "does-not-exist", AttendanceUpsertRequest(AttendanceStatus.ATTENDED))
        }
        assertEquals(HttpStatusCode.NotFound, missingUserEx.httpStatus)

        val deletedUserEx = assertFailsWith<AppException> {
            laterStaffService.upsertStaff("ev-1", "deleted-1", AttendanceUpsertRequest(AttendanceStatus.ATTENDED))
        }
        assertEquals(HttpStatusCode.UnprocessableEntity, deletedUserEx.httpStatus)
        assertEquals("deleted", deletedUserEx.fields?.get("userId"))
    }

    private fun fixture(nowIso: String): Fixture {
        val config = testEnvConfig(dbPath = temp.root.resolve("att-${System.nanoTime()}.db").path)
        val db = openDatabaseAccess(config.dbPath)
        val clock = Clock.fixed(Instant.parse(nowIso), ZoneOffset.UTC)
        runBlocking {
            db.writeTransaction { driver ->
                val q = TabalaDatabase(driver).authQueries
                q.insertMinimalUser("member-1", "Member One", "m1@example.org", null, nowIso, nowIso)
                q.insertMinimalUser("member-2", "Member Two", "m2@example.org", null, nowIso, nowIso)
                q.insertMinimalUser("tech-1", "Tech One", "t1@example.org", null, nowIso, nowIso)
                q.insertMinimalUser("deleted-1", "Deleted User", "del@example.org", null, nowIso, nowIso)
                driver.execute(null, "UPDATE users SET status = 'deleted' WHERE id = 'deleted-1'", 0)
            }
        }
        return Fixture(db, config.publicBaseUrl, AttendanceService(db, config.publicBaseUrl, clock), nowIso)
    }

    private class Fixture(
        val db: DatabaseAccess,
        val publicBaseUrl: String,
        val service: AttendanceService,
        private val nowIso: String,
    ) {
        suspend fun insertEvent(id: String, date: String, allDay: Boolean, attendanceOpen: Boolean) {
            db.writeTransaction { driver ->
                driver.execute(
                    null,
                    """
                    INSERT INTO events (id, name, date, all_day, type, category, status, published, attendance_open, version, created_at, updated_at)
                    VALUES ('$id', 'Event $id', '$date', ${if (allDay) 1 else 0}, 'assaig', 'assaig', 'planned', 0, ${if (attendanceOpen) 1 else 0}, 1, '$nowIso', '$nowIso')
                    """.trimIndent(),
                    0,
                )
            }
        }
    }
}
