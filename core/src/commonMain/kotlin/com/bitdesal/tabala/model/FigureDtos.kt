package com.bitdesal.tabala.model

import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.model.enums.FigureStatus
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
data class PositionType(
    val id: String,
    val name: String,
    val version: Int,
    val createdAt: Instant,
    val updatedAt: Instant,
)

@Serializable
data class PositionTypePublic(
    val id: String,
    val name: String,
)

@Serializable
data class PositionTypeCreate(
    val name: String,
)

@Serializable
data class PositionTypePatch(
    val version: Int,
    val name: PatchField<String> = PatchField.Absent,
)

@Serializable
data class Position(
    val id: String,
    val figureId: String,
    val positionTypeId: String,
    val userId: String? = null,
    val x: Int,
    val y: Int,
    val z: Int,
    val createdAt: Instant? = null,
    val updatedAt: Instant? = null,
)

@Serializable
data class PositionPublic(
    val id: String,
    val figureId: String,
    val positionTypeId: String,
    val userId: String? = null,
    val x: Int,
    val y: Int,
    val z: Int,
)

@Serializable
data class PositionInput(
    val id: String? = null,
    val positionTypeId: String,
    val userId: String? = null,
    val x: Int,
    val y: Int,
    val z: Int,
)

@Serializable
data class PutFigurePositionsRequest(
    val version: Int,
    val positions: List<PositionInput>,
)

@Serializable
data class Figure(
    val id: String,
    val name: String,
    val description: String? = null,
    val levels: Int? = null,
    val peopleRequired: Int? = null,
    val difficulty: Int? = null,
    val status: FigureStatus? = null,
    val firstPerformedAt: LocalDate? = null,
    val image: FileRef? = null,
    val videoUrl: String? = null,
    val positions: List<Position> = emptyList(),
    val version: Int,
    val createdAt: Instant,
    val updatedAt: Instant,
)

@Serializable
data class FigurePublic(
    val id: String,
    val name: String,
    val description: String? = null,
    val levels: Int? = null,
    val peopleRequired: Int? = null,
    val difficulty: Int? = null,
    val status: FigureStatus? = null,
    val firstPerformedAt: LocalDate? = null,
    val image: FileRef? = null,
    val positions: List<PositionPublic> = emptyList(),
)

@Serializable
data class FigureCreate(
    val name: String,
    val description: String? = null,
    val levels: Int? = null,
    val peopleRequired: Int? = null,
    val difficulty: Int? = null,
    val status: FigureStatus? = null,
    val firstPerformedAt: LocalDate? = null,
    val videoUrl: String? = null,
)

@Serializable
data class FigurePatch(
    val version: Int,
    val name: PatchField<String> = PatchField.Absent,
    val description: PatchField<String> = PatchField.Absent,
    val levels: PatchField<Int> = PatchField.Absent,
    val peopleRequired: PatchField<Int> = PatchField.Absent,
    val difficulty: PatchField<Int> = PatchField.Absent,
    val status: PatchField<FigureStatus> = PatchField.Absent,
    val firstPerformedAt: PatchField<LocalDate> = PatchField.Absent,
    val videoUrl: PatchField<String> = PatchField.Absent,
)
