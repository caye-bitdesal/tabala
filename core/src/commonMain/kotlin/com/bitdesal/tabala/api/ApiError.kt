package com.bitdesal.tabala.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class ApiErrorResponse(
    val error: ApiErrorDetail,
) {
    val code: String get() = error.code
    val message: String get() = error.message
    val fields: Map<String, String>? get() = error.fields
    val current: JsonElement? get() = error.current
}

@Serializable
data class ApiErrorDetail(
    val code: String,
    val message: String,
    val fields: Map<String, String>? = null,
    val current: JsonElement? = null,
)

object ErrorCodes {
    const val BAD_REQUEST = "bad_request"
    const val INVALID_JSON = "invalid_json"
    const val INVALID_PARAMETER = "invalid_parameter"

    const val UNAUTHENTICATED = "unauthenticated"
    const val INVALID_GOOGLE_TOKEN = "invalid_google_token"
    const val SESSION_REVOKED = "session_revoked"

    const val FORBIDDEN = "forbidden"
    const val NOT_INVITED = "not_invited"
    const val ACCOUNT_DISABLED = "account_disabled"
    const val FIELD_NOT_EDITABLE = "field_not_editable"
    const val CONSENT_REQUIRED = "consent_required"

    const val NOT_FOUND = "not_found"

    const val VERSION_CONFLICT = "version_conflict"
    const val DUPLICATE = "duplicate"
    const val IN_USE = "in_use"
    const val ALREADY_EXISTS = "already_exists"

    const val FILE_TOO_LARGE = "file_too_large"
    const val UNSUPPORTED_MEDIA_TYPE = "unsupported_media_type"
    const val VALIDATION_FAILED = "validation_failed"
    const val RATE_LIMITED = "rate_limited"
    const val INTERNAL_ERROR = "internal_error"
}
