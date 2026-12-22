package com.bitdesal.tabala.validation

import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.model.AreaCreate
import com.bitdesal.tabala.model.AreaPatch
import com.bitdesal.tabala.model.AttendanceUpsertRequest
import com.bitdesal.tabala.model.DocumentCreate
import com.bitdesal.tabala.model.DocumentPatch
import com.bitdesal.tabala.model.FigureCreate
import com.bitdesal.tabala.model.FigurePatch
import com.bitdesal.tabala.model.FigureTemplateCreate
import com.bitdesal.tabala.model.FigureTemplatePatch
import com.bitdesal.tabala.model.GroupCreate
import com.bitdesal.tabala.model.GroupPatch
import com.bitdesal.tabala.model.LineupCreate
import com.bitdesal.tabala.model.OrgRoleCreate
import com.bitdesal.tabala.model.OrgRolePatch
import com.bitdesal.tabala.model.PositionTypeCreate
import com.bitdesal.tabala.model.PositionTypePatch
import com.bitdesal.tabala.model.PutLineupAssignmentsRequest
import com.bitdesal.tabala.model.PutTemplateSlotsRequest
import com.bitdesal.tabala.model.TemplateSlotInput

object FigureValidator {
    fun validateCreate(input: FigureCreate): ValidationResult {
        val errors = mutableMapOf<String, String>()
        FieldValidators.validateRequiredText(errors, "name", input.name)
        return ValidationResult(errors)
    }

    fun validatePatch(input: FigurePatch): ValidationResult {
        val errors = mutableMapOf<String, String>()
        when (val name = input.name) {
            PatchField.Null -> errors["name"] = "required"
            is PatchField.Value -> FieldValidators.validateRequiredText(errors, "name", name.value)
            PatchField.Absent -> Unit
        }
        return ValidationResult(errors)
    }

    fun validateTemplateCreate(input: FigureTemplateCreate): ValidationResult {
        val errors = mutableMapOf<String, String>()
        FieldValidators.validateRequiredText(errors, "name", input.name)
        validateLevels(errors, input.levels)
        validatePeopleRequired(errors, input.peopleRequired)
        validateDifficulty(errors, input.difficulty)
        return ValidationResult(errors)
    }

    fun validateTemplatePatch(input: FigureTemplatePatch): ValidationResult {
        val errors = mutableMapOf<String, String>()
        when (val name = input.name) {
            PatchField.Null -> errors["name"] = "required"
            is PatchField.Value -> FieldValidators.validateRequiredText(errors, "name", name.value)
            PatchField.Absent -> Unit
        }
        if (input.levels is PatchField.Value) validateLevels(errors, input.levels.value)
        if (input.peopleRequired is PatchField.Value) validatePeopleRequired(errors, input.peopleRequired.value)
        if (input.difficulty is PatchField.Value) validateDifficulty(errors, input.difficulty.value)
        return ValidationResult(errors)
    }

    fun validatePutSlots(input: PutTemplateSlotsRequest): ValidationResult = validateSlots(input.slots)

    fun validateSlots(slots: List<TemplateSlotInput>): ValidationResult {
        val errors = mutableMapOf<String, String>()
        val seenCoords = mutableSetOf<Triple<Int, Int, Int>>()
        slots.forEachIndexed { index, slot ->
            if (slot.positionTypeId.isBlank()) {
                errors["slots[$index].positionTypeId"] = "required"
            }
            if (slot.x !in POSITION_XY_MIN..POSITION_XY_MAX) {
                errors["slots[$index].x"] = "out_of_range"
            }
            if (slot.y !in POSITION_XY_MIN..POSITION_XY_MAX) {
                errors["slots[$index].y"] = "out_of_range"
            }
            if (slot.z !in POSITION_Z_MIN..POSITION_Z_MAX) {
                errors["slots[$index].z"] = "out_of_range"
            }
            val coords = Triple(slot.x, slot.y, slot.z)
            if (!seenCoords.add(coords)) {
                errors["slots[$index].coords"] = "duplicate_coordinates"
            }
        }
        return ValidationResult(errors)
    }

