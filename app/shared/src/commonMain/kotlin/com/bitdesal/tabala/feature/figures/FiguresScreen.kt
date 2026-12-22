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
import com.bitdesal.tabala.model.FigureTemplate
import com.bitdesal.tabala.model.enums.FigureStatus
import com.bitdesal.tabala.navigation.ShellRoutes
import com.bitdesal.tabala.ui.components.KpiCardItem
import com.bitdesal.tabala.ui.components.KpiFilterStrip
import com.bitdesal.tabala.ui.components.SectionHeader
import com.bitdesal.tabala.ui.theme.TabalaColors
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import tabala.app.shared.generated.resources.*

sealed interface FiguresDestination {
    data object Repertoire : FiguresDestination
    data object Templates : FiguresDestination
    data class FigureDetail(val id: String) : FiguresDestination
    data class TemplateDetail(val id: String) : FiguresDestination
}

@Composable
fun FiguresScreen(me: MeResponse, destination: FiguresDestination, navigate: (String) -> Unit) {
    val scope = "figures:${me.user.id}:${me.permissions}"
    when (destination) {
        is FiguresDestination.FigureDetail -> key(destination.id) {
            val editor = koinViewModel<FigureEditorViewModel>(key = "$scope:figure:${destination.id}") {
                parametersOf(me.permissions, destination.id)
            }
            FigureEditorScreen(editor) { navigate(ShellRoutes.FIGURES) }
        }
        is FiguresDestination.TemplateDetail -> key(destination.id) {
            val editor = koinViewModel<TemplateEditorViewModel>(key = "$scope:template:${destination.id}") {
                parametersOf(me.permissions, destination.id)
            }
            TemplateEditorScreen(editor) { navigate(ShellRoutes.FIGURE_TEMPLATES) }
        }
        FiguresDestination.Repertoire, FiguresDestination.Templates -> {
            val vm = koinViewModel<FiguresViewModel>(key = scope) { parametersOf(me.permissions) }
            FiguresCatalog(vm, destination == FiguresDestination.Templates, navigate)
        }
    }
}

@Composable
private fun FiguresCatalog(vm: FiguresViewModel, templatesTab: Boolean, navigate: (String) -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    var creatingTemplate by remember { mutableStateOf(false) }
    var types by remember { mutableStateOf(false) }
    LaunchedEffect(vm) { vm.reload() }
    LaunchedEffect(state.createdId, state.createdTemplateId, state.error) {
        state.createdId?.let {
            creating = false
            if (state.error == null) {
                vm.consumeCreated()
                navigate("${ShellRoutes.FIGURES}/$it")
            }
        }
        state.createdTemplateId?.let {
            creatingTemplate = false
            if (state.error == null) {
                vm.consumeCreated()
                navigate("${ShellRoutes.FIGURE_TEMPLATES}/$it")
            }
        }
    }
    if ((state.createdId != null || state.createdTemplateId != null) && state.error == FigureError.IMAGE) {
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
                FigureActions(state, templatesTab, { creating = true }, { creatingTemplate = true }, { types = true })
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!templatesTab, { navigate(ShellRoutes.FIGURES) },
                        label = { Text(stringResource(Res.string.fig_repertoire)) })
                    FilterChip(templatesTab, { navigate(ShellRoutes.FIGURE_TEMPLATES) },
                        label = { Text(stringResource(Res.string.fig_templates)) })
                }
            }
            if (!templatesTab) {
                item {
                    KpiFilterStrip(cards, { id -> vm.filter(FigureStatus.entries.find { it.name == id }) },
                        isCompact = compact)
                }
            }
            item {
                OutlinedTextField(state.query, vm::search, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(Res.string.fig_search)) })
            }
            if (state.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (!creating && !creatingTemplate && !types && state.error != null) item { FigureFailure(state.error, vm::reload) }
            if (templatesTab) {
                if (!state.busy && state.filteredTemplates.isEmpty() && state.error == null) item {
                    Text(stringResource(Res.string.fig_templates_empty))
                }
                items(state.filteredTemplates, key = { it.id }) { template ->
                    Surface(
                        onClick = { navigate("${ShellRoutes.FIGURE_TEMPLATES}/${template.id}") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium, border = BorderStroke(1.dp, TabalaColors.BorderLight),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(template.name, style = MaterialTheme.typography.titleMedium)
                            TemplateSummary(template)
                        }
                    }
                }
            } else {
                if (!state.busy && state.filtered.isEmpty() && state.error == null) item {
                    Text(stringResource(Res.string.fig_empty))
                    if (state.query.isNotEmpty() || state.status != null) {
                        TextButton(onClick = { vm.search(""); vm.filter(null) }) { Text(stringResource(Res.string.fig_clear)) }
                    }
                }
                items(state.filtered, key = { it.id }) { figure ->
                    Surface(
                        onClick = { navigate("${ShellRoutes.FIGURES}/${figure.id}") }, modifier = Modifier.fillMaxWidth(),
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
    }
    if (creating) FigureForm(null, state.templates, state.busy, state.error, { creating = false; vm.clearError() }, vm::create)
    if (creatingTemplate) TemplateForm(null, state.busy, state.error, { creatingTemplate = false; vm.clearError() }, vm::createTemplate)
    if (types && state.canManageTypes) PositionTypesDialog(state, vm) { types = false; vm.clearError() }
}

@Composable
internal fun FigureActions(
    state: FiguresUiState,
    templatesTab: Boolean,
    create: () -> Unit,
    createTemplate: () -> Unit,
    types: () -> Unit,
) {
    FlowRow(Modifier.testTag("figure-actions"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.canWrite && !templatesTab) {
            Button(onClick = create, enabled = !state.busy) { Text(stringResource(Res.string.fig_new)) }
        }
        if (state.canWrite && templatesTab) {
            Button(onClick = createTemplate, enabled = !state.busy) { Text(stringResource(Res.string.fig_new_template)) }
        }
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
        Text("${stringResource(Res.string.fig_default_template)}: ${figure.defaultTemplate?.name ?: "—"}")
        figure.defaultTemplate?.let {
            Text("${stringResource(Res.string.fig_slots)}: ${it.slotCount}")
        }
    }
}

@Composable
internal fun TemplateSummary(template: FigureTemplate) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("${stringResource(Res.string.fig_levels)}: ${template.levels ?: "—"}")
        Text("${stringResource(Res.string.fig_slots)}: ${template.slotCount}")
        template.peopleRequired?.let { Text("${stringResource(Res.string.fig_people)}: $it") }
        template.difficulty?.let { Text("${stringResource(Res.string.fig_difficulty)}: $it/5") }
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
