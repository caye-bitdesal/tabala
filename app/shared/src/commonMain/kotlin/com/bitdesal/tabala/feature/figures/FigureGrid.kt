package com.bitdesal.tabala.feature.figures

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import tabala.app.shared.generated.resources.*
import kotlin.math.floor

private fun Offset.cell(origin: Offset, step: Float, level: Int) = Cell(
    floor((x - origin.x) / step + 0.5f).toInt(), floor((y - origin.y) / step + 0.5f).toInt(), level,
)

private fun Offset.bounded(step: Float) = Offset(
    x.coerceIn(figureAxis.first * step, figureAxis.last * step),
    y.coerceIn(figureAxis.first * step, figureAxis.last * step),
)

@Composable
internal fun FigureGrid(
    draft: Map<Cell, GridOccupant>,
    selected: Cell,
    types: List<com.bitdesal.tabala.model.PositionType>,
    members: List<FigureMember>,
    editable: Boolean,
    canWrite: Boolean,
    select: (Cell) -> Unit,
    move: (Cell, Cell) -> Unit,
    modifier: Modifier = Modifier,
    readOnlyGeometry: Boolean = false,
    onOccupantTap: ((Cell) -> Unit)? = null,
) {
    val level = selected.z
    var zoom by remember { mutableIntStateOf(72) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var source by remember(level) { mutableStateOf<Cell?>(null) }
    var hover by remember(level) { mutableStateOf<Cell?>(null) }
    val step = with(LocalDensity.current) { zoom.dp.toPx() }
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelMedium
    val labels = remember(types) { types.associate { it.id to it.name } }
    val people = remember(members) { members.associate { it.id to it.name } }
    val assigned = stringResource(Res.string.fig_assigned)
    val description = stringResource(Res.string.fig_cell, selected.x, selected.y, level)
    val layer = remember(draft, level) { draft.filterKeys { it.z == level } }
    val geometryEditable = editable && !readOnlyGeometry
    val latestPan by rememberUpdatedState(pan)
    val latestSelect by rememberUpdatedState(select)
    val latestMove by rememberUpdatedState(move)
    val latestLayer by rememberUpdatedState(layer)
    val latestOnOccupantTap by rememberUpdatedState(onOccupantTap)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            figureLevels.forEach { z ->
                val label = stringResource(Res.string.fig_level, z)
                FilterChip(
                    selected = level == z, onClick = { select(selected.copy(z = z)) },
                    modifier = Modifier.widthIn(min = 48.dp).testTag("figure-level-$z")
                        .semantics { contentDescription = label },
                    label = { Text(if (z == 0) stringResource(Res.string.fig_base) else z.toString()) },
                )
            }
        }
        FlowRow {
            fun resize(next: Int) { pan *= next.toFloat() / zoom; zoom = next }
            TextButton(onClick = { resize(zoom - 12) }, enabled = zoom > 48) { Text(stringResource(Res.string.fig_zoom_out)) }
            TextButton(onClick = { pan = Offset.Zero; select(Cell(0, 0, level)) }) { Text(stringResource(Res.string.fig_center)) }
            TextButton(onClick = { resize(zoom + 12) }, enabled = zoom < 120) { Text(stringResource(Res.string.fig_zoom_in)) }
        }
        Canvas(
            Modifier.fillMaxWidth().height(360.dp).clipToBounds().background(colors.surface)
                .testTag("figure-grid").semantics { contentDescription = description }
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                    val next = when (event.key) {
                        Key.DirectionUp -> selected.copy(y = selected.y - 1)
                        Key.DirectionDown -> selected.copy(y = selected.y + 1)
                        Key.DirectionLeft -> selected.copy(x = selected.x - 1)
                        Key.DirectionRight -> selected.copy(x = selected.x + 1)
                        else -> return@onKeyEvent false
                    }
                    if (next.valid) {
                        pan = Offset(-next.x * step, -next.y * step)
                        select(next)
                    }
                    true
                }.focusable()
                .pointerInput(step, level) {
                    detectTapGestures { point ->
                        val center = Offset(size.width / 2f, size.height / 2f) + latestPan
                        val tapped = point.cell(center, step, level).takeIf { it.valid }
                        if (tapped != null) {
                            latestSelect(tapped)
                            if (tapped in latestLayer) {
                                latestOnOccupantTap?.invoke(tapped)
                            }
                        }
                    }
                }
                .pointerInput(step, level, geometryEditable) {
                    fun origin() = Offset(size.width / 2f, size.height / 2f) + latestPan
                    fun reset() { source = null; hover = null }
                    detectDragGestures(
                        onDragStart = { point ->
                            source = point.cell(origin(), step, level).takeIf { geometryEditable && it in latestLayer }
                        },
                        onDragCancel = ::reset,
                        onDragEnd = {
                            val from = source
                            val to = hover
                            reset()
                            if (from != null && to != null && to.valid && to !in latestLayer) latestMove(from, to)
                        },
                    ) { change, delta ->
                        change.consume()
                        if (source == null) pan = (latestPan + delta).bounded(step)
                        else hover = change.position.cell(origin(), step, level)
                    }
                },
        ) {
            val origin = center + pan
            val half = step / 2
            val edge = (figureAxis.last + 0.5f) * step
            for (index in figureAxis.first..figureAxis.last + 1) {
                val x = origin.x + index * step - half
                val y = origin.y + index * step - half
                drawLine(colors.outlineVariant, Offset(x, origin.y - edge), Offset(x, origin.y + edge))
                drawLine(colors.outlineVariant, Offset(origin.x - edge, y), Offset(origin.x + edge, y))
            }
            val box = Size(step - 6.dp.toPx(), step - 6.dp.toPx())
            val radius = CornerRadius(6.dp.toPx())
            fun Cell.topLeft() = origin + Offset(x * step - box.width / 2, y * step - box.height / 2)
            drawCircle(colors.outline, 3.dp.toPx(), origin)
            layer.forEach { (cell, position) ->
                val tl = cell.topLeft()
                if (tl.x !in -step..size.width || tl.y !in -step..size.height) return@forEach
                val taken = position.userId != null
                val fill = if (taken) colors.primaryContainer else colors.surfaceVariant
                val ink = if (taken) colors.onPrimaryContainer else colors.onSurfaceVariant
                drawRoundRect(fill, tl, box, radius)
                val type = labels[position.positionTypeId].orEmpty()
                val lines = if (taken) listOf(type, people[position.userId] ?: assigned) else listOf(type)
                lines.forEachIndexed { i, text ->
                    val layout = measurer.measure(text, style.copy(color = ink), maxLines = 1,
                        overflow = TextOverflow.Ellipsis, constraints = Constraints(maxWidth = (box.width - 4.dp.toPx()).toInt()))
                    drawText(layout, topLeft = tl + Offset((box.width - layout.size.width) / 2,
                        box.height / 2 + (i - lines.size / 2f) * layout.size.height))
                }
            }
            drawRoundRect(colors.primary, selected.topLeft(), box, radius, style = Stroke(2.dp.toPx()))
            hover?.takeIf { it.valid }?.let {
                drawRoundRect(if (it in layer) colors.error else colors.primary, it.topLeft(), box, radius,
                    alpha = 0.35f)
            }
        }
        if (canWrite) Text(
            stringResource(if (readOnlyGeometry) Res.string.fig_lineup_hint else Res.string.fig_hint),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
