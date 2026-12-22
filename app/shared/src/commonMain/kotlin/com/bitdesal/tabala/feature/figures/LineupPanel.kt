package com.bitdesal.tabala.feature.figures

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitdesal.tabala.api.MeResponse
import com.bitdesal.tabala.ui.components.CenteredFormModal
import com.bitdesal.tabala.ui.components.FormTextField
import com.bitdesal.tabala.ui.theme.TabalaColors
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import tabala.app.shared.generated.resources.Res
import tabala.app.shared.generated.resources.fig_assigned
import tabala.app.shared.generated.resources.fig_cancel
import tabala.app.shared.generated.resources.fig_cell
import tabala.app.shared.generated.resources.fig_close
import tabala.app.shared.generated.resources.fig_confirm_delete
import tabala.app.shared.generated.resources.fig_default_template
import tabala.app.shared.generated.resources.fig_delete
import tabala.app.shared.generated.resources.fig_discard
import tabala.app.shared.generated.resources.fig_duplicate_member
import tabala.app.shared.generated.resources.fig_free
import tabala.app.shared.generated.resources.fig_lineups
import tabala.app.shared.generated.resources.fig_lineups_empty
import tabala.app.shared.generated.resources.fig_member
import tabala.app.shared.generated.resources.fig_move
import tabala.app.shared.generated.resources.fig_new_lineup
import tabala.app.shared.generated.resources.fig_repertoire
import tabala.app.shared.generated.resources.fig_save
import tabala.app.shared.generated.resources.fig_save_assignments
import tabala.app.shared.generated.resources.fig_search
import tabala.app.shared.generated.resources.fig_templates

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
        FigureFailure(state.error, panel::reload)
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (state.lineups.isEmpty() && !state.busy) {
            Text(
                text = stringResource(Res.string.fig_lineups_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = TabalaColors.InkSecondary,
            )
        }
        state.lineups.forEach { lineup ->
            val assigned = lineup.positions.count { it.assigned }
            Surface(
                color = TabalaColors.White,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, TabalaColors.BorderLight),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { editingId = lineup.id },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${lineup.figureName}${lineup.name?.let { " · $it" }.orEmpty()}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = TabalaColors.InkPrimary,
                    )
                    Surface(
                        color = if (assigned == lineup.positions.size && lineup.positions.isNotEmpty()) {
                            TabalaColors.SuccessSoft
                        } else {
                            TabalaColors.SurfaceMuted
                        },
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = "$assigned / ${lineup.positions.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (assigned == lineup.positions.size && lineup.positions.isNotEmpty()) {
                                TabalaColors.SuccessGreen
                            } else {
                                TabalaColors.InkSecondary
                            },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
        }
        if (state.canWrite) {
            OutlinedButton(onClick = { creating = true }, enabled = !state.busy) {
                Text(stringResource(Res.string.fig_new_lineup))
            }
        }
    }
    if (creating) {
        CreateLineupDialog(
            state = state,
            close = { creating = false },
            create = panel::create,
        )
    }
    editingId?.let { id ->
        val editor = koinViewModel<LineupEditorViewModel>(key = "lineup-editor:${me.user.id}:$id") {
            parametersOf(me.permissions, id)
        }
        LineupEditorDialog(
            vm = editor,
            canWrite = state.canWrite,
            delete = { deletingId = id },
            close = {
                editingId = null
                panel.reload()
            },
        )
    }
    deletingId?.let { id ->
        val name = state.lineups.find { it.id == id }?.figureName.orEmpty()
        ConfirmFigureAction(
            message = stringResource(Res.string.fig_confirm_delete, name),
            action = Res.string.fig_delete,
            cancel = { deletingId = null },
        ) {
            deletingId = null
            editingId = null
            panel.delete(id)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateLineupDialog(
    state: LineupPanelViewModel.State,
    close: () -> Unit,
    create: (String, String?) -> Unit,
) {
    var figureId by remember { mutableStateOf(state.figures.firstOrNull()?.id) }
    var templateId by remember { mutableStateOf<String?>(null) }
    val figure = state.figures.find { it.id == figureId }
    CenteredFormModal(
        title = stringResource(Res.string.fig_new_lineup),
        onDismiss = close,
        onConfirm = { figureId?.let { create(it, templateId) } },
        confirmLabel = stringResource(Res.string.fig_save),
        cancelLabel = stringResource(Res.string.fig_cancel),
        confirmEnabled = figure != null && !state.busy,
        isSubmitting = state.busy,
    ) {
        Text(stringResource(Res.string.fig_repertoire), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            state.figures.forEach { item ->
                FilterChip(
                    selected = figureId == item.id,
                    onClick = {
                        figureId = item.id
                        templateId = item.defaultTemplateId
                    },
                    label = { Text(item.name) },
                )
            }
        }
        HorizontalDivider(color = TabalaColors.BorderLight)
        Text(stringResource(Res.string.fig_templates), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(
                selected = templateId == null,
                onClick = { templateId = null },
                label = { Text(stringResource(Res.string.fig_default_template)) },
            )
            state.templates.forEach { item ->
                FilterChip(
                    selected = templateId == item.id,
                    onClick = { templateId = item.id },
                    label = { Text(item.name) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LineupEditorDialog(
    vm: LineupEditorViewModel,
    canWrite: Boolean,
    delete: () -> Unit,
    close: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val lineup = state.lineup
    var pickingCell by remember { mutableStateOf<Cell?>(null) }

    LaunchedEffect(vm) { vm.reload() }

    CenteredFormModal(
        title = lineup?.figureName ?: stringResource(Res.string.fig_lineups),
        subtitle = lineup?.let {
            val assigned = state.draft.values.count { slot -> slot.userId != null }
            "$assigned / ${state.draft.size}"
        },
        onDismiss = { if (!state.busy) close() },
        onConfirm = {
            if (state.canWrite && state.dirty) {
                vm.save()
            } else {
                close()
            }
        },
        confirmLabel = if (state.canWrite) stringResource(Res.string.fig_save_assignments) else null,
        cancelLabel = stringResource(if (state.canWrite && state.dirty) Res.string.fig_cancel else Res.string.fig_close),
        confirmEnabled = state.dirty && state.editable,
        isSubmitting = state.busy,
        maxWidth = 720.dp,
        maxHeight = 760.dp,
    ) {
        FigureFailure(state.error, vm::reload)
        if (lineup != null) {
            FigureGrid(
                draft = state.draft,
                selected = state.selected,
                types = state.types,
                members = state.members,
                editable = state.editable,
                canWrite = state.canWrite,
                select = { cell ->
                    vm.select(cell)
                },
                move = { _, _ -> },
                modifier = Modifier.fillMaxWidth(),
                readOnlyGeometry = true,
                onOccupantTap = { cell ->
                    if (state.editable) {
                        vm.select(cell)
                        pickingCell = cell
                    }
                },
            )
            LineupInspectorCard(
                state = state,
                onOpenMemberPicker = {
                    if (state.editable && state.selected in state.draft) {
                        pickingCell = state.selected
                    }
                },
            )
            if (state.canWrite) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.dirty) {
                        TextButton(onClick = vm::discard, enabled = state.editable) {
                            Text(stringResource(Res.string.fig_discard))
                        }
                    }
                    if (canWrite) {
                        TextButton(onClick = delete, enabled = !state.busy) {
                            Text(stringResource(Res.string.fig_delete), color = TabalaColors.Red)
                        }
                    }
                }
            }
        }
    }

    val activePickerCell = pickingCell
    val activeOccupant = activePickerCell?.let { state.draft[it] }
    if (activePickerCell != null && activeOccupant != null && state.canWrite) {
        AssignPositionMemberDialog(
            cell = activePickerCell,
            occupant = activeOccupant,
            state = state,
            onDismiss = { pickingCell = null },
            onSelectMember = { userId ->
                pickingCell = null
                vm.select(activePickerCell)
                vm.assign(userId)
            },
        )
    }

    state.pending?.from?.let { cell ->
        ConfirmFigureAction(
            message = stringResource(Res.string.fig_duplicate_member, cell.x, cell.y, cell.z),
            action = Res.string.fig_move,
            cancel = { vm.confirmMove(false) },
        ) {
            vm.confirmMove(true)
        }
    }
}

@Composable
private fun LineupInspectorCard(
    state: LineupEditorUiState,
    onOpenMemberPicker: () -> Unit,
) {
    val cell = state.selected
    val current = state.draft[cell] ?: return
    val typeName = state.types.find { it.id == current.positionTypeId }?.name ?: current.positionTypeId
    val person = state.members.find { it.id == current.userId }?.name
        ?: stringResource(if (current.userId == null) Res.string.fig_free else Res.string.fig_assigned)

    Surface(
        color = TabalaColors.White,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, TabalaColors.BorderLight),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = typeName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TabalaColors.InkPrimary,
                )
                Text(
                    text = stringResource(Res.string.fig_cell, cell.x, cell.y, cell.z),
                    style = MaterialTheme.typography.bodySmall,
                    color = TabalaColors.InkSecondary,
                )
            }
            if (state.canWrite) {
                OutlinedButton(
                    onClick = onOpenMemberPicker,
                    enabled = state.editable,
                ) {
                    Text("${stringResource(Res.string.fig_member)}: $person")
                }
            } else {
                Text(
                    text = person,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = TabalaColors.InkPrimary,
                )
            }
        }
    }
}

@Composable
private fun AssignPositionMemberDialog(
    cell: Cell,
    occupant: GridOccupant,
    state: LineupEditorUiState,
    onDismiss: () -> Unit,
    onSelectMember: (String?) -> Unit,
) {
    var query by remember(cell) { mutableStateOf("") }
    val typeName = state.types.find { it.id == occupant.positionTypeId }?.name ?: occupant.positionTypeId
    val assignedCellsByUser = remember(state.draft) {
        state.draft.entries
            .mapNotNull { (slotCell, slot) -> slot.userId?.let { uid -> uid to slotCell } }
            .toMap()
    }
    val filteredMembers = remember(state.members, query) {
        val term = query.trim()
        if (term.isEmpty()) {
            state.members
        } else {
            state.members.filter { it.name.contains(term, ignoreCase = true) }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = typeName, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = stringResource(Res.string.fig_cell, cell.x, cell.y, cell.z),
                    style = MaterialTheme.typography.bodySmall,
                    color = TabalaColors.InkSecondary,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FormTextField(
                    label = stringResource(Res.string.fig_search),
                    value = query,
                    onValueChange = { query = it },
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Surface(
                        color = if (occupant.userId == null) TabalaColors.CreamHighlight else TabalaColors.White,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, TabalaColors.BorderLight),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectMember(null) },
                    ) {
                        Text(
                            text = stringResource(Res.string.fig_free),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (occupant.userId == null) FontWeight.SemiBold else FontWeight.Normal,
                            color = TabalaColors.InkPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                    filteredMembers.forEach { member ->
                        val isCurrentHere = occupant.userId == member.id
                        val otherCell = assignedCellsByUser[member.id]?.takeIf { it != cell }
                        Surface(
                            color = when {
                                isCurrentHere -> TabalaColors.SuccessSoft
                                else -> TabalaColors.White
                            },
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, TabalaColors.BorderLight),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectMember(member.id) },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = member.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isCurrentHere) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isCurrentHere) TabalaColors.SuccessGreen else TabalaColors.InkPrimary,
                                )
                                if (otherCell != null) {
                                    Text(
                                        text = "(${otherCell.x}, ${otherCell.y}, ${otherCell.z})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TabalaColors.InkSecondary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.fig_cancel))
            }
        },
    )
}
