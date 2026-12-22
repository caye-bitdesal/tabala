package com.bitdesal.tabala.feature.attendance

import com.bitdesal.tabala.api.ApiErrorDetail
import com.bitdesal.tabala.api.ApiErrorResponse
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.Permission
import com.bitdesal.tabala.api.client.ApiClientException
import com.bitdesal.tabala.model.Attendance
import com.bitdesal.tabala.model.AttendanceSummary
import com.bitdesal.tabala.model.AttendanceUpsertRequest
import com.bitdesal.tabala.model.OrgRoleHolder
import com.bitdesal.tabala.model.enums.AttendanceStatus
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class AttendanceViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val now = Instant.parse("2026-06-15T12:00:00Z")

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `member RSVP updates state, trims comment, notifies parent, and hides staff roll-call`() = runTest(dispatcher) {
        val repo = FakeAttendanceRepository(
            members = listOf(
                AttendanceMember("member-1", "Anna Soler"),
                AttendanceMember("member-2", "Joan Pérez"),
            ),
        )
        val vm = AttendanceViewModel(
            repository = repo,
            permissions = setOf(Permission.EVENTS_READ),
            eventId = "ev-1",
            currentUserId = "member-1",
        )
        vm.reload()
        advanceUntilIdle()

        assertFalse(vm.state.value.canWrite)
        assertTrue(vm.state.value.rollCallRows.isEmpty())
        assertEquals(0, repo.activeMembersCalls)

        var refreshed = 0
        vm.onCommentChange("  Porte faixa  ")
        vm.submitMyRsvp(AttendanceStatus.YES) { refreshed++ }
        advanceUntilIdle()

        val state = vm.state.value
        assertEquals(AttendanceStatus.YES, state.myRecord?.status)
        assertEquals("Porte faixa", state.myRecord?.comment)
        assertTrue(state.savedFeedback)
        assertEquals(1, refreshed)

        // Member without attendance:write cannot invoke staff roll-call
        vm.setMemberAttendance("member-2", AttendanceStatus.ATTENDED) { refreshed++ }
        advanceUntilIdle()
        assertEquals(0, repo.staffUpserts.size)
        assertEquals(1, refreshed)
    }

    @Test
    fun `member RSVP blocks comments over 200 characters and surfaces server window errors`() = runTest(dispatcher) {
        val repo = FakeAttendanceRepository(
            onUpsertMine = { _, _ ->
                throw ApiClientException(
                    HttpStatusCode.UnprocessableEntity,
                    ApiErrorResponse(
                        ApiErrorDetail(
                            code = ErrorCodes.VALIDATION_FAILED,
                            message = "Closed",
                            fields = mapOf("attendanceOpen" to "closed"),
                        ),
                    ),
                )
            },
        )
        val vm = AttendanceViewModel(
            repository = repo,
            permissions = setOf(Permission.EVENTS_READ),
            eventId = "ev-1",
            currentUserId = "member-1",
        )

        vm.onCommentChange("a".repeat(201))
        assertTrue(vm.state.value.commentTooLong)
        vm.submitMyRsvp(AttendanceStatus.YES)
        advanceUntilIdle()
        assertEquals(AttendanceError.INVALID, vm.state.value.error)

        vm.onCommentChange("Short note")
        vm.submitMyRsvp(AttendanceStatus.MAYBE)
        advanceUntilIdle()
        assertEquals(AttendanceError.CLOSED, vm.state.value.error)
    }

    @Test
    fun `staff with attendance write sees merged roll-call roster and preserves comment on roll-call`() = runTest(dispatcher) {
        val existing = Attendance(
            id = "att-1",
            eventId = "ev-1",
            userId = "member-1",
            status = AttendanceStatus.YES,
            comment = "Late 10m",
            answeredAt = now,
            user = OrgRoleHolder(id = "member-1", name = "Anna", lastNames = "Soler", nickname = "Anneta"),
            createdAt = now,
            updatedAt = now,
        )
        val repo = FakeAttendanceRepository(
            initialRecords = listOf(existing),
            members = listOf(
                AttendanceMember("member-1", "Anna Soler", "Anneta"),
                AttendanceMember("member-2", "Joan Pérez", null),
            ),
        )
        val vm = AttendanceViewModel(
            repository = repo,
            permissions = setOf(Permission.EVENTS_READ, Permission.ATTENDANCE_WRITE, Permission.USERS_READ),
            eventId = "ev-1",
            currentUserId = "tech-1",
        )
        vm.reload()
        advanceUntilIdle()

        val initial = vm.state.value
        assertTrue(initial.canWrite)
        assertEquals(2, initial.rollCallRows.size)
        assertEquals("member-1", initial.rollCallRows[0].userId)
        assertEquals(AttendanceStatus.YES, initial.rollCallRows[0].status)
        assertEquals("member-2", initial.rollCallRows[1].userId)
        assertNull(initial.rollCallRows[1].status)
        assertEquals(AttendanceSummary(yes = 1), initial.derivedSummary)

        var refreshed = 0
        vm.setMemberAttendance("member-1", AttendanceStatus.ATTENDED) { refreshed++ }
        advanceUntilIdle()
        vm.setMemberAttendance("member-2", AttendanceStatus.ABSENT) { refreshed++ }
        advanceUntilIdle()

        assertEquals(2, refreshed)
        assertEquals("Late 10m", repo.staffUpserts[0].second.comment)
        assertNull(repo.staffUpserts[1].second.comment)
        assertEquals(AttendanceSummary(attended = 1, absent = 1), vm.state.value.derivedSummary)

        // Search filters by name or nickname
        vm.onSearchChange("anneta")
        assertEquals(listOf("member-1"), vm.state.value.rollCallRows.map { it.userId })
    }

    @Test
    fun `staff self RSVP resolves display name from directory or currentUserName instead of raw userId`() = runTest(dispatcher) {
        val repo = FakeAttendanceRepository(
            members = listOf(
                AttendanceMember("member-1", "Caye Jove", "Caye"),
            ),
        )
        val vm = AttendanceViewModel(
            repository = repo,
            permissions = setOf(Permission.EVENTS_READ, Permission.ATTENDANCE_WRITE, Permission.USERS_READ),
            eventId = "ev-1",
            currentUserId = "member-1",
            currentUserName = "Caye Jove",
        )
        vm.reload()
        advanceUntilIdle()

        // FakeAttendanceRepository.upsertMine returns user = null; rollCallRows must still display "Caye Jove"
        vm.submitMyRsvp(AttendanceStatus.YES)
        advanceUntilIdle()

        val row = vm.state.value.rollCallRows.single()
        assertEquals("member-1", row.userId)
        assertEquals("Caye Jove", row.displayName)
        assertEquals("Caye", row.nickname)
    }

    @Test
    fun `rsvpAvailability enforces attendanceOpen, timed cutoff, and Europe Madrid allDay cutoff`() {
        val eventTime = Instant.parse("2026-06-15T18:00:00Z")
        assertEquals(
            RsvpAvailability.CLOSED,
            rsvpAvailability(attendanceOpen = false, eventDate = eventTime, allDay = false, now = Instant.parse("2026-06-15T12:00:00Z")),
        )
        assertEquals(
            RsvpAvailability.OPEN,
            rsvpAvailability(attendanceOpen = true, eventDate = eventTime, allDay = false, now = Instant.parse("2026-06-15T17:59:59Z")),
        )
        assertEquals(
            RsvpAvailability.STARTED,
            rsvpAvailability(attendanceOpen = true, eventDate = eventTime, allDay = false, now = eventTime),
        )
        // 2026-06-14T22:00:00Z is 2026-06-15 00:00 Europe/Madrid (CEST)
        val allDayStart = Instant.parse("2026-06-14T22:00:00Z")
        assertEquals(
            RsvpAvailability.OPEN,
            rsvpAvailability(attendanceOpen = true, eventDate = allDayStart, allDay = true, now = Instant.parse("2026-06-15T21:59:59Z")),
        )
        assertEquals(
            RsvpAvailability.STARTED,
            rsvpAvailability(attendanceOpen = true, eventDate = allDayStart, allDay = true, now = Instant.parse("2026-06-15T22:00:00Z")),
        )
    }

    private inner class FakeAttendanceRepository(
        initialRecords: List<Attendance> = emptyList(),
        private val members: List<AttendanceMember> = emptyList(),
        private val onUpsertMine: (suspend (String, AttendanceUpsertRequest) -> Attendance)? = null,
    ) : AttendanceRepository {
        private val records = initialRecords.toMutableList()
        var activeMembersCalls = 0
        val staffUpserts = mutableListOf<Pair<String, AttendanceUpsertRequest>>()

        override suspend fun list(eventId: String): List<Attendance> = records.toList()

        override suspend fun upsertMine(eventId: String, request: AttendanceUpsertRequest): Attendance {
            onUpsertMine?.let { return it(eventId, request) }
            val saved = Attendance(
                id = "att-me",
                eventId = eventId,
                userId = "member-1",
                status = request.status,
                comment = request.comment,
                answeredAt = now,
                createdAt = now,
                updatedAt = now,
            )
            records.removeAll { it.userId == saved.userId }
            records += saved
            return saved
        }

        override suspend fun upsertForUser(
            eventId: String,
            userId: String,
            request: AttendanceUpsertRequest,
        ): Attendance {
            staffUpserts += userId to request
            val member = members.firstOrNull { it.id == userId }
            val saved = Attendance(
                id = "att-$userId",
                eventId = eventId,
                userId = userId,
                status = request.status,
                comment = request.comment,
                answeredAt = now,
                user = OrgRoleHolder(
                    id = userId,
                    name = member?.fullName ?: userId,
                    nickname = member?.nickname,
                ),
                createdAt = now,
                updatedAt = now,
            )
            records.removeAll { it.userId == userId }
            records += saved
            return saved
        }

        override suspend fun activeMembers(board: Boolean): List<AttendanceMember> {
            activeMembersCalls++
            return members
        }
    }
}
