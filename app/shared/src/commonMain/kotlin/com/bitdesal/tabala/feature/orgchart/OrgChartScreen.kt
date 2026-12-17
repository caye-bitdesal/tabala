package com.bitdesal.tabala.feature.orgchart

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitdesal.tabala.api.MeResponse
import com.bitdesal.tabala.model.Area
import com.bitdesal.tabala.model.OrgRole
import com.bitdesal.tabala.model.OrgRoleHolder
import com.bitdesal.tabala.model.enums.AreaKind
import com.bitdesal.tabala.ui.components.KpiCardItem
import com.bitdesal.tabala.ui.components.KpiFilterStrip
import com.bitdesal.tabala.ui.components.SectionHeader
import com.bitdesal.tabala.ui.theme.TabalaColors
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import tabala.app.shared.generated.resources.*

@Composable
fun OrgChartScreen(me: MeResponse) {
    val vm = koinViewModel<OrgChartViewModel>(key = "org-chart:${me.user.id}:${me.permissions}") {
        parametersOf(me.permissions)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxWidth < 900.dp
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    SectionHeader(
                        title = stringResource(Res.string.nav_org_chart),
                        subtitle = stringResource(Res.string.org_chart_subtitle),
                        primaryActionLabel = if (state.canWrite && !compact) stringResource(Res.string.org_chart_edit) else null,
                        onPrimaryAction = if (state.canWrite && !compact) ({ vm.showManageAreas(true) }) else null,
                    )
                    if (compact && state.canWrite) {
                        Button(
                            onClick = { vm.showManageAreas(true) },
                            colors = ButtonDefaults.buttonColors(containerColor = TabalaColors.Red, contentColor = TabalaColors.White),
                            shape = RoundedCornerShape(4.dp),
                        ) {
                            Text(stringResource(Res.string.org_chart_edit).uppercase())
                        }
                    }
                    KpiFilterStrip(
                        items = listOf(
                            KpiCardItem("areas", state.summary.areaCount.toString(), stringResource(Res.string.org_chart_kpi_areas)),
                            KpiCardItem("roles", state.summary.roleCount.toString(), stringResource(Res.string.org_chart_kpi_roles)),
                            KpiCardItem("vacant", state.summary.vacantCount.toString(), stringResource(Res.string.org_chart_kpi_vacant), isAlert = true),
                            KpiCardItem("people", state.summary.peopleWithRolesCount.toString(), stringResource(Res.string.org_chart_kpi_people)),
                        ),
                        onSelect = {},
                        isCompact = compact,
                    )
                    FilterRow(state, vm::setPersonQuery, vm::setVacantOnly, compact)
                    state.personMatch?.let { person ->
                        val summary = stringResource(
                            Res.string.org_chart_person_summary,
                            person.name,
                            person.roleNames.joinToString("; "),
                        )
                        Surface(color = TabalaColors.CreamHighlight, shape = RoundedCornerShape(4.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(summary, Modifier.padding(12.dp), color = TabalaColors.Navy, fontWeight = FontWeight.Medium)
                        }
                    }
                    if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (state.conflict) {
                        Surface(color = TabalaColors.CreamHighlight, shape = RoundedCornerShape(4.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(Res.string.org_chart_conflict), Modifier.weight(1f), color = TabalaColors.Navy)
                                TextButton(onClick = vm::reload) { Text(stringResource(Res.string.org_chart_reload)) }
                            }
                        }
                    } else {
                        state.error?.let { OrgChartErrorText(it) }
                    }
                }
            }
            item {
                Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    AssemblyPill()
                    val board = state.visibleAreas.firstOrNull { it.kind == AreaKind.BOARD }
                    val areas = state.visibleAreas.filter { it.kind != AreaKind.BOARD }
                    if (state.chart != null && board == null && areas.isEmpty()) {
                        Text(stringResource(Res.string.org_chart_empty), color = TabalaColors.InkSecondary)
                    }
                    board?.let {
                        BoardBar(it, compact, state.canWrite, state.personQuery.isNotBlank(), state.highlightedRoleIds, vm)
                    }
                    AreaGrid(areas, compact, state, vm)
                }
            }
        }
    }
    if (state.managingAreas) ManageAreasDrawer(state, vm)
    if (state.creatingArea || state.editingArea != null) AreaEditorDrawer(state, vm)
    state.editingRole?.let { RoleEditorDrawer(it, state, vm) }
}

@Composable
private fun FilterRow(
    state: OrgChartUiState,
    onQuery: (String) -> Unit,
    onVacant: (Boolean) -> Unit,
    compact: Boolean,
) {
    val field = @Composable {
        androidx.compose.material3.OutlinedTextField(
            value = state.personQuery,
            onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text(stringResource(Res.string.org_chart_filter_person)) },
        )
    }
    val toggle = @Composable {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.org_chart_vacant_only), Modifier.padding(end = 8.dp))
            Switch(checked = state.vacantOnly, onCheckedChange = onVacant)
        }
    }
    if (compact) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { field(); toggle() }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.weight(1f)) { field() }
            toggle()
        }
    }
}

