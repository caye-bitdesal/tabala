package com.bitdesal.tabala.validation

import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.model.ContractCreate
import com.bitdesal.tabala.model.ContractPatch
import com.bitdesal.tabala.model.EventCreate
import com.bitdesal.tabala.model.EventPatch
import com.bitdesal.tabala.model.InventoryItemCreate
import com.bitdesal.tabala.model.InventoryItemPatch
import com.bitdesal.tabala.model.InventorySellRequest
import com.bitdesal.tabala.model.InventoryVariant
import com.bitdesal.tabala.model.enums.ContractStatus
import kotlin.time.Instant

object EventValidator {
    fun validateCreate(input: EventCreate): ValidationResult {
        val errors = mutableMapOf<String, String>()
        FieldValidators.validateRequiredText(errors, "name", input.name, EVENT_NAME_MAX_LENGTH)
        validateDateRange(errors, input.date, input.endDate)
        FieldValidators.validateOptionalText(errors, "locationName", input.locationName, EVENT_LOCATION_NAME_MAX_LENGTH)
        FieldValidators.validateOptionalText(errors, "address", input.address, EVENT_ADDRESS_MAX_LENGTH)
        FieldValidators.validateOptionalText(errors, "meetingPoint", input.meetingPoint, EVENT_MEETING_POINT_MAX_LENGTH)
        return ValidationResult(errors)
    }

    fun validatePatch(
        input: EventPatch,
        effectiveDate: Instant,
        effectiveEndDate: Instant?,
    ): ValidationResult {
        val errors = mutableMapOf<String, String>()
        when (val name = input.name) {
            PatchField.Null -> errors["name"] = "required"
            is PatchField.Value -> FieldValidators.validateRequiredText(errors, "name", name.value, EVENT_NAME_MAX_LENGTH)
            PatchField.Absent -> Unit
        }
        validateDateRange(errors, effectiveDate, effectiveEndDate)
        if (input.locationName is PatchField.Value) {
            FieldValidators.validateOptionalText(
                errors,
                "locationName",
                input.locationName.value,
                EVENT_LOCATION_NAME_MAX_LENGTH,
            )
        }
        if (input.address is PatchField.Value) {
            FieldValidators.validateOptionalText(errors, "address", input.address.value, EVENT_ADDRESS_MAX_LENGTH)
        }
        if (input.meetingPoint is PatchField.Value) {
            FieldValidators.validateOptionalText(
                errors,
                "meetingPoint",
                input.meetingPoint.value,
                EVENT_MEETING_POINT_MAX_LENGTH,
            )
        }
        return ValidationResult(errors)
    }

    private fun validateDateRange(
        errors: MutableMap<String, String>,
        date: Instant,
        endDate: Instant?,
    ) {
        if (endDate != null && endDate < date) {
            errors["endDate"] = "must_be_after_date"
        }
    }
}

object ContractValidator {
    fun validateCreate(input: ContractCreate): ValidationResult {
        val errors = mutableMapOf<String, String>()
        FieldValidators.validateRequiredText(errors, "title", input.title, CONTRACT_TITLE_MAX_LENGTH)
        FieldValidators.validateOptionalText(errors, "nextAction", input.nextAction, CONTRACT_NEXT_ACTION_MAX_LENGTH)
        FieldValidators.validateOptionalEmail(errors, "contact.email", input.contact?.email)
        FieldValidators.validateOptionalPhone(errors, "contact.phone", input.contact?.phone)
        FieldValidators.validateOptionalMoney(errors, "amount", input.amount)
        FieldValidators.validateOptionalMoney(errors, "grant.requestedAmount", input.grant?.requestedAmount)
        FieldValidators.validateOptionalMoney(errors, "grant.grantedAmount", input.grant?.grantedAmount)
        validateDiscardReason(errors, input.status, input.discardReason)
        return ValidationResult(errors)
    }

    fun validatePatch(
        input: ContractPatch,
        effectiveStatus: ContractStatus,
        effectiveDiscardReason: String?,
    ): ValidationResult {
        val errors = mutableMapOf<String, String>()
        when (val title = input.title) {
            PatchField.Null -> errors["title"] = "required"
            is PatchField.Value -> FieldValidators.validateRequiredText(errors, "title", title.value, CONTRACT_TITLE_MAX_LENGTH)
            PatchField.Absent -> Unit
        }
        if (input.nextAction is PatchField.Value) {
            FieldValidators.validateOptionalText(
                errors,
                "nextAction",
                input.nextAction.value,
                CONTRACT_NEXT_ACTION_MAX_LENGTH,
            )
        }
        if (input.contact is PatchField.Value) {
            FieldValidators.validateOptionalEmail(errors, "contact.email", input.contact.value.email)
            FieldValidators.validateOptionalPhone(errors, "contact.phone", input.contact.value.phone)
        }
        if (input.amount is PatchField.Value) {
            FieldValidators.validateOptionalMoney(errors, "amount", input.amount.value)
        }
        if (input.grant is PatchField.Value) {
            FieldValidators.validateOptionalMoney(errors, "grant.requestedAmount", input.grant.value.requestedAmount)
            FieldValidators.validateOptionalMoney(errors, "grant.grantedAmount", input.grant.value.grantedAmount)
        }
        validateDiscardReason(errors, effectiveStatus, effectiveDiscardReason)
        return ValidationResult(errors)
    }

