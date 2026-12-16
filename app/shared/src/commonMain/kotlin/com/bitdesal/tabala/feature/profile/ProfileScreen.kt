package com.bitdesal.tabala.feature.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitdesal.tabala.api.MeResponse
import com.bitdesal.tabala.i18n.LocalLanguage
import com.bitdesal.tabala.i18n.LocalLanguageSyncing
import com.bitdesal.tabala.i18n.LocalSelectLanguage
import com.bitdesal.tabala.i18n.label
import com.bitdesal.tabala.model.UserSelf
import com.bitdesal.tabala.model.enums.PreferredLocale
import com.bitdesal.tabala.model.enums.Relationship
import com.bitdesal.tabala.model.enums.ShirtSize
import com.bitdesal.tabala.shell.toShellUserSummary
import com.bitdesal.tabala.ui.components.ErrorRetryBanner
import com.bitdesal.tabala.ui.components.LoadingState
import com.bitdesal.tabala.ui.components.SectionHeader
import com.bitdesal.tabala.ui.components.VersionConflictDialog
import com.bitdesal.tabala.ui.theme.TabalaColors
import com.bitdesal.tabala.util.DateTimeFormat
import org.jetbrains.compose.resources.stringResource
import tabala.app.shared.generated.resources.Res
import tabala.app.shared.generated.resources.action_save
import tabala.app.shared.generated.resources.profile_change_photo
import tabala.app.shared.generated.resources.profile_consent_image_rights
import tabala.app.shared.generated.resources.profile_consent_public_profile
import tabala.app.shared.generated.resources.profile_consent_whatsapp
import tabala.app.shared.generated.resources.profile_error_invalid_phone
import tabala.app.shared.generated.resources.profile_error_invalid_value
import tabala.app.shared.generated.resources.profile_error_max_length
import tabala.app.shared.generated.resources.profile_error_required
import tabala.app.shared.generated.resources.profile_export_button
import tabala.app.shared.generated.resources.profile_export_description
import tabala.app.shared.generated.resources.profile_export_downloading
import tabala.app.shared.generated.resources.profile_export_success
import tabala.app.shared.generated.resources.profile_export_title
import tabala.app.shared.generated.resources.profile_field_about_me
import tabala.app.shared.generated.resources.profile_field_city
import tabala.app.shared.generated.resources.profile_field_emergency_name
import tabala.app.shared.generated.resources.profile_field_emergency_phone
import tabala.app.shared.generated.resources.profile_field_emergency_relationship
import tabala.app.shared.generated.resources.profile_field_locale
import tabala.app.shared.generated.resources.profile_field_nickname
import tabala.app.shared.generated.resources.profile_field_phone
import tabala.app.shared.generated.resources.profile_field_postal_code
import tabala.app.shared.generated.resources.profile_field_province
import tabala.app.shared.generated.resources.profile_field_shirt_size
import tabala.app.shared.generated.resources.profile_field_street
import tabala.app.shared.generated.resources.profile_field_trousers_size
import tabala.app.shared.generated.resources.profile_option_none
import tabala.app.shared.generated.resources.profile_photo_coming_soon
import tabala.app.shared.generated.resources.profile_readonly_guardians
import tabala.app.shared.generated.resources.profile_readonly_hint
import tabala.app.shared.generated.resources.profile_readonly_joined_at
import tabala.app.shared.generated.resources.profile_readonly_last_names
import tabala.app.shared.generated.resources.profile_readonly_membership_type
import tabala.app.shared.generated.resources.profile_readonly_minor
import tabala.app.shared.generated.resources.profile_readonly_minor_yes
import tabala.app.shared.generated.resources.profile_readonly_name
import tabala.app.shared.generated.resources.profile_readonly_no_roles
import tabala.app.shared.generated.resources.profile_readonly_notes
import tabala.app.shared.generated.resources.profile_readonly_roles
import tabala.app.shared.generated.resources.profile_readonly_status
import tabala.app.shared.generated.resources.profile_save_success
import tabala.app.shared.generated.resources.profile_section_emergency
import tabala.app.shared.generated.resources.profile_section_personal
import tabala.app.shared.generated.resources.profile_section_privacy
import tabala.app.shared.generated.resources.profile_section_readonly
import tabala.app.shared.generated.resources.profile_subtitle
import tabala.app.shared.generated.resources.profile_title

private val TWO_COLUMN_BREAKPOINT = 840.dp
private val FORM_TWO_COL_BREAKPOINT = 560.dp

@Composable
fun ProfileScreen(
    me: MeResponse,
    viewModel: ProfileViewModel,
    onMeUpdated: (MeResponse) -> Unit,
    modifier: Modifier = Modifier,
    onChangePhoto: (() -> Unit)? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnMeUpdated by rememberUpdatedState(onMeUpdated)

    LaunchedEffect(me.user.id, me.user.version) {
        viewModel.bindMe(me)
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            if (event is ProfileEvent.MeUpdated) {
                currentOnMeUpdated(event.me)
            }
        }
    }

    ProfileScreenContent(
        state = state,
        fallbackMe = me,
        onNicknameChanged = viewModel::onNicknameChanged,
        onPhoneNumberChanged = viewModel::onPhoneNumberChanged,
        onAddressStreetChanged = viewModel::onAddressStreetChanged,
        onAddressPostalCodeChanged = viewModel::onAddressPostalCodeChanged,
        onAddressCityChanged = viewModel::onAddressCityChanged,
        onAddressProvinceChanged = viewModel::onAddressProvinceChanged,
        onAboutMeChanged = viewModel::onAboutMeChanged,
        onShirtSizeChanged = viewModel::onShirtSizeChanged,
        onTrousersSizeChanged = viewModel::onTrousersSizeChanged,
        onPreferredLocaleChanged = LocalSelectLanguage.current,
        onEmergencyContactNameChanged = viewModel::onEmergencyContactNameChanged,
        onEmergencyContactRelationshipChanged = viewModel::onEmergencyContactRelationshipChanged,
        onEmergencyContactPhoneChanged = viewModel::onEmergencyContactPhoneChanged,
        onPublicProfileChanged = viewModel::onPublicProfileChanged,
        onImageRightsChanged = viewModel::onImageRightsChanged,
        onWhatsappChanged = viewModel::onWhatsappChanged,
        onSave = viewModel::saveProfile,
        onExportData = viewModel::exportMyData,
        onReloadAfterConflict = viewModel::reloadAfterConflict,
        onDismissConflict = viewModel::dismissVersionConflict,
        onRetryLoad = viewModel::loadProfile,
        onChangePhoto = onChangePhoto,
        modifier = modifier,
    )
}

@Composable
internal fun ProfileScreenContent(
    state: ProfileUiState,
    fallbackMe: MeResponse,
    onNicknameChanged: (String) -> Unit,
    onPhoneNumberChanged: (String) -> Unit,
    onAddressStreetChanged: (String) -> Unit,
    onAddressPostalCodeChanged: (String) -> Unit,
    onAddressCityChanged: (String) -> Unit,
    onAddressProvinceChanged: (String) -> Unit,
    onAboutMeChanged: (String) -> Unit,
    onShirtSizeChanged: (ShirtSize?) -> Unit,
    onTrousersSizeChanged: (String) -> Unit,
    onPreferredLocaleChanged: (PreferredLocale) -> Unit,
    onEmergencyContactNameChanged: (String) -> Unit,
    onEmergencyContactRelationshipChanged: (Relationship?) -> Unit,
    onEmergencyContactPhoneChanged: (String) -> Unit,
    onPublicProfileChanged: (Boolean) -> Unit,
    onImageRightsChanged: (Boolean) -> Unit,
    onWhatsappChanged: (Boolean) -> Unit,
    onSave: () -> Unit,
    onExportData: () -> Unit,
    onReloadAfterConflict: () -> Unit,
    onDismissConflict: () -> Unit,
    onRetryLoad: () -> Unit,
    onChangePhoto: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val activeUser = (state.me ?: fallbackMe).user
    var showPhotoNotice by remember { mutableStateOf(false) }

    if (state.hasVersionConflict) {
        VersionConflictDialog(
            onReload = onReloadAfterConflict,
            onDismiss = onDismissConflict,
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        SectionHeader(
            title = stringResource(Res.string.profile_title),
            subtitle = stringResource(Res.string.profile_subtitle),
        )

        if (state.isLoading && state.me == null) {
            LoadingState()
            return@Column
        }

        if (state.error != null) {
            ErrorRetryBanner(
                message = resolveProfileErrorMessage(state.error),
                onRetry = onRetryLoad,
            )
        }

        if (state.saveSucceeded) {
            SuccessBanner(message = stringResource(Res.string.profile_save_success))
        }

        if (state.exportSucceeded) {
            SuccessBanner(message = stringResource(Res.string.profile_export_success))
        }

        if (showPhotoNotice) {
            Surface(
                color = TabalaColors.CreamHighlight,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, TabalaColors.Yellow),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(Res.string.profile_photo_coming_soon),
                    color = TabalaColors.InkPrimary,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }

        ProfileHeroBanner(
            user = activeUser,
            onChangePhoto = {
                if (onChangePhoto != null) {
                    onChangePhoto()
                } else {
                    showPhotoNotice = true
                }
            },
        )

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val isWide = maxWidth >= TWO_COLUMN_BREAKPOINT
            if (isWide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    ProfileEditableColumn(
                        state = state,
                        onNicknameChanged = onNicknameChanged,
                        onPhoneNumberChanged = onPhoneNumberChanged,
                        onAddressStreetChanged = onAddressStreetChanged,
                        onAddressPostalCodeChanged = onAddressPostalCodeChanged,
                        onAddressCityChanged = onAddressCityChanged,
                        onAddressProvinceChanged = onAddressProvinceChanged,
                        onAboutMeChanged = onAboutMeChanged,
                        onShirtSizeChanged = onShirtSizeChanged,
                        onTrousersSizeChanged = onTrousersSizeChanged,
                        onPreferredLocaleChanged = onPreferredLocaleChanged,
                        onEmergencyContactNameChanged = onEmergencyContactNameChanged,
                        onEmergencyContactRelationshipChanged = onEmergencyContactRelationshipChanged,
                        onEmergencyContactPhoneChanged = onEmergencyContactPhoneChanged,
                        onPublicProfileChanged = onPublicProfileChanged,
                        onImageRightsChanged = onImageRightsChanged,
                        onWhatsappChanged = onWhatsappChanged,
                        onSave = onSave,
                        onExportData = onExportData,
                        modifier = Modifier.weight(0.68f),
                    )
                    ReadOnlyInfoCard(
                        user = activeUser,
                        modifier = Modifier.weight(0.32f),
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    ProfileEditableColumn(
                        state = state,
                        onNicknameChanged = onNicknameChanged,
                        onPhoneNumberChanged = onPhoneNumberChanged,
                        onAddressStreetChanged = onAddressStreetChanged,
                        onAddressPostalCodeChanged = onAddressPostalCodeChanged,
                        onAddressCityChanged = onAddressCityChanged,
                        onAddressProvinceChanged = onAddressProvinceChanged,
                        onAboutMeChanged = onAboutMeChanged,
                        onShirtSizeChanged = onShirtSizeChanged,
                        onTrousersSizeChanged = onTrousersSizeChanged,
                        onPreferredLocaleChanged = onPreferredLocaleChanged,
                        onEmergencyContactNameChanged = onEmergencyContactNameChanged,
                        onEmergencyContactRelationshipChanged = onEmergencyContactRelationshipChanged,
                        onEmergencyContactPhoneChanged = onEmergencyContactPhoneChanged,
                        onPublicProfileChanged = onPublicProfileChanged,
                        onImageRightsChanged = onImageRightsChanged,
                        onWhatsappChanged = onWhatsappChanged,
                        onSave = onSave,
                        onExportData = onExportData,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    ReadOnlyInfoCard(
                        user = activeUser,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileHeroBanner(
    user: UserSelf,
    onChangePhoto: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalLanguage.current
    val summary = remember(user, locale) { user.toShellUserSummary(locale) }
    val badges = remember(user, locale) {
        buildList {
            user.account?.role?.label(locale)?.takeIf { it.isNotBlank() }?.let(::add)
            user.orgRoles.map { it.areaName }.distinct().forEach(::add)
        }
    }

    Surface(
        color = TabalaColors.Navy,
        shape = RoundedCornerShape(4.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(TabalaColors.Red),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = summary.initials,
                        color = TabalaColors.White,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = summary.displayName,
                        color = TabalaColors.White,
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    if (!user.nickname.isNullOrBlank()) {
                        Text(
                            text = "«${user.nickname}»",
                            color = TabalaColors.White.copy(alpha = 0.85f),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    if (badges.isNotEmpty()) {
                        Spacer(Modifier.height(2.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            badges.forEach { badge ->
                                Surface(
                                    color = TabalaColors.White,
                                    shape = RoundedCornerShape(3.dp),
                                ) {
                                    Text(
                                        text = badge,
                                        color = TabalaColors.Navy,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onChangePhoto,
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(1.dp, TabalaColors.White.copy(alpha = 0.75f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = TabalaColors.White),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
            ) {
                Text(
                    text = stringResource(Res.string.profile_change_photo),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun ProfileEditableColumn(
    state: ProfileUiState,
    onNicknameChanged: (String) -> Unit,
    onPhoneNumberChanged: (String) -> Unit,
    onAddressStreetChanged: (String) -> Unit,
    onAddressPostalCodeChanged: (String) -> Unit,
    onAddressCityChanged: (String) -> Unit,
    onAddressProvinceChanged: (String) -> Unit,
    onAboutMeChanged: (String) -> Unit,
    onShirtSizeChanged: (ShirtSize?) -> Unit,
    onTrousersSizeChanged: (String) -> Unit,
    onPreferredLocaleChanged: (PreferredLocale) -> Unit,
    onEmergencyContactNameChanged: (String) -> Unit,
    onEmergencyContactRelationshipChanged: (Relationship?) -> Unit,
    onEmergencyContactPhoneChanged: (String) -> Unit,
    onPublicProfileChanged: (Boolean) -> Unit,
    onImageRightsChanged: (Boolean) -> Unit,
    onWhatsappChanged: (Boolean) -> Unit,
    onSave: () -> Unit,
    onExportData: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalLanguage.current
    BoxWithConstraints(modifier = modifier) {
        val twoColumns = maxWidth >= FORM_TWO_COL_BREAKPOINT

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Card 1: Informació personal
            ProfileFormCard(title = stringResource(Res.string.profile_section_personal)) {
                ResponsivePair(
                    twoColumns = twoColumns,
                    first = {
                        LabeledTextField(
                            label = stringResource(Res.string.profile_field_nickname),
                            value = state.nickname,
                            onValueChange = onNicknameChanged,
                            errorCode = state.fieldErrors["nickname"],
                        )
                    },
                    second = {
                        LabeledTextField(
                            label = stringResource(Res.string.profile_field_phone),
                            value = state.phoneNumber,
                            onValueChange = onPhoneNumberChanged,
                            errorCode = state.fieldErrors["phoneNumber"],
                        )
                    },
                )

                LabeledTextField(
                    label = stringResource(Res.string.profile_field_street),
                    value = state.addressStreet,
                    onValueChange = onAddressStreetChanged,
                    errorCode = state.fieldErrors["address.street"],
                )

                ResponsivePair(
                    twoColumns = twoColumns,
                    first = {
                        LabeledTextField(
                            label = stringResource(Res.string.profile_field_postal_code),
                            value = state.addressPostalCode,
                            onValueChange = onAddressPostalCodeChanged,
                            errorCode = state.fieldErrors["address.postalCode"],
                        )
                    },
                    second = {
                        LabeledTextField(
                            label = stringResource(Res.string.profile_field_city),
                            value = state.addressCity,
                            onValueChange = onAddressCityChanged,
                            errorCode = state.fieldErrors["address.city"],
                        )
                    },
                )

                LabeledTextField(
                    label = stringResource(Res.string.profile_field_province),
                    value = state.addressProvince,
                    onValueChange = onAddressProvinceChanged,
                    errorCode = state.fieldErrors["address.province"],
                )

                LabeledTextField(
                    label = stringResource(Res.string.profile_field_about_me),
                    value = state.aboutMe,
                    onValueChange = onAboutMeChanged,
                    errorCode = state.fieldErrors["aboutMe"],
                    singleLine = false,
                    minLines = 3,
                )

                ResponsivePair(
                    twoColumns = twoColumns,
                    first = {
                        NullableEnumDropdownField(
                            label = stringResource(Res.string.profile_field_shirt_size),
                            selected = state.shirtSize,
                            options = ShirtSize.entries,
                            optionLabel = { it.label(locale) },
                            noneLabel = stringResource(Res.string.profile_option_none),
                            onSelect = onShirtSizeChanged,
                        )
                    },
                    second = {
                        LabeledTextField(
                            label = stringResource(Res.string.profile_field_trousers_size),
                            value = state.trousersSize,
                            onValueChange = onTrousersSizeChanged,
                            errorCode = state.fieldErrors["sizes.trousers"],
                        )
                    },
                )

                ResponsivePair(
                    twoColumns = twoColumns,
                    first = {
                        EnumDropdownField(
                            label = stringResource(Res.string.profile_field_locale),
                            selected = locale,
                            options = PreferredLocale.entries,
                            optionLabel = { it.label(locale) },
                            onSelect = onPreferredLocaleChanged,
                        )
                    },
                )
            }

            // Card 2: Contacte i emergència
            ProfileFormCard(title = stringResource(Res.string.profile_section_emergency)) {
                ResponsivePair(
                    twoColumns = twoColumns,
                    first = {
                        LabeledTextField(
                            label = stringResource(Res.string.profile_field_emergency_name),
                            value = state.emergencyContactName,
                            onValueChange = onEmergencyContactNameChanged,
                            errorCode = state.fieldErrors["emergencyContact.name"],
                        )
                    },
                    second = {
                        NullableEnumDropdownField(
                            label = stringResource(Res.string.profile_field_emergency_relationship),
                            selected = state.emergencyContactRelationship,
                            options = Relationship.entries,
                            optionLabel = { it.label(locale) },
                            noneLabel = stringResource(Res.string.profile_option_none),
                            onSelect = onEmergencyContactRelationshipChanged,
                        )
                    },
                )

                ResponsivePair(
                    twoColumns = twoColumns,
                    first = {
                        LabeledTextField(
                            label = stringResource(Res.string.profile_field_emergency_phone),
                            value = state.emergencyContactPhone,
                            onValueChange = onEmergencyContactPhoneChanged,
                            errorCode = state.fieldErrors["emergencyContact.phone"],
                        )
                    },
                    second = { Spacer(Modifier.fillMaxWidth()) },
                )
            }

            // Card 3: Privacitat i dades
            ProfileFormCard(title = stringResource(Res.string.profile_section_privacy)) {
                ResponsivePair(
                    twoColumns = twoColumns,
                    first = {
                        ConsentSwitchRow(
                            label = stringResource(Res.string.profile_consent_public_profile),
                            checked = state.publicProfile,
                            onCheckedChange = onPublicProfileChanged,
                        )
                    },
                    second = {
                        ConsentSwitchRow(
                            label = stringResource(Res.string.profile_consent_image_rights),
                            checked = state.imageRights,
                            onCheckedChange = onImageRightsChanged,
                        )
                    },
                )
                ConsentSwitchRow(
                    label = stringResource(Res.string.profile_consent_whatsapp),
                    checked = state.whatsapp,
                    onCheckedChange = onWhatsappChanged,
                )

                RgpdExportCallout(
                    isExporting = state.isExporting,
                    onExportData = onExportData,
                )
            }

            // Right-aligned red DESA CTA
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Button(
                    onClick = onSave,
                    enabled = !state.isSaving && !LocalLanguageSyncing.current,
                    shape = RoundedCornerShape(4.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TabalaColors.Red,
                        contentColor = TabalaColors.White,
                    ),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                ) {
                    if (state.isSaving) {
                        CircularProgressIndicator(
                            color = TabalaColors.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        text = stringResource(Res.string.action_save),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RgpdExportCallout(
    isExporting: Boolean,
    onExportData: () -> Unit,
) {
    Surface(
        color = TabalaColors.SurfaceMuted,
        shape = RoundedCornerShape(4.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(TabalaColors.Navy),
            )
            FlowRow(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(Res.string.profile_export_title),
                        color = TabalaColors.InkPrimary,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = stringResource(Res.string.profile_export_description),
                        color = TabalaColors.InkSecondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Spacer(Modifier.width(12.dp))
                OutlinedButton(
                    onClick = onExportData,
                    enabled = !isExporting,
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, TabalaColors.BorderLight),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = TabalaColors.White,
                        contentColor = TabalaColors.InkPrimary,
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    if (isExporting) {
                        CircularProgressIndicator(
                            color = TabalaColors.Navy,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        text = stringResource(
                            if (isExporting) {
                                Res.string.profile_export_downloading
                            } else {
                                Res.string.profile_export_button
                            },
                        ),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun ReadOnlyInfoCard(
    user: UserSelf,
    modifier: Modifier = Modifier,
) {
    val locale = LocalLanguage.current
    val rolesText = remember(user.orgRoles) {
        if (user.orgRoles.isEmpty()) {
            null
        } else {
            user.orgRoles.joinToString(" · ") { it.name }
        }
    }

    Surface(
        color = TabalaColors.SurfaceMuted,
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, TabalaColors.BorderLight),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(TabalaColors.Yellow),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(Res.string.profile_section_readonly),
                        color = TabalaColors.InkPrimary,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    )
                    Text(
                        text = stringResource(Res.string.profile_readonly_hint),
                        color = TabalaColors.InkSecondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                HorizontalDivider(color = TabalaColors.BorderLight)

                ReadOnlyFieldRow(
                    label = stringResource(Res.string.profile_readonly_name),
                    value = user.name,
                )
                ReadOnlyFieldRow(
                    label = stringResource(Res.string.profile_readonly_last_names),
                    value = user.lastNames?.takeIf { it.isNotBlank() } ?: "—",
                )
                user.joinedAt?.let { joinedAt ->
                    ReadOnlyFieldRow(
                        label = stringResource(Res.string.profile_readonly_joined_at),
                        value = DateTimeFormat.formatShortDate(joinedAt, locale),
                    )
                }
                if (user.isMinor) {
                    ReadOnlyFieldRow(
                        label = stringResource(Res.string.profile_readonly_minor),
                        value = stringResource(Res.string.profile_readonly_minor_yes),
                    )
                }
                ReadOnlyFieldRow(
                    label = stringResource(Res.string.profile_readonly_status),
                    value = user.status.label(locale),
                )
                ReadOnlyFieldRow(
                    label = stringResource(Res.string.profile_readonly_membership_type),
                    value = user.membershipType?.label(locale) ?: "—",
                )
                ReadOnlyFieldRow(
                    label = stringResource(Res.string.profile_readonly_roles),
                    value = rolesText ?: stringResource(Res.string.profile_readonly_no_roles),
                    showDivider = !user.notes.isNullOrBlank() || (user.isMinor && user.guardians.isNotEmpty()),
                )

                if (!user.notes.isNullOrBlank()) {
                    ReadOnlyFieldRow(
                        label = stringResource(Res.string.profile_readonly_notes),
                        value = user.notes.orEmpty(),
                        showDivider = user.isMinor && user.guardians.isNotEmpty(),
                    )
                }

                if (user.isMinor && user.guardians.isNotEmpty()) {
                    val guardiansSummary = user.guardians.joinToString("\n") { guardian ->
                        val parts = buildList {
                            add(guardian.name)
                            guardian.relationship?.let { add(it.label(locale)) }
                            guardian.phone?.takeIf { it.isNotBlank() }?.let(::add)
                            guardian.email?.takeIf { it.isNotBlank() }?.let(::add)
                        }
                        parts.joinToString(" · ")
                    }
                    ReadOnlyFieldRow(
                        label = stringResource(Res.string.profile_readonly_guardians),
                        value = guardiansSummary,
                        showDivider = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun ReadOnlyFieldRow(
    label: String,
    value: String,
    showDivider: Boolean = true,
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = label,
            color = TabalaColors.InkSecondary,
            style = MaterialTheme.typography.labelSmall,
        )
        Text(
            text = value,
            color = TabalaColors.InkPrimary,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
        )
        if (showDivider) {
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = TabalaColors.BorderLight)
        }
    }
}

@Composable
private fun ProfileFormCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        color = TabalaColors.White,
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, TabalaColors.BorderLight),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = title,
                color = TabalaColors.InkPrimary,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
            )
            HorizontalDivider(color = TabalaColors.BorderLight)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                content()
            }
        }
    }
}

@Composable
private fun ResponsivePair(
    twoColumns: Boolean,
    first: @Composable () -> Unit,
    second: (@Composable () -> Unit)? = null,
) {
    when {
        twoColumns && second != null -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(modifier = Modifier.weight(1f)) { first() }
                Box(modifier = Modifier.weight(1f)) { second() }
            }
        }
        twoColumns -> first()
        else -> {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                first()
                second?.invoke()
            }
        }
    }
}

@Composable
private fun LabeledTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    errorCode: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = label,
            color = TabalaColors.InkPrimary,
            style = MaterialTheme.typography.titleSmall,
        )
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            minLines = minLines,
            isError = errorCode != null,
            supportingText = if (errorCode != null) {
                {
                    Text(
                        text = resolveFieldErrorMessage(errorCode),
                        color = TabalaColors.Red,
                    )
                }
            } else {
                null
            },
            colors = profileOutlinedTextFieldColors(),
            shape = RoundedCornerShape(4.dp),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> EnumDropdownField(
    label: String,
    selected: T,
    options: List<T>,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = label,
            color = TabalaColors.InkPrimary,
            style = MaterialTheme.typography.titleSmall,
        )
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = !expanded },
            modifier = Modifier.fillMaxWidth(),
        ) {
            OutlinedTextField(
                value = optionLabel(selected),
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                colors = profileOutlinedTextFieldColors(),
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth(),
            )
            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                containerColor = TabalaColors.White,
            ) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(optionLabel(option), color = TabalaColors.InkPrimary) },
                        onClick = {
                            onSelect(option)
                            expanded = false
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> NullableEnumDropdownField(
    label: String,
    selected: T?,
    options: List<T>,
    optionLabel: (T) -> String,
    noneLabel: String,
    onSelect: (T?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = label,
            color = TabalaColors.InkPrimary,
            style = MaterialTheme.typography.titleSmall,
        )
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = !expanded },
            modifier = Modifier.fillMaxWidth(),
        ) {
            OutlinedTextField(
                value = selected?.let(optionLabel) ?: noneLabel,
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                colors = profileOutlinedTextFieldColors(),
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth(),
            )
            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                containerColor = TabalaColors.White,
            ) {
                DropdownMenuItem(
                    text = { Text(noneLabel, color = TabalaColors.InkSecondary) },
                    onClick = {
                        onSelect(null)
                        expanded = false
                    },
                )
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(optionLabel(option), color = TabalaColors.InkPrimary) },
                        onClick = {
                            onSelect(option)
                            expanded = false
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun resolveFieldErrorMessage(code: String): String = when (code) {
    "required" -> stringResource(Res.string.profile_error_required)
    "max_length" -> stringResource(Res.string.profile_error_max_length)
    "invalid_phone" -> stringResource(Res.string.profile_error_invalid_phone)
    else -> stringResource(Res.string.profile_error_invalid_value)
}
