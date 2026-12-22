package com.bitdesal.tabala.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bitdesal.tabala.i18n.LocalLanguage
import com.bitdesal.tabala.ui.theme.TabalaColors
import com.bitdesal.tabala.ui.theme.TabalaIcons
import com.bitdesal.tabala.ui.theme.TabalaTheme
import com.bitdesal.tabala.util.DateTimeFormat
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import tabala.app.shared.generated.resources.Res
import tabala.app.shared.generated.resources.action_cancel
import tabala.app.shared.generated.resources.cd_close
import tabala.app.shared.generated.resources.contracts_date_confirm
import tabala.app.shared.generated.resources.contracts_date_hint
import kotlin.time.Instant

private fun LocalDate.toUtcMillis(): Long = Instant.parse("${this}T00:00:00Z").toEpochMilliseconds()

private fun Long.toUtcDate(): LocalDate = Instant.fromEpochMilliseconds(this).toLocalDateTime(TimeZone.UTC).date

@Composable
fun DateField(
    label: String,
    value: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    error: String? = null,
    showFloatingLabel: Boolean = true,
    onValue: (String) -> Unit,
) {
    val locale = LocalLanguage.current
    var open by remember { mutableStateOf(false) }
    val hint = placeholder ?: stringResource(Res.string.contracts_date_hint)
    Box(modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            readOnly = true,
            singleLine = true,
            isError = error != null,
            label = if (showFloatingLabel) {
                { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            } else {
                null
            },
            placeholder = { Text(hint) },
            supportingText = error?.let { message -> { Text(message) } },
            trailingIcon = {
                if (enabled && value.isNotBlank()) {
                    IconButton(onClick = { onValue("") }) {
                        Icon(TabalaIcons.Close, stringResource(Res.string.cd_close), Modifier.size(18.dp))
                    }
                } else {
                    Icon(TabalaIcons.Calendar, null, tint = TabalaColors.InkSecondary)
                }
            },
        )
        Box(
            Modifier
                .matchParentSize()
                .padding(end = if (enabled && value.isNotBlank()) 48.dp else 0.dp)
                .clickable(enabled = enabled) { open = true },
        )
    }
    if (open) {
        val initial = runCatching { DateTimeFormat.parseInputDate(value, locale) }.getOrNull()
        TabalaDatePickerDialog(
            initial = initial,
            onDismiss = { open = false },
            onConfirm = { date ->
                onValue(DateTimeFormat.formatInputDate(date, locale))
                open = false
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TabalaDatePickerDialog(
    initial: LocalDate?,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate) -> Unit,
) {
    val state = rememberDatePickerState(initialSelectedDateMillis = initial?.toUtcMillis())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val millis = state.selectedDateMillis
                    if (millis != null) {
                        onConfirm(millis.toUtcDate())
                    }
                },
                enabled = state.selectedDateMillis != null,
            ) { Text(stringResource(Res.string.contracts_date_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) }
        },
    ) {
        DatePicker(state = state)
    }
}

@Preview
@Composable
private fun DateFieldPreview() {
    TabalaTheme {
        DateField(
            label = "Start date",
            value = "15-06-2026",
            enabled = true,
            onValue = {},
        )
    }
}
