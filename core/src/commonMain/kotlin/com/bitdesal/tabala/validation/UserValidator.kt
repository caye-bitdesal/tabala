package com.bitdesal.tabala.validation

import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.model.EmergencyContact
import com.bitdesal.tabala.model.UserCreate
import com.bitdesal.tabala.model.UserGuardian
import com.bitdesal.tabala.model.UserPatch
import com.bitdesal.tabala.model.UserPatchMe
import kotlinx.datetime.LocalDate

object UserValidator {
    fun validateCreate(input: UserCreate, today: LocalDate): ValidationResult {
        val errors = mutableMapOf<String, String>()
        FieldValidators.validateRequiredText(errors, "name", input.name, USER_NAME_MAX_LENGTH)
        FieldValidators.validateOptionalText(errors, "lastNames", input.lastNames, USER_LAST_NAMES_MAX_LENGTH)
        FieldValidators.validateOptionalText(errors, "nickname", input.nickname, USER_NICKNAME_MAX_LENGTH)
        FieldValidators.validateOptionalText(errors, "documentId", input.documentId, USER_DOCUMENT_ID_MAX_LENGTH)
        FieldValidators.validateOptionalEmail(errors, "email", input.email)
        FieldValidators.validateOptionalPhone(errors, "phoneNumber", input.phoneNumber)
        FieldValidators.validateOptionalText(errors, "aboutMe", input.aboutMe, USER_ABOUT_ME_MAX_LENGTH)
        validateHeight(errors, input.heightCm)
        validateWeight(errors, input.weightKg)
        validateEmergencyContact(errors, input.emergencyContact)
        validateGuardians(errors, input.birthDate, input.guardians, today)
        return ValidationResult(errors)
    }

    fun validatePatch(
        input: UserPatch,
        effectiveBirthDate: LocalDate?,
        effectiveGuardians: List<UserGuardian>,
        today: LocalDate,
    ): ValidationResult {
        val errors = mutableMapOf<String, String>()
        when (val name = input.name) {
            PatchField.Null -> errors["name"] = "required"
            is PatchField.Value -> FieldValidators.validateRequiredText(errors, "name", name.value, USER_NAME_MAX_LENGTH)
            PatchField.Absent -> Unit
        }
        if (input.lastNames is PatchField.Value) {
            FieldValidators.validateOptionalText(errors, "lastNames", input.lastNames.value, USER_LAST_NAMES_MAX_LENGTH)
        }
        if (input.nickname is PatchField.Value) {
            FieldValidators.validateOptionalText(errors, "nickname", input.nickname.value, USER_NICKNAME_MAX_LENGTH)
        }
        if (input.documentId is PatchField.Value) {
            FieldValidators.validateOptionalText(errors, "documentId", input.documentId.value, USER_DOCUMENT_ID_MAX_LENGTH)
        }
        if (input.email is PatchField.Value) {
            FieldValidators.validateOptionalEmail(errors, "email", input.email.value)
        }
        if (input.phoneNumber is PatchField.Value) {
            FieldValidators.validateOptionalPhone(errors, "phoneNumber", input.phoneNumber.value)
        }
        if (input.aboutMe is PatchField.Value) {
            FieldValidators.validateOptionalText(errors, "aboutMe", input.aboutMe.value, USER_ABOUT_ME_MAX_LENGTH)
        }
        if (input.heightCm is PatchField.Value) {
            validateHeight(errors, input.heightCm.value)
        }
        if (input.weightKg is PatchField.Value) {
            validateWeight(errors, input.weightKg.value)
        }
        if (input.emergencyContact is PatchField.Value) {
            validateEmergencyContact(errors, input.emergencyContact.value)
        }
        validateGuardians(errors, effectiveBirthDate, effectiveGuardians, today)
        return ValidationResult(errors)
    }

    fun validatePatchMe(input: UserPatchMe): ValidationResult {
        val errors = mutableMapOf<String, String>()
        if (input.nickname is PatchField.Value) {
            FieldValidators.validateOptionalText(errors, "nickname", input.nickname.value, USER_NICKNAME_MAX_LENGTH)
        }
        if (input.phoneNumber is PatchField.Value) {
            FieldValidators.validateOptionalPhone(errors, "phoneNumber", input.phoneNumber.value)
        }
        if (input.aboutMe is PatchField.Value) {
            FieldValidators.validateOptionalText(errors, "aboutMe", input.aboutMe.value, USER_ABOUT_ME_MAX_LENGTH)
        }
        if (input.emergencyContact is PatchField.Value) {
            validateEmergencyContact(errors, input.emergencyContact.value)
        }
        return ValidationResult(errors)
    }

    private fun validateHeight(errors: MutableMap<String, String>, heightCm: Int?) {
        if (heightCm != null && heightCm !in USER_HEIGHT_MIN_CM..USER_HEIGHT_MAX_CM) {
            errors["heightCm"] = "out_of_range"
        }
    }

    private fun validateWeight(errors: MutableMap<String, String>, weightKg: Int?) {
        if (weightKg != null && weightKg !in USER_WEIGHT_MIN_KG..USER_WEIGHT_MAX_KG) {
            errors["weightKg"] = "out_of_range"
        }
    }

    private fun validateEmergencyContact(errors: MutableMap<String, String>, contact: EmergencyContact?) {
        if (contact != null) {
            FieldValidators.validateOptionalPhone(errors, "emergencyContact.phone", contact.phone)
        }
    }

    private fun validateGuardians(
        errors: MutableMap<String, String>,
        birthDate: LocalDate?,
        guardians: List<UserGuardian>,
        today: LocalDate,
    ) {
        if (FieldValidators.isMinorOnDate(birthDate, today) && guardians.isEmpty()) {
            errors["guardians"] = "required_for_minor"
        }
        guardians.forEachIndexed { index, guardian ->
            FieldValidators.validateRequiredText(errors, "guardians[$index].name", guardian.name)
            FieldValidators.validateOptionalPhone(errors, "guardians[$index].phone", guardian.phone)
            FieldValidators.validateOptionalEmail(errors, "guardians[$index].email", guardian.email)
        }
    }
}