@Composable
private fun OrgChartErrorText(error: OrgChartError) {
    val text = when (error) {
        OrgChartError.CONFLICT -> stringResource(Res.string.org_chart_conflict)
        OrgChartError.DUPLICATE -> stringResource(Res.string.error_duplicate)
        OrgChartError.IN_USE -> stringResource(Res.string.error_in_use)
        OrgChartError.INVALID -> stringResource(Res.string.error_invalid_request)
        OrgChartError.FAILED -> stringResource(Res.string.error_generic)
    }
    Text(text, color = TabalaColors.Red, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun AssemblyPill() {
    Surface(color = TabalaColors.InkPrimary, shape = RoundedCornerShape(50), modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(
                stringResource(Res.string.org_chart_assembly),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                color = TabalaColors.White,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun BoardBar(
    area: Area,
    compact: Boolean,
    canWrite: Boolean,
    filtering: Boolean,
    highlighted: Set<String>,
    vm: OrgChartViewModel,
) {
    Surface(color = TabalaColors.Navy, shape = RoundedCornerShape(4.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(area.name, Modifier.weight(1f), color = TabalaColors.White, style = MaterialTheme.typography.titleMedium)
                if (canWrite) EditAreaButton(area, vm, onDark = true)
            }
            RoleColumns(area.roles, if (compact) 1 else 4, filtering, highlighted, onDark = true) {
                if (canWrite) vm.editRole(it)
            }
        }
    }
}

@Composable
private fun AreaGrid(areas: List<Area>, compact: Boolean, state: OrgChartUiState, vm: OrgChartViewModel) {
    val columns = if (compact) 1 else 3
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        areas.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                row.forEach { area ->
                    AreaCard(area, state, vm, Modifier.weight(1f))
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun AreaCard(area: Area, state: OrgChartUiState, vm: OrgChartViewModel, modifier: Modifier) {
    val vacant = area.roles.count { it.vacant }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, TabalaColors.BorderLight),
        color = TabalaColors.White,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(colorFromHex(area.color)))
                Spacer(Modifier.width(8.dp))
                Text(area.name, Modifier.weight(1f), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (state.canWrite) EditAreaButton(area, vm, onDark = false)
            }
            Text(
                stringResource(Res.string.org_chart_vacant_count, vacant),
                color = TabalaColors.InkSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
            area.roles.forEach { role ->
                RoleRow(role, state.personQuery.isNotBlank(), state.highlightedRoleIds, onDark = false) {
                    if (state.canWrite) vm.editRole(role)
                }
            }
        }
    }
}

@Composable
private fun EditAreaButton(area: Area, vm: OrgChartViewModel, onDark: Boolean) {
    OutlinedButton(
        onClick = {
            val full = vm.state.value.chart?.areas?.firstOrNull { it.id == area.id } ?: area
            vm.editArea(full)
        },
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        border = BorderStroke(1.dp, if (onDark) TabalaColors.White else TabalaColors.BorderLight),
    ) {
        Text(stringResource(Res.string.org_chart_edit_area).uppercase(), color = if (onDark) TabalaColors.White else TabalaColors.InkPrimary)
    }
}

@Composable
private fun RoleColumns(
    roles: List<OrgRole>,
    columns: Int,
    filtering: Boolean,
    highlighted: Set<String>,
    onDark: Boolean,
    onRole: (OrgRole) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        roles.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { role ->
                    Box(Modifier.weight(1f)) { RoleRow(role, filtering, highlighted, onDark, onRole) }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun RoleRow(
    role: OrgRole,
    filtering: Boolean,
    highlighted: Set<String>,
    onDark: Boolean,
    onClick: (OrgRole) -> Unit,
) {
    val active = role.id in highlighted
    val dim = filtering && !active
    val background = when {
        role.vacant -> TabalaColors.CreamHighlight
        active -> TabalaColors.CreamHighlight
        onDark -> Color.Transparent
        else -> TabalaColors.SurfaceMuted
    }
    val ink = if (onDark && !role.vacant && !active) TabalaColors.White else TabalaColors.InkPrimary
    Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (dim) 0.4f else 1f)
            .clip(RoundedCornerShape(4.dp))
            .background(background)
            .clickable { onClick(role) }
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (role.isLead) Text("\u2605", color = TabalaColors.Yellow, fontWeight = FontWeight.Bold)
        Column(Modifier.weight(1f)) {
            Text(role.name, color = ink, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (role.vacant) {
                Text(stringResource(Res.string.org_chart_vacant), color = TabalaColors.Red, style = MaterialTheme.typography.bodySmall)
            } else {
                role.holders.forEach { holder ->
                    Text(holder.displayName(), color = ink, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

internal fun OrgRoleHolder.displayName(): String =
    listOfNotNull(name, lastNames).joinToString(" ").ifBlank { nickname ?: name }

internal fun colorFromHex(hex: String?): Color {
    val digits = hex?.trim()?.removePrefix("#")?.takeIf { it.isNotEmpty() } ?: return TabalaColors.Red
    val parsed = digits.toLongOrNull(16) ?: return TabalaColors.Red
    val argb = if (digits.length <= 6) 0xFF000000L or parsed else parsed
    return Color(argb.toInt())
}
