package com.bitdesal.tabala.feature.figures

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitdesal.tabala.api.MeResponse
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import tabala.app.shared.generated.resources.*

@Composable
internal fun LineupPanel(me: MeResponse, eventId: String) {
    val panel = koinViewModel<LineupPanelViewModel>(key = "lineups:${me.user.id}:$eventId") {
        parametersOf(me.permissions, eventId)
    }
    val state by panel.state.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var deletingId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(panel) { panel.reload() }
    LaunchedEffect(state.createdId) {
        state.createdId?.let {
            creating = false
            editingId = it
            panel.consumeCreated()
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(Res.string.fig_lineups), style = MaterialTheme.typography.titleSmall)
        FigureFailure(state.error, panel::reload)
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (state.lineups.isEmpty() && !state.busy) Text(stringResource(Res.string.fig_lineups_empty))
        state.lineups.forEach { lineup ->
            val assigned = lineup.positions.count { it.assigned }
            TextButton(onClick = { editingId = lineup.id }) {
                Text("${lineup.figureName}${lineup.name?.let { " · $it" }.orEmpty()} · $assigned/${lineup.positions.size}")
            }
        }
        if (state.canWrite) {
            OutlinedButton(onClick = { creating = true }, enabled = !state.busy) {
                Text(stringResource(Res.string.fig_new_lineup))
            }
        }
    }
    if (creating) CreateLineupDialog(state, { creating = false }, panel::create)
    editingId?.let { id ->
        val editor = koinViewModel<LineupEditorViewModel>(key = "lineup-editor:${me.user.id}:$id") {
            parametersOf(me.permissions, id)
        }
        LineupEditorDialog(editor, state.canWrite, { deletingId = id }) { editingId = null }
    }
    deletingId?.let { id ->
        val name = state.lineups.find { it.id == id }?.figureName.orEmpty()
        ConfirmFigureAction(stringResource(Res.string.fig_confirm_delete, name), Res.string.fig_delete,
            { deletingId = null }) {
            deletingId = null
            editingId = null
            panel.delete(id)
        }
    }
}

@Composable
private fun CreateLineupDialog(
    state: LineupPanelViewModel.State,
    close: () -> Unit,
    create: (String, String?) -> Unit,
) {
    var figureId by remember { mutableStateOf(state.figures.firstOrNull()?.id) }
    var templateId by remember { mutableStateOf<String?>(null) }
    val figure = state.figures.find { it.id == figureId }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(Res.string.fig_new_lineup)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.fig_repertoire))
                state.figures.forEach { item ->
                    FilterChip(figureId == item.id, {
                        figureId = item.id
                        templateId = item.defaultTemplateId
                    }, label = { Text(item.name) })
                }
                Text(stringResource(Res.string.fig_templates))
                FilterChip(templateId == null, { templateId = null },
                    label = { Text(stringResource(Res.string.fig_default_template)) })
                state.templates.forEach { item ->
                    FilterChip(templateId == item.id, { templateId = item.id }, label = { Text(item.name) })
                }
            }
        },
        confirmButton = {
            Button(enabled = figure != null && !state.busy, onClick = {
                figureId?.let { create(it, templateId) }
            }) { Text(stringResource(Res.string.fig_save)) }
        },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(Res.string.fig_cancel)) } },
    )
}

@Composable
private fun LineupEditorDialog(vm: LineupEditorViewModel, canWrite: Boolean, delete: () -> Unit, close: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val lineup = state.lineup
    LaunchedEffect(vm) { vm.reload() }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(lineup?.figureName ?: stringResource(Res.string.fig_lineups)) },
        text = {
            Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FigureFailure(state.error, vm::reload)
                if (lineup == null) return@Column
                FigureGrid(
                    state.draft, state.selected, state.types, state.members, state.editable, state.canWrite,
                    vm::select, { _, _ -> }, Modifier.fillMaxWidth(), readOnlyGeometry = true,
                )
                LineupInspector(state, vm)
                if (state.canWrite) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = vm::save, enabled = state.dirty && state.editable) {
                        Text(stringResource(Res.string.fig_save_assignments))
                    }
                    TextButton(onClick = vm::discard, enabled = state.dirty && state.editable) {
                        Text(stringResource(Res.string.fig_discard))
                    }
                    if (canWrite) TextButton(onClick = delete, enabled = !state.busy) {
                        Text(stringResource(Res.string.fig_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text(stringResource(Res.string.fig_close)) } },
    )
    state.pending?.from?.let { cell ->
        ConfirmFigureAction(stringResource(Res.string.fig_duplicate_member, cell.x, cell.y, cell.z),
            Res.string.fig_move, { vm.confirmMove(false) }) { vm.confirmMove(true) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LineupInspector(state: LineupEditorUiState, vm: LineupEditorViewModel) {
    val cell = state.selected
    val current = state.draft[cell] ?: return
    var member by remember(cell, current) { mutableStateOf(current.userId) }
    var choosingMember by remember(cell) { mutableStateOf(false) }
    var query by remember(cell) { mutableStateOf("") }
    val typeName = state.types.find { it.id == current.positionTypeId }?.name ?: current.positionTypeId
    val person = state.members.find { it.id == member }?.name
        ?: stringResource(if (member == null) Res.string.fig_free else Res.string.fig_assigned)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(Res.string.fig_cell, cell.x, cell.y, cell.z), style = MaterialTheme.typography.titleMedium)
        Text(typeName)
        if (!state.canWrite) {
            Text(person)
            return@Column
        }
        Text(stringResource(Res.string.fig_member), style = MaterialTheme.typography.labelLarge)
        OutlinedButton(onClick = { choosingMember = !choosingMember; query = "" }, enabled = state.editable,
            modifier = Modifier.fillMaxWidth()) {
            Text(person, Modifier.weight(1f))
            ExposedDropdownMenuDefaults.TrailingIcon(expanded = choosingMember)
        }
        if (choosingMember) {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(Res.string.fig_search)) })
            Column(Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState())) {
                TextButton(onClick = { member = null; choosingMember = false; vm.assign(null) }) {
                    Text(stringResource(Res.string.fig_free))
                }
                state.members.filter { it.name.contains(query.trim(), true) }.forEach { item ->
                    TextButton(onClick = { member = item.id; choosingMember = false; vm.assign(item.id) }) {
                        Text(item.name)
                    }
                }
            }
        }
    }
}
