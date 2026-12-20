package com.bitdesal.tabala.feature.figures

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitdesal.tabala.api.MeResponse
import com.bitdesal.tabala.i18n.LocalLanguage
import com.bitdesal.tabala.i18n.label
import com.bitdesal.tabala.model.Figure
import com.bitdesal.tabala.model.enums.FigureStatus
import com.bitdesal.tabala.ui.components.KpiCardItem
import com.bitdesal.tabala.ui.components.KpiFilterStrip
import com.bitdesal.tabala.ui.components.SectionHeader
import com.bitdesal.tabala.ui.theme.TabalaColors
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import tabala.app.shared.generated.resources.*

@Composable
fun FiguresScreen(me: MeResponse, figureId: String?, navigate: (String?) -> Unit) {
    val scope = "figures:${me.user.id}:${me.permissions}"
    if (figureId != null) {
        key(figureId) {
            val editor = koinViewModel<FigureEditorViewModel>(key = "$scope:$figureId") {
                parametersOf(me.permissions, figureId)
            }
            FigureEditorScreen(editor) { navigate(null) }
        }
        return
    }
    val vm = koinViewModel<FiguresViewModel>(key = scope) { parametersOf(me.permissions) }
    val state by vm.state.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    var types by remember { mutableStateOf(false) }
    LaunchedEffect(vm) { vm.reload() }
    LaunchedEffect(state.createdId, state.error) {
        state.createdId?.let {
            creating = false
            if (state.error == null) {
                vm.consumeCreated()
                navigate(it)
            }
        }
    }
    if (state.createdId != null && state.error == FigureError.IMAGE) {
        AlertDialog(onDismissRequest = vm::clearError, text = { FigureFailure(state.error) }, confirmButton = {
            TextButton(onClick = vm::clearError) { Text(stringResource(Res.string.fig_close)) }
        })
    }
    val locale = LocalLanguage.current
    val cards = listOf(KpiCardItem("all", state.figures.size.toString(), stringResource(Res.string.fig_all),
        isSelected = state.status == null)) + FigureStatus.entries.map { status ->
        KpiCardItem(status.name, state.figures.count { it.status == status }.toString(), status.label(locale),
            isSelected = state.status == status)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxWidth < 900.dp
        LazyColumn(
            Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SectionHeader(title = stringResource(Res.string.nav_figures), showKicker = false)
                FigureActions(state, { creating = true }, { types = true })
            }
            item {
                KpiFilterStrip(cards, { id -> vm.filter(FigureStatus.entries.find { it.name == id }) },
                    isCompact = compact)
            }
            item {
                OutlinedTextField(state.query, vm::search, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(Res.string.fig_search)) })
            }
            if (state.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (!creating && !types && state.error != null) item { FigureFailure(state.error, vm::reload) }
            if (!state.busy && state.filtered.isEmpty() && state.error == null) item {
                Text(stringResource(Res.string.fig_empty))
                if (state.query.isNotEmpty() || state.status != null) {
                    TextButton(onClick = { vm.search(""); vm.filter(null) }) { Text(stringResource(Res.string.fig_clear)) }
                }
            }
            items(state.filtered, key = { it.id }) { figure ->
                Surface(
                    onClick = { navigate(figure.id) }, modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium, border = BorderStroke(1.dp, TabalaColors.BorderLight),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(figure.name, style = MaterialTheme.typography.titleMedium)
                        FigureSummary(figure)
                    }
                }
            }
        }
    }
    if (creating) FigureForm(null, state.busy, state.error, { creating = false; vm.clearError() }, vm::create)
    if (types && state.canManageTypes) PositionTypesDialog(state, vm) { types = false; vm.clearError() }
}

@Composable
internal fun FigureActions(state: FiguresUiState, create: () -> Unit, types: () -> Unit) {
    FlowRow(Modifier.testTag("figure-actions"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.canWrite) Button(onClick = create, enabled = !state.busy) { Text(stringResource(Res.string.fig_new)) }
        if (state.canManageTypes) OutlinedButton(onClick = types, enabled = !state.busy) {
            Text(stringResource(Res.string.fig_types))
        }
    }
}

@Composable
internal fun FigureSummary(figure: Figure) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(figure.status?.label(LocalLanguage.current) ?: stringResource(Res.string.fig_none),
            color = MaterialTheme.colorScheme.primary)
        Text("${stringResource(Res.string.fig_levels)}: ${figure.levels ?: "—"}")
        Text("${stringResource(Res.string.fig_positions)}: ${figure.positions.size}")
        figure.peopleRequired?.let { Text("${stringResource(Res.string.fig_people)}: $it") }
        figure.difficulty?.let { Text("${stringResource(Res.string.fig_difficulty)}: $it/5") }
    }
}

@Composable
internal fun FigureFailure(error: FigureError?, reload: (() -> Unit)? = null) {
    val label = when (error) {
        null -> return
        FigureError.CONFLICT -> Res.string.fig_conflict
        FigureError.IN_USE -> Res.string.fig_in_use
        FigureError.INVALID -> Res.string.fig_invalid
        FigureError.DUPLICATE -> Res.string.fig_duplicate
        FigureError.FAILED -> Res.string.fig_failed
        FigureError.IMAGE -> Res.string.fig_image_error
    }
    Column(horizontalAlignment = Alignment.Start) {
        Text(stringResource(label), color = MaterialTheme.colorScheme.error)
        if (reload != null) TextButton(onClick = reload) { Text(stringResource(Res.string.fig_reload)) }
    }
}
