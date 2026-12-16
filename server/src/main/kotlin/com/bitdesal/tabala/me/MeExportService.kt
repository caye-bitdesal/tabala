package com.bitdesal.tabala.me

import com.bitdesal.tabala.api.AuthClientType
import com.bitdesal.tabala.api.DocumentSummary
import com.bitdesal.tabala.api.ME_EXPORT_FORMAT_VERSION
import com.bitdesal.tabala.api.MeExportResponse
import com.bitdesal.tabala.api.SessionSummary
import com.bitdesal.tabala.auth.SessionService
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.files.buildFileRef
import com.bitdesal.tabala.mapping.UserSelfMapper
import com.bitdesal.tabala.model.Attendance
import com.bitdesal.tabala.model.UserPositionSummary
import com.bitdesal.tabala.model.enums.AttendanceStatus
import com.bitdesal.tabala.model.enums.DocumentKind
import kotlinx.datetime.LocalDate
import migrations.Stored_files
import java.time.Clock
import kotlin.time.Instant

class MeExportService(
    private val databaseAccess: DatabaseAccess,
    private val userSelfMapper: UserSelfMapper,
    private val clock: Clock = Clock.systemUTC(),
    private val publicBaseUrl: String = "",
) {
    suspend fun exportForUser(
        userId: String,
        currentSessionId: String? = null,
    ): MeExportResponse {
        val nowJava = clock.instant()
        val nowIso = SessionService.formatUtcTimestamp(nowJava)
        val exportedAt = Instant.fromEpochSeconds(nowJava.epochSecond, nowJava.nano)

        return databaseAccess.read { driver ->
            val db = TabalaDatabase(driver)
            val user = userSelfMapper.readUserSelf(db, userId)
            val queries = db.meExportQueries

            val positions = queries.findPositionsForExport(userId).executeAsList().map { row ->
                UserPositionSummary(
                    positionId = row.position_id,
                    figureId = row.figure_id,
                    positionTypeId = row.position_type_id,
                )
            }

            val attendance = queries.findAttendanceForExport(userId).executeAsList().map { row ->
                Attendance(
                    id = row.id,
                    eventId = row.event_id,
                    userId = row.user_id,
                    status = attendanceStatusFromDb(row.status),
                    comment = row.comment,
                    answeredAt = row.answered_at?.let(Instant::parse),
                    createdAt = Instant.parse(row.created_at),
                    updatedAt = Instant.parse(row.updated_at),
                )
            }

            val documents = queries.findDocumentsForExport(userId).executeAsList().map { row ->
                val storedFile = Stored_files(
                    id = row.file_id,
                    owner_type = row.file_owner_type,
                    owner_id = row.file_owner_id,
                    field_ = row.file_field,
                    original_name = row.file_original_name,
                    storage_key = row.file_storage_key,
                    thumb_storage_key = row.file_thumb_storage_key,
                    content_type = row.file_content_type,
                    size = row.file_size,
                    protected_ = row.file_protected,
                    created_at = row.file_created_at,
                )
                DocumentSummary(
                    id = row.id,
                    title = row.title,
                    kind = documentKindFromDb(row.kind),
                    date = row.date?.let(LocalDate::parse),
                    file = buildFileRef(publicBaseUrl, storedFile),
                    notes = row.notes,
                    createdAt = Instant.parse(row.created_at),
                )
            }

            val sessions = queries.listActiveSessionsForExport(
                userId = userId,
                now = nowIso,
            ).executeAsList().map { row ->
                SessionSummary(
                    id = row.id,
                    clientType = authClientTypeFromDb(row.client_type),
                    userAgent = row.user_agent,
                    createdAt = Instant.parse(row.created_at),
                    lastUsedAt = Instant.parse(row.last_used_at),
                    expiresAt = Instant.parse(row.expires_at),
                    current = row.id == currentSessionId,
                )
            }

            MeExportResponse(
                exportedAt = exportedAt,
                formatVersion = ME_EXPORT_FORMAT_VERSION,
                user = user,
                positions = positions,
                attendance = attendance,
                documents = documents,
                sessions = sessions,
            )
        }
    }
}

private fun attendanceStatusFromDb(value: String): AttendanceStatus = when (value) {
    "yes" -> AttendanceStatus.YES
    "no" -> AttendanceStatus.NO
    "maybe" -> AttendanceStatus.MAYBE
    "attended" -> AttendanceStatus.ATTENDED
    "absent" -> AttendanceStatus.ABSENT
    else -> error("Unknown AttendanceStatus: $value")
}

private fun documentKindFromDb(value: String): DocumentKind = when (value) {
    "minutes" -> DocumentKind.MINUTES
    "invoice" -> DocumentKind.INVOICE
    "contract" -> DocumentKind.CONTRACT
    "grant" -> DocumentKind.GRANT
    "statutes" -> DocumentKind.STATUTES
    "insurance" -> DocumentKind.INSURANCE
    "consent" -> DocumentKind.CONSENT
    "other" -> DocumentKind.OTHER
    else -> error("Unknown DocumentKind: $value")
}

private fun authClientTypeFromDb(value: String): AuthClientType = when (value) {
    "web" -> AuthClientType.WEB
    "native" -> AuthClientType.NATIVE
    else -> error("Unknown AuthClientType: $value")
}
