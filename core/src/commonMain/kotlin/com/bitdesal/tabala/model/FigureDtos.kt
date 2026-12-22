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
data class TemplateSlot(
    val id: String,
    val templateId: String,
    val positionTypeId: String,
    val x: Int,
    val y: Int,
    val z: Int,
)

@Serializable
data class TemplateSlotInput(
    val id: String? = null,
    val positionTypeId: String,
    val x: Int,
    val y: Int,
    val z: Int,
)

@Serializable
data class PutTemplateSlotsRequest(
    val version: Int,
    val slots: List<TemplateSlotInput>,
)

@Serializable
data class FigureTemplate(
    val id: String,
    val name: String,
    val description: String? = null,
    val levels: Int? = null,
    val peopleRequired: Int? = null,
    val difficulty: Int? = null,
    val image: FileRef? = null,
    val slots: List<TemplateSlot> = emptyList(),
    val version: Int,
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    val slotCount get() = slots.size
}

@Serializable
data class FigureTemplatePublic(
    val id: String,
    val name: String,
    val levels: Int? = null,
    val peopleRequired: Int? = null,
    val difficulty: Int? = null,
    val slots: List<TemplateSlot>,
)

@Serializable
data class FigureTemplateCreate(
    val name: String,
    val description: String? = null,
    val levels: Int? = null,
    val peopleRequired: Int? = null,
    val difficulty: Int? = null,
)

@Serializable
data class FigureTemplatePatch(
    val version: Int,
    val name: PatchField<String> = PatchField.Absent,
    val description: PatchField<String> = PatchField.Absent,
    val levels: PatchField<Int> = PatchField.Absent,
    val peopleRequired: PatchField<Int> = PatchField.Absent,
    val difficulty: PatchField<Int> = PatchField.Absent,
)

@Serializable
data class LineupPosition(
    val id: String,
    val lineupId: String,
    val templateSlotId: String? = null,
    val positionTypeId: String,
    val userId: String? = null,
    val x: Int,
    val y: Int,
    val z: Int,
    val assigned: Boolean,
)

@Serializable
data class Lineup(
    val id: String,
    val eventId: String,
    val figureId: String,
    val templateId: String,
    val name: String? = null,
    val figureName: String,
    val positions: List<LineupPosition>,
    val version: Int,
    val createdAt: Instant,
    val updatedAt: Instant,
)

@Serializable
data class LineupCreate(
    val figureId: String,
    val templateId: String? = null,
    val name: String? = null,
)

@Serializable
data class LineupAssignment(val slotId: String, val userId: String? = null)

@Serializable
data class PutLineupAssignmentsRequest(
    val version: Int,
    val assignments: List<LineupAssignment>,
)

@Serializable
data class Figure(
    val id: String,
    val name: String,
    val description: String? = null,
    val defaultTemplateId: String? = null,
    val defaultTemplate: FigureTemplate? = null,
    val status: FigureStatus? = null,
    val firstPerformedAt: LocalDate? = null,
    val image: FileRef? = null,
    val videoUrl: String? = null,
    val version: Int,
    val createdAt: Instant,
    val updatedAt: Instant,
)

@Serializable
data class FigurePublic(
    val id: String,
    val name: String,
    val description: String? = null,
    val defaultTemplate: FigureTemplatePublic? = null,
    val status: FigureStatus? = null,
    val firstPerformedAt: LocalDate? = null,
    val image: FileRef? = null,
)

@Serializable
data class FigureCreate(
    val name: String,
    val description: String? = null,
    val defaultTemplateId: String? = null,
    val status: FigureStatus? = null,
    val firstPerformedAt: LocalDate? = null,
    val videoUrl: String? = null,
)

@Serializable
data class FigurePatch(
    val version: Int,
    val name: PatchField<String> = PatchField.Absent,
    val description: PatchField<String> = PatchField.Absent,
    val defaultTemplateId: PatchField<String> = PatchField.Absent,
    val status: PatchField<FigureStatus> = PatchField.Absent,
    val firstPerformedAt: PatchField<LocalDate> = PatchField.Absent,
    val videoUrl: PatchField<String> = PatchField.Absent,
)
