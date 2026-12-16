package com.bitdesal.tabala.shell

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bitdesal.tabala.i18n.LocalLanguage
import com.bitdesal.tabala.i18n.code
import com.bitdesal.tabala.i18n.localizedError
import com.bitdesal.tabala.platform.GoogleCredentialPayload
import com.bitdesal.tabala.platform.GoogleSignInBridge
import com.bitdesal.tabala.platform.ensureGoogleSignInOverlayDom
import com.bitdesal.tabala.session.AuthError
import com.bitdesal.tabala.session.AuthUiState
import com.bitdesal.tabala.ui.components.ErrorRetryBanner
import com.bitdesal.tabala.ui.theme.TabalaColors
import com.bitdesal.tabala.ui.theme.TabalaTheme
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import tabala.app.shared.generated.resources.Res
import tabala.app.shared.generated.resources.cd_crest
import tabala.app.shared.generated.resources.login_account_disabled
import tabala.app.shared.generated.resources.login_checking_session
import tabala.app.shared.generated.resources.login_config_error
import tabala.app.shared.generated.resources.login_fallback_hint
import tabala.app.shared.generated.resources.login_invalid_google_token
import tabala.app.shared.generated.resources.login_network_error
import tabala.app.shared.generated.resources.login_not_invited
import tabala.app.shared.generated.resources.login_not_invited_no_email
import tabala.app.shared.generated.resources.login_signing_in
import tabala.app.shared.generated.resources.login_subtitle
import tabala.app.shared.generated.resources.login_try_another_account
import tabala.app.shared.generated.resources.section_kicker
import tabala.app.shared.generated.resources.tabala_logo_color

private val LOGIN_CARD_MAX_WIDTH = 440.dp
private val GIS_SLOT_HEIGHT = 56.dp

