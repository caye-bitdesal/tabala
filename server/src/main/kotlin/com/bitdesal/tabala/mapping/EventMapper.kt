package com.bitdesal.tabala.mapping

import com.bitdesal.tabala.db.TabalaDatabase
import migrations.Events
import com.bitdesal.tabala.files.buildFileRef
import com.bitdesal.tabala.model.*
import com.bitdesal.tabala.model.enums.*
import kotlin.time.Instant

internal fun EventCategory.toDbValue(): String = name.lowercase()
internal fun EventType.toDbValue(): String = name.lowercase()
internal fun EventStatus.toDbValue(): String = name.lowercase()
internal fun DressCode.toDbValue(): String = name.lowercase()

private fun String.toEventCategory(): EventCategory =
    EventCategory.entries.first { it.name.lowercase() == lowercase() }
private fun String.toEventType(): EventType = EventType.entries.first { it.name.lowercase() == lowercase() }
private fun String.toEventStatus(): EventStatus = EventStatus.entries.first { it.name.lowercase() == lowercase() }
private fun String?.toDressCode(): DressCode? =
    this?.let { raw -> DressCode.entries.first { d -> d.name.lowercase() == raw.lowercase() } }

class EventMapper(private val publicBaseUrl: String) {
    fun loadContext(db: TabalaDatabase, id: String): EventRowContext {
        val row = db.eventsQueries.findById(id).executeAsOneOrNull() ?: throw EventNotFoundException()
        return buildContext(db, row)
    }

    fun buildContext(db: TabalaDatabase, row: Events): EventRowContext {
        val gallery = db.eventsQueries.galleryFileIds(row.id).executeAsList().mapNotNull { fileId ->
            db.authQueries.findStoredFileById(fileId).executeAsOneOrNull()?.let { buildFileRef(publicBaseUrl, it) }
        }
        val image = row.image_file_id?.let { fileId ->
            db.authQueries.findStoredFileById(fileId).executeAsOneOrNull()?.let { buildFileRef(publicBaseUrl, it) }
        }
        val figureIds = db.eventsQueries.figureIds(row.id).executeAsList()
        val groupIds = db.eventsQueries.groupIds(row.id).executeAsList()
        val counts = db.eventsQueries.attendanceCounts(row.id).executeAsOne()
        val summary = AttendanceSummary(
            yes = counts.yes_count?.toInt() ?: 0,
            no = counts.no_count?.toInt() ?: 0,
            maybe = counts.maybe_count?.toInt() ?: 0,
            attended = counts.attended_count?.toInt() ?: 0,
            absent = counts.absent_count?.toInt() ?: 0,
        ).takeIf { it.yes + it.no + it.maybe + it.attended + it.absent > 0 }
        val contractId = db.eventsQueries.contractIdForEvent(row.id).executeAsOneOrNull()
        val documentIds = db.eventsQueries.documentIdsForEvent(row.id).executeAsList().takeIf { it.isNotEmpty() }
        return EventRowContext(row, image, gallery, figureIds, groupIds, summary, contractId, documentIds)
    }

    fun public(ctx: EventRowContext): EventPublic = with(ctx) {
        EventPublic(
            id = row.id,
            name = row.name,
            date = Instant.parse(row.date),
            endDate = row.end_date?.let(Instant::parse),
            allDay = row.all_day != 0L,
            type = row.type.toEventType(),
            category = row.category.toEventCategory(),
            status = row.status.toEventStatus(),
            description = row.description,
            image = image,
            gallery = gallery,
            link = row.link,
            location = geo(row),
            locationName = row.location_name,
            address = row.address,
            figureIds = figureIds,
            groupIds = groupIds,
        )
    }

    fun member(ctx: EventRowContext): EventMember = with(ctx) {
        EventMember(
            id = row.id,
            name = row.name,
            date = Instant.parse(row.date),
            endDate = row.end_date?.let(Instant::parse),
            allDay = row.all_day != 0L,
            type = row.type.toEventType(),
            category = row.category.toEventCategory(),
            status = row.status.toEventStatus(),
            description = row.description,
            image = image,
            gallery = gallery,
            link = row.link,
            location = geo(row),
            locationName = row.location_name,
            address = row.address,
            figureIds = figureIds,
            groupIds = groupIds,
            meetingTime = row.meeting_time?.let(Instant::parse),
            meetingPoint = row.meeting_point,
            dressCode = row.dress_code.toDressCode(),
            ownerId = row.owner_id,
            attendanceOpen = row.attendance_open != 0L,
            attendanceSummary = summary,
            version = row.version.toInt(),
            createdAt = Instant.parse(row.created_at),
            updatedAt = Instant.parse(row.updated_at),
        )
    }

    fun staff(ctx: EventRowContext): Event = board(ctx).copy(contractId = null, documentIds = null)

    fun board(ctx: EventRowContext): Event = with(ctx) {
        Event(
            id = row.id,
            name = row.name,
            date = Instant.parse(row.date),
            endDate = row.end_date?.let(Instant::parse),
            allDay = row.all_day != 0L,
            type = row.type.toEventType(),
            category = row.category.toEventCategory(),
            status = row.status.toEventStatus(),
            published = row.published != 0L,
            description = row.description,
            image = image,
            gallery = gallery,
            link = row.link,
            location = geo(row),
            locationName = row.location_name,
            address = row.address,
            figureIds = figureIds,
            groupIds = groupIds,
            meetingTime = row.meeting_time?.let(Instant::parse),
            meetingPoint = row.meeting_point,
            dressCode = row.dress_code.toDressCode(),
            ownerId = row.owner_id,
            attendanceOpen = row.attendance_open != 0L,
            notes = row.notes,
            contractId = contractId,
            documentIds = documentIds,
            attendanceSummary = summary,
            version = row.version.toInt(),
            createdAt = Instant.parse(row.created_at),
            updatedAt = Instant.parse(row.updated_at),
        )
    }

    private fun geo(row: Events): GeoPoint? =
        if (row.location_latitude != null && row.location_longitude != null) {
            GeoPoint(row.location_latitude, row.location_longitude)
        } else {
            null
        }
}

data class EventRowContext(
    val row: Events,
    val image: FileRef?,
    val gallery: List<FileRef>,
    val figureIds: List<String>,
    val groupIds: List<String>,
    val summary: AttendanceSummary?,
    val contractId: String?,
    val documentIds: List<String>?,
)

class EventNotFoundException : Exception()