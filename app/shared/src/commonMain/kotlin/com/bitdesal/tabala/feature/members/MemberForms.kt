package com.bitdesal.tabala.feature.members

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bitdesal.tabala.i18n.LocalLanguage
import com.bitdesal.tabala.i18n.label
import com.bitdesal.tabala.model.*
import com.bitdesal.tabala.model.enums.*
import com.bitdesal.tabala.platform.memberImagePicker
import com.bitdesal.tabala.ui.components.CenteredFormModal
import com.bitdesal.tabala.ui.theme.TabalaColors
import com.bitdesal.tabala.util.DateTimeFormat
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import tabala.app.shared.generated.resources.*
import kotlin.time.Clock

private val MemberTab.title get() = when (this) {
    MemberTab.PERSONAL -> Res.string.members_personal
    MemberTab.GROUP -> Res.string.members_group
    MemberTab.CONTACT -> Res.string.members_tab_contact
    MemberTab.GUARDIANS -> Res.string.members_guardians
    MemberTab.CONSENT -> Res.string.members_consent
    MemberTab.ACCESS -> Res.string.members_access
}

internal class MemberDraft(private val initial: UserCreate, locale: PreferredLocale) {
    var data by mutableStateOf(initial)
    var birth by mutableStateOf(initial.birthDate?.let { DateTimeFormat.formatInputDate(it, locale) }.orEmpty())
    var joined by mutableStateOf(initial.joinedAt?.let { DateTimeFormat.formatInputDate(it, locale) }.orEmpty())
    var left by mutableStateOf(initial.leftAt?.let { DateTimeFormat.formatInputDate(it, locale) }.orEmpty())
    var height by mutableStateOf(initial.heightCm?.toString().orEmpty())
    var weight by mutableStateOf(initial.weightKg?.toString().orEmpty())
    var number by mutableStateOf(initial.memberNumber?.toString().orEmpty())
    fun dirty(locale: PreferredLocale) = parsed(locale) != initial

    fun parsed(locale: PreferredLocale): UserCreate? = try {
        data.copy(
            birthDate = birth.ifBlank { null }?.let { DateTimeFormat.parseInputDate(it, locale) },
            joinedAt = joined.ifBlank { null }?.let { DateTimeFormat.parseInputDate(it, locale) },
            leftAt = left.ifBlank { null }?.let { DateTimeFormat.parseInputDate(it, locale) },
            heightCm = height.ifBlank { null }?.toInt(),
            weightKg = weight.ifBlank { null }?.toInt(),
            memberNumber = number.ifBlank { null }?.toInt(),
        )
    } catch (_: IllegalArgumentException) { null }

    fun submit(vm: MembersViewModel, locale: PreferredLocale) {
        val member = parsed(locale) ?: return vm.invalid()
        val consent = member.consent
        vm.save(if (consent != initial.consent && !consent.signedBy.isNullOrBlank()) {
            member.copy(consent = consent.copy(signedAt = Clock.System.now()))
        } else member)
    }
}

@Composable
internal fun NewMemberModal(state: MembersUiState, vm: MembersViewModel) {
    val locale = LocalLanguage.current
    val draft = remember { MemberDraft(UserCreate(""), locale) }
    CenteredFormModal(
        title = stringResource(Res.string.members_new),
        subtitle = stringResource(Res.string.members_new_subtitle),
        onDismiss = { if (!state.busy) vm.create(false) },
        onConfirm = { draft.submit(vm, locale) },
        confirmEnabled = draft.data.name.isNotBlank(),
        isSubmitting = state.busy,
        confirmLabel = stringResource(Res.string.members_create),
    ) {
        MemberErrorBanner(state, vm)
        NewMemberQuickFields(draft)
    }
}

@Composable
internal fun MemberEditDrawer(detail: MemberDetail, state: MembersUiState, vm: MembersViewModel, close: () -> Unit) {
    val locale = LocalLanguage.current
    val original = (detail as? MemberDetail.Board)?.user
    val draft = remember(original, locale) { original?.let { MemberDraft(it.editable(), locale) } }
    val canSave = draft != null && state.tab != MemberTab.ACCESS
    var confirmDelete by remember { mutableStateOf(false) }
    val row = detail.row
    CenteredFormModal(
        title = if (draft != null) stringResource(Res.string.members_edit) else stringResource(Res.string.members_person),
        subtitle = listOfNotNull(row.fullName, row.nickname).joinToString(" · "),
        onDismiss = { if (!state.busy) close() },
        onConfirm = { draft?.submit(vm, locale) },
        confirmLabel = if (canSave) stringResource(Res.string.action_save) else null,
        cancelLabel = stringResource(if (canSave) Res.string.action_cancel else Res.string.action_close),
        confirmEnabled = draft?.dirty(locale) == true && draft.data.name.isNotBlank(),
        isSubmitting = state.busy,
        maxWidth = 720.dp,
        maxHeight = 720.dp,
    ) {
        MemberErrorBanner(state, vm)
        Row(verticalAlignment = Alignment.CenterVertically) {
            MemberAvatar(row, vm, thumbnail = false)
            if (draft != null && !draft.dirty(locale) && !state.busy) Column {
                memberImagePicker?.let { picker ->
                    TextButton(onClick = {
                        picker.open { image ->
                            if (vm.state.value.detail?.row?.id == row.id) {
                                if (image == null) vm.invalid() else vm.changeAvatar(image)
                            }
                        }
                    }) { Text(stringResource(Res.string.profile_change_photo)) }
                }
                if (row.avatar != null) TextButton(onClick = { vm.changeAvatar(null) }) {
                    Text(stringResource(Res.string.members_remove_photo))
                }
            }
        }
        if (draft?.dirty(locale) == true) Text(stringResource(Res.string.members_save_first), style = MaterialTheme.typography.bodySmall)
        MemberTabs(state, vm::tab)
        when {
            detail is MemberDetail.Staff -> StaffFields(detail.user, state.tab)
            state.tab == MemberTab.ACCESS && state.canAdmin && original != null && draft?.dirty(locale) == false ->
                AccountPanel(original, state, vm)
            draft != null && state.tab != MemberTab.ACCESS -> EditFields(state.tab, draft)
        }
        if (draft != null && state.tab == MemberTab.GROUP) {
            Text(stringResource(Res.string.profile_readonly_roles), style = MaterialTheme.typography.labelMedium)
            Text(row.roles.joinToString { it.name }.ifBlank { stringResource(Res.string.profile_readonly_no_roles) })
            TextButton(enabled = !state.busy, onClick = { confirmDelete = true }) {
                Text(stringResource(Res.string.members_delete), color = TabalaColors.Red)
            }
        }
    }
    if (confirmDelete) ConfirmMemberAction(stringResource(Res.string.members_delete_warning, row.fullName),
        onCancel = { confirmDelete = false }, onConfirm = { confirmDelete = false; vm.delete() })
}

@Composable
private fun MemberTabs(state: MembersUiState, select: (MemberTab) -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        state.tabs.forEach { tab ->
            FilterChip(selected = state.tab == tab, enabled = !state.busy, onClick = { select(tab) },
                label = { Text(stringResource(tab.title)) })
        }
    }
}

@Composable
private fun StaffFields(user: UserStaff, tab: MemberTab) {
    val locale = LocalLanguage.current
    @Composable fun field(label: StringResource, value: String?) {
        if (!value.isNullOrBlank()) Text("${stringResource(label)}: $value")
    }
    when (tab) {
        MemberTab.PERSONAL -> {
            field(Res.string.members_name, user.name)
            field(Res.string.members_last, user.lastNames)
            field(Res.string.profile_field_nickname, user.nickname)
            if (user.isMinor) Text(stringResource(Res.string.members_minor))
            field(Res.string.profile_field_about_me, user.aboutMe)
        }
        MemberTab.GROUP -> {
            field(Res.string.members_status, user.status.label(locale))
            field(Res.string.profile_readonly_membership_type, user.membershipType?.label(locale))
            field(Res.string.profile_readonly_joined_at, user.joinedAt?.toString())
            field(Res.string.members_height, user.heightCm?.toString())
            field(Res.string.members_weight, user.weightKg?.toString())
            field(Res.string.members_roles, user.orgRoles.joinToString { it.name })
        }
        MemberTab.CONTACT -> {
            field(Res.string.profile_field_emergency_name, user.emergencyContact?.name)
            field(Res.string.profile_field_emergency_relationship, user.emergencyContact?.relationship?.label(locale))
            field(Res.string.profile_field_emergency_phone, user.emergencyContact?.phone)
            if (user.emergencyContact == null) Text(stringResource(Res.string.profile_option_none))
        }
        else -> Unit
    }
}

@Composable
internal fun MemberField(
    label: StringResource,
    value: String?,
    modifier: Modifier = Modifier,
    date: Boolean = false,
    locale: PreferredLocale? = null,
    supportingText: StringResource? = null,
    change: (String) -> Unit,
) {
    val sample = if (date && locale != null) DateTimeFormat.formatInputDate(LocalDate(2000, 1, 31), locale) else null
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(label),
            color = TabalaColors.InkPrimary,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
        )
        OutlinedTextField(
            value.orEmpty(),
            change,
            Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = sample?.let { { Text(it) } },
            supportingText = supportingText?.let { { Text(stringResource(it)) } },
        )
    }
}

@Composable
internal fun MemberFormHint(text: StringResource) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.bodySmall,
        color = TabalaColors.InkSecondary,
    )
}

@Composable
internal fun MemberFormSection(
    title: StringResource,
    hint: StringResource? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
            hint?.let { MemberFormHint(it) }
        }
        content()
    }
}

@Composable
private fun NewMemberQuickFields(draft: MemberDraft) {
    val locale = LocalLanguage.current
    val m = draft.data
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MemberField(Res.string.members_name, m.name) { draft.data = m.copy(name = it) }
        MemberField(Res.string.members_last, m.lastNames) { draft.data = m.copy(lastNames = it.ifBlank { null }) }
        MemberField(
            Res.string.members_email,
            m.email,
            supportingText = Res.string.members_email_login_hint,
        ) { draft.data = m.copy(email = it.ifBlank { null }) }
        MemberField(Res.string.members_birth, draft.birth, date = true, locale = locale) { draft.birth = it }
        FigureMeasureFields(draft.height, draft.weight) { draft.height = it.first; draft.weight = it.second }
    }
}

@Composable
private fun FigureMeasureFields(height: String, weight: String, change: (Pair<String, String>) -> Unit) {
    MemberFormSection(Res.string.members_group_figures, Res.string.members_group_figures_hint) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MemberField(Res.string.members_height, height, Modifier.weight(1f)) { change(it to weight) }
            MemberField(Res.string.members_weight, weight, Modifier.weight(1f)) { change(height to it) }
        }
    }
}

@Composable
private fun PersonalEmailField(m: UserCreate, change: (UserCreate) -> Unit) {
    MemberField(
        Res.string.members_email,
        m.email,
        supportingText = Res.string.members_email_login_hint,
    ) { change(m.copy(email = it.ifBlank { null })) }
}

@Composable
internal fun <T> Option(label: StringResource, value: T, options: List<T>, title: (T) -> String, select: (T) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(label),
            color = TabalaColors.InkPrimary,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
        )
        MemberChoice(title(value), options.map(title), Modifier.fillMaxWidth()) { select(options[it]) }
    }
}

@Composable
private fun EditFields(tab: MemberTab, draft: MemberDraft) {
    val m = draft.data
    val locale = LocalLanguage.current
    val none = stringResource(Res.string.profile_option_none)
    OutlinedCard(colors = CardDefaults.outlinedCardColors(containerColor = TabalaColors.White)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(tab.title), style = MaterialTheme.typography.titleMedium)
            when (tab) {
                MemberTab.PERSONAL -> {
                    MemberFormHint(Res.string.members_personal_hint)
                    PersonalEmailField(m) { draft.data = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MemberField(Res.string.members_name, m.name, Modifier.weight(1f)) { draft.data = m.copy(name = it) }
                        MemberField(Res.string.members_last, m.lastNames, Modifier.weight(1f)) { draft.data = m.copy(lastNames = it.ifBlank { null }) }
                    }
                    MemberField(Res.string.profile_field_nickname, m.nickname) { draft.data = m.copy(nickname = it.ifBlank { null }) }
                    MemberField(Res.string.members_birth, draft.birth, date = true, locale = locale) { draft.birth = it }
                    MemberField(Res.string.profile_field_about_me, m.aboutMe) { draft.data = m.copy(aboutMe = it.ifBlank { null }) }
                    Option(Res.string.profile_field_locale, m.preferredLocale, PreferredLocale.entries, { it.label(locale) }) {
                        draft.data = m.copy(preferredLocale = it)
                    }
                }
                MemberTab.GROUP -> {
                    MemberFormHint(Res.string.members_group_hint)
                    FigureMeasureFields(draft.height, draft.weight) {
                        draft.height = it.first
                        draft.weight = it.second
                    }
                    HorizontalDivider(color = TabalaColors.BorderLight)
                    MemberFormSection(Res.string.members_group_membership) {
                        Option(Res.string.members_status, m.status, MemberStatus.entries - MemberStatus.DELETED, { it.label(locale) }) {
                            draft.data = m.copy(status = it)
                        }
                        Option(Res.string.profile_readonly_membership_type, m.membershipType, listOf(null) + MembershipType.entries,
                            { it?.label(locale) ?: none }) { draft.data = m.copy(membershipType = it) }
                        MemberField(Res.string.members_number, draft.number) { draft.number = it }
                        MemberField(Res.string.profile_readonly_joined_at, draft.joined, date = true, locale = locale) {
                            draft.joined = it
                        }
                        MemberField(Res.string.members_left, draft.left, date = true, locale = locale) { draft.left = it }
                    }
                    HorizontalDivider(color = TabalaColors.BorderLight)
                    MemberFormSection(Res.string.members_group_kit) {
                        val sizes = m.sizes ?: UserSizes()
                        Option(Res.string.profile_field_shirt_size, sizes.shirt, listOf(null) + ShirtSize.entries,
                            { it?.label(locale) ?: none }) { draft.data = m.copy(sizes = sizes.copy(shirt = it)) }
                        MemberField(Res.string.profile_field_trousers_size, sizes.trousers) {
                            draft.data = m.copy(sizes = sizes.copy(trousers = it.ifBlank { null }))
                        }
                        MemberField(Res.string.profile_readonly_notes, m.notes) { draft.data = m.copy(notes = it.ifBlank { null }) }
                        MemberField(
                            Res.string.members_document,
                            m.documentId,
                            supportingText = Res.string.members_document_hint,
                        ) { draft.data = m.copy(documentId = it.ifBlank { null }) }
                    }
                }
                MemberTab.CONTACT -> ContactFields(m) { draft.data = it }
                MemberTab.GUARDIANS -> {
                    MemberFormHint(Res.string.members_guardians_hint)
                    GuardianFields(m) { draft.data = it }
                }
                MemberTab.CONSENT -> ConsentFields(m.consent) { draft.data = m.copy(consent = it) }
                MemberTab.ACCESS -> Unit
            }
        }
    }
}
