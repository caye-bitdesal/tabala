package com.bitdesal.tabala.feature.orgchart

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.model.Area
import com.bitdesal.tabala.model.AreaCreate
import com.bitdesal.tabala.model.AreaPatch
import com.bitdesal.tabala.model.OrgRole
import com.bitdesal.tabala.model.OrgRoleCreate
import com.bitdesal.tabala.model.UserBoard
import com.bitdesal.tabala.model.enums.AreaKind
import com.bitdesal.tabala.model.enums.AreaStatus
import com.bitdesal.tabala.model.enums.MeetingFrequency
import com.bitdesal.tabala.ui.components.RightSideSheet
import com.bitdesal.tabala.ui.theme.TabalaColors
import org.jetbrains.compose.resources.stringResource
import tabala.app.shared.generated.resources.*

@Composable
internal fun ManageAreasDrawer(state: OrgChartUiState, vm: OrgChartViewModel) {
    var pendingDelete by remember { mutableStateOf<Area?>(null) }
    RightSideSheet(
        title = stringResource(Res.string.org_chart_manage_title),
        onDismiss = { vm.showManageAreas(false) },
        onSave = { vm.showManageAreas(false) },
        saveLabel = stringResource(Res.string.org_chart_save_changes).uppercase(),
        isSaving = state.busy,
    ) {
        OutlinedButton(onClick = { vm.showCreateArea(true) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.org_chart_add_area))
        }
        val areas = state.chart?.areas.orEmpty()
        val movable = areas.filter { it.kind != AreaKind.BOARD }
        areas.forEach { area ->
            HorizontalDivider(color = TabalaColors.BorderLight)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(area.name, fontWeight = FontWeight.Bold)
                StatusChoice(area.status) { status ->
                    vm.patchArea(area.id, AreaPatch(version = area.version, status = PatchField.Value(status)))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (area.kind != AreaKind.BOARD) {
                        val index = movable.indexOfFirst { it.id == area.id }
                        TextButton(onClick = { vm.moveArea(area.id, -1) }, enabled = index > 0) {
                            Text(stringResource(Res.string.org_chart_up))
                        }
                        TextButton(onClick = { vm.moveArea(area.id, 1) }, enabled = index in 0 until movable.lastIndex) {
                            Text(stringResource(Res.string.org_chart_down))
                        }
                    }
                    TextButton(onClick = { pendingDelete = area }) {
                        Text(stringResource(Res.string.org_chart_delete), color = TabalaColors.Red)
                    }
                }
            }
        }
    }
    pendingDelete?.let { area ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(Res.string.org_chart_delete)) },
            text = { Text(stringResource(Res.string.org_chart_delete_confirm, area.name)) },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    vm.deleteArea(area.id)
                }) { Text(stringResource(Res.string.org_chart_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(Res.string.action_cancel)) }
            },
        )
    }
}

