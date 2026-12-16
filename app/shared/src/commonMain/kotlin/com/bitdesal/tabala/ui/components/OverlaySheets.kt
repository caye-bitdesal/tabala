package com.bitdesal.tabala.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bitdesal.tabala.ui.theme.TabalaColors
import com.bitdesal.tabala.ui.theme.TabalaIcons
import com.bitdesal.tabala.ui.theme.TabalaTheme
import org.jetbrains.compose.resources.stringResource
import tabala.app.shared.generated.resources.Res
import tabala.app.shared.generated.resources.action_cancel
import tabala.app.shared.generated.resources.action_save
import tabala.app.shared.generated.resources.cd_close

private val RIGHT_SHEET_MAX_WIDTH = 460.dp
private val CENTERED_MODAL_MAX_WIDTH = 540.dp
private val CENTERED_MODAL_MAX_HEIGHT = 680.dp

/**
 * Right-docked overlay sheet for editing entities with a sticky `Cancel·la` / `DESA` footer.
 * Always render conditionally from the caller (`if (showSheet) RightSideSheet(...)`).
 */
@Composable
fun RightSideSheet(
    title: String,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    saveLabel: String? = stringResource(Res.string.action_save),
    cancelLabel: String = stringResource(Res.string.action_cancel),
    saveEnabled: Boolean = true,
    isSaving: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(TabalaColors.Scrim)
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Surface(
                color = TabalaColors.White,
                shadowElevation = 12.dp,
                modifier = modifier
                    .fillMaxHeight()
                    .widthIn(max = RIGHT_SHEET_MAX_WIDTH)
                    .fillMaxWidth()
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = {},
                    ),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    SheetHeader(title = title, subtitle = subtitle, onDismiss = onDismiss)
                    HorizontalDivider(color = TabalaColors.BorderLight)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        content = content,
                    )
                    HorizontalDivider(color = TabalaColors.BorderLight)
                    SheetFooter(
                        cancelLabel = cancelLabel,
                        confirmLabel = saveLabel,
                        confirmEnabled = saveEnabled && !isSaving,
                        isLoading = isSaving,
                        onCancel = onDismiss,
                        onConfirm = onSave,
                    )
                }
            }
        }
    }
}

/**
 * Centered modal dialog for creating entities and quick actions.
 * Always render conditionally from the caller (`if (showModal) CenteredFormModal(...)`).
 */
@Composable
fun CenteredFormModal(
    title: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    confirmLabel: String? = stringResource(Res.string.action_save),
    cancelLabel: String = stringResource(Res.string.action_cancel),
    confirmEnabled: Boolean = true,
    isSubmitting: Boolean = false,
    maxWidth: Dp = CENTERED_MODAL_MAX_WIDTH,
    maxHeight: Dp = CENTERED_MODAL_MAX_HEIGHT,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(TabalaColors.Scrim)
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                color = TabalaColors.White,
                shape = RoundedCornerShape(8.dp),
                shadowElevation = 12.dp,
                border = BorderStroke(1.dp, TabalaColors.BorderLight),
                modifier = modifier
                    .padding(16.dp)
                    .widthIn(max = maxWidth)
                    .fillMaxWidth(0.96f)
                    .heightIn(max = maxHeight)
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = {},
                    ),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SheetHeader(title = title, subtitle = subtitle, onDismiss = onDismiss)
                    HorizontalDivider(color = TabalaColors.BorderLight)
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        content = content,
                    )
                    HorizontalDivider(color = TabalaColors.BorderLight)
                    SheetFooter(
                        cancelLabel = cancelLabel,
                        confirmLabel = confirmLabel,
                        confirmEnabled = confirmEnabled && !isSubmitting,
                        isLoading = isSubmitting,
                        onCancel = onDismiss,
                        onConfirm = onConfirm,
                    )
                }
            }
        }
    }
}

@Composable
private fun SheetHeader(
    title: String,
    subtitle: String?,
    onDismiss: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = TabalaColors.Black,
                style = MaterialTheme.typography.titleLarge,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = TabalaColors.InkSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        IconButton(onClick = onDismiss) {
            Icon(
                imageVector = TabalaIcons.Close,
                contentDescription = stringResource(Res.string.cd_close),
                tint = TabalaColors.InkSecondary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun SheetFooter(
    cancelLabel: String,
    confirmLabel: String?,
    confirmEnabled: Boolean,
    isLoading: Boolean,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(TabalaColors.SurfaceMuted)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedButton(
            onClick = onCancel,
            shape = RoundedCornerShape(4.dp),
            border = BorderStroke(1.dp, TabalaColors.Black),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = TabalaColors.Black),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Text(text = cancelLabel, style = MaterialTheme.typography.labelLarge)
        }
        if (confirmLabel == null) return@Row
        Spacer(Modifier.width(12.dp))
        Button(
            onClick = onConfirm,
            enabled = confirmEnabled,
            shape = RoundedCornerShape(4.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = TabalaColors.Red,
                contentColor = TabalaColors.White,
            ),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    color = TabalaColors.White,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(text = confirmLabel, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Preview
@Composable
private fun CenteredFormModalPreview() {
    TabalaTheme {
        CenteredFormModal(
            title = "Nou esdeveniment",
            subtitle = "Introdueix les dades bàsiques",
            onDismiss = {},
            onConfirm = {},
        ) {
            Text("Camp de formulari")
        }
    }
}
