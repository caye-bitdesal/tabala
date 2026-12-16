package com.bitdesal.tabala.api

import com.bitdesal.tabala.model.Attendance
import com.bitdesal.tabala.model.FileRef
import com.bitdesal.tabala.model.UserPositionSummary
import com.bitdesal.tabala.model.UserSelf
import com.bitdesal.tabala.model.enums.DocumentKind
import kotlinx.datetime.LocalDate
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlin.time.Instant

const val ME_EXPORT_FORMAT_VERSION = 1

@Serializable
data class DocumentSummary(
    val id: String,
    val title: String,
    val kind: DocumentKind,
    val date: LocalDate? = null,
    val file: FileRef,
    val notes: String? = null,
    val createdAt: Instant,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class MeExportResponse(
    val exportedAt: Instant,
    @EncodeDefault val formatVersion: Int = ME_EXPORT_FORMAT_VERSION,
    val user: UserSelf,
    @EncodeDefault val positions: List<UserPositionSummary> = emptyList(),
    @EncodeDefault val attendance: List<Attendance> = emptyList(),
    @EncodeDefault val documents: List<DocumentSummary> = emptyList(),
    @EncodeDefault val sessions: List<SessionSummary> = emptyList(),
)
