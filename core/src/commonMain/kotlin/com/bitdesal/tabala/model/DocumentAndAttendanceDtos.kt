package com.bitdesal.tabala.model

import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.model.enums.AttendanceStatus
import com.bitdesal.tabala.model.enums.DocumentKind
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
data class Document(
    val id: String,
    val title: String,
    val kind: DocumentKind,
    val date: LocalDate? = null,
    val file: FileRef,
    val eventId: String? = null,
    val userId: String? = null,
    val notes: String? = null,
    val version: Int,
    val createdAt: Instant,
    val updatedAt: Instant,
)

@Serializable
data class DocumentCreate(
    val title: String,
    val kind: DocumentKind,
    val date: LocalDate? = null,
    val eventId: String? = null,
    val userId: String? = null,
    val notes: String? = null,
)

@Serializable
data class DocumentPatch(
    val version: Int,
    val title: PatchField<String> = PatchField.Absent,
    val kind: PatchField<DocumentKind> = PatchField.Absent,
    val date: PatchField<LocalDate> = PatchField.Absent,
    val eventId: PatchField<String> = PatchField.Absent,
    val userId: PatchField<String> = PatchField.Absent,
    val notes: PatchField<String> = PatchField.Absent,
)

@Serializable
data class Attendance(
    val id: String,
    val eventId: String,
    val userId: String,
    val status: AttendanceStatus,
    val comment: String? = null,
    val answeredAt: Instant? = null,
    val user: OrgRoleHolder? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
)

@Serializable
data class AttendanceUpsertRequest(
    val status: AttendanceStatus,
    val comment: String? = null,
)
