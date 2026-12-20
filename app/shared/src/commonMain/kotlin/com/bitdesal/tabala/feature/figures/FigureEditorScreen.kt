package com.bitdesal.tabala.feature.figures

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitdesal.tabala.model.FileRef
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.stringResource
import tabala.app.shared.generated.resources.*
import kotlinx.coroutines.CancellationException

@Composable
internal fun FigureEditorScreen(vm: FigureEditorViewModel, back: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    val uri = LocalUriHandler.current
    val figure = state.figure
    LaunchedEffect(vm) { if (figure != null && !state.dirty && !state.busy && !state.deleted) vm.reload() }
    LaunchedEffect(state.deleted) { if (state.deleted) back() }
    LaunchedEffect(figure?.version) { editing = false }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 840.dp
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = { if (state.dirty) leaving = true else back() }, enabled = !state.busy) {
                Text(stringResource(Res.string.fig_back))
            }
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (!editing) FigureFailure(state.error, vm::reload)
            if (figure == null) return@Column
            Text(figure.name, style = MaterialTheme.typography.headlineSmall)
            FigureSummary(figure)
            figure.description?.let { Text(it) }
            figure.firstPerformedAt?.let { Text(it.toString()) }
            val canEditDetails = state.editable && !state.dirty
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.canWrite) {
                    OutlinedButton(onClick = { editing = true }, enabled = canEditDetails) {
                        Text(stringResource(Res.string.fig_edit))
                    }
                    if (figure.image != null) TextButton(onClick = { vm.image(null) }, enabled = canEditDetails) {
                        Text(stringResource(Res.string.fig_remove_image))
                    }
                    TextButton(onClick = { deleting = true }, enabled = canEditDetails) {
                        Text(stringResource(Res.string.fig_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
                figure.videoUrl?.takeIf { it.startsWith("https://") || it.startsWith("http://") }?.let { url ->
                    TextButton(onClick = { uri.openUri(url) }) { Text(stringResource(Res.string.fig_view_video)) }
                }
            }
            figure.image?.let { FigureImage(it, figure.name, vm) }
            HorizontalDivider()
            Text(stringResource(Res.string.fig_positions), style = MaterialTheme.typography.titleLarge)
            if (wide) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    FigureGrid(state, vm::select, vm::drag, Modifier.weight(1f))
                    Inspector(state, vm, Modifier.width(300.dp))
                }
            } else {
                FigureGrid(state, vm::select, vm::drag, Modifier.fillMaxWidth())
                Inspector(state, vm, Modifier.fillMaxWidth())
            }
            if (state.canWrite) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = vm::save, enabled = state.dirty && state.editable) {
                    Text(stringResource(Res.string.fig_save_positions))
                }
                TextButton(onClick = vm::discard, enabled = state.dirty && state.editable) {
                    Text(stringResource(Res.string.fig_discard))
                }
            }
        }
    }
    if (figure != null && editing) FigureForm(figure, state.busy, state.error, { editing = false }, vm::update)
    if (figure != null && deleting) ConfirmFigureAction(stringResource(Res.string.fig_confirm_delete, figure.name),
        Res.string.fig_delete, { deleting = false }) { deleting = false; vm.delete() }
    if (leaving) ConfirmFigureAction(stringResource(Res.string.fig_unsaved), Res.string.fig_discard,
        { leaving = false }) { vm.discard(); back() }
    state.pending?.from?.let { cell ->
        ConfirmFigureAction(stringResource(Res.string.fig_duplicate_member, cell.x, cell.y, cell.z),
            Res.string.fig_move, { vm.confirmMove(false) }) { vm.confirmMove(true) }
    }
}

@OptIn(ExperimentalResourceApi::class)
@Composable
private fun FigureImage(file: FileRef, name: String, vm: FigureEditorViewModel) {
    var bitmap by remember(file.id) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(file.id) { mutableStateOf(false) }
    LaunchedEffect(file.id) {
        try {
            bitmap = vm.preview(file).decodeToImageBitmap()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    if (failed) FigureFailure(FigureError.FAILED)
    bitmap?.let { Image(it, name, Modifier.fillMaxWidth().heightIn(max = 240.dp)) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Inspector(state: FigureEditorUiState, vm: FigureEditorViewModel, modifier: Modifier) {
    val cell = state.selected
    val current = state.draft[cell]
    var type by remember(cell, current) { mutableStateOf(current?.positionTypeId ?: state.types.firstOrNull()?.id) }
    var member by remember(cell, current) { mutableStateOf(current?.userId) }
    var choosingType by remember(cell) { mutableStateOf(false) }
    var choosingMember by remember(cell) { mutableStateOf(false) }
    var query by remember(cell) { mutableStateOf("") }
    val typeName = state.types.find { it.id == type }?.name ?: stringResource(Res.string.fig_none)
    val person = state.members.find { it.id == member }?.name
        ?: stringResource(if (member == null) Res.string.fig_free else Res.string.fig_assigned)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(Res.string.fig_cell, cell.x, cell.y, cell.z), style = MaterialTheme.typography.titleMedium)
        if (!state.canWrite) {
            Text(if (current == null) stringResource(Res.string.fig_free) else "$typeName · $person")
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
        Text(stringResource(Res.string.fig_member), style = MaterialTheme.typography.labelLarge)
        OutlinedButton(onClick = { choosingMember = !choosingMember; query = "" }, enabled = state.editable,
            modifier = Modifier.fillMaxWidth()) {
            Text(person, Modifier.weight(1f))
            ExposedDropdownMenuDefaults.TrailingIcon(expanded = choosingMember)
        }
        if (choosingMember) {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(Res.string.fig_search)) })
            Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                TextButton(onClick = { member = null; choosingMember = false }) { Text(stringResource(Res.string.fig_free)) }
                state.members.filter { it.name.contains(query.trim(), true) }.forEach { item ->
                    TextButton(onClick = { member = item.id; choosingMember = false }) { Text(item.name) }
                }
            }
        }
        Button(onClick = { type?.let { vm.place(it, member) } },
            enabled = state.editable && type != null && !choosingMember,
            modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.fig_place)) }
        if (current != null) TextButton(onClick = vm::remove, enabled = state.editable) {
            Text(stringResource(Res.string.fig_remove), color = MaterialTheme.colorScheme.error)
        }
    }
}
