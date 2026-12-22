package com.bitdesal.tabala.attendance

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.db.FindByEventAndUser
import com.bitdesal.tabala.db.FindEventWindow
import com.bitdesal.tabala.db.ListByEvent
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.files.buildFileRef
import com.bitdesal.tabala.model.Attendance
import com.bitdesal.tabala.model.AttendanceUpsertRequest
import com.bitdesal.tabala.model.OrgRoleHolder
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.model.enums.AttendanceStatus
import com.bitdesal.tabala.users.invalid
import com.bitdesal.tabala.users.missing
import com.bitdesal.tabala.users.mutate
import com.bitdesal.tabala.validation.FieldValidators
import com.bitdesal.tabala.validation.OrgAndRepertoireValidator
import io.ktor.http.HttpStatusCode
import java.time.Clock
import java.time.Instant as JavaInstant
import java.time.ZoneId
import java.util.UUID
import kotlin.time.Instant

private val MADRID = ZoneId.of("Europe/Madrid")
private val SELF_ALLOWED_STATUSES = setOf(
    AttendanceStatus.YES,
    AttendanceStatus.NO,
    AttendanceStatus.MAYBE,
)
private val STAFF_ROLES = setOf(
    AccountRole.TECHNICAL,
    AccountRole.BOARD,
    AccountRole.ADMIN,
)

private fun AttendanceStatus.toDbValue(): String = name.lowercase()

private fun String.toAttendanceStatus(): AttendanceStatus =
    AttendanceStatus.entries.first { it.name.lowercase() == lowercase() }

