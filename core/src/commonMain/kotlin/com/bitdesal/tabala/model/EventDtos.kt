package com.bitdesal.tabala.model

import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.model.enums.DressCode
import com.bitdesal.tabala.model.enums.EventCategory
import com.bitdesal.tabala.model.enums.EventStatus
import com.bitdesal.tabala.model.enums.EventType
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
data class Event(
    val id: String,
    val name: String,
    val date: Instant,
    val endDate: Instant? = null,
    val allDay: Boolean = false,
    val type: EventType,
    val category: EventCategory,
    val status: EventStatus = EventStatus.PLANNED,
    val published: Boolean = false,
    val description: String? = null,
    val image: FileRef? = null,
    val gallery: List<FileRef> = emptyList(),
    val link: String? = null,
    val location: GeoPoint? = null,
    val locationName: String? = null,
    val address: String? = null,
    val figureIds: List<String> = emptyList(),
    val groupIds: List<String> = emptyList(),
    val meetingTime: Instant? = null,
    val meetingPoint: String? = null,
    val dressCode: DressCode? = null,
    val ownerId: String? = null,
    val attendanceOpen: Boolean = false,
    val notes: String? = null,
    val contractId: String? = null,
    val documentIds: List<String>? = null,
    val attendanceSummary: AttendanceSummary? = null,
    val version: Int,
    val createdAt: Instant,
    val updatedAt: Instant,
)

/** Private API view for members: public + operational fields without staff/board columns. */
@Serializable
data class EventMember(
    val id: String,
    val name: String,
    val date: Instant,
    val endDate: Instant? = null,
    val allDay: Boolean = false,
    val type: EventType,
    val category: EventCategory,
    val status: EventStatus = EventStatus.PLANNED,
    val description: String? = null,
    val image: FileRef? = null,
    val gallery: List<FileRef> = emptyList(),
    val link: String? = null,
    val location: GeoPoint? = null,
    val locationName: String? = null,
    val address: String? = null,
    val figureIds: List<String> = emptyList(),
    val groupIds: List<String> = emptyList(),
    val meetingTime: Instant? = null,
    val meetingPoint: String? = null,
    val dressCode: DressCode? = null,
    val ownerId: String? = null,
    val attendanceOpen: Boolean = false,
    val attendanceSummary: AttendanceSummary? = null,
    val version: Int,
    val createdAt: Instant,
    val updatedAt: Instant,
)

@Serializable
data class EventPublic(
    val id: String,
    val name: String,
    val date: Instant,
    val endDate: Instant? = null,
    val allDay: Boolean = false,
    val type: EventType,
    val category: EventCategory,
    val status: EventStatus,
    val description: String? = null,
    val image: FileRef? = null,
    val gallery: List<FileRef> = emptyList(),
    val link: String? = null,
    val location: GeoPoint? = null,
    val locationName: String? = null,
    val address: String? = null,
    val figureIds: List<String> = emptyList(),
    val groupIds: List<String> = emptyList(),
)

@Serializable
data class EventCreate(
    val name: String,
    val date: Instant,
    val endDate: Instant? = null,
    val allDay: Boolean = false,
    val type: EventType? = null,
    val category: EventCategory,
    val status: EventStatus = EventStatus.PLANNED,
    val published: Boolean = false,
    val description: String? = null,
    val link: String? = null,
    val location: GeoPoint? = null,
    val locationName: String? = null,
    val address: String? = null,
    val figureIds: List<String> = emptyList(),
    val groupIds: List<String> = emptyList(),
    val meetingTime: Instant? = null,
    val meetingPoint: String? = null,
    val dressCode: DressCode? = null,
    val ownerId: String? = null,
    val attendanceOpen: Boolean = false,
    val notes: String? = null,
)

@Serializable
data class EventPatch(
    val version: Int,
    val name: PatchField<String> = PatchField.Absent,
    val date: PatchField<Instant> = PatchField.Absent,
    val endDate: PatchField<Instant> = PatchField.Absent,
    val allDay: PatchField<Boolean> = PatchField.Absent,
    val type: PatchField<EventType> = PatchField.Absent,
    val category: PatchField<EventCategory> = PatchField.Absent,
    val status: PatchField<EventStatus> = PatchField.Absent,
    val published: PatchField<Boolean> = PatchField.Absent,
    val description: PatchField<String> = PatchField.Absent,
    val link: PatchField<String> = PatchField.Absent,
    val location: PatchField<GeoPoint> = PatchField.Absent,
    val locationName: PatchField<String> = PatchField.Absent,
    val address: PatchField<String> = PatchField.Absent,
    val figureIds: PatchField<List<String>> = PatchField.Absent,
    val groupIds: PatchField<List<String>> = PatchField.Absent,
    val meetingTime: PatchField<Instant> = PatchField.Absent,
    val meetingPoint: PatchField<String> = PatchField.Absent,
    val dressCode: PatchField<DressCode> = PatchField.Absent,
    val ownerId: PatchField<String> = PatchField.Absent,
    val attendanceOpen: PatchField<Boolean> = PatchField.Absent,
    val notes: PatchField<String> = PatchField.Absent,
)
