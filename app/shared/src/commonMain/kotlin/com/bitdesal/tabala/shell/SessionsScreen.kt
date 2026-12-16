package com.bitdesal.tabala.shell

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitdesal.tabala.api.AuthClientType
import com.bitdesal.tabala.api.SessionSummary
import com.bitdesal.tabala.i18n.LocalLanguage
import com.bitdesal.tabala.i18n.localizedError
import com.bitdesal.tabala.ui.components.EmptyState
import com.bitdesal.tabala.ui.components.ErrorRetryBanner
import com.bitdesal.tabala.ui.components.LoadingState
import com.bitdesal.tabala.ui.components.SectionHeader
import com.bitdesal.tabala.ui.theme.TabalaColors
import com.bitdesal.tabala.ui.theme.TabalaTheme
import com.bitdesal.tabala.util.DateTimeFormat
import org.jetbrains.compose.resources.stringResource
import tabala.app.shared.generated.resources.Res
import tabala.app.shared.generated.resources.action_cancel
import tabala.app.shared.generated.resources.sessions_client_native
import tabala.app.shared.generated.resources.sessions_client_web
import tabala.app.shared.generated.resources.sessions_created_at
import tabala.app.shared.generated.resources.sessions_current_badge
import tabala.app.shared.generated.resources.sessions_empty
import tabala.app.shared.generated.resources.sessions_last_used
import tabala.app.shared.generated.resources.sessions_load_error
import tabala.app.shared.generated.resources.sessions_logout_all
import tabala.app.shared.generated.resources.sessions_logout_all_confirm_message
import tabala.app.shared.generated.resources.sessions_logout_all_confirm_title
import tabala.app.shared.generated.resources.sessions_logout_all_error
import tabala.app.shared.generated.resources.sessions_revoke
import tabala.app.shared.generated.resources.sessions_revoke_error
import tabala.app.shared.generated.resources.sessions_subtitle
import tabala.app.shared.generated.resources.sessions_title
import tabala.app.shared.generated.resources.sessions_unknown_device
import kotlin.time.Instant

@Composable
fun SessionsScreen(
    viewModel: SessionsViewModel,
    onCurrentSessionRevoked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                SessionsActionEvent.CurrentSessionRevoked,
                SessionsActionEvent.AllSessionsRevoked,
                -> onCurrentSessionRevoked()
            }
        }
    }

    SessionsScreenContent(
        state = state,
        onRetry = viewModel::loadSessions,
        onRevokeSession = viewModel::revokeSession,
        onLogoutAll = viewModel::logoutAllSessions,
        modifier = modifier,
    )
}