    fun validateLineupCreate(input: LineupCreate): ValidationResult {
        val errors = mutableMapOf<String, String>()
        FieldValidators.validateRequiredText(errors, "figureId", input.figureId)
        FieldValidators.validateOptionalText(errors, "name", input.name, LINEUP_NAME_MAX_LENGTH)
        return ValidationResult(errors)
    }

    fun validatePutAssignments(input: PutLineupAssignmentsRequest): ValidationResult {
        val errors = mutableMapOf<String, String>()
        val seenSlots = mutableSetOf<String>()
        val seenUsers = mutableSetOf<String>()
        input.assignments.forEachIndexed { index, assignment ->
            if (assignment.slotId.isBlank()) {
                errors["assignments[$index].slotId"] = "required"
            } else if (!seenSlots.add(assignment.slotId)) {
                errors["assignments[$index].slotId"] = "duplicate"
            }
            val userId = assignment.userId?.trim()?.takeIf { it.isNotEmpty() }
            if (userId != null && !seenUsers.add(userId)) {
                errors["assignments[$index].userId"] = "duplicate_user"
            }
        }
        return ValidationResult(errors)
    }

    private fun validateLevels(errors: MutableMap<String, String>, levels: Int?) {
        if (levels != null && levels !in FIGURE_LEVELS_MIN..FIGURE_LEVELS_MAX) {
            errors["levels"] = "out_of_range"
        }
    }

    private fun validatePeopleRequired(errors: MutableMap<String, String>, peopleRequired: Int?) {
        if (peopleRequired != null && peopleRequired < 0) {
            errors["peopleRequired"] = "must_be_non_negative"
        }
    }

    private fun validateDifficulty(errors: MutableMap<String, String>, difficulty: Int?) {
        if (difficulty != null && difficulty !in FIGURE_DIFFICULTY_MIN..FIGURE_DIFFICULTY_MAX) {
            errors["difficulty"] = "out_of_range"
        }
    }
}

private const val LINEUP_NAME_MAX_LENGTH = 200

object OrgAndRepertoireValidator {
    fun validateAreaCreate(input: AreaCreate): ValidationResult {
        val errors = mutableMapOf<String, String>()
        FieldValidators.validateRequiredText(errors, "name", input.name, AREA_NAME_MAX_LENGTH)
        FieldValidators.validateRequiredText(errors, "slug", input.slug, AREA_SLUG_MAX_LENGTH)
        FieldValidators.validateOptionalText(errors, "whatsappGroup", input.whatsappGroup, AREA_WHATSAPP_MAX_LENGTH)
        FieldValidators.validateOptionalHexColor(errors, "color", input.color)
        return ValidationResult(errors)
    }

    fun validateAreaPatch(input: AreaPatch): ValidationResult {
        val errors = mutableMapOf<String, String>()
        when (val name = input.name) {
            PatchField.Null -> errors["name"] = "required"
            is PatchField.Value -> FieldValidators.validateRequiredText(errors, "name", name.value, AREA_NAME_MAX_LENGTH)
            PatchField.Absent -> Unit
        }
        when (val slug = input.slug) {
            PatchField.Null -> errors["slug"] = "required"
            is PatchField.Value -> FieldValidators.validateRequiredText(errors, "slug", slug.value, AREA_SLUG_MAX_LENGTH)
            PatchField.Absent -> Unit
        }
        if (input.whatsappGroup is PatchField.Value) {
            FieldValidators.validateOptionalText(
                errors,
                "whatsappGroup",
                input.whatsappGroup.value,
                AREA_WHATSAPP_MAX_LENGTH,
            )
        }
        if (input.color is PatchField.Value) {
            FieldValidators.validateOptionalHexColor(errors, "color", input.color.value)
        }
        return ValidationResult(errors)
    }

