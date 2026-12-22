package com.bitdesal.tabala.feature.figures

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bitdesal.tabala.feature.members.MemberImage
import com.bitdesal.tabala.platform.memberImagePicker
import com.bitdesal.tabala.i18n.LocalLanguage
import com.bitdesal.tabala.i18n.label
import com.bitdesal.tabala.model.Figure
import com.bitdesal.tabala.model.FigureCreate
import com.bitdesal.tabala.model.FigureTemplate
import com.bitdesal.tabala.model.FigureTemplateCreate
import com.bitdesal.tabala.model.PositionType
import com.bitdesal.tabala.model.enums.FigureStatus
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import tabala.app.shared.generated.resources.*

@Composable
internal fun ConfirmFigureAction(message: String, action: StringResource, cancel: () -> Unit, confirm: () -> Unit) {
    AlertDialog(onDismissRequest = cancel, text = { Text(message) }, confirmButton = {
        Button(onClick = confirm) { Text(stringResource(action)) }
    }, dismissButton = { TextButton(onClick = cancel) { Text(stringResource(Res.string.fig_cancel)) } })
}

@Composable
internal fun FigureForm(
    original: Figure?,
    templates: List<FigureTemplate>,
    busy: Boolean,
    error: FigureError?,
    close: () -> Unit,
    save: (FigureCreate, MemberImage?) -> Unit,
) {
    var image by remember { mutableStateOf<MemberImage?>(null) }
    var invalidImage by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(original?.name.orEmpty()) }
    var description by remember { mutableStateOf(original?.description.orEmpty()) }
    var templateId by remember { mutableStateOf(original?.defaultTemplateId) }
    var date by remember { mutableStateOf(original?.firstPerformedAt?.toString().orEmpty()) }
    var video by remember { mutableStateOf(original?.videoUrl.orEmpty()) }
    var status by remember { mutableStateOf(original?.status) }
    var choosingTemplate by remember { mutableStateOf(false) }
    val parsed = runCatching { LocalDate.parse(date) }.getOrNull()
    val invalidDate = date.isNotBlank() && parsed == null
    val valid = name.isNotBlank() && !invalidDate
    val templateName = templates.find { it.id == templateId }?.name ?: stringResource(Res.string.fig_none)
    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Text(original?.name ?: stringResource(Res.string.fig_new)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FigureField(Res.string.fig_name, name) { name = it }
                OutlinedTextField(description, { description = it }, Modifier.fillMaxWidth(), maxLines = 4,
                    label = { Text(stringResource(Res.string.fig_description)) })
                Text(stringResource(Res.string.fig_status), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FigureStatus.entries.forEach { item ->
                        FilterChip(status == item, { status = if (status == item) null else item },
                            label = { Text(item.label(LocalLanguage.current)) })
                    }
                }
                Text(stringResource(Res.string.fig_default_template), style = MaterialTheme.typography.labelLarge)
                Box {
                    OutlinedButton(onClick = { choosingTemplate = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(templateName, Modifier.weight(1f))
                    }
                    DropdownMenu(choosingTemplate, { choosingTemplate = false }) {
                        DropdownMenuItem(text = { Text(stringResource(Res.string.fig_none)) }, onClick = {
                            templateId = null
                            choosingTemplate = false
                        })
                        templates.forEach { option ->
                            DropdownMenuItem(text = { Text(option.name) }, onClick = {
                                templateId = option.id
                                choosingTemplate = false
                            })
                        }
                    }
                }
                FigureField(Res.string.fig_date, date, invalidDate) { date = it }
                FigureField(Res.string.fig_video, video) { video = it }
                memberImagePicker?.let { picker ->
                    OutlinedButton(onClick = {
                        picker.open(10 * 1024 * 1024) { picked ->
                            image = picked
                            invalidImage = picked == null
                        }
                    }, enabled = !busy) { Text(stringResource(Res.string.fig_image)) }
                    image?.let { picked ->
                        Text(picked.name)
                        TextButton(onClick = { image = null }) { Text(stringResource(Res.string.fig_remove_image)) }
                    }
                    if (invalidImage) FigureFailure(FigureError.IMAGE)
                }
                FigureFailure(error)
            }
        },
        confirmButton = {
            Button(enabled = valid && !busy && error != FigureError.CONFLICT, onClick = {
                save(
                    FigureCreate(
                        name.trim(), description.trim().ifEmpty { null }, templateId, status, parsed,
                        video.trim().ifEmpty { null },
                    ),
                    image,
                )
            }) { Text(stringResource(Res.string.fig_save)) }
        },
        dismissButton = { TextButton(onClick = close, enabled = !busy) { Text(stringResource(Res.string.fig_cancel)) } },
    )
}

