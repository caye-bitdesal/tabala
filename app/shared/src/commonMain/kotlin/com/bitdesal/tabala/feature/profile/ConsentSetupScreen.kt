package com.bitdesal.tabala.feature.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitdesal.tabala.api.MeResponse
import com.bitdesal.tabala.di.DEFAULT_PRIVACY_POLICY_URL
import com.bitdesal.tabala.i18n.LocalLanguageSyncing
import com.bitdesal.tabala.i18n.localizedError
import com.bitdesal.tabala.ui.components.ErrorRetryBanner
import com.bitdesal.tabala.ui.components.VersionConflictDialog
import com.bitdesal.tabala.ui.theme.TabalaColors
import com.bitdesal.tabala.ui.theme.TabalaIcons
import org.jetbrains.compose.resources.stringResource
import tabala.app.shared.generated.resources.Res
import tabala.app.shared.generated.resources.consent_setup_accept_label
import tabala.app.shared.generated.resources.consent_setup_minor_hint
import tabala.app.shared.generated.resources.consent_setup_optional_heading
import tabala.app.shared.generated.resources.consent_setup_privacy_link
import tabala.app.shared.generated.resources.consent_setup_signed_by_hint
import tabala.app.shared.generated.resources.consent_setup_signed_by_label
import tabala.app.shared.generated.resources.consent_setup_submit
import tabala.app.shared.generated.resources.consent_setup_submitting
import tabala.app.shared.generated.resources.consent_setup_subtitle
import tabala.app.shared.generated.resources.consent_setup_title
import tabala.app.shared.generated.resources.profile_consent_image_rights
import tabala.app.shared.generated.resources.profile_consent_public_profile
import tabala.app.shared.generated.resources.profile_consent_whatsapp
import tabala.app.shared.generated.resources.profile_error_required
import tabala.app.shared.generated.resources.profile_export_button
import tabala.app.shared.generated.resources.profile_export_downloading
import tabala.app.shared.generated.resources.profile_export_error
import tabala.app.shared.generated.resources.profile_export_success
import tabala.app.shared.generated.resources.profile_load_error
import tabala.app.shared.generated.resources.profile_save_error
import tabala.app.shared.generated.resources.section_kicker
import tabala.app.shared.generated.resources.user_menu_logout

private val SETUP_CARD_MAX_WIDTH = 620.dp