    fun validateOrgRoleCreate(input: OrgRoleCreate): ValidationResult {
        val errors = mutableMapOf<String, String>()
        FieldValidators.validateRequiredText(errors, "areaId", input.areaId)
        FieldValidators.validateRequiredText(errors, "name", input.name, ORG_ROLE_NAME_MAX_LENGTH)
        return ValidationResult(errors)
    }

    fun validateOrgRolePatch(input: OrgRolePatch): ValidationResult {
        val errors = mutableMapOf<String, String>()
        when (val name = input.name) {
            PatchField.Null -> errors["name"] = "required"
            is PatchField.Value -> FieldValidators.validateRequiredText(errors, "name", name.value, ORG_ROLE_NAME_MAX_LENGTH)
            PatchField.Absent -> Unit
        }
        return ValidationResult(errors)
    }

    fun validateGroupCreate(input: GroupCreate): ValidationResult {
        val errors = mutableMapOf<String, String>()
        FieldValidators.validateRequiredText(errors, "name", input.name)
        validateColorList(errors, "faixa", input.faixa)
        validateColorList(errors, "shirt", input.shirt)
        validateColorList(errors, "trousers", input.trousers)
        return ValidationResult(errors)
    }

    fun validateGroupPatch(input: GroupPatch): ValidationResult {
        val errors = mutableMapOf<String, String>()
        when (val name = input.name) {
            PatchField.Null -> errors["name"] = "required"
            is PatchField.Value -> FieldValidators.validateRequiredText(errors, "name", name.value)
            PatchField.Absent -> Unit
        }
        if (input.faixa is PatchField.Value) validateColorList(errors, "faixa", input.faixa.value)
        if (input.shirt is PatchField.Value) validateColorList(errors, "shirt", input.shirt.value)
        if (input.trousers is PatchField.Value) validateColorList(errors, "trousers", input.trousers.value)
        return ValidationResult(errors)
    }

    fun validatePositionTypeCreate(input: PositionTypeCreate): ValidationResult {
        val errors = mutableMapOf<String, String>()
        FieldValidators.validateRequiredText(errors, "name", input.name, POSITION_TYPE_NAME_MAX_LENGTH)
        return ValidationResult(errors)
    }

    fun validatePositionTypePatch(input: PositionTypePatch): ValidationResult {
        val errors = mutableMapOf<String, String>()
        when (val name = input.name) {
            PatchField.Null -> errors["name"] = "required"
            is PatchField.Value -> FieldValidators.validateRequiredText(
                errors,
                "name",
                name.value,
                POSITION_TYPE_NAME_MAX_LENGTH,
            )
            PatchField.Absent -> Unit
        }
        return ValidationResult(errors)
    }

    fun validateDocumentCreate(input: DocumentCreate): ValidationResult {
        val errors = mutableMapOf<String, String>()
        FieldValidators.validateRequiredText(errors, "title", input.title, DOCUMENT_TITLE_MAX_LENGTH)
        return ValidationResult(errors)
    }

    fun validateDocumentPatch(input: DocumentPatch): ValidationResult {
        val errors = mutableMapOf<String, String>()
        when (val title = input.title) {
            PatchField.Null -> errors["title"] = "required"
            is PatchField.Value -> FieldValidators.validateRequiredText(errors, "title", title.value, DOCUMENT_TITLE_MAX_LENGTH)
            PatchField.Absent -> Unit
        }
        return ValidationResult(errors)
    }

    fun validateAttendance(input: AttendanceUpsertRequest): ValidationResult {
        val errors = mutableMapOf<String, String>()
        FieldValidators.validateOptionalText(errors, "comment", input.comment, ATTENDANCE_COMMENT_MAX_LENGTH)
        return ValidationResult(errors)
    }

    private fun validateColorList(
        errors: MutableMap<String, String>,
        field: String,
        colors: List<String>,
    ) {
        colors.forEachIndexed { index, color ->
            if (!FieldValidators.isValidHexColor(color)) {
                errors["$field[$index]"] = "invalid_color"
            }
        }
    }
}
