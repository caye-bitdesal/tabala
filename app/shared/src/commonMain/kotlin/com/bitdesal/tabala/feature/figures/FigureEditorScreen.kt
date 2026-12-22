package com.bitdesal.tabala.feature.figures

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitdesal.tabala.model.FileRef
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.stringResource
import tabala.app.shared.generated.resources.*
import kotlinx.coroutines.CancellationException

private const val FigureImageMaxWidthFraction = 0.5f

@Composable
internal fun FigureEditorScreen(vm: FigureEditorViewModel, back: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val uri = LocalUriHandler.current
    val figure = state.figure
    LaunchedEffect(vm) { if (figure != null && !state.busy && !state.deleted) vm.reload() }
    LaunchedEffect(state.deleted) { if (state.deleted) back() }
    LaunchedEffect(figure?.version) { editing = false }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = back, enabled = !state.busy) {
            Text(stringResource(Res.string.fig_back))
        }
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (!editing) FigureFailure(state.error, vm::reload)
        if (figure == null) return@Column
        Text(figure.name, style = MaterialTheme.typography.headlineSmall)
        FigureSummary(figure)
        figure.description?.let { Text(it) }
        figure.firstPerformedAt?.let { Text(it.toString()) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.canWrite) {
                OutlinedButton(onClick = { editing = true }, enabled = state.editable) {
                    Text(stringResource(Res.string.fig_edit))
                }
                if (figure.image != null) TextButton(onClick = { vm.image(null) }, enabled = state.editable) {
                    Text(stringResource(Res.string.fig_remove_image))
                }
                TextButton(onClick = { deleting = true }, enabled = state.editable) {
                    Text(stringResource(Res.string.fig_delete), color = MaterialTheme.colorScheme.error)
                }
            }
            figure.videoUrl?.takeIf { it.startsWith("https://") || it.startsWith("http://") }?.let { url ->
                TextButton(onClick = { uri.openUri(url) }) { Text(stringResource(Res.string.fig_view_video)) }
            }
        }
        figure.image?.let { FigureImage(it, figure.name, vm::preview) }
        figure.defaultTemplate?.let { template ->
            HorizontalDivider()
            Text(stringResource(Res.string.fig_default_template), style = MaterialTheme.typography.titleLarge)
            TemplateSummary(template)
            val preview = template.slots.associate {
                Cell(it.x, it.y, it.z) to GridOccupant(it.id, it.positionTypeId, null, it.x, it.y, it.z)
            }
            var selected by remember(template.id) { mutableStateOf(Cell(0, 0, 0)) }
            FigureGrid(
                draft = preview, selected = selected, types = state.types, members = emptyList(),
                editable = false, canWrite = false, select = { selected = it }, move = { _, _ -> },
                modifier = Modifier.fillMaxWidth(), readOnlyGeometry = true,
            )
        }
    }
    if (figure != null && editing) {
        FigureForm(figure, state.templates, state.busy, state.error, { editing = false }, vm::update)
    }
    if (figure != null && deleting) ConfirmFigureAction(stringResource(Res.string.fig_confirm_delete, figure.name),
        Res.string.fig_delete, { deleting = false }) { deleting = false; vm.delete() }
}

@OptIn(ExperimentalResourceApi::class)
@Composable
internal fun FigureImage(file: FileRef, name: String, preview: suspend (FileRef) -> ByteArray) {
    var bitmap by remember(file.id) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(file.id) { mutableStateOf(false) }
    LaunchedEffect(file.id) {
        try {
            bitmap = preview(file).decodeToImageBitmap()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    if (failed) FigureFailure(FigureError.FAILED)
    bitmap?.let { decoded ->
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            Image(
                decoded,
                name,
                Modifier
                    .widthIn(max = maxWidth * FigureImageMaxWidthFraction)
                    .wrapContentWidth(Alignment.Start),
                contentScale = ContentScale.Inside,
            )
        }
    }
}
