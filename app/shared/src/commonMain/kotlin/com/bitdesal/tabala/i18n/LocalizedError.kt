package com.bitdesal.tabala.i18n

import androidx.compose.runtime.Composable
import com.bitdesal.tabala.api.ErrorCodes
import org.jetbrains.compose.resources.stringResource
import tabala.app.shared.generated.resources.Res
import tabala.app.shared.generated.resources.consent_setup_subtitle
import tabala.app.shared.generated.resources.error_duplicate
import tabala.app.shared.generated.resources.error_file_size
import tabala.app.shared.generated.resources.error_file_type
import tabala.app.shared.generated.resources.error_forbidden
import tabala.app.shared.generated.resources.error_generic
import tabala.app.shared.generated.resources.error_in_use
import tabala.app.shared.generated.resources.error_invalid_request
import tabala.app.shared.generated.resources.error_not_found
import tabala.app.shared.generated.resources.error_rate_limited
import tabala.app.shared.generated.resources.error_session
import tabala.app.shared.generated.resources.login_account_disabled
import tabala.app.shared.generated.resources.login_invalid_google_token
import tabala.app.shared.generated.resources.login_not_invited_no_email
import tabala.app.shared.generated.resources.version_conflict_message

@Composable
internal fun localizedError(code: String): String = stringResource(
    when (code) {
        ErrorCodes.BAD_REQUEST, ErrorCodes.INVALID_JSON, ErrorCodes.INVALID_PARAMETER,
        ErrorCodes.VALIDATION_FAILED -> Res.string.error_invalid_request
        ErrorCodes.UNAUTHENTICATED, ErrorCodes.SESSION_REVOKED -> Res.string.error_session
        ErrorCodes.INVALID_GOOGLE_TOKEN -> Res.string.login_invalid_google_token
        ErrorCodes.FORBIDDEN, ErrorCodes.FIELD_NOT_EDITABLE -> Res.string.error_forbidden
        ErrorCodes.NOT_INVITED -> Res.string.login_not_invited_no_email
        ErrorCodes.ACCOUNT_DISABLED -> Res.string.login_account_disabled
        ErrorCodes.CONSENT_REQUIRED -> Res.string.consent_setup_subtitle
        ErrorCodes.NOT_FOUND -> Res.string.error_not_found
        ErrorCodes.VERSION_CONFLICT -> Res.string.version_conflict_message
        ErrorCodes.DUPLICATE, ErrorCodes.ALREADY_EXISTS -> Res.string.error_duplicate
        ErrorCodes.IN_USE -> Res.string.error_in_use
        ErrorCodes.FILE_TOO_LARGE -> Res.string.error_file_size
        ErrorCodes.UNSUPPORTED_MEDIA_TYPE -> Res.string.error_file_type
        ErrorCodes.RATE_LIMITED -> Res.string.error_rate_limited
        else -> Res.string.error_generic
    },
)
