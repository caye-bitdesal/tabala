package com.bitdesal.tabala.routes

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.auth.AUTH_JWT_PROVIDER
import com.bitdesal.tabala.auth.SessionService
import com.bitdesal.tabala.auth.requireAuthPrincipal
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.mapping.UserSelfMapper
import com.bitdesal.tabala.mapping.toDbValue
import com.bitdesal.tabala.model.UserPatchMe
import com.bitdesal.tabala.model.UserSelf
import com.bitdesal.tabala.validation.FieldValidators
import com.bitdesal.tabala.validation.UserValidator
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.route
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.time.Clock

private val NON_EDITABLE_SELF_USER_FIELDS = setOf(
    "name",
    "lastNames",
    "birthDate",
    "documentId",
    "email",
    "status",
    "membershipType",
    "memberNumber",
    "joinedAt",
    "leftAt",
    "heightCm",
    "guardians",
    "account",
    "notes",
    "groupId",
)

private sealed interface PatchMeOutcome {
    data object Updated : PatchMeOutcome
    data object NotFound : PatchMeOutcome
    data object VersionConflict : PatchMeOutcome
    data class ValidationFailed(val fields: Map<String, String>) : PatchMeOutcome
}

fun Route.registerMeRoutes(
    databaseAccess: DatabaseAccess,
    userSelfMapper: UserSelfMapper,
    sessionService: SessionService,
    clock: Clock = Clock.systemUTC(),
) {
    authenticate(AUTH_JWT_PROVIDER) {
        route("/me") {
            get {
                val principal = call.requireAuthPrincipal()
                call.respond(HttpStatusCode.OK, userSelfMapper.loadMeResponse(principal.userId))
            }

            patch {
                val principal = call.requireAuthPrincipal()
                val rawBody = call.receiveText()
                val jsonObject = parseJsonObjectOrThrow(rawBody)

                val forbiddenKeys = jsonObject.keys.filter { it in NON_EDITABLE_SELF_USER_FIELDS }
                if (forbiddenKeys.isNotEmpty()) {
                    throw AppException(
                        httpStatus = HttpStatusCode.Forbidden,
                        errorCode = ErrorCodes.FIELD_NOT_EDITABLE,
                        message = "No pots modificar un o més dels camps enviats.",
                        fields = forbiddenKeys.associateWith { ErrorCodes.FIELD_NOT_EDITABLE },
                    )
                }

                val versionElement = jsonObject["version"]
                if (versionElement == null || versionElement is JsonNull) {
                    throw AppException(
                        httpStatus = HttpStatusCode.UnprocessableEntity,
                        errorCode = ErrorCodes.VALIDATION_FAILED,
                        message = "Hi ha camps amb errors.",
                        fields = mapOf("version" to "required"),
                    )
                }
                if (versionElement !is JsonPrimitive || versionElement.isString || versionElement.intOrNull == null) {
                    throw AppException(
                        httpStatus = HttpStatusCode.BadRequest,
                        errorCode = ErrorCodes.INVALID_JSON,
                        message = "El camp version ha de ser un enter.",
                    )
                }

                val patch = try {
                    TabalaJson.decodeFromJsonElement(UserPatchMe.serializer(), jsonObject)
                } catch (_: SerializationException) {
                    throw AppException(
                        httpStatus = HttpStatusCode.BadRequest,
                        errorCode = ErrorCodes.INVALID_JSON,
                        message = "El JSON de la petició no és vàlid.",
                    )
                } catch (_: IllegalArgumentException) {
                    throw AppException(
                        httpStatus = HttpStatusCode.BadRequest,
                        errorCode = ErrorCodes.INVALID_JSON,
                        message = "El JSON de la petició no és vàlid.",
                    )
                }

                val validation = UserValidator.validatePatchMe(patch)
                val extraErrors = mutableMapOf<String, String>()
                extraErrors.putAll(validation.errors)
                if (patch.preferredLocale is PatchField.Null) {
                    extraErrors["preferredLocale"] = "required"
                }
                if (extraErrors.isNotEmpty()) {
                    throw AppException(
                        httpStatus = HttpStatusCode.UnprocessableEntity,
                        errorCode = ErrorCodes.VALIDATION_FAILED,
                        message = "Hi ha camps amb errors.",
                        fields = extraErrors,
                    )
                }

                val nowIso = SessionService.formatUtcTimestamp(clock.instant())
                val addressRaw = jsonObject["address"] as? JsonObject
                val emergencyRaw = jsonObject["emergencyContact"] as? JsonObject
                val sizesRaw = jsonObject["sizes"] as? JsonObject

                val outcome = databaseAccess.writeTransaction { driver ->
                    val db = TabalaDatabase(driver)
                    db.transactionWithResult<PatchMeOutcome> {
                        val q = db.authQueries
                        val current = q.findUserById(principal.userId).executeAsOneOrNull()
                            ?: return@transactionWithResult PatchMeOutcome.NotFound

                        if (current.version != patch.version.toLong()) {
                            return@transactionWithResult PatchMeOutcome.VersionConflict
                        }

                        val nickname = applyStringPatch(patch.nickname, current.nickname)
                        val phoneNumber = applyStringPatch(patch.phoneNumber, current.phone_number)
                        val aboutMe = applyStringPatch(patch.aboutMe, current.about_me)

                        val addressStreet: String?
                        val addressPostalCode: String?
                        val addressCity: String?
                        val addressProvince: String?
                        when (val addr = patch.address) {
                            PatchField.Absent -> {
                                addressStreet = current.address_street
                                addressPostalCode = current.address_postal_code
                                addressCity = current.address_city
                                addressProvince = current.address_province
                            }
                            PatchField.Null -> {
                                addressStreet = null
                                addressPostalCode = null
                                addressCity = null
                                addressProvince = null
                            }
                            is PatchField.Value -> {
                                addressStreet = mergeNestedString(addressRaw, "street", addr.value.street, current.address_street)
                                addressPostalCode = mergeNestedString(addressRaw, "postalCode", addr.value.postalCode, current.address_postal_code)
                                addressCity = mergeNestedString(addressRaw, "city", addr.value.city, current.address_city)
                                addressProvince = mergeNestedString(addressRaw, "province", addr.value.province, current.address_province)
                            }
                        }

                        val emergencyName: String?
                        val emergencyRelationship: String?
                        val emergencyPhone: String?
                        when (val ec = patch.emergencyContact) {
                            PatchField.Absent -> {
                                emergencyName = current.emergency_contact_name
                                emergencyRelationship = current.emergency_contact_relationship
                                emergencyPhone = current.emergency_contact_phone
                            }
                            PatchField.Null -> {
                                emergencyName = null
                                emergencyRelationship = null
                                emergencyPhone = null
                            }
                            is PatchField.Value -> {
                                emergencyName = mergeNestedString(emergencyRaw, "name", ec.value.name, current.emergency_contact_name)
                                emergencyRelationship = if (emergencyRaw != null && "relationship" in emergencyRaw) {
                                    ec.value.relationship?.toDbValue()
                                } else {
                                    current.emergency_contact_relationship
                                }
                                emergencyPhone = mergeNestedString(emergencyRaw, "phone", ec.value.phone, current.emergency_contact_phone)
                            }
                        }

                        val sizeShirt: String?
                        val sizeTrousers: String?
                        when (val sz = patch.sizes) {
                            PatchField.Absent -> {
                                sizeShirt = current.size_shirt
                                sizeTrousers = current.size_trousers
                            }
                            PatchField.Null -> {
                                sizeShirt = null
                                sizeTrousers = null
                            }
                            is PatchField.Value -> {
                                sizeShirt = if (sizesRaw != null && "shirt" in sizesRaw) {
                                    sz.value.shirt?.toDbValue()
                                } else {
                                    current.size_shirt
                                }
                                sizeTrousers = mergeNestedString(sizesRaw, "trousers", sz.value.trousers, current.size_trousers)
                            }
                        }

                        val preferredLocale = when (val loc = patch.preferredLocale) {
                            PatchField.Absent -> current.preferred_locale
                            PatchField.Null -> current.preferred_locale
                            is PatchField.Value -> loc.value.toDbValue()
                        }

                        var consentDataProcessing = current.consent_data_processing
                        var consentPublicProfile = current.consent_public_profile
                        var consentImageRights = current.consent_image_rights
                        var consentWhatsapp = current.consent_whatsapp
                        var consentSignedAt = current.consent_signed_at
                        var consentSignedBy = current.consent_signed_by

                        when (val consentPatch = patch.consent) {
                            PatchField.Absent -> Unit
                            PatchField.Null -> {
                                if (current.consent_data_processing == 1L) {
                                    return@transactionWithResult PatchMeOutcome.ValidationFailed(
                                        mapOf("consent.dataProcessing" to "immutable"),
                                    )
                                }
                                consentPublicProfile = 0L
                                consentImageRights = 0L
                                consentWhatsapp = 0L
                                consentSignedAt = null
                                consentSignedBy = null
                            }
                            is PatchField.Value -> {
                                val c = consentPatch.value
                                when (val dp = c.dataProcessing) {
                                    PatchField.Absent -> Unit
                                    PatchField.Null -> {
                                        if (current.consent_data_processing == 1L) {
                                            return@transactionWithResult PatchMeOutcome.ValidationFailed(
                                                mapOf("consent.dataProcessing" to "immutable"),
                                            )
                                        }
                                        consentDataProcessing = 0L
                                    }
                                    is PatchField.Value -> {
                                        if (current.consent_data_processing == 1L && !dp.value) {
                                            return@transactionWithResult PatchMeOutcome.ValidationFailed(
                                                mapOf("consent.dataProcessing" to "immutable"),
                                            )
                                        }
                                        consentDataProcessing = if (dp.value) 1L else 0L
                                    }
                                }
                                consentPublicProfile = applyBoolPatch(c.publicProfile, consentPublicProfile)
                                consentImageRights = applyBoolPatch(c.imageRights, consentImageRights)
                                consentWhatsapp = applyBoolPatch(c.whatsapp, consentWhatsapp)
                                consentSignedAt = when (val sa = c.signedAt) {
                                    PatchField.Absent -> consentSignedAt
                                    PatchField.Null -> null
                                    is PatchField.Value -> SessionService.formatUtcTimestamp(
                                        java.time.Instant.ofEpochSecond(sa.value.epochSeconds, sa.value.nanosecondsOfSecond.toLong()),
                                    )
                                }
                                consentSignedBy = applyStringPatch(c.signedBy, consentSignedBy)
                            }
                        }

                        val updatedRows = q.updateUserSelf(
                            nickname = nickname,
                            phoneNumber = phoneNumber,
                            aboutMe = aboutMe,
                            addressStreet = addressStreet,
                            addressPostalCode = addressPostalCode,
                            addressCity = addressCity,
                            addressProvince = addressProvince,
                            emergencyContactName = emergencyName,
                            emergencyContactRelationship = emergencyRelationship,
                            emergencyContactPhone = emergencyPhone,
                            sizeShirt = sizeShirt,
                            sizeTrousers = sizeTrousers,
                            preferredLocale = preferredLocale,
                            consentDataProcessing = consentDataProcessing,
                            consentPublicProfile = consentPublicProfile,
                            consentImageRights = consentImageRights,
                            consentWhatsapp = consentWhatsapp,
                            consentSignedAt = consentSignedAt,
                            consentSignedBy = consentSignedBy,
                            updatedAt = nowIso,
                            id = principal.userId,
                            expectedVersion = patch.version.toLong(),
                        ).value

                        if (updatedRows == 0L) {
                            PatchMeOutcome.VersionConflict
                        } else {
                            PatchMeOutcome.Updated
                        }
                    }
                }

                when (outcome) {
                    PatchMeOutcome.Updated -> {
                        call.respond(HttpStatusCode.OK, userSelfMapper.loadUserSelf(principal.userId))
                    }
                    PatchMeOutcome.NotFound -> throw AppException(
                        httpStatus = HttpStatusCode.NotFound,
                        errorCode = ErrorCodes.NOT_FOUND,
                        message = "Usuari no trobat.",
                    )
                    PatchMeOutcome.VersionConflict -> {
                        val currentUser = userSelfMapper.loadUserSelf(principal.userId)
                        val currentJson = TabalaJson.encodeToJsonElement(UserSelf.serializer(), currentUser)
                        throw AppException(
                            httpStatus = HttpStatusCode.Conflict,
                            errorCode = ErrorCodes.VERSION_CONFLICT,
                            message = "El registre ha sigut modificat. Torna a carregar i prova-ho de nou.",
                            current = currentJson,
                        )
                    }
                    is PatchMeOutcome.ValidationFailed -> throw AppException(
                        httpStatus = HttpStatusCode.UnprocessableEntity,
                        errorCode = ErrorCodes.VALIDATION_FAILED,
                        message = "Hi ha camps amb errors.",
                        fields = outcome.fields,
                    )
                }
            }

            route("/sessions") {
                get {
                    val principal = call.requireAuthPrincipal()
                    val sessions = sessionService.listActiveSessions(principal.userId, principal.sessionId)
                    call.respond(HttpStatusCode.OK, sessions)
                }

                delete("/{id}") {
                    val principal = call.requireAuthPrincipal()
                    val targetId = call.parameters["id"]?.takeIf { it.isNotBlank() }
                        ?: throw AppException(
                            httpStatus = HttpStatusCode.NotFound,
                            errorCode = ErrorCodes.NOT_FOUND,
                            message = "Sessió no trobada.",
                        )
                    val revoked = sessionService.revokeSessionForUser(targetId, principal.userId)
                    if (!revoked) {
                        throw AppException(
                            httpStatus = HttpStatusCode.NotFound,
                            errorCode = ErrorCodes.NOT_FOUND,
                            message = "Sessió no trobada.",
                        )
                    }
                    call.respond(HttpStatusCode.NoContent)
                }
            }
        }
    }
}

