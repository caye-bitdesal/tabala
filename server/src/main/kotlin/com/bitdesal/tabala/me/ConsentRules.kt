package com.bitdesal.tabala.me

import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.auth.SessionService
import com.bitdesal.tabala.model.UserConsentPatch
import com.bitdesal.tabala.validation.FieldValidators
import java.time.Instant as JavaInstant

data class ConsentState(
    val dataProcessing: Boolean,
    val publicProfile: Boolean,
    val imageRights: Boolean,
    val whatsapp: Boolean,
    val signedAt: String?,
    val signedBy: String?,
)

sealed interface ConsentResolution {
    data class Valid(val state: ConsentState) : ConsentResolution
    data class Invalid(val fields: Map<String, String>) : ConsentResolution
}

/**
 * Server-side RGPD consent transition rules for `PATCH /api/v1/me`:
 * - `dataProcessing` is monotonic: `false -> true` is allowed, `true -> false` (or `null`) is rejected (`422`).
 * - Enabling `dataProcessing` (`false -> true`) requires a non-blank `signedBy`.
 * - Idempotent `dataProcessing = true` when already `true` succeeds (unless `signedBy` is explicitly cleared).
 * - Whenever any consent flag changes and `signedAt` is omitted, the server stamps `signedAt = nowIso`.
 */
object ConsentRules {

    fun resolve(
        current: ConsentState,
        patch: PatchField<UserConsentPatch>,
        nowIso: String,
    ): ConsentResolution = when (patch) {
        PatchField.Absent -> ConsentResolution.Valid(current)

        PatchField.Null -> {
            if (current.dataProcessing) {
                ConsentResolution.Invalid(mapOf("consent.dataProcessing" to "immutable"))
            } else {
                ConsentResolution.Valid(
                    ConsentState(
                        dataProcessing = false,
                        publicProfile = false,
                        imageRights = false,
                        whatsapp = false,
                        signedAt = null,
                        signedBy = null,
                    ),
                )
            }
        }

        is PatchField.Value -> resolvePatch(current, patch.value, nowIso)
    }

    private fun resolvePatch(
        current: ConsentState,
        c: UserConsentPatch,
        nowIso: String,
    ): ConsentResolution {
        val errors = mutableMapOf<String, String>()

        val nextDataProcessing = when (val dp = c.dataProcessing) {
            PatchField.Absent -> current.dataProcessing
            PatchField.Null -> {
                if (current.dataProcessing) {
                    errors["consent.dataProcessing"] = "immutable"
                    true
                } else {
                    false
                }
            }
            is PatchField.Value -> {
                if (current.dataProcessing && !dp.value) {
                    errors["consent.dataProcessing"] = "immutable"
                    true
                } else {
                    dp.value
                }
            }
        }

        val nextPublicProfile = applyBool(c.publicProfile, current.publicProfile)
        val nextImageRights = applyBool(c.imageRights, current.imageRights)
        val nextWhatsapp = applyBool(c.whatsapp, current.whatsapp)

        val nextSignedBy = when (val sb = c.signedBy) {
            PatchField.Absent -> current.signedBy
            PatchField.Null -> null
            is PatchField.Value -> FieldValidators.trimToNull(sb.value)
        }

        val enablingDataProcessing = !current.dataProcessing && nextDataProcessing
        if (enablingDataProcessing && nextSignedBy == null) {
            errors["consent.signedBy"] = "required"
        } else if (current.dataProcessing && nextDataProcessing && c.signedBy !is PatchField.Absent && nextSignedBy == null) {
            errors["consent.signedBy"] = "required"
        }

        val consentFlagsChanged = nextDataProcessing != current.dataProcessing ||
            nextPublicProfile != current.publicProfile ||
            nextImageRights != current.imageRights ||
            nextWhatsapp != current.whatsapp

        val nextSignedAt = when (val sa = c.signedAt) {
            PatchField.Absent -> {
                if (consentFlagsChanged) nowIso else current.signedAt
            }
            PatchField.Null -> {
                if (nextDataProcessing) {
                    errors["consent.signedAt"] = "required"
                    current.signedAt
                } else {
                    null
                }
            }
            is PatchField.Value -> SessionService.formatUtcTimestamp(
                JavaInstant.ofEpochSecond(sa.value.epochSeconds, sa.value.nanosecondsOfSecond.toLong()),
            )
        }

        return if (errors.isNotEmpty()) {
            ConsentResolution.Invalid(errors)
        } else {
            ConsentResolution.Valid(
                ConsentState(
                    dataProcessing = nextDataProcessing,
                    publicProfile = nextPublicProfile,
                    imageRights = nextImageRights,
                    whatsapp = nextWhatsapp,
                    signedAt = nextSignedAt,
                    signedBy = nextSignedBy,
                ),
            )
        }
    }

    private fun applyBool(field: PatchField<Boolean>, current: Boolean): Boolean = when (field) {
        PatchField.Absent -> current
        PatchField.Null -> false
        is PatchField.Value -> field.value
    }
}