class AttendanceService(
    private val access: DatabaseAccess,
    private val publicBaseUrl: String,
    private val clock: Clock = Clock.systemUTC(),
) {
    suspend fun listForEvent(
        eventId: String,
        callerUserId: String,
        callerRole: AccountRole,
    ): List<Attendance> = access.read { driver ->
        val db = TabalaDatabase(driver)
        db.attendanceQueries.findEventWindow(eventId).executeAsOneOrNull() ?: missing()
        if (callerRole in STAFF_ROLES) {
            db.attendanceQueries.listByEvent(eventId).executeAsList().map { row ->
                row.toAttendance(db)
            }
        } else {
            val own = db.attendanceQueries.findByEventAndUser(eventId, callerUserId).executeAsOneOrNull()
            if (own != null) listOf(own.toAttendance(db, includeUser = false)) else emptyList()
        }
    }

    suspend fun upsertSelf(
        eventId: String,
        callerUserId: String,
        input: AttendanceUpsertRequest,
    ): Attendance {
        validateRequest(input, selfOnly = true)
        val comment = FieldValidators.trimToNull(input.comment)
        return access.mutate {
            val event = attendanceQueries.findEventWindow(eventId).executeAsOneOrNull() ?: missing()
            requireSelfWindowOpen(event)
            requireAssignableUser(callerUserId)
            val now = clock.instant().toString()
            attendanceQueries.upsertSelf(
                id = UUID.randomUUID().toString(),
                eventId = eventId,
                userId = callerUserId,
                status = input.status.toDbValue(),
                comment = comment,
                answeredAt = now,
                createdAt = now,
                updatedAt = now,
            )
            val saved = attendanceQueries.findByEventAndUser(eventId, callerUserId).executeAsOneOrNull() ?: missing()
            saved.toAttendance(this, includeUser = false)
        }
    }

    suspend fun upsertStaff(
        eventId: String,
        targetUserId: String,
        input: AttendanceUpsertRequest,
    ): Attendance {
        validateRequest(input, selfOnly = false)
        val comment = FieldValidators.trimToNull(input.comment)
        return access.mutate {
            attendanceQueries.findEventWindow(eventId).executeAsOneOrNull() ?: missing()
            requireAssignableUser(targetUserId)
            val now = clock.instant().toString()
            attendanceQueries.upsertStaff(
                id = UUID.randomUUID().toString(),
                eventId = eventId,
                userId = targetUserId,
                status = input.status.toDbValue(),
                comment = comment,
                answeredAt = now,
                createdAt = now,
                updatedAt = now,
            )
            val saved = attendanceQueries.findByEventAndUser(eventId, targetUserId).executeAsOneOrNull() ?: missing()
            saved.toAttendance(this, includeUser = true)
        }
    }

    internal fun rsvpCutoff(eventDateIso: String, allDay: Boolean): JavaInstant {
        val start = JavaInstant.parse(eventDateIso)
        return if (allDay) {
            start.atZone(MADRID).toLocalDate().plusDays(1).atStartOfDay(MADRID).toInstant()
        } else {
            start
        }
    }

    private fun validateRequest(input: AttendanceUpsertRequest, selfOnly: Boolean) {
        val errors = OrgAndRepertoireValidator.validateAttendance(input).errors.toMutableMap()
        if (selfOnly && input.status !in SELF_ALLOWED_STATUSES) {
            errors["status"] = "invalid_self_status"
        }
        if (errors.isNotEmpty()) {
            invalid(errors)
        }
    }

    private fun requireSelfWindowOpen(event: FindEventWindow) {
        if (event.attendance_open == 0L) {
            throw AppException(
                httpStatus = HttpStatusCode.UnprocessableEntity,
                errorCode = ErrorCodes.VALIDATION_FAILED,
                message = "Attendance confirmation is closed for this event.",
                fields = mapOf("attendanceOpen" to "closed"),
            )
        }
        val cutoff = rsvpCutoff(event.date, event.all_day != 0L)
        if (!clock.instant().isBefore(cutoff)) {
            throw AppException(
                httpStatus = HttpStatusCode.UnprocessableEntity,
                errorCode = ErrorCodes.VALIDATION_FAILED,
                message = "Attendance confirmation window has closed.",
                fields = mapOf("date" to "event_started"),
            )
        }
    }

    private fun TabalaDatabase.requireAssignableUser(userId: String) {
        val status = attendanceQueries.findUserStatus(userId).executeAsOneOrNull() ?: missing()
        if (status == "deleted") {
            invalid(mapOf("userId" to "deleted"))
        }
    }

    private fun FindByEventAndUser.toAttendance(db: TabalaDatabase, includeUser: Boolean): Attendance = Attendance(
        id = id,
        eventId = event_id,
        userId = user_id,
        status = status.toAttendanceStatus(),
        comment = comment,
        answeredAt = answered_at?.let(Instant::parse),
        user = if (includeUser) buildHolder(db, user_id, user_name, user_last_names, user_nickname, user_avatar_file_id) else null,
        createdAt = Instant.parse(created_at),
        updatedAt = Instant.parse(updated_at),
    )

    private fun ListByEvent.toAttendance(db: TabalaDatabase): Attendance = Attendance(
        id = id,
        eventId = event_id,
        userId = user_id,
        status = status.toAttendanceStatus(),
        comment = comment,
        answeredAt = answered_at?.let(Instant::parse),
        user = buildHolder(db, user_id, user_name, user_last_names, user_nickname, user_avatar_file_id),
        createdAt = Instant.parse(created_at),
        updatedAt = Instant.parse(updated_at),
    )

    private fun buildHolder(
        db: TabalaDatabase,
        userId: String,
        name: String,
        lastNames: String?,
        nickname: String?,
        avatarFileId: String?,
    ): OrgRoleHolder {
        val avatar = avatarFileId?.let { fileId ->
            db.authQueries.findStoredFileById(fileId).executeAsOneOrNull()?.let { buildFileRef(publicBaseUrl, it) }
        }
        return OrgRoleHolder(
            id = userId,
            name = name,
            lastNames = lastNames,
            nickname = nickname,
            avatar = avatar,
        )
    }
}
