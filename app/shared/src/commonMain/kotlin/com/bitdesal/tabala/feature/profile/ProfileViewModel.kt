package com.bitdesal.tabala.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.MeExportResponse
import com.bitdesal.tabala.api.MeResponse
import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.api.client.ApiClientException
import com.bitdesal.tabala.model.EmergencyContact
import com.bitdesal.tabala.model.PostalAddress
import com.bitdesal.tabala.model.UserConsentPatch
import com.bitdesal.tabala.model.UserPatchMe
import com.bitdesal.tabala.model.UserSelf
import com.bitdesal.tabala.model.UserSizes
import com.bitdesal.tabala.model.enums.Relationship
import com.bitdesal.tabala.model.enums.ShirtSize
import com.bitdesal.tabala.platform.downloadBytes
import com.bitdesal.tabala.util.DateTimeFormat
import com.bitdesal.tabala.validation.FieldValidators
import com.bitdesal.tabala.validation.UserValidator
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json

private const val EXPORT_JSON_MIME_TYPE = "application/json;charset=utf-8"

@OptIn(ExperimentalSerializationApi::class)
private val ExportPrettyJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    prettyPrint = true
}

sealed interface ProfileError {
    data object LoadFailed : ProfileError
    data object SaveFailed : ProfileError
    data object ExportFailed : ProfileError
    data class ApiMessage(val code: String) : ProfileError
}

sealed interface ProfileEvent {
    data class MeUpdated(val me: MeResponse) : ProfileEvent
    data object ProfileSaved : ProfileEvent
    data class ExportDownloaded(val filename: String) : ProfileEvent
}

data class ProfileUiState(
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val isExporting: Boolean = false,
    val me: MeResponse? = null,
    // Editable profile fields (§5.4)
    val nickname: String = "",
    val phoneNumber: String = "",
    val addressStreet: String = "",
    val addressPostalCode: String = "",
    val addressCity: String = "",
    val addressProvince: String = "",
    val aboutMe: String = "",
    val shirtSize: ShirtSize? = null,
    val trousersSize: String = "",
    val emergencyContactName: String = "",
    val emergencyContactRelationship: Relationship? = null,
    val emergencyContactPhone: String = "",
    val publicProfile: Boolean = false,
    val imageRights: Boolean = false,
    val whatsapp: Boolean = false,
    // Initial consent setup fields (/consent-setup)
    val setupDataProcessingAccepted: Boolean = false,
    val setupSignedBy: String = "",
    val setupPublicProfile: Boolean = false,
    val setupImageRights: Boolean = false,
    val setupWhatsapp: Boolean = false,
    // Feedback & concurrency
    val fieldErrors: Map<String, String> = emptyMap(),
    val error: ProfileError? = null,
    val hasVersionConflict: Boolean = false,
    val saveSucceeded: Boolean = false,
    val exportSucceeded: Boolean = false,
) {
    val canSubmitConsentSetup: Boolean
        get() = setupDataProcessingAccepted && setupSignedBy.trim().isNotEmpty() && !isSaving
}

