package com.bitdesal.tabala.users

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.auth.SessionService
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.files.FileStorageService
import com.bitdesal.tabala.mapping.UserMapper
import com.bitdesal.tabala.model.AccountCreate
import com.bitdesal.tabala.model.AccountPatch
import com.bitdesal.tabala.model.UserAccount
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.model.enums.AccountStatus
import com.bitdesal.tabala.model.enums.MemberStatus
import com.bitdesal.tabala.validation.FieldValidators
import java.time.Clock

private fun <T> PatchField<T>.required(previous: T): T = when (this) {
    PatchField.Absent -> previous
    PatchField.Null -> invalid()
    is PatchField.Value -> value
}

private fun TabalaDatabase.loginEmail(id: String, raw: String): String {
    val email = FieldValidators.normalizeEmail(raw)
    if (!FieldValidators.isValidEmail(email)) invalid(mapOf("loginEmail" to "invalid"))
    val owner = authQueries.findAccountByLoginEmail(email).executeAsOneOrNull()?.user_id
    if (owner != null && owner != id) conflict(ErrorCodes.DUPLICATE, "Email already assigned.")
    return email
}

class AccountAdminService(
    private val access: DatabaseAccess,
    private val mapper: UserMapper,
    private val sessions: SessionService,
    private val files: FileStorageService,
    private val clock: Clock = Clock.systemUTC(),
) {
    private suspend fun <T> change(id: String, action: TabalaDatabase.(String) -> T): T {
        val result = access.mutate {
            val now = clock.instant().toString()
            val value = action(now)
            usersQueries.touchMember(now, id)
            value
        }
        sessions.invalidateUser(id)
        return result
    }

    suspend fun invite(id: String, input: AccountCreate): UserAccount = change(id) { now ->
        val member = mapper.board(this, id)
        if (member.status == MemberStatus.DELETED) invalid()
        if (member.account != null) conflict(ErrorCodes.DUPLICATE, "Account already exists.")
        authQueries.insertUserAccount(id, input.role.name.lowercase(), loginEmail(id, input.loginEmail), "invited", now, null)
        checkNotNull(mapper.board(this, id).account)
    }

    suspend fun patch(id: String, input: AccountPatch): UserAccount = change(id) { now ->
        val member = mapper.board(this, id)
        val account = member.account ?: missing()
        if (member.version != input.version) conflict(ErrorCodes.VERSION_CONFLICT, "Member changed.")
        val role = input.role.required(account.role)
        val status = input.status.required(account.status)
        if (role != AccountRole.ADMIN || status != AccountStatus.ACTIVE) protectLastAdmin(id)
        if (member.status == MemberStatus.DELETED && status != AccountStatus.DISABLED) invalid()
        if (status == AccountStatus.ACTIVE && !account.googleLinked && account.status != status) invalid()
        val email = loginEmail(id, input.loginEmail.required(account.loginEmail))
        usersQueries.updateAccount(role.name.lowercase(), email, status.name.lowercase(), id)
        if (status != AccountStatus.ACTIVE) authQueries.revokeAllSessionsForUser(now, id)
        checkNotNull(mapper.board(this, id).account)
    }

    suspend fun unlink(id: String) = change(id) { now ->
        val member = mapper.board(this, id)
        val account = member.account ?: missing()
        if (member.status == MemberStatus.DELETED) invalid()
        protectLastAdmin(id)
        usersQueries.unlinkGoogle(id)
        usersQueries.updateAccount(account.role.name.lowercase(), account.loginEmail, "invited", id)
        authQueries.revokeAllSessionsForUser(now, id)
    }

    suspend fun remove(id: String) = change(id) {
        authQueries.findAccountByUserId(id).executeAsOneOrNull() ?: missing()
        protectLastAdmin(id)
        usersQueries.removeAccount(id)
    }

    suspend fun anonymize(id: String, confirm: Boolean) {
        if (!confirm) invalid(mapOf("confirm" to "required"))
        val avatar = access.mutate {
            val member = authQueries.findUserById(id).executeAsOneOrNull() ?: missing()
            protectLastAdmin(id)
            val now = clock.instant().toString()
            usersQueries.clearGuardians(id)
            usersQueries.removeAccount(id) // Cascades to identities, sessions and refresh tokens.
            usersQueries.clearHolders(id)
            usersQueries.unassignPositions(now, id)
            usersQueries.eraseMember(now, id)
            member.avatar_file_id
        }
        sessions.invalidateUser(id)
        avatar?.let { files.deleteStoredFile(it) }
    }
}