@Composable
internal fun SessionsScreenContent(
    state: SessionsUiState,
    onRetry: () -> Unit,
    onRevokeSession: (SessionSummary) -> Unit,
    onLogoutAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showLogoutAllConfirm by remember { mutableStateOf(false) }

    if (showLogoutAllConfirm) {
        LogoutAllConfirmDialog(
            isSubmitting = state.isLoggingOutAll,
            onDismiss = { showLogoutAllConfirm = false },
            onConfirm = {
                showLogoutAllConfirm = false
                onLogoutAll()
            },
        )
    }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            SectionHeader(
                title = stringResource(Res.string.sessions_title),
                subtitle = stringResource(Res.string.sessions_subtitle),
                modifier = Modifier.weight(1f),
            )
            if (state.sessions.isNotEmpty()) {
                Spacer(Modifier.width(16.dp))
                OutlinedButton(
                    onClick = { showLogoutAllConfirm = true },
                    enabled = !state.isLoggingOutAll,
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, TabalaColors.Red),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TabalaColors.Red),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    if (state.isLoggingOutAll) {
                        CircularProgressIndicator(
                            color = TabalaColors.Red,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        text = stringResource(Res.string.sessions_logout_all),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }

        if (state.error != null) {
            val message = when (state.error) {
                SessionsError.LoadFailed -> stringResource(Res.string.sessions_load_error)
                SessionsError.RevokeFailed -> stringResource(Res.string.sessions_revoke_error)
                SessionsError.LogoutAllFailed -> stringResource(Res.string.sessions_logout_all_error)
                is SessionsError.ApiMessage -> localizedError(state.error.code)
            }
            ErrorRetryBanner(
                message = message,
                onRetry = onRetry,
            )
        }

        when {
            state.isLoading -> LoadingState()
            state.sessions.isEmpty() -> EmptyState(
                title = stringResource(Res.string.sessions_title),
                description = stringResource(Res.string.sessions_empty),
            )
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    items(items = state.sessions, key = { it.id }) { session ->
                        SessionCard(
                            session = session,
                            isRevoking = session.id in state.revokingSessionIds,
                            onRevoke = { onRevokeSession(session) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SessionCard(
    session: SessionSummary,
    isRevoking: Boolean,
    onRevoke: () -> Unit,
) {
    val locale = LocalLanguage.current
    Surface(
        color = TabalaColors.White,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(
            width = if (session.current) 1.5.dp else 1.dp,
            color = if (session.current) TabalaColors.Navy else TabalaColors.BorderLight,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val clientLabel = when (session.clientType) {
                        AuthClientType.WEB -> stringResource(Res.string.sessions_client_web)
                        AuthClientType.NATIVE -> stringResource(Res.string.sessions_client_native)
                    }
                    Surface(
                        color = TabalaColors.SurfaceMuted,
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(1.dp, TabalaColors.BorderLight),
                    ) {
                        Text(
                            text = clientLabel,
                            color = TabalaColors.Navy,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    if (session.current) {
                        Surface(
                            color = TabalaColors.SuccessSoft,
                            shape = RoundedCornerShape(4.dp),
                        ) {
                            Text(
                                text = stringResource(Res.string.sessions_current_badge),
                                color = TabalaColors.SuccessGreen,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }

                Text(
                    text = session.userAgent?.takeIf { it.isNotBlank() }
                        ?: stringResource(Res.string.sessions_unknown_device),
                    color = TabalaColors.Black,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Text(
                    text = stringResource(
                        Res.string.sessions_last_used,
                        DateTimeFormat.formatDateTime(session.lastUsedAt, locale),
                    ),
                    color = TabalaColors.InkSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )

                Text(
                    text = stringResource(
                        Res.string.sessions_created_at,
                        DateTimeFormat.formatDateTime(session.createdAt, locale),
                    ),
                    color = TabalaColors.InkSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            Spacer(Modifier.width(16.dp))

            OutlinedButton(
                onClick = onRevoke,
                enabled = !isRevoking,
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(1.dp, TabalaColors.Black),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = TabalaColors.Black),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            ) {
                if (isRevoking) {
                    CircularProgressIndicator(
                        color = TabalaColors.Black,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = stringResource(Res.string.sessions_revoke),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun LogoutAllConfirmDialog(
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TabalaColors.White,
        title = {
            Text(
                text = stringResource(Res.string.sessions_logout_all_confirm_title),
                color = TabalaColors.Black,
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Text(
                text = stringResource(Res.string.sessions_logout_all_confirm_message),
                color = TabalaColors.InkSecondary,
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isSubmitting,
                shape = RoundedCornerShape(4.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = TabalaColors.Red,
                    contentColor = TabalaColors.White,
                ),
            ) {
                Text(stringResource(Res.string.sessions_logout_all))
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(1.dp, TabalaColors.Black),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = TabalaColors.Black),
            ) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
    )
}

@Preview
@Composable
private fun SessionsScreenPreview() {
    val now = Instant.parse("2026-08-15T18:00:00Z")
    TabalaTheme {
        SessionsScreenContent(
            state = SessionsUiState(
                isLoading = false,
                sessions = listOf(
                    SessionSummary(
                        id = "s-1",
                        clientType = AuthClientType.WEB,
                        userAgent = "Mozilla/5.0 (X11; Linux x86_64) Chrome/130.0",
                        createdAt = now,
                        lastUsedAt = now,
                        expiresAt = now,
                        current = true,
                    ),
                ),
            ),
            onRetry = {},
            onRevokeSession = {},
            onLogoutAll = {},
        )
    }
}
