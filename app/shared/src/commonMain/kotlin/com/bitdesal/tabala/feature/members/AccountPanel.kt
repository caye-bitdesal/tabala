package com.bitdesal.tabala.feature.members

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalUriHandler
import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.i18n.LocalLanguage
import com.bitdesal.tabala.i18n.label
import com.bitdesal.tabala.model.AccountCreate
import com.bitdesal.tabala.model.AccountPatch
import com.bitdesal.tabala.model.UserBoard
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.model.enums.AccountStatus
import com.bitdesal.tabala.ui.theme.TabalaColors
import org.jetbrains.compose.resources.stringResource
import tabala.app.shared.generated.resources.*

private enum class AdminAction { UNLINK, REMOVE, ERASE }

@Composable
internal fun ConfirmMemberAction(message: String, onCancel: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        text = { Text(message) },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(Res.string.action_cancel)) } },
        confirmButton = { Button(onClick = onConfirm) { Text(stringResource(Res.string.action_confirm)) } },
    )
}

@Composable
internal fun AccountPanel(user: UserBoard, state: MembersUiState, vm: MembersViewModel) {
    if (!state.canAdmin) return
    val account = user.account
    val locale = LocalLanguage.current
    val uriHandler = LocalUriHandler.current
    var email by remember(user) { mutableStateOf(account?.loginEmail ?: user.email.orEmpty()) }
    var role by remember(user) { mutableStateOf(account?.role ?: AccountRole.MEMBER) }
    var status by remember(user) { mutableStateOf(account?.status ?: AccountStatus.INVITED) }
    var action by remember(user) { mutableStateOf<AdminAction?>(null) }
    MemberField(Res.string.members_login, email) { email = it }
    Option(Res.string.members_role, role, AccountRole.entries, { it.label(locale) }) { role = it }
    if (account == null) {
        Button(enabled = !state.busy && email.isNotBlank(), onClick = { vm.invite(AccountCreate(email, role)) }) {
            Text(stringResource(Res.string.members_invite))
        }
    } else {
        val statuses = if (account.googleLinked || account.status == AccountStatus.ACTIVE) {
            listOf(AccountStatus.ACTIVE, AccountStatus.DISABLED)
        } else listOf(AccountStatus.INVITED, AccountStatus.DISABLED)
        Option(Res.string.members_status, status, statuses, { it.label(locale) }) { status = it }
        Button(enabled = !state.busy && email.isNotBlank() &&
            (email != account.loginEmail || role != account.role || status != account.status), onClick = {
            vm.updateAccount(AccountPatch(user.version, PatchField.Value(role), PatchField.Value(status), PatchField.Value(email)))
        }) { Text(stringResource(Res.string.action_save)) }
        if (account.status == AccountStatus.INVITED) {
            val link = whatsappInvite(user.phoneNumber, stringResource(Res.string.members_invitation, account.loginEmail))
            OutlinedButton(enabled = link != null && !state.busy, onClick = { link?.let(uriHandler::openUri) }) {
                Text(stringResource(Res.string.members_notify))
            }
        }
        if (account.googleLinked) TextButton(enabled = !state.busy, onClick = { action = AdminAction.UNLINK }) {
            Text(stringResource(Res.string.members_unlink))
        }
        TextButton(enabled = !state.busy, onClick = { action = AdminAction.REMOVE }) {
            Text(stringResource(Res.string.members_remove_account))
        }
    }
    HorizontalDivider()
    TextButton(enabled = !state.busy, onClick = { action = AdminAction.ERASE }) {
        Text(stringResource(Res.string.members_erase), color = TabalaColors.Red)
    }
    action?.let { pending ->
        val message = when (pending) {
            AdminAction.UNLINK -> stringResource(Res.string.members_confirm_action, stringResource(Res.string.members_unlink))
            AdminAction.REMOVE -> stringResource(Res.string.members_confirm_action, stringResource(Res.string.members_remove_account))
            AdminAction.ERASE -> if (state.eraseConfirmedOnce) stringResource(Res.string.members_erase_final, user.name)
                else stringResource(Res.string.members_erase_warning)
        }
        ConfirmMemberAction(message, onCancel = { action = null; vm.confirmErasure(false) }, onConfirm = {
            if (pending == AdminAction.ERASE && !state.eraseConfirmedOnce) {
                vm.confirmErasure(true)
            } else {
                action = null
                when (pending) {
                    AdminAction.UNLINK -> vm.unlink()
                    AdminAction.REMOVE -> vm.removeAccount()
                    AdminAction.ERASE -> vm.anonymize()
                }
            }
        })
    }
}