class ProfileViewModel(
    private val repository: ProfileRepository,
    private val downloadFile: (filename: String, mimeType: String, bytes: ByteArray) -> Unit = ::downloadBytes,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProfileUiState())
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<ProfileEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<ProfileEvent> = _events.asSharedFlow()

    /** A language-only write advances the baseline without touching the profile or consent draft. */
    fun bindMe(me: MeResponse, forceReset: Boolean = false) {
        _uiState.update { state ->
            val previous = state.me?.user
            val user = me.user
            when {
                forceReset || previous == null || previous.id != user.id -> ProfileUiState().withLoadedMe(me)
                user.version <= previous.version -> state
                previous.copy(
                    preferredLocale = user.preferredLocale,
                    updatedAt = user.updatedAt,
                    version = user.version,
                ) == user -> state.copy(me = me)
                // An external edit surfaced during a sync retry. Never silently rebase dirty fields.
                state.hasDraft(previous) -> state.copy(hasVersionConflict = true)
                else -> state.withLoadedMe(me)
            }
        }
    }

    fun loadProfile() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null, hasVersionConflict = false) }
            try {
                val me = repository.getMe()
                _uiState.update { it.withLoadedMe(me) }
                _events.tryEmit(ProfileEvent.MeUpdated(me))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (apiEx: ApiClientException) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = ProfileError.ApiMessage(apiEx.errorResponse.code),
                    )
                }
            } catch (_: Exception) {
                _uiState.update { it.copy(isLoading = false, error = ProfileError.LoadFailed) }
            }
        }
    }

    fun onNicknameChanged(value: String) = updateField("nickname") { copy(nickname = value) }
    fun onPhoneNumberChanged(value: String) = updateField("phoneNumber") { copy(phoneNumber = value) }
    fun onAddressStreetChanged(value: String) = updateField("address.street") { copy(addressStreet = value) }
    fun onAddressPostalCodeChanged(value: String) = updateField("address.postalCode") { copy(addressPostalCode = value) }
    fun onAddressCityChanged(value: String) = updateField("address.city") { copy(addressCity = value) }
    fun onAddressProvinceChanged(value: String) = updateField("address.province") { copy(addressProvince = value) }
    fun onAboutMeChanged(value: String) = updateField("aboutMe") { copy(aboutMe = value) }
    fun onShirtSizeChanged(value: ShirtSize?) = updateField("sizes.shirt") { copy(shirtSize = value) }
    fun onTrousersSizeChanged(value: String) = updateField("sizes.trousers") { copy(trousersSize = value) }
    fun onEmergencyContactNameChanged(value: String) = updateField("emergencyContact.name") { copy(emergencyContactName = value) }
    fun onEmergencyContactRelationshipChanged(value: Relationship?) =
        updateField("emergencyContact.relationship") { copy(emergencyContactRelationship = value) }
    fun onEmergencyContactPhoneChanged(value: String) =
        updateField("emergencyContact.phone") { copy(emergencyContactPhone = value) }
    fun onPublicProfileChanged(value: Boolean) = updateField("consent.publicProfile") { copy(publicProfile = value) }
    fun onImageRightsChanged(value: Boolean) = updateField("consent.imageRights") { copy(imageRights = value) }
    fun onWhatsappChanged(value: Boolean) = updateField("consent.whatsapp") { copy(whatsapp = value) }

    fun onSetupDataProcessingChanged(value: Boolean) =
        updateField("consent.dataProcessing") { copy(setupDataProcessingAccepted = value) }

    fun onSetupSignedByChanged(value: String) =
        updateField("consent.signedBy") { copy(setupSignedBy = value) }

    fun onSetupPublicProfileChanged(value: Boolean) =
        updateField("consent.publicProfile") { copy(setupPublicProfile = value) }

    fun onSetupImageRightsChanged(value: Boolean) =
        updateField("consent.imageRights") { copy(setupImageRights = value) }

    fun onSetupWhatsappChanged(value: Boolean) =
        updateField("consent.whatsapp") { copy(setupWhatsapp = value) }

    fun dismissVersionConflict() {
        _uiState.update { it.copy(hasVersionConflict = false) }
    }

    fun reloadAfterConflict() {
        loadProfile()
    }

    fun clearFeedback() {
        _uiState.update { it.copy(saveSucceeded = false, exportSucceeded = false, error = null) }
    }

    fun submitConsentSetup() {
        val state = _uiState.value
        val currentUser = state.me?.user ?: return
        val errors = mutableMapOf<String, String>()
        if (!state.setupDataProcessingAccepted) {
            errors["consent.dataProcessing"] = "required"
        }
        val trimmedSigner = state.setupSignedBy.trim()
        if (trimmedSigner.isEmpty()) {
            errors["consent.signedBy"] = "required"
        }
        if (errors.isNotEmpty()) {
            _uiState.update { it.copy(fieldErrors = errors, error = null) }
            return
        }

        val patch = UserPatchMe(
            version = currentUser.version,
            consent = PatchField.Value(
                UserConsentPatch(
                    dataProcessing = PatchField.Value(true),
                    publicProfile = PatchField.Value(state.setupPublicProfile),
                    imageRights = PatchField.Value(state.setupImageRights),
                    whatsapp = PatchField.Value(state.setupWhatsapp),
                    signedBy = PatchField.Value(trimmedSigner),
                ),
            ),
        )
        submitPatch(patch, isConsentSetup = true)
    }

    fun saveProfile() {
        val state = _uiState.value
        val currentUser = state.me?.user ?: return
        val patch = buildProfilePatch(currentUser, state)
        val validation = UserValidator.validatePatchMe(patch)
        if (!validation.isValid) {
            _uiState.update {
                it.copy(
                    fieldErrors = validation.errors,
                    error = null,
                    saveSucceeded = false,
                )
            }
            return
        }
        submitPatch(patch, isConsentSetup = false)
    }

    fun exportMyData() {
        if (_uiState.value.isExporting) return
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true, error = null, exportSucceeded = false) }
            try {
                val export: MeExportResponse = repository.exportMe()
                val filename = buildExportFilename(export)
                val payloadBytes = ExportPrettyJson.encodeToString(MeExportResponse.serializer(), export)
                    .encodeToByteArray()
                downloadFile(filename, EXPORT_JSON_MIME_TYPE, payloadBytes)
                _uiState.update { it.copy(isExporting = false, exportSucceeded = true, error = null) }
                _events.tryEmit(ProfileEvent.ExportDownloaded(filename))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (apiEx: ApiClientException) {
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        error = ProfileError.ApiMessage(apiEx.errorResponse.code),
                    )
                }
            } catch (_: Exception) {
                _uiState.update { it.copy(isExporting = false, error = ProfileError.ExportFailed) }
            }
        }
    }

    private fun submitPatch(patch: UserPatchMe, isConsentSetup: Boolean) {
        if (_uiState.value.isSaving) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSaving = true,
                    error = null,
                    fieldErrors = emptyMap(),
                    hasVersionConflict = false,
                    saveSucceeded = false,
                )
            }
            try {
                val updatedMe = repository.patchMe(patch)
                _uiState.update {
                    it.withLoadedMe(updatedMe).copy(
                        saveSucceeded = !isConsentSetup,
                    )
                }
                _events.tryEmit(ProfileEvent.MeUpdated(updatedMe))
                if (!isConsentSetup) {
                    _events.tryEmit(ProfileEvent.ProfileSaved)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (apiEx: ApiClientException) {
                handlePatchApiError(apiEx)
            } catch (_: Exception) {
                _uiState.update { it.copy(isSaving = false, error = ProfileError.SaveFailed) }
            }
        }
    }

    private fun handlePatchApiError(apiEx: ApiClientException) {
        if (apiEx.status == HttpStatusCode.Conflict || apiEx.errorResponse.code == ErrorCodes.VERSION_CONFLICT) {
            _uiState.update {
                it.copy(
                    isSaving = false,
                    hasVersionConflict = true,
                    error = null,
                )
            }
            return
        }
        val fields = apiEx.errorResponse.fields.orEmpty()
        if (apiEx.status == HttpStatusCode.UnprocessableEntity && fields.isNotEmpty()) {
            _uiState.update {
                it.copy(
                    isSaving = false,
                    fieldErrors = fields,
                    error = null,
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                isSaving = false,
                error = ProfileError.ApiMessage(apiEx.errorResponse.code),
            )
        }
    }

    private fun updateField(fieldKey: String, transform: ProfileUiState.() -> ProfileUiState) {
        _uiState.update { state ->
            state.transform().copy(
                fieldErrors = state.fieldErrors - fieldKey,
                saveSucceeded = false,
                error = null,
            )
        }
    }

    companion object {
        internal fun buildExportFilename(export: MeExportResponse): String {
            val localDate = DateTimeFormat.toMadridLocalDateTime(export.exportedAt).date
            val month = (localDate.month.ordinal + 1).toString().padStart(2, '0')
            val day = localDate.day.toString().padStart(2, '0')
            return "muixeranga-dades-${localDate.year}-$month-$day.json"
        }

        internal fun normalizePhoneInput(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            return FieldValidators.normalizeEsPhone(trimmed) ?: trimmed
        }

        internal fun buildProfilePatch(current: UserSelf, state: ProfileUiState): UserPatchMe {
            val normalizedNickname = FieldValidators.trimToNull(state.nickname)
            val normalizedPhone = normalizePhoneInput(state.phoneNumber)
            val normalizedAboutMe = FieldValidators.trimToNull(state.aboutMe)

            val nextAddress = PostalAddress(
                street = FieldValidators.trimToNull(state.addressStreet),
                postalCode = FieldValidators.trimToNull(state.addressPostalCode),
                city = FieldValidators.trimToNull(state.addressCity),
                province = FieldValidators.trimToNull(state.addressProvince),
            ).takeIf { it.street != null || it.postalCode != null || it.city != null || it.province != null }

            val nextSizes = UserSizes(
                shirt = state.shirtSize,
                trousers = FieldValidators.trimToNull(state.trousersSize),
            ).takeIf { it.shirt != null || it.trousers != null }

            val nextEmergency = EmergencyContact(
                name = FieldValidators.trimToNull(state.emergencyContactName),
                relationship = state.emergencyContactRelationship,
                phone = normalizePhoneInput(state.emergencyContactPhone),
            ).takeIf { it.name != null || it.relationship != null || it.phone != null }

            val publicProfilePatch = if (state.publicProfile != current.consent.publicProfile) {
                PatchField.Value(state.publicProfile)
            } else {
                PatchField.Absent
            }
            val imageRightsPatch = if (state.imageRights != current.consent.imageRights) {
                PatchField.Value(state.imageRights)
            } else {
                PatchField.Absent
            }
            val whatsappPatch = if (state.whatsapp != current.consent.whatsapp) {
                PatchField.Value(state.whatsapp)
            } else {
                PatchField.Absent
            }

            val consentPatch = if (
                publicProfilePatch !is PatchField.Absent ||
                imageRightsPatch !is PatchField.Absent ||
                whatsappPatch !is PatchField.Absent
            ) {
                PatchField.Value(
                    UserConsentPatch(
                        publicProfile = publicProfilePatch,
                        imageRights = imageRightsPatch,
                        whatsapp = whatsappPatch,
                    ),
                )
            } else {
                PatchField.Absent
            }

            return UserPatchMe(
                version = current.version,
                nickname = diffNullable(normalizedNickname, current.nickname),
                phoneNumber = diffNullable(normalizedPhone, current.phoneNumber),
                aboutMe = diffNullable(normalizedAboutMe, current.aboutMe),
                address = diffNullable(nextAddress, current.address),
                emergencyContact = diffNullable(nextEmergency, current.emergencyContact),
                sizes = diffNullable(nextSizes, current.sizes),
                consent = consentPatch,
            )
        }

        private fun <T> diffNullable(next: T?, current: T?): PatchField<T> = when {
            next == current -> PatchField.Absent
            next == null -> PatchField.Null
            else -> PatchField.Value(next)
        }
    }
}

