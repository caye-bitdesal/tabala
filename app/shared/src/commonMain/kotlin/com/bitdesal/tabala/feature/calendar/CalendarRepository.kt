package com.bitdesal.tabala.feature.calendar

import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.api.client.*
import com.bitdesal.tabala.model.AttendanceSummary
import com.bitdesal.tabala.model.Event
import com.bitdesal.tabala.model.EventCreate
import com.bitdesal.tabala.model.EventMember
import com.bitdesal.tabala.model.EventPatch
import com.bitdesal.tabala.model.FileRef
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.*

interface CalendarRepository {
    val staffView: Boolean
    suspend fun list(from: LocalDate, to: LocalDate, filters: CalendarFilters): List<CalendarEvent>
    suspend fun get(id: String): CalendarEventDetail
    suspend fun save(original: Event?, input: EventCreate): Event
    suspend fun delete(id: String)
    suspend fun uploadImage(id: String, file: CalendarImage)
    suspend fun deleteImage(id: String)
    suspend fun uploadGallery(id: String, files: List<CalendarImage>): List<FileRef>
    suspend fun deleteGalleryImage(eventId: String, fileId: String)
    suspend fun export(from: LocalDate, to: LocalDate, format: String): ByteArray
}

data class CalendarImage(val bytes: ByteArray, val name: String, val type: String)

sealed class CalendarEventDetail {
    abstract val event: CalendarEvent
    abstract val source: EventDetailSource
    abstract val attendanceOpen: Boolean
    abstract val attendanceSummary: AttendanceSummary?

    data class Staff(
        val full: Event,
        override val event: CalendarEvent,
    ) : CalendarEventDetail() {
        override val source: EventDetailSource = EventDetailSource.STAFF
        override val attendanceOpen: Boolean get() = full.attendanceOpen
        override val attendanceSummary: AttendanceSummary? get() = full.attendanceSummary
    }

    data class Member(
        val full: EventMember,
        override val event: CalendarEvent,
    ) : CalendarEventDetail() {
        override val source: EventDetailSource = EventDetailSource.MEMBER
        override val attendanceOpen: Boolean get() = full.attendanceOpen
        override val attendanceSummary: AttendanceSummary? get() = full.attendanceSummary
    }
}

enum class EventDetailSource { STAFF, MEMBER }

internal fun EventMember.row() = CalendarEvent(
    id, name, date, endDate, allDay, type, category, status,
    locationName = locationName, address = address, version = version,
)

internal fun Event.row() = CalendarEvent(
    id, name, date, endDate, allDay, type, category, status, published,
    locationName, address, contractId, version,
)

private val formJson = Json(TabalaJson) { encodeDefaults = true; explicitNulls = true }

internal fun Event.editable(): EventCreate = formJson.decodeFromJsonElement(formJson.encodeToJsonElement(this))

internal fun eventPatch(old: Event, input: EventCreate): EventPatch {
    val before = formJson.encodeToJsonElement(old.editable()).jsonObject
    val after = formJson.encodeToJsonElement(input).jsonObject
    val patchJson = buildJsonObject {
        put("version", JsonPrimitive(old.version))
        after.forEach { (name, value) -> if (before[name] != value) put(name, value) }
    }
    return formJson.decodeFromJsonElement(patchJson)
}

class DefaultCalendarRepository(
    private val api: MuixerangaApi,
    override val staffView: Boolean,
) : CalendarRepository {

    private fun queryRange(from: LocalDate, to: LocalDate, filters: CalendarFilters) = EventsQuery(
        from = from,
        to = to,
        categories = filters.category?.let { listOf(it) }.orEmpty(),
        status = filters.status,
    )

    override suspend fun list(from: LocalDate, to: LocalDate, filters: CalendarFilters): List<CalendarEvent> {
        val query = queryRange(from, to, filters)
        val rows = if (staffView) {
            api.listEventsStaff(query).map { it.row() }
        } else {
            api.listEventsMember(query).map { it.row() }
        }
        return rows.filter(filters::matches)
    }

    override suspend fun get(id: String): CalendarEventDetail = if (staffView) {
        val full = api.getEventStaff(id)
        CalendarEventDetail.Staff(full, full.row())
    } else {
        val full = api.getEventMember(id)
        CalendarEventDetail.Member(full, full.row())
    }

    override suspend fun save(original: Event?, input: EventCreate): Event =
        if (original == null) api.createEvent(input) else api.patchEvent(original.id, eventPatch(original, input))

    override suspend fun delete(id: String) = api.deleteEvent(id)

    override suspend fun uploadImage(id: String, file: CalendarImage) {
        api.uploadEventImage(id, file.bytes, file.name, file.type)
    }

    override suspend fun deleteImage(id: String) = api.deleteEventImage(id)

    override suspend fun uploadGallery(id: String, files: List<CalendarImage>): List<FileRef> =
        api.uploadEventGallery(id, files.map { EventUploadFile(it.bytes, it.name, it.type) })

    override suspend fun deleteGalleryImage(eventId: String, fileId: String) =
        api.deleteEventGalleryImage(eventId, fileId)

    override suspend fun export(from: LocalDate, to: LocalDate, format: String): ByteArray =
        api.exportEvents(queryRange(from, to, CalendarFilters()), format)
}