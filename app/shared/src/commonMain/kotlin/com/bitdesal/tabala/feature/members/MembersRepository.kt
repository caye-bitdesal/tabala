package com.bitdesal.tabala.feature.members

import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.api.client.*
import com.bitdesal.tabala.model.*
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.model.enums.MemberStatus
import kotlinx.serialization.json.*

private const val PAGE_SIZE = 200

data class MemberRow(
    val id: String, val fullName: String, val nickname: String?, val avatar: FileRef?,
    val roles: List<OrgRoleSummary>, val status: MemberStatus, val minor: Boolean,
    val email: String? = null, val access: AccountRole? = null, val publicProfile: Boolean = false,
)

private fun UserStaff.row() = MemberRow(
    id, listOfNotNull(name, lastNames).joinToString(" "), nickname, avatar, orgRoles, status, isMinor,
)

private fun UserBoard.row() = MemberRow(
    id, listOfNotNull(name, lastNames).joinToString(" "), nickname, avatar, orgRoles, status, isMinor,
    email, account?.role, consent.publicProfile && !isMinor && status == MemberStatus.ACTIVE,
)

sealed interface MemberDetail {
    val row: MemberRow
    data class Staff(val user: UserStaff) : MemberDetail { override val row = user.row() }
    data class Board(val user: UserBoard) : MemberDetail { override val row = user.row() }
}

data class MemberImage(val bytes: ByteArray, val name: String, val type: String)

interface MembersRepository {
    suspend fun directory(board: Boolean): List<MemberRow>
    suspend fun detail(id: String, board: Boolean): MemberDetail
    suspend fun save(original: UserBoard?, member: UserCreate): UserBoard
    suspend fun delete(id: String)
    suspend fun invite(id: String, input: AccountCreate)
    suspend fun updateAccount(id: String, input: AccountPatch)
    suspend fun unlink(id: String)
    suspend fun removeAccount(id: String)
    suspend fun anonymize(id: String)
    suspend fun changeAvatar(id: String, image: MemberImage?)
    suspend fun avatar(file: FileRef, thumbnail: Boolean): ByteArray
}

// Encode defaults so that clearing a field or unchecking a consent is an explicit change.
private val formJson = Json(TabalaJson) { encodeDefaults = true; explicitNulls = true }
internal fun UserBoard.editable(): UserCreate = formJson.decodeFromJsonElement(formJson.encodeToJsonElement(this))
internal fun memberPatch(old: UserBoard, input: UserCreate): JsonObject {
    val before = formJson.encodeToJsonElement(old.editable()).jsonObject
    val after = formJson.encodeToJsonElement(input).jsonObject
    return buildJsonObject {
        put("version", old.version)
        after.forEach { (name, value) -> if (before[name] != value) put(name, value) }
    }
}

class DefaultMembersRepository(private val api: MuixerangaApi) : MembersRepository {
    override suspend fun directory(board: Boolean): List<MemberRow> = buildList {
        var page = 1
        do {
            val query = UsersQuery(page = page, perPage = PAGE_SIZE)
            val pages = if (board) {
                val result = api.boardUsers(query)
                result.items.mapTo(this) { it.row() }
                result.totalPages
            } else {
                val result = api.staffUsers(query)
                result.items.mapTo(this) { it.row() }
                result.totalPages
            }
            page++
        } while (page <= pages)
    }

    override suspend fun detail(id: String, board: Boolean) = if (board) {
        MemberDetail.Board(api.boardUser(id))
    } else {
        MemberDetail.Staff(api.staffUser(id))
    }

    override suspend fun save(original: UserBoard?, member: UserCreate) = if (original == null) {
        api.createUser(member)
    } else {
        api.patchUser(original.id, memberPatch(original, member))
    }
    override suspend fun delete(id: String) = api.deleteUser(id)
    override suspend fun invite(id: String, input: AccountCreate) { api.inviteUser(id, input) }
    override suspend fun updateAccount(id: String, input: AccountPatch) { api.patchAccount(id, input) }
    override suspend fun unlink(id: String) = api.unlinkGoogle(id)
    override suspend fun removeAccount(id: String) = api.deleteAccount(id)
    override suspend fun anonymize(id: String) = api.anonymizeUser(id)
    override suspend fun changeAvatar(id: String, image: MemberImage?) {
        if (image == null) api.deleteUserAvatar(id) else api.uploadUserAvatar(id, image.bytes, image.name, image.type)
    }
    override suspend fun avatar(file: FileRef, thumbnail: Boolean) = api.avatarBytes(file, thumbnail)
}
