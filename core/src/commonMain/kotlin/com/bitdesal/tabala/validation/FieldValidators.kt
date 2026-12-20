package com.bitdesal.tabala.validation

import com.bitdesal.tabala.api.MoneyCents
import kotlinx.datetime.LocalDate

const val USER_NAME_MAX_LENGTH = 80
const val USER_LAST_NAMES_MAX_LENGTH = 120
const val USER_NICKNAME_MAX_LENGTH = 60
const val USER_DOCUMENT_ID_MAX_LENGTH = 20
const val USER_ABOUT_ME_MAX_LENGTH = 2000
const val USER_HEIGHT_MIN_CM = 50
const val USER_HEIGHT_MAX_CM = 250
const val USER_WEIGHT_MIN_KG = 10
const val USER_WEIGHT_MAX_KG = 200
const val ADULT_AGE_YEARS = 18

const val AREA_NAME_MAX_LENGTH = 120
const val AREA_SLUG_MAX_LENGTH = 60
const val AREA_WHATSAPP_MAX_LENGTH = 120
const val ORG_ROLE_NAME_MAX_LENGTH = 120

const val EVENT_NAME_MAX_LENGTH = 200
const val EVENT_LOCATION_NAME_MAX_LENGTH = 200
const val EVENT_ADDRESS_MAX_LENGTH = 300
const val EVENT_MEETING_POINT_MAX_LENGTH = 200

const val CONTRACT_TITLE_MAX_LENGTH = 200
const val CONTRACT_NEXT_ACTION_MAX_LENGTH = 200

const val INVENTORY_NAME_MAX_LENGTH = 200
const val INVENTORY_STORAGE_LOCATION_MAX_LENGTH = 200

const val FIGURE_LEVELS_MIN = 1
const val FIGURE_LEVELS_MAX = 8
const val FIGURE_DIFFICULTY_MIN = 1
const val FIGURE_DIFFICULTY_MAX = 5
const val POSITION_XY_MIN = -20
const val POSITION_XY_MAX = 20
const val POSITION_Z_MIN = 0
const val POSITION_Z_MAX = 8
const val POSITION_TYPE_NAME_MAX_LENGTH = 60

const val DOCUMENT_TITLE_MAX_LENGTH = 200
const val ATTENDANCE_COMMENT_MAX_LENGTH = 200

private val EMAIL_REGEX = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$")
private val E164_PHONE_REGEX = Regex("^\\+[1-9]\\d{6,14}$")
private val ES_LOCAL_PHONE_REGEX = Regex("^\\d{9}$")
private val HEX_COLOR_REGEX = Regex("^#[0-9A-Fa-f]{6}$")
private val PHONE_STRIP_REGEX = Regex("[\\s\\-().]")

data class ValidationResult(
    val errors: Map<String, String> = emptyMap(),
) {
    val isValid: Boolean get() = errors.isEmpty()

    companion object {
        val VALID = ValidationResult()
    }
}

object FieldValidators {
    fun trim(value: String): String = value.trim()

    fun trimToNull(value: String?): String? = value?.trim()?.takeIf { it.isNotEmpty() }

    fun normalizeEmail(value: String): String = value.trim().lowercase()

    fun isValidEmail(value: String): Boolean = EMAIL_REGEX.matches(normalizeEmail(value))

    fun isValidE164Phone(value: String): Boolean = E164_PHONE_REGEX.matches(value.trim())

    fun normalizeEsPhone(raw: String): String? {
        val cleaned = raw.trim().replace(PHONE_STRIP_REGEX, "")
        return when {
            cleaned.isEmpty() -> null
            E164_PHONE_REGEX.matches(cleaned) -> cleaned
            ES_LOCAL_PHONE_REGEX.matches(cleaned) -> "+34$cleaned"
            else -> null
        }
    }

    fun isValidHexColor(value: String): Boolean = HEX_COLOR_REGEX.matches(value.trim())

    fun isNonNegativeMoney(value: MoneyCents): Boolean = value.cents >= 0L

    fun isMinorOnDate(birthDate: LocalDate?, referenceDate: LocalDate): Boolean {
        if (birthDate == null) return false
        var age = referenceDate.year - birthDate.year
        val birthdayNotReached =
            referenceDate.month < birthDate.month ||
                (referenceDate.month == birthDate.month && referenceDate.day < birthDate.day)
        if (birthdayNotReached) {
            age -= 1
        }
        return age < ADULT_AGE_YEARS
    }

    internal fun validateRequiredText(
        errors: MutableMap<String, String>,
        field: String,
        value: String?,
        maxLength: Int? = null,
    ) {
        val trimmed = value?.trim()
        if (trimmed.isNullOrEmpty()) {
            errors[field] = "required"
        } else if (maxLength != null && trimmed.length > maxLength) {
            errors[field] = "max_length"
        }
    }

    internal fun validateOptionalText(
        errors: MutableMap<String, String>,
        field: String,
        value: String?,
        maxLength: Int,
    ) {
        val trimmed = value?.trim()
        if (!trimmed.isNullOrEmpty() && trimmed.length > maxLength) {
            errors[field] = "max_length"
        }
    }

    internal fun validateOptionalEmail(
        errors: MutableMap<String, String>,
        field: String,
        value: String?,
    ) {
        val trimmed = value?.trim()
        if (!trimmed.isNullOrEmpty() && !isValidEmail(trimmed)) {
            errors[field] = "invalid_email"
        }
    }

    internal fun validateOptionalPhone(
        errors: MutableMap<String, String>,
        field: String,
        value: String?,
    ) {
        val trimmed = value?.trim()
        if (!trimmed.isNullOrEmpty() && !isValidE164Phone(trimmed)) {
            errors[field] = "invalid_phone"
        }
    }

    internal fun validateOptionalHexColor(
        errors: MutableMap<String, String>,
        field: String,
        value: String?,
    ) {
        val trimmed = value?.trim()
        if (!trimmed.isNullOrEmpty() && !isValidHexColor(trimmed)) {
            errors[field] = "invalid_color"
        }
    }

    internal fun validateOptionalMoney(
        errors: MutableMap<String, String>,
        field: String,
        value: MoneyCents?,
    ) {
        if (value != null && !isNonNegativeMoney(value)) {
            errors[field] = "must_be_non_negative"
        }
    }
}