@Composable
internal fun TemplateForm(
    original: FigureTemplate?,
    busy: Boolean,
    error: FigureError?,
    close: () -> Unit,
    save: (FigureTemplateCreate, MemberImage?) -> Unit,
) {
    var image by remember { mutableStateOf<MemberImage?>(null) }
    var invalidImage by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(original?.name.orEmpty()) }
    var description by remember { mutableStateOf(original?.description.orEmpty()) }
    var levels by remember { mutableStateOf(original?.levels?.toString().orEmpty()) }
    var difficulty by remember { mutableStateOf(original?.difficulty?.toString().orEmpty()) }
    var people by remember { mutableStateOf(original?.peopleRequired?.toString().orEmpty()) }
    val invalidLevels = levels.isNotBlank() && levels.toIntOrNull() !in 1..8
    val invalidPeople = people.isNotBlank() && (people.toIntOrNull() ?: -1) < 0
    val invalidDifficulty = difficulty.isNotBlank() && difficulty.toIntOrNull() !in 1..5
    val valid = name.isNotBlank() && !invalidLevels && !invalidPeople && !invalidDifficulty
    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Text(original?.name ?: stringResource(Res.string.fig_new_template)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FigureField(Res.string.fig_name, name) { name = it }
                OutlinedTextField(description, { description = it }, Modifier.fillMaxWidth(), maxLines = 4,
                    label = { Text(stringResource(Res.string.fig_description)) })
                FigureField(Res.string.fig_levels, levels, invalidLevels, "1–8") { levels = it }
                FigureField(Res.string.fig_people, people, invalidPeople) { people = it }
                FigureField(Res.string.fig_difficulty, difficulty, invalidDifficulty, "1–5") { difficulty = it }
                memberImagePicker?.let { picker ->
                    OutlinedButton(onClick = {
                        picker.open(10 * 1024 * 1024) { picked ->
                            image = picked
                            invalidImage = picked == null
                        }
                    }, enabled = !busy) { Text(stringResource(Res.string.fig_image)) }
                    image?.let { picked ->
                        Text(picked.name)
                        TextButton(onClick = { image = null }) { Text(stringResource(Res.string.fig_remove_image)) }
                    }
                    if (invalidImage) FigureFailure(FigureError.IMAGE)
                }
                FigureFailure(error)
            }
        },
        confirmButton = {
            Button(enabled = valid && !busy && error != FigureError.CONFLICT, onClick = {
                save(
                    FigureTemplateCreate(
                        name.trim(), description.trim().ifEmpty { null }, levels.toIntOrNull(),
                        people.toIntOrNull(), difficulty.toIntOrNull(),
                    ),
                    image,
                )
            }) { Text(stringResource(Res.string.fig_save)) }
        },
        dismissButton = { TextButton(onClick = close, enabled = !busy) { Text(stringResource(Res.string.fig_cancel)) } },
    )
}

@Composable
internal fun FigureField(
    label: StringResource, value: String, invalid: Boolean = false, range: String? = null, change: (String) -> Unit,
) {
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), singleLine = true, isError = invalid,
        label = { Text(stringResource(label) + if (range == null) "" else " ($range)") })
}

@Composable
internal fun PositionTypesDialog(state: FiguresUiState, vm: FiguresViewModel, close: () -> Unit) {
    var editing by remember { mutableStateOf<PositionType?>(null) }
    var deleting by remember { mutableStateOf<PositionType?>(null) }
    var name by remember { mutableStateOf("") }
    fun reset() { editing = null; name = ""; vm.clearError() }
    LaunchedEffect(state.types) { reset() }
    AlertDialog(
        onDismissRequest = { if (!state.busy) close() },
        title = { Text(stringResource(Res.string.fig_types)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FigureField(Res.string.fig_name, name, name.length > 60) { name = it }
                FlowRow {
                    Button(onClick = { vm.saveType(editing, name) },
                        enabled = !state.busy && name.trim().length in 1..60 && name.trim() != editing?.name) {
                        Text(stringResource(Res.string.fig_save))
                    }
                    if (editing != null) TextButton(onClick = { reset() }) { Text(stringResource(Res.string.fig_cancel)) }
                }
                FigureFailure(state.error, vm::reload)
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    state.types.forEach { type ->
                        HorizontalDivider()
                        Text(type.name, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall)
                        FlowRow {
                            TextButton(onClick = { reset(); editing = type; name = type.name }, enabled = !state.busy) {
                                Text(stringResource(Res.string.fig_edit))
                            }
                            TextButton(onClick = { deleting = type }, enabled = !state.busy) {
                                Text(stringResource(Res.string.fig_delete), color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close, enabled = !state.busy) { Text(stringResource(Res.string.fig_close)) } },
    )
    deleting?.let { type ->
        ConfirmFigureAction(stringResource(Res.string.fig_confirm_delete, type.name), Res.string.fig_delete,
            { deleting = null }) { deleting = null; vm.deleteType(type.id) }
    }
}