private fun parseJsonObjectOrThrow(raw: String): JsonObject {
    val element = try {
        TabalaJson.parseToJsonElement(raw)
    } catch (_: Exception) {
        throw AppException(
            httpStatus = HttpStatusCode.BadRequest,
            errorCode = ErrorCodes.INVALID_JSON,
            message = "El JSON de la petició no és vàlid.",
        )
    }
    return element as? JsonObject ?: throw AppException(
        httpStatus = HttpStatusCode.BadRequest,
        errorCode = ErrorCodes.INVALID_JSON,
        message = "El cos de la petició ha de ser un objecte JSON.",
    )
}

private fun applyStringPatch(field: PatchField<String>, current: String?): String? = when (field) {
    PatchField.Absent -> current
    PatchField.Null -> null
    is PatchField.Value -> FieldValidators.trimToNull(field.value)
}

private fun applyBoolPatch(field: PatchField<Boolean>, current: Long): Long = when (field) {
    PatchField.Absent -> current
    PatchField.Null -> 0L
    is PatchField.Value -> if (field.value) 1L else 0L
}

private fun mergeNestedString(
    rawObject: JsonObject?,
    key: String,
    incoming: String?,
    current: String?,
): String? = if (rawObject != null && key in rawObject) {
    FieldValidators.trimToNull(incoming)
} else {
    current
}