@Composable
internal fun AreaEditorDrawer(state: OrgChartUiState, vm: OrgChartViewModel) {
    val area = state.editingArea
    val title = if (area == null) stringResource(Res.string.org_chart_new_area) else stringResource(Res.string.org_chart_edit_area)
    var name by remember(area?.id, area?.version) { mutableStateOf(area?.name.orEmpty()) }
    var slug by remember(area?.id, area?.version) { mutableStateOf(area?.slug.orEmpty()) }
    var slugEdited by remember(area?.id) { mutableStateOf(area != null) }
    var description by remember(area?.id, area?.version) { mutableStateOf(area?.description.orEmpty()) }
    var status by remember(area?.id, area?.version) { mutableStateOf(area?.status ?: AreaStatus.ACTIVE) }
    var color by remember(area?.id, area?.version) { mutableStateOf(area?.color ?: "#BB2029") }
    var whatsapp by remember(area?.id, area?.version) { mutableStateOf(area?.whatsappGroup.orEmpty()) }
    var frequency by remember(area?.id, area?.version) { mutableStateOf(area?.meetingFrequency) }
    var notes by remember(area?.id, area?.version) { mutableStateOf(area?.notes.orEmpty()) }
    var newRole by remember(area?.id) { mutableStateOf("") }
    RightSideSheet(
        title = title,
        onDismiss = {
            if (area == null) {
                vm.showCreateArea(false)
                vm.showManageAreas(true)
            } else {
                vm.editArea(null)
            }
        },
        onSave = {
            val cleanSlug = slug.ifBlank { slugify(name) }
            if (area == null) {
                vm.createArea(
                    AreaCreate(
                        name = name.trim(),
                        slug = cleanSlug,
                        description = description.trim().ifBlank { null },
                        status = status,
                        color = color.trim().ifBlank { null },
                        whatsappGroup = whatsapp.trim().ifBlank { null },
                        meetingFrequency = frequency,
                        notes = notes.trim().ifBlank { null },
                    ),
                )
            } else {
                vm.patchArea(
                    area.id,
                    AreaPatch(
                        version = area.version,
                        name = changed(area.name, name.trim()),
                        slug = changed(area.slug, cleanSlug),
                        description = changedNullable(area.description, description),
                        status = if (status == area.status) PatchField.Absent else PatchField.Value(status),
                        color = changedNullable(area.color, color),
                        whatsappGroup = changedNullable(area.whatsappGroup, whatsapp),
                        meetingFrequency = if (frequency == area.meetingFrequency) PatchField.Absent else frequency.toPatch(),
                        notes = changedNullable(area.notes, notes),
                    ),
                )
            }
        },
        saveEnabled = name.isNotBlank(),
        isSaving = state.busy,
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = {
                name = it
                if (!slugEdited) slug = slugify(it)
            },
            label = { Text(stringResource(Res.string.org_chart_name)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        OutlinedTextField(
            value = slug,
            onValueChange = { slugEdited = true; slug = slugify(it) },
            label = { Text(stringResource(Res.string.org_chart_slug)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        OutlinedTextField(
            value = description,
            onValueChange = { description = it },
            label = { Text(stringResource(Res.string.org_chart_description)) },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
        )
        Text(stringResource(Res.string.org_chart_status), style = MaterialTheme.typography.labelLarge)
        StatusChoice(status) { status = it }
        OutlinedTextField(
            value = color,
            onValueChange = { color = it },
            label = { Text(stringResource(Res.string.org_chart_color)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        OutlinedTextField(
            value = whatsapp,
            onValueChange = { whatsapp = it },
            label = { Text(stringResource(Res.string.org_chart_whatsapp)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        Text(stringResource(Res.string.org_chart_frequency), style = MaterialTheme.typography.labelLarge)
        FrequencyChoice(frequency) { frequency = it }
        Surface(
            color = TabalaColors.CreamHighlight,
            border = BorderStroke(1.dp, TabalaColors.Yellow),
            shape = RoundedCornerShape(4.dp),
        ) {
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text(stringResource(Res.string.org_chart_notes)) },
                modifier = Modifier.fillMaxWidth().background(TabalaColors.CreamHighlight),
                minLines = 3,
            )
        }
        if (area != null) {
            HorizontalDivider(color = TabalaColors.BorderLight)
            Text(stringResource(Res.string.org_chart_add_role), fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newRole,
                    onValueChange = { newRole = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = { Text(stringResource(Res.string.org_chart_name)) },
                )
                OutlinedButton(
                    onClick = {
                        vm.createRole(OrgRoleCreate(areaId = area.id, name = newRole.trim()))
                        newRole = ""
                    },
                    enabled = newRole.isNotBlank(),
                ) { Text(stringResource(Res.string.org_chart_add_role)) }
            }
        }
    }
}

@Composable
internal fun RoleEditorDrawer(role: OrgRole, state: OrgChartUiState, vm: OrgChartViewModel) {
    var name by remember(role.id, role.version) { mutableStateOf(role.name) }
    var description by remember(role.id, role.version) { mutableStateOf(role.description.orEmpty()) }
    var lead by remember(role.id, role.version) { mutableStateOf(role.isLead) }
    var holderIds by remember(role.id, role.version) { mutableStateOf(role.holderIds.toSet()) }
    var query by remember(role.id) { mutableStateOf("") }
    RightSideSheet(
        title = stringResource(Res.string.org_chart_edit_role),
        subtitle = role.name,
        onDismiss = { vm.editRole(null) },
        onSave = {
            vm.saveRole(
                role = role,
                name = name.trim(),
                description = description.trim().ifBlank { null },
                isLead = lead,
                holderIds = holderIds.toList(),
            )
        },
        saveEnabled = name.isNotBlank(),
        isSaving = state.busy,
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(stringResource(Res.string.org_chart_name)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        OutlinedTextField(
            value = description,
            onValueChange = { description = it },
            label = { Text(stringResource(Res.string.org_chart_description)) },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.org_chart_lead), Modifier.weight(1f))
            Switch(checked = lead, onCheckedChange = { lead = it })
        }
        Text(stringResource(Res.string.org_chart_holders), fontWeight = FontWeight.Bold)
        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it
                vm.searchCandidates(it)
            },
            label = { Text(stringResource(Res.string.org_chart_search_members)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        role.holders.filter { it.id in holderIds }.forEach { holder ->
            HolderCheck(holder.displayName(), checked = true) { holderIds = holderIds - holder.id }
        }
        state.candidates.filter { candidate -> candidate.id !in holderIds }.forEach { person ->
            HolderCheck(person.displayName(), checked = false) { holderIds = holderIds + person.id }
        }
    }
}

@Composable
private fun HolderCheck(label: String, checked: Boolean, onToggle: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Text(label, Modifier.weight(1f))
    }
}

@Composable
private fun StatusChoice(selected: AreaStatus, onSelect: (AreaStatus) -> Unit) {
    ChoiceRow(
        label = selected.label(),
        options = AreaStatus.entries.map { it to it.label() },
        onSelect = onSelect,
    )
}

@Composable
private fun FrequencyChoice(selected: MeetingFrequency?, onSelect: (MeetingFrequency?) -> Unit) {
    val none = stringResource(Res.string.org_chart_freq_none)
    val options = listOf<Pair<MeetingFrequency?, String>>(null to none) +
        MeetingFrequency.entries.map { it to it.label() }
    ChoiceRow(selected?.label() ?: none, options, onSelect)
}

@Composable
private fun <T> ChoiceRow(label: String, options: List<Pair<T, String>>, onSelect: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(4.dp)) {
            Text(label, Modifier.weight(1f))
        }
        androidx.compose.material3.DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(option.second) },
                    onClick = {
                        expanded = false
                        onSelect(option.first)
                    },
                )
            }
        }
    }
}

@Composable
private fun AreaStatus.label(): String = when (this) {
    AreaStatus.ACTIVE -> stringResource(Res.string.org_chart_status_active)
    AreaStatus.DEVELOPING -> stringResource(Res.string.org_chart_status_developing)
    AreaStatus.INACTIVE -> stringResource(Res.string.org_chart_status_inactive)
}

@Composable
private fun MeetingFrequency.label(): String = when (this) {
    MeetingFrequency.WEEKLY -> stringResource(Res.string.org_chart_freq_weekly)
    MeetingFrequency.BIWEEKLY -> stringResource(Res.string.org_chart_freq_biweekly)
    MeetingFrequency.MONTHLY -> stringResource(Res.string.org_chart_freq_monthly)
    MeetingFrequency.AS_NEEDED -> stringResource(Res.string.org_chart_freq_as_needed)
}

private fun UserBoard.displayName(): String =
    listOfNotNull(name, lastNames).joinToString(" ").ifBlank { nickname ?: name }

private fun changed(current: String, edited: String): PatchField<String> =
    if (edited == current) PatchField.Absent else PatchField.Value(edited)

private fun changedNullable(current: String?, edited: String): PatchField<String> {
    val value = edited.trim().ifBlank { null }
    return when {
        value == current -> PatchField.Absent
        value == null -> PatchField.Null
        else -> PatchField.Value(value)
    }
}

private fun MeetingFrequency?.toPatch(): PatchField<MeetingFrequency> =
    if (this == null) PatchField.Null else PatchField.Value(this)

internal fun slugify(name: String): String {
    val folded = name.lowercase()
        .replace('\u00e0', 'a').replace('\u00e1', 'a').replace('\u00e4', 'a')
        .replace('\u00e8', 'e').replace('\u00e9', 'e').replace('\u00eb', 'e')
        .replace('\u00ec', 'i').replace('\u00ed', 'i').replace('\u00ef', 'i')
        .replace('\u00f2', 'o').replace('\u00f3', 'o').replace('\u00f6', 'o')
        .replace('\u00f9', 'u').replace('\u00fa', 'u').replace('\u00fc', 'u')
        .replace('\u00e7', 'c').replace('\u00f1', 'n')
    return folded.map { char -> if (char.isLetterOrDigit()) char else '-' }
        .joinToString("")
        .replace(Regex("-+"), "-")
        .trim('-')
}
