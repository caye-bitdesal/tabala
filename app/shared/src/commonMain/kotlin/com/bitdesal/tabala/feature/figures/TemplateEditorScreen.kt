package com.bitdesal.tabala.feature.figures

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import tabala.app.shared.generated.resources.*

@Composable
internal fun TemplateEditorScreen(vm: TemplateEditorViewModel, back: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    val template = state.template
    LaunchedEffect(vm) { if (template != null && !state.dirty && !state.busy && !state.deleted) vm.reload() }
    LaunchedEffect(state.deleted) { if (state.deleted) back() }
    LaunchedEffect(template?.version) { editing = false }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 840.dp
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = { if (state.dirty) leaving = true else back() }, enabled = !state.busy) {
                Text(stringResource(Res.string.fig_back_templates))
            }
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (!editing) FigureFailure(state.error, vm::reload)
            if (template == null) return@Column
            Text(template.name, style = MaterialTheme.typography.headlineSmall)
            TemplateSummary(template)
            template.description?.let { Text(it) }
            val canEditDetails = state.editable && !state.dirty
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.canWrite) {
                    OutlinedButton(onClick = { editing = true }, enabled = canEditDetails) {
                        Text(stringResource(Res.string.fig_edit))
                    }
                    if (template.image != null) TextButton(onClick = { vm.image(null) }, enabled = canEditDetails) {
                        Text(stringResource(Res.string.fig_remove_image))
                    }
                    TextButton(onClick = { deleting = true }, enabled = canEditDetails) {
                        Text(stringResource(Res.string.fig_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            template.image?.let { FigureImage(it, template.name, vm::preview) }
            HorizontalDivider()
            Text(stringResource(Res.string.fig_slots), style = MaterialTheme.typography.titleLarge)
            if (wide) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    FigureGrid(
                        state.draft, state.selected, state.types, emptyList(), state.editable, state.canWrite,
                        vm::select, vm::drag, Modifier.weight(1f),
                    )
                    TemplateInspector(state, vm, Modifier.width(300.dp))
                }
            } else {
                FigureGrid(
                    state.draft, state.selected, state.types, emptyList(), state.editable, state.canWrite,
                    vm::select, vm::drag, Modifier.fillMaxWidth(),
                )
                TemplateInspector(state, vm, Modifier.fillMaxWidth())
            }
            if (state.canWrite) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = vm::save, enabled = state.dirty && state.editable) {
                    Text(stringResource(Res.string.fig_save_slots))
                }
                TextButton(onClick = vm::discard, enabled = state.dirty && state.editable) {
                    Text(stringResource(Res.string.fig_discard))
                }
            }
        }
    }
    if (template != null && editing) TemplateForm(template, state.busy, state.error, { editing = false }, vm::update)
    if (template != null && deleting) ConfirmFigureAction(stringResource(Res.string.fig_confirm_delete, template.name),
        Res.string.fig_delete, { deleting = false }) { deleting = false; vm.delete() }
    if (leaving) ConfirmFigureAction(stringResource(Res.string.fig_unsaved), Res.string.fig_discard,
        { leaving = false }) { vm.discard(); back() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TemplateInspector(state: TemplateEditorUiState, vm: TemplateEditorViewModel, modifier: Modifier) {
    val cell = state.selected
    val current = state.draft[cell]
    var type by remember(cell, current) { mutableStateOf(current?.positionTypeId ?: state.types.firstOrNull()?.id) }
    var choosingType by remember(cell) { mutableStateOf(false) }
    val typeName = state.types.find { it.id == type }?.name ?: stringResource(Res.string.fig_none)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(Res.string.fig_cell, cell.x, cell.y, cell.z), style = MaterialTheme.typography.titleMedium)
        if (!state.canWrite) {
            Text(if (current == null) stringResource(Res.string.fig_free) else typeName)
            return@Column
        }
        Text(stringResource(Res.string.fig_type), style = MaterialTheme.typography.labelLarge)
        Box {
            OutlinedButton(onClick = { choosingType = true }, enabled = state.editable, modifier = Modifier.fillMaxWidth()) {
                Text(typeName, Modifier.weight(1f))
                ExposedDropdownMenuDefaults.TrailingIcon(expanded = choosingType)
            }
            DropdownMenu(choosingType, { choosingType = false }, Modifier.heightIn(max = 300.dp)) {
                state.types.forEach { option ->
                    DropdownMenuItem(text = { Text(option.name) }, onClick = { type = option.id; choosingType = false })
                }
            }
        }
        Button(onClick = { type?.let(vm::place) }, enabled = state.editable && type != null, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.fig_place))
        }
        if (current != null) TextButton(onClick = vm::remove, enabled = state.editable) {
            Text(stringResource(Res.string.fig_remove), color = MaterialTheme.colorScheme.error)
        }
    }
}
