package com.bitdesal.tabala.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bitdesal.tabala.ui.theme.TabalaColors
import com.bitdesal.tabala.ui.theme.TabalaIcons
import com.bitdesal.tabala.ui.theme.TabalaTheme
import org.jetbrains.compose.resources.stringResource
import tabala.app.shared.generated.resources.Res
import tabala.app.shared.generated.resources.action_cancel
import tabala.app.shared.generated.resources.action_reload
import tabala.app.shared.generated.resources.action_retry
import tabala.app.shared.generated.resources.version_conflict_message
import tabala.app.shared.generated.resources.version_conflict_title

@Composable
fun LoadingState(
    modifier: Modifier = Modifier,
    message: String? = null,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CircularProgressIndicator(
                color = TabalaColors.Red,
                strokeWidth = 3.dp,
                modifier = Modifier.size(32.dp),
            )
            if (!message.isNullOrBlank()) {
                Text(
                    text = message,
                    color = TabalaColors.InkSecondary,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
fun EmptyState(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Surface(
        color = TabalaColors.SurfaceMuted,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, TabalaColors.BorderLight),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                color = TabalaColors.Black,
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            Text(
                text = description,
                color = TabalaColors.InkSecondary,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = onAction,
                    shape = RoundedCornerShape(4.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TabalaColors.Red,
                        contentColor = TabalaColors.White,
                    ),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                ) {
                    Text(text = actionLabel, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
fun ErrorRetryBanner(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    retryLabel: String = stringResource(Res.string.action_retry),
) {
    Surface(
        color = TabalaColors.RedSoft,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, TabalaColors.Red.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = TabalaIcons.Warning,
                    contentDescription = null,
                    tint = TabalaColors.Red,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = message,
                    color = TabalaColors.RedDark,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Spacer(Modifier.width(12.dp))
            OutlinedButton(
                onClick = onRetry,
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(1.dp, TabalaColors.Red),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = TabalaColors.Red),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Icon(
                    imageVector = TabalaIcons.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(text = retryLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/**
 * Dialog displayed on HTTP 409 `version_conflict` responses (§7.3).
 * Always render conditionally from the caller (`if (hasConflict) VersionConflictDialog(...)`).
 */
@Composable
fun VersionConflictDialog(
    onReload: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TabalaColors.White,
        title = {
            Text(
                text = stringResource(Res.string.version_conflict_title),
                color = TabalaColors.Black,
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Text(
                text = stringResource(Res.string.version_conflict_message),
                color = TabalaColors.InkSecondary,
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            Button(
                onClick = onReload,
                shape = RoundedCornerShape(4.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = TabalaColors.Red,
                    contentColor = TabalaColors.White,
                ),
            ) {
                Text(stringResource(Res.string.action_reload))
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
        modifier = modifier,
    )
}

@Preview
@Composable
private fun FeedbackComponentsPreview() {
    TabalaTheme {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(16.dp)) {
            ErrorRetryBanner(
                message = "No s'han pogut carregar les dades.",
                onRetry = {},
            )
            EmptyState(
                title = "Sense elements",
                description = "Encara no hi ha cap element registrat en aquesta secció.",
                actionLabel = "Crea el primer",
                onAction = {},
            )
        }
    }
}