@Composable
fun SessionCheckingScreen(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(TabalaColors.White),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            CircularProgressIndicator(
                color = TabalaColors.Red,
                strokeWidth = 3.dp,
                modifier = Modifier.size(36.dp),
            )
            Text(
                text = stringResource(Res.string.login_checking_session),
                color = TabalaColors.InkSecondary,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
fun LoginScreen(
    state: AuthUiState.LoggedOut,
    googleSignInBridge: GoogleSignInBridge,
    onGoogleCredential: (GoogleCredentialPayload) -> Unit,
    onGisError: (String) -> Unit,
    onTryAnotherAccount: () -> Unit,
    onRetryConfig: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val language = LocalLanguage.current
    val shouldShowGisOverlay = !state.isSubmitting &&
        !state.googleClientId.isNullOrBlank() &&
        when (state.error) {
            null -> true
            is AuthError.ConfigLoadFailed -> true
            else -> false
        }
    val pushGisBelowErrorBanner = state.error is AuthError.ConfigLoadFailed

    LaunchedEffect(
        language,
        state.googleClientId,
        state.gisRenderNonce,
        shouldShowGisOverlay,
        pushGisBelowErrorBanner,
    ) {
        ensureGoogleSignInOverlayDom()
        val clientId = state.googleClientId
        if (shouldShowGisOverlay && !clientId.isNullOrBlank()) {
            googleSignInBridge.renderButton(
                clientId = clientId,
                locale = language.code,
                onCredential = onGoogleCredential,
                onError = onGisError,
            )
            googleSignInBridge.setOverlayVisible(true, pushGisBelowErrorBanner)
        } else {
            googleSignInBridge.setOverlayVisible(false)
        }
    }

    DisposableEffect(googleSignInBridge) {
        onDispose {
            googleSignInBridge.setOverlayVisible(false)
        }
    }

    LoginScreenContent(
        state = state,
        onTryAnotherAccount = onTryAnotherAccount,
        onRetryConfig = onRetryConfig,
        modifier = modifier,
    )
}

@Composable
internal fun LoginScreenContent(
    state: AuthUiState.LoggedOut,
    onTryAnotherAccount: () -> Unit,
    onRetryConfig: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(TabalaColors.SurfaceMuted),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = TabalaColors.White,
            shape = RoundedCornerShape(8.dp),
            shadowElevation = 4.dp,
            border = BorderStroke(1.dp, TabalaColors.BorderLight),
            modifier = Modifier
                .padding(24.dp)
                .fillMaxWidth()
                .widthIn(max = LOGIN_CARD_MAX_WIDTH),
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
                        .padding(horizontal = 28.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Image(
                        painter = painterResource(Res.drawable.tabala_logo_color),
                        contentDescription = stringResource(Res.string.cd_crest),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth(0.75f)
                            .height(84.dp),
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = stringResource(Res.string.section_kicker),
                        color = TabalaColors.Red,
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(Res.string.login_subtitle),
                        color = TabalaColors.Navy,
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(24.dp))

                    when {
                        state.isSubmitting -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(vertical = 12.dp),
                            ) {
                                CircularProgressIndicator(
                                    color = TabalaColors.Red,
                                    strokeWidth = 3.dp,
                                    modifier = Modifier.size(30.dp),
                                )
                                Text(
                                    text = stringResource(Res.string.login_signing_in),
                                    color = TabalaColors.InkSecondary,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }

                        state.error != null && state.error !is AuthError.ConfigLoadFailed -> {
                            LoginErrorPanel(
                                error = state.error,
                                onTryAnotherAccount = onTryAnotherAccount,
                                onRetryConfig = onRetryConfig,
                            )
                            // Reserve space so the card height matches the GIS layout (button hidden).
                            Spacer(Modifier.height(GIS_SLOT_HEIGHT + 12.dp))
                        }

                        else -> {
                            if (state.error is AuthError.ConfigLoadFailed) {
                                LoginErrorPanel(
                                    error = state.error,
                                    onTryAnotherAccount = onTryAnotherAccount,
                                    onRetryConfig = onRetryConfig,
                                )
                                Spacer(Modifier.height(16.dp))
                            }
                            // Reserved visual slot aligned with centered #google-signin-overlay.
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(GIS_SLOT_HEIGHT),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (state.googleClientId.isNullOrBlank()) {
                                    CircularProgressIndicator(
                                        color = TabalaColors.Red,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = stringResource(Res.string.login_fallback_hint),
                                color = TabalaColors.InkSecondary,
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
        LoginLanguageSelector(Modifier.align(Alignment.TopEnd).padding(8.dp))
    }
}

@Composable
private fun LoginErrorPanel(
    error: AuthError,
    onTryAnotherAccount: () -> Unit,
    onRetryConfig: () -> Unit,
) {
    when (error) {
        is AuthError.NotInvited -> {
            val message = if (!error.email.isNullOrBlank()) {
                stringResource(Res.string.login_not_invited, error.email)
            } else {
                stringResource(Res.string.login_not_invited_no_email)
            }
            AccountErrorCard(
                message = message,
                primaryAction = {
                    Button(
                        onClick = onTryAnotherAccount,
                        shape = RoundedCornerShape(4.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TabalaColors.Red,
                            contentColor = TabalaColors.White,
                        ),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(Res.string.login_try_another_account),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                },
            )
        }

        AuthError.AccountDisabled -> {
            AccountErrorCard(
                message = stringResource(Res.string.login_account_disabled),
                primaryAction = {
                    OutlinedButton(
                        onClick = onTryAnotherAccount,
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(1.dp, TabalaColors.Black),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TabalaColors.Black),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(Res.string.login_try_another_account),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                },
            )
        }

        AuthError.InvalidGoogleToken -> {
            ErrorRetryBanner(
                message = stringResource(Res.string.login_invalid_google_token),
                onRetry = onTryAnotherAccount,
            )
        }

        AuthError.ConfigLoadFailed -> {
            ErrorRetryBanner(
                message = stringResource(Res.string.login_config_error),
                onRetry = onRetryConfig,
            )
        }

        AuthError.NetworkError -> {
            ErrorRetryBanner(
                message = stringResource(Res.string.login_network_error),
                onRetry = onTryAnotherAccount,
            )
        }

        is AuthError.ApiError -> {
            ErrorRetryBanner(
                message = localizedError(error.code),
                onRetry = onTryAnotherAccount,
            )
        }
    }
}

@Composable
private fun AccountErrorCard(
    message: String,
    primaryAction: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Surface(
            color = TabalaColors.RedSoft,
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(1.dp, TabalaColors.Red.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = message,
                color = TabalaColors.RedDark,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(16.dp),
            )
        }
        primaryAction()
    }
}

@Preview
@Composable
private fun LoginScreenNotInvitedPreview() {
    TabalaTheme {
        LoginScreenContent(
            state = AuthUiState.LoggedOut(
                googleClientId = "preview-client-id",
                error = AuthError.NotInvited("joan@exemple.com"),
            ),
            onTryAnotherAccount = {},
            onRetryConfig = {},
        )
    }
}