private fun ProfileUiState.hasDraft(user: UserSelf): Boolean {
    val baseline = ProfileUiState().withLoadedMe(requireNotNull(me))
    return ProfileViewModel.buildProfilePatch(user, this) != ProfileViewModel.buildProfilePatch(user, baseline) ||
        setupDataProcessingAccepted != baseline.setupDataProcessingAccepted || setupSignedBy != baseline.setupSignedBy ||
        setupPublicProfile != baseline.setupPublicProfile || setupImageRights != baseline.setupImageRights ||
        setupWhatsapp != baseline.setupWhatsapp
}

private fun ProfileUiState.withLoadedMe(me: MeResponse): ProfileUiState {
    val user = me.user
    val fullName = listOfNotNull(
        user.name.takeIf { it.isNotBlank() },
        user.lastNames?.takeIf { it.isNotBlank() },
    ).joinToString(" ")
    val defaultSigner = when {
        !user.consent.signedBy.isNullOrBlank() -> user.consent.signedBy.orEmpty()
        user.isMinor -> user.guardians.firstOrNull()?.name.orEmpty()
        else -> fullName
    }
    return copy(
        isLoading = false,
        isSaving = false,
        me = me,
        nickname = user.nickname.orEmpty(),
        phoneNumber = user.phoneNumber.orEmpty(),
        addressStreet = user.address?.street.orEmpty(),
        addressPostalCode = user.address?.postalCode.orEmpty(),
        addressCity = user.address?.city.orEmpty(),
        addressProvince = user.address?.province.orEmpty(),
        aboutMe = user.aboutMe.orEmpty(),
        shirtSize = user.sizes?.shirt,
        trousersSize = user.sizes?.trousers.orEmpty(),
        emergencyContactName = user.emergencyContact?.name.orEmpty(),
        emergencyContactRelationship = user.emergencyContact?.relationship,
        emergencyContactPhone = user.emergencyContact?.phone.orEmpty(),
        publicProfile = user.consent.publicProfile,
        imageRights = user.consent.imageRights,
        whatsapp = user.consent.whatsapp,
        setupDataProcessingAccepted = user.consent.dataProcessing,
        setupSignedBy = defaultSigner,
        setupPublicProfile = user.consent.publicProfile,
        setupImageRights = user.consent.imageRights,
        setupWhatsapp = user.consent.whatsapp,
        fieldErrors = emptyMap(),
        error = null,
        hasVersionConflict = false,
    )
}