@Composable
fun ConsentSetupScreen(
    me: MeResponse,
    viewModel: ProfileViewModel,
    onMeUpdated: (MeResponse) -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
    privacyPolicyUrl: String = DEFAULT_PRIVACY_POLICY_URL,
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

    ConsentSetupContent(
        state = state,
        isMinor = (state.me ?: me).user.isMinor,
        privacyPolicyUrl = privacyPolicyUrl,
        onDataProcessingChanged = viewModel::onSetupDataProcessingChanged,
        onSignedByChanged = viewModel::onSetupSignedByChanged,
        onPublicProfileChanged = viewModel::onSetupPublicProfileChanged,
        onImageRightsChanged = viewModel::onSetupImageRightsChanged,
        onWhatsappChanged = viewModel::onSetupWhatsappChanged,
        onSubmit = viewModel::submitConsentSetup,
        onExportData = viewModel::exportMyData,
        onReloadAfterConflict = viewModel::reloadAfterConflict,
        onDismissConflict = viewModel::dismissVersionConflict,
        onRetryLoad = viewModel::loadProfile,
        onLogout = onLogout,
        modifier = modifier,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ConsentSetupContent(
    state: ProfileUiState,
    isMinor: Boolean,
    privacyPolicyUrl: String,
    onDataProcessingChanged: (Boolean) -> Unit,
    onSignedByChanged: (String) -> Unit,
    onPublicProfileChanged: (Boolean) -> Unit,
    onImageRightsChanged: (Boolean) -> Unit,
    onWhatsappChanged: (Boolean) -> Unit,
    onSubmit: () -> Unit,
    onExportData: () -> Unit,
    onReloadAfterConflict: () -> Unit,
    onDismissConflict: () -> Unit,
    onRetryLoad: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current

    if (state.hasVersionConflict) {
        VersionConflictDialog(
            onReload = onReloadAfterConflict,
            onDismiss = onDismissConflict,
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(TabalaColors.SurfaceMuted)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = TabalaColors.White,
            shape = RoundedCornerShape(8.dp),
            shadowElevation = 4.dp,
            border = BorderStroke(1.dp, TabalaColors.BorderLight),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = SETUP_CARD_MAX_WIDTH),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(TabalaColors.Red),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(28.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(Res.string.section_kicker),
                            color = TabalaColors.Red,
                            style = MaterialTheme.typography.labelSmall,
                        )
                        Text(
                            text = stringResource(Res.string.consent_setup_title),
                            color = TabalaColors.Navy,
                            style = MaterialTheme.typography.headlineMedium,
                        )
                        Text(
                            text = stringResource(Res.string.consent_setup_subtitle),
                            color = TabalaColors.InkSecondary,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }

                    if (state.error != null) {
                        ErrorRetryBanner(
                            message = resolveProfileErrorMessage(state.error),
                            onRetry = onRetryLoad,
                        )
                    }

                    if (state.exportSucceeded) {
                        SuccessBanner(message = stringResource(Res.string.profile_export_success))
                    }

                    TextButton(
                        onClick = { uriHandler.openUri(privacyPolicyUrl) },
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        Text(
                            text = stringResource(Res.string.consent_setup_privacy_link),
                            color = TabalaColors.Navy,
                            style = MaterialTheme.typography.labelLarge.copy(
                                textDecoration = TextDecoration.Underline,
                            ),
                        )
                    }

                    Surface(
                        color = TabalaColors.SurfaceMuted,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if ("consent.dataProcessing" in state.fieldErrors) {
                                TabalaColors.Red
                            } else {
                                TabalaColors.BorderLight
                            },
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onDataProcessingChanged(!state.setupDataProcessingAccepted) },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Checkbox(
                                checked = state.setupDataProcessingAccepted,
                                onCheckedChange = null,
                                colors = CheckboxDefaults.colors(
                                    checkedColor = TabalaColors.Navy,
                                    uncheckedColor = TabalaColors.InkSecondary,
                                    checkmarkColor = TabalaColors.White,
                                ),
                            )
                            Text(
                                text = stringResource(Res.string.consent_setup_accept_label),
                                color = TabalaColors.InkPrimary,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    val signedByError = state.fieldErrors["consent.signedBy"]
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(Res.string.consent_setup_signed_by_label),
                            color = TabalaColors.InkPrimary,
                            style = MaterialTheme.typography.titleSmall,
                        )
                        OutlinedTextField(
                            value = state.setupSignedBy,
                            onValueChange = onSignedByChanged,
                            singleLine = true,
                            isError = signedByError != null,
                            supportingText = {
                                Text(
                                    text = if (signedByError != null) {
                                        stringResource(Res.string.profile_error_required)
                                    } else if (isMinor) {
                                        stringResource(Res.string.consent_setup_minor_hint)
                                    } else {
                                        stringResource(Res.string.consent_setup_signed_by_hint)
                                    },
                                    color = if (signedByError != null) {
                                        TabalaColors.Red
                                    } else if (isMinor) {
                                        TabalaColors.Navy
                                    } else {
                                        TabalaColors.InkSecondary
                                    },
                                )
                            },
                            colors = profileOutlinedTextFieldColors(),
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    HorizontalDivider(color = TabalaColors.BorderLight)

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = stringResource(Res.string.consent_setup_optional_heading),
                            color = TabalaColors.InkPrimary,
                            style = MaterialTheme.typography.titleSmall,
                        )
                        ConsentSwitchRow(
                            label = stringResource(Res.string.profile_consent_public_profile),
                            checked = state.setupPublicProfile,
                            onCheckedChange = onPublicProfileChanged,
                        )
                        ConsentSwitchRow(
                            label = stringResource(Res.string.profile_consent_image_rights),
                            checked = state.setupImageRights,
                            onCheckedChange = onImageRightsChanged,
                        )
                        ConsentSwitchRow(
                            label = stringResource(Res.string.profile_consent_whatsapp),
                            checked = state.setupWhatsapp,
                            onCheckedChange = onWhatsappChanged,
                        )
                    }

                    HorizontalDivider(color = TabalaColors.BorderLight)

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = onLogout,
                                shape = RoundedCornerShape(4.dp),
                                border = BorderStroke(1.dp, TabalaColors.Black),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = TabalaColors.Black),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            ) {
                                Text(
                                    text = stringResource(Res.string.user_menu_logout),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                            OutlinedButton(
                                onClick = onExportData,
                                enabled = !state.isExporting,
                                shape = RoundedCornerShape(4.dp),
                                border = BorderStroke(1.dp, TabalaColors.BorderLight),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = TabalaColors.InkPrimary),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            ) {
                                Icon(
                                    imageVector = TabalaIcons.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stringResource(
                                        if (state.isExporting) {
                                            Res.string.profile_export_downloading
                                        } else {
                                            Res.string.profile_export_button
                                        },
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }

                        Button(
                            onClick = onSubmit,
                            enabled = state.canSubmitConsentSetup && !LocalLanguageSyncing.current,
                            shape = RoundedCornerShape(4.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TabalaColors.Red,
                                contentColor = TabalaColors.White,
                                disabledContainerColor = TabalaColors.BorderLight,
                                disabledContentColor = TabalaColors.InkSecondary,
                            ),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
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
                                text = stringResource(
                                    if (state.isSaving) {
                                        Res.string.consent_setup_submitting
                                    } else {
                                        Res.string.consent_setup_submit
                                    },
                                ),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ConsentSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = TabalaColors.White,
                checkedTrackColor = TabalaColors.Navy,
                uncheckedThumbColor = TabalaColors.White,
                uncheckedTrackColor = TabalaColors.BorderLight,
                uncheckedBorderColor = TabalaColors.BorderLight,
            ),
        )
        Text(
            text = label,
            color = TabalaColors.InkPrimary,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
        )
    }
}

@Composable
internal fun SuccessBanner(
    message: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = TabalaColors.SuccessSoft,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, TabalaColors.SuccessGreen.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = message,
            color = TabalaColors.SuccessGreen,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}

@Composable
internal fun resolveProfileErrorMessage(error: ProfileError): String = when (error) {
    ProfileError.LoadFailed -> stringResource(Res.string.profile_load_error)
    ProfileError.SaveFailed -> stringResource(Res.string.profile_save_error)
    ProfileError.ExportFailed -> stringResource(Res.string.profile_export_error)
    is ProfileError.ApiMessage -> localizedError(error.code)
}

@Composable
internal fun profileOutlinedTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = TabalaColors.Navy,
    unfocusedBorderColor = TabalaColors.BorderLight,
    focusedContainerColor = TabalaColors.White,
    unfocusedContainerColor = TabalaColors.White,
    errorBorderColor = TabalaColors.Red,
    focusedTextColor = TabalaColors.InkPrimary,
    unfocusedTextColor = TabalaColors.InkPrimary,
)