    private fun validateDiscardReason(
        errors: MutableMap<String, String>,
        status: ContractStatus,
        discardReason: String?,
    ) {
        if (status == ContractStatus.DISCARDED && discardReason.isNullOrBlank()) {
            errors["discardReason"] = "required_when_discarded"
        }
    }
}

object InventoryValidator {
    fun validateCreate(input: InventoryItemCreate): ValidationResult {
        val errors = mutableMapOf<String, String>()
        FieldValidators.validateRequiredText(errors, "name", input.name, INVENTORY_NAME_MAX_LENGTH)
        FieldValidators.validateOptionalText(
            errors,
            "storageLocation",
            input.storageLocation,
            INVENTORY_STORAGE_LOCATION_MAX_LENGTH,
        )
        validateVariants(errors, input.variants)
        FieldValidators.validateOptionalMoney(errors, "salePrice", input.salePrice)
        FieldValidators.validateOptionalMoney(errors, "memberPrice", input.memberPrice)
        FieldValidators.validateOptionalMoney(errors, "unitCost", input.unitCost)
        if (input.minOrderQty != null && input.minOrderQty < 0) {
            errors["minOrderQty"] = "must_be_non_negative"
        }
        return ValidationResult(errors)
    }

    fun validatePatch(input: InventoryItemPatch): ValidationResult {
        val errors = mutableMapOf<String, String>()
        when (val name = input.name) {
            PatchField.Null -> errors["name"] = "required"
            is PatchField.Value -> FieldValidators.validateRequiredText(errors, "name", name.value, INVENTORY_NAME_MAX_LENGTH)
            PatchField.Absent -> Unit
        }
        if (input.storageLocation is PatchField.Value) {
            FieldValidators.validateOptionalText(
                errors,
                "storageLocation",
                input.storageLocation.value,
                INVENTORY_STORAGE_LOCATION_MAX_LENGTH,
            )
        }
        when (val variants = input.variants) {
            PatchField.Null -> errors["variants"] = "min_one_required"
            is PatchField.Value -> validateVariants(errors, variants.value)
            PatchField.Absent -> Unit
        }
        if (input.salePrice is PatchField.Value) {
            FieldValidators.validateOptionalMoney(errors, "salePrice", input.salePrice.value)
        }
        if (input.memberPrice is PatchField.Value) {
            FieldValidators.validateOptionalMoney(errors, "memberPrice", input.memberPrice.value)
        }
        if (input.unitCost is PatchField.Value) {
            FieldValidators.validateOptionalMoney(errors, "unitCost", input.unitCost.value)
        }
        if (input.minOrderQty is PatchField.Value && input.minOrderQty.value < 0) {
            errors["minOrderQty"] = "must_be_non_negative"
        }
        return ValidationResult(errors)
    }

    fun validateSell(input: InventorySellRequest): ValidationResult {
        val errors = mutableMapOf<String, String>()
        FieldValidators.validateRequiredText(errors, "variant", input.variant)
        if (input.quantity < 1) {
            errors["quantity"] = "must_be_positive"
        }
        FieldValidators.validateOptionalMoney(errors, "unitPrice", input.unitPrice)
        return ValidationResult(errors)
    }

    private fun validateVariants(
        errors: MutableMap<String, String>,
        variants: List<InventoryVariant>,
    ) {
        if (variants.isEmpty()) {
            errors["variants"] = "min_one_required"
            return
        }
        val seenLabels = mutableSetOf<String>()
        variants.forEachIndexed { index, variant ->
            val normalizedLabel = variant.label.trim().lowercase()
            if (normalizedLabel.isEmpty()) {
                errors["variants[$index].label"] = "required"
            } else if (!seenLabels.add(normalizedLabel)) {
                errors["variants"] = "duplicate_label"
                errors["variants[$index].label"] = "duplicate"
            }
            if (variant.quantity < 0) {
                errors["variants[$index].quantity"] = "must_be_non_negative"
            }
            if (variant.minStock < 0) {
                errors["variants[$index].minStock"] = "must_be_non_negative"
            }
        }
    }
}
