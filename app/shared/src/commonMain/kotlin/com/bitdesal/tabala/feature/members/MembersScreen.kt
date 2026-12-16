package com.bitdesal.tabala.feature.members

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitdesal.tabala.api.MeResponse
import com.bitdesal.tabala.i18n.LocalLanguage
import com.bitdesal.tabala.i18n.label
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.model.enums.MemberStatus
import com.bitdesal.tabala.ui.components.KpiCardItem
import com.bitdesal.tabala.ui.components.KpiFilterStrip
import com.bitdesal.tabala.ui.components.SectionHeader
import com.bitdesal.tabala.ui.theme.TabalaColors
import com.bitdesal.tabala.ui.theme.TabalaIcons
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.*
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import tabala.app.shared.generated.resources.*

private val MemberMetric.labelRes get() = when (this) {
    MemberMetric.ACTIVE -> Res.string.members_active
    MemberMetric.ACCOUNT -> Res.string.members_account
    MemberMetric.MINOR -> Res.string.members_minors
    MemberMetric.PUBLIC -> Res.string.members_public
}

@Composable
fun MembersScreen(me: MeResponse, memberId: String?, navigate: (String?) -> Unit) {
    val vm = koinViewModel<MembersViewModel>(key = "members:${me.user.id}:${me.permissions}") { parametersOf(me.permissions) }
    val state by vm.state.collectAsStateWithLifecycle()
    DisposableEffect(vm) { onDispose { vm.clearAvatars() } }
    LaunchedEffect(vm, memberId) { vm.open(memberId) }
    LaunchedEffect(state.closeRequested) { if (state.closeRequested) navigate(null) }
    val rows = remember(state.rows, state.filters) { state.rows.filter(state.filters::matches) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxWidth < 760.dp
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    SectionHeader(
                        title = stringResource(Res.string.nav_members), subtitle = stringResource(Res.string.members_subtitle),
                        primaryActionLabel = if (state.canEdit) stringResource(Res.string.members_new).uppercase() else null,
                        onPrimaryAction = if (state.canEdit) ({ vm.create(true) }) else null,
                    )
                    KpiFilterStrip(
                        items = state.metrics.map { metric ->
                            val count = remember(state.rows, metric) { state.rows.count(metric::matches) }
                            KpiCardItem(metric.name, count.toString(), stringResource(metric.labelRes),
                                isSelected = state.filters.metric == metric)
                        },
                        onSelect = { id ->
                            val selected = MemberMetric.valueOf(id).takeUnless { it == state.filters.metric }
                            vm.filter(state.filters.copy(metric = selected))
                        },
                        isCompact = compact,
                    )
                    Filters(state, compact, vm::filter)
                    if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (state.detail == null && !state.creating) MemberErrorBanner(state, vm)
                    if (state.error != null && memberId != null && state.detail == null) {
                        TextButton(onClick = { navigate(null) }) { Text(stringResource(Res.string.action_close)) }
                    }
                    if (!compact) TableHeader(state.canEdit)
                }
            }
            if (rows.isEmpty() && !state.busy) item {
                Text(stringResource(Res.string.members_empty), modifier = Modifier.padding(20.dp))
            }
            items(rows, key = { it.id }) { row ->
                DirectoryRow(row, state.canEdit, compact, vm) { navigate(row.id) }
                HorizontalDivider(color = TabalaColors.BorderLight)
            }
        }
    }
    if (state.creating) NewMemberModal(state, vm)
    state.detail?.takeIf { it.row.id == memberId }?.let { detail ->
        MemberEditDrawer(detail, state, vm) { navigate(null) }
    }
}

@Composable
private fun Filters(state: MembersUiState, compact: Boolean, change: (MemberFilters) -> Unit) {
    val f = state.filters
    val locale = LocalLanguage.current
    val all = stringResource(Res.string.members_all_access)
    val none = stringResource(Res.string.members_no_access)
    val roles = remember(state.rows) { state.rows.flatMap { it.roles }.distinctBy { it.orgRoleId }.sortedBy { it.name } }
    val choices: @Composable RowScope.() -> Unit = {
        val filterWidth = if (compact) Modifier.weight(1f) else Modifier.widthIn(max = 200.dp)
        if (state.canEdit) {
            val access = listOf(all, none) + AccountRole.entries.map { it.label(locale) }
            MemberChoice(if (f.noAccess) none else f.access?.label(locale) ?: all, access, filterWidth) { i ->
                change(f.copy(access = AccountRole.entries.getOrNull(i - 2), noAccess = i == 1))
            }
        }
        val label = stringResource(Res.string.members_all_roles)
        val selectedRole = roles.find { it.orgRoleId == f.roleId }?.name ?: label
        MemberChoice(selectedRole, listOf(label) + roles.map { it.name }, filterWidth) {
            change(f.copy(roleId = roles.getOrNull(it - 1)?.orgRoleId))
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        val searchLabel = if (state.canEdit) Res.string.members_search_email else Res.string.members_search
        OutlinedTextField(f.search, { change(f.copy(search = it)) }, Modifier.weight(1f), singleLine = true,
            placeholder = { Text(stringResource(searchLabel), maxLines = 1, overflow = TextOverflow.Ellipsis) })
        if (!compact) choices()
    }
    if (compact) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), content = choices)
}

@Composable
internal fun MemberChoice(label: String, options: List<String>, modifier: Modifier, select: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(
            onClick = { expanded = true },
            shape = RoundedCornerShape(4.dp),
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Text(label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(TabalaIcons.ChevronDown, null, Modifier.size(18.dp))
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            options.forEachIndexed { index, text ->
                DropdownMenuItem(text = { Text(text) }, onClick = { expanded = false; select(index) })
            }
        }
    }
}

@Composable
private fun TableHeader(board: Boolean) {
    Row(Modifier.fillMaxWidth().background(TabalaColors.SurfaceMuted).padding(16.dp)) {
        val style = MaterialTheme.typography.labelSmall
        Text(stringResource(Res.string.members_person).uppercase(), Modifier.weight(4f), style = style)
        Text(stringResource(Res.string.members_roles).uppercase(), Modifier.weight(3f), style = style)
        Text(stringResource(Res.string.members_status).uppercase(), Modifier.weight(1.7f), style = style)
        if (board) Text(stringResource(Res.string.members_access).uppercase(), Modifier.weight(1.7f), style = style)
        Spacer(Modifier.width(20.dp))
    }
}

@Composable
private fun Badge(text: String, color: Color = TabalaColors.SurfaceMuted) {
    Text(text, Modifier.background(color, RoundedCornerShape(3.dp)).padding(horizontal = 7.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelSmall, color = TabalaColors.InkPrimary)
}

@Composable
private fun DirectoryRow(row: MemberRow, board: Boolean, compact: Boolean, vm: MembersViewModel, onClick: () -> Unit) {
    val locale = LocalLanguage.current
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(4f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MemberAvatar(row, vm)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(row.fullName, fontWeight = FontWeight.Bold)
                row.nickname?.let { Text("«$it»", style = MaterialTheme.typography.bodySmall) }
                if (row.minor) Badge(stringResource(Res.string.members_minor), Color(0xffffe8a6))
                if (row.publicProfile) Badge(stringResource(Res.string.members_public_badge), Color(0xffdeedff))
                if (compact) {
                    if (row.roles.isNotEmpty()) Text(row.roles.joinToString(" · ") { it.name })
                    if (board) Text(row.access?.label(locale) ?: stringResource(Res.string.members_no_access))
                }
            }
        }
        if (!compact) Column(Modifier.weight(3f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            row.roles.forEach { Badge(it.name) }
            if (row.roles.isEmpty()) Text(stringResource(Res.string.profile_readonly_no_roles), style = MaterialTheme.typography.bodySmall)
        }
        Box(Modifier.weight(1.7f)) {
            Badge(row.status.label(locale), if (row.status == MemberStatus.ACTIVE) Color(0xffdef4e5) else TabalaColors.SurfaceMuted)
        }
        if (!compact && board) Text(row.access?.label(locale) ?: stringResource(Res.string.members_no_access), Modifier.weight(1.7f))
        Text("›", Modifier.width(20.dp))
    }
}

@OptIn(ExperimentalResourceApi::class)
@Composable
internal fun MemberAvatar(row: MemberRow, vm: MembersViewModel, thumbnail: Boolean = true) {
    val file = row.avatar
    var bitmap by remember(vm, file, thumbnail) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(vm, file, thumbnail) {
        if (file != null) try {
            bitmap = vm.avatar(file, thumbnail).decodeToImageBitmap()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep initials if the image is missing or visibility has changed.
        }
    }
    val palette = listOf(TabalaColors.NavyAvatar, TabalaColors.Red, Color(0xff216c74), Color(0xff795486))
    Box(Modifier.size(if (thumbnail) 42.dp else 76.dp).clip(CircleShape)
        .background(palette[row.id.hashCode().mod(palette.size)]), contentAlignment = Alignment.Center) {
        val image = bitmap
        if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text(row.fullName.split(' ').take(2).joinToString("") { it.take(1) }.uppercase(), color = Color.White)
    }
}

@Composable
internal fun MemberErrorBanner(state: MembersUiState, vm: MembersViewModel) {
    val error = state.error ?: return
    val message = when (error) {
        MemberError.CONFLICT -> Res.string.version_conflict_message
        MemberError.DUPLICATE -> Res.string.error_duplicate
        MemberError.INVALID -> Res.string.error_invalid_request
        MemberError.IN_USE -> Res.string.error_in_use
        MemberError.FAILED -> Res.string.error_generic
    }
    Text(stringResource(message), color = TabalaColors.Red)
    if (error == MemberError.CONFLICT || error == MemberError.FAILED) {
        TextButton(onClick = vm::reload) { Text(stringResource(Res.string.action_reload)) }
    }
}
