package com.bitdesal.tabala.users

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.PagedResponse
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.auth.SessionService
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.files.FileStorageService
import com.bitdesal.tabala.mapping.UserMapper
import com.bitdesal.tabala.mapping.toDbValue
import com.bitdesal.tabala.model.UserBoard
import com.bitdesal.tabala.model.UserCreate
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.model.enums.MemberStatus
import com.bitdesal.tabala.model.enums.MembershipType
import com.bitdesal.tabala.validation.FieldValidators
import com.bitdesal.tabala.validation.UserValidator
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import kotlinx.datetime.toKotlinLocalDate
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.*
import java.time.Clock
import java.time.ZoneId
import java.util.UUID

internal fun invalid(fields: Map<String, String>? = null): Nothing =
    throw AppException(HttpStatusCode.UnprocessableEntity, ErrorCodes.VALIDATION_FAILED, "Invalid input.", fields)

internal fun conflict(code: String, message: String): Nothing = throw AppException(HttpStatusCode.Conflict, code, message)
internal fun missing(): Nothing = throw AppException(HttpStatusCode.NotFound, ErrorCodes.NOT_FOUND, "Not found.")
internal fun forbidden(): Nothing = throw AppException(HttpStatusCode.Forbidden, ErrorCodes.FORBIDDEN, "Forbidden.")
internal fun TabalaDatabase.protectLastAdmin(id: String) {
    val account = authQueries.findAccountByUserId(id).executeAsOneOrNull() ?: return
    if (account.role == "admin" && account.status == "active" && usersQueries.activeAdmins().executeAsOne() <= 1) {
        conflict(ErrorCodes.IN_USE, "At least one active administrator is required.")
    }
}

internal suspend fun <T> DatabaseAccess.mutate(block: TabalaDatabase.() -> T): T = writeTransaction { driver ->
    val db = TabalaDatabase(driver)
    db.transactionWithResult { db.block() }
}

private fun Boolean.bit() = if (this) 1L else 0L

// RFC 7386: preserve omitted children of nested objects and replace arrays in full.
private fun merge(original: JsonElement?, patch: JsonElement): JsonElement {
    if (patch !is JsonObject) return patch
    val result = (original as? JsonObject).orEmpty().toMutableMap()
    for ((key, value) in patch) {
        if (value is JsonNull) result.remove(key) else result[key] = merge(result[key], value)
    }
    return JsonObject(result)
}

data class DirectoryFilter(
    val page: Int = 1, val perPage: Int = 50, val status: String = "", val membershipType: String = "",
    val isMinor: Boolean? = null, val hasAccount: Boolean? = null, val orgRoleId: String = "",
    val areaId: String = "", val q: String = "", val sort: String = "name",
) {
    init {
        if (page < 1 || perPage !in 1..200 || sort.removePrefix("-") !in setOf("name", "memberNumber", "joinedAt", "createdAt") ||
            status.isNotEmpty() && MemberStatus.entries.none { it.name.lowercase() == status } ||
            membershipType.isNotEmpty() && MembershipType.entries.none { it.name.lowercase() == membershipType }
        ) invalid()
    }
}

class UserService(
    private val access: DatabaseAccess,
    private val mapper: UserMapper,
    private val sessions: SessionService,
    private val files: FileStorageService,
    private val clock: Clock = Clock.systemUTC(),
) {
    private fun today() = clock.instant().atZone(ZoneId.of("Europe/Madrid")).toLocalDate()
    private fun cutoff() = today().minusYears(18).toString()

    suspend fun publicMembers() = access.read { mapper.publicMembers(TabalaDatabase(it), cutoff()) }
    suspend fun board(id: String) = access.read { mapper.board(TabalaDatabase(it), id) }
    suspend fun staff(id: String) = access.read { mapper.staff(TabalaDatabase(it), id) }
    suspend fun boardPage(filter: DirectoryFilter) = page(filter, mapper::board)
    suspend fun staffPage(filter: DirectoryFilter) = page(filter, mapper::staff)

    private suspend fun <T> page(f: DirectoryFilter, project: (TabalaDatabase, String) -> T) = access.read { driver ->
        val db = TabalaDatabase(driver)
        val ids = db.usersQueries.directoryIds(
            f.status, f.membershipType, f.isMinor?.bit() ?: -1L, cutoff(), f.hasAccount?.bit() ?: -1L,
            f.orgRoleId, f.areaId, f.q.trim(), f.sort,
        ).executeAsList()
        val offset = ((f.page - 1L) * f.perPage).coerceAtMost(ids.size.toLong()).toInt()
        val items = ids.subList(offset, minOf(offset + f.perPage, ids.size)).map { project(db, it) }
        PagedResponse(items, f.page, f.perPage, ids.size, (ids.size + f.perPage - 1) / f.perPage)
    }

    suspend fun create(input: UserCreate): UserBoard = access.mutate {
        val id = UUID.randomUUID().toString()
        val now = clock.instant().toString()
        val member = input.copy(groupId = input.groupId ?: authQueries.findOwnGroupId().executeAsOneOrNull())
        validate(id, member)
        authQueries.insertMinimalUser(id, member.name.trim(), null, member.groupId, now, now)
        save(id, member, 1, now)
    }

    suspend fun patch(id: String, patch: JsonObject): UserBoard = access.mutate {
        val old = mapper.board(this, id)
        val version = (patch["version"] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull ?: invalid()
        if (version != old.version) throw AppException(
            HttpStatusCode.Conflict, ErrorCodes.VERSION_CONFLICT, "Member changed.",
            current = TabalaJson.encodeToJsonElement(old),
        )
        if (listOf("name", "status", "preferredLocale").any { patch[it] is JsonNull }) invalid()
        val member = try {
            TabalaJson.decodeFromJsonElement<UserCreate>(merge(TabalaJson.encodeToJsonElement(old), patch))
        } catch (_: SerializationException) {
            invalid()
        }
        validate(id, member)
        save(id, member, old.version + 1L, clock.instant().toString())
    }.also { sessions.invalidateUser(id) }

    private fun TabalaDatabase.validate(id: String, m: UserCreate) {
        val errors = UserValidator.validateCreate(m, today().toKotlinLocalDate()).errors.toMutableMap()
        if (m.status == MemberStatus.DELETED) errors["status"] = "use_delete"
        if (m.groupId?.let { usersQueries.groupExists(it).executeAsOne() } == 0L) errors["groupId"] = "unknown"
        if (m.guardians.mapNotNull { it.userId }.any { it == id || authQueries.findUserById(it).executeAsOneOrNull() == null }) {
            errors["guardians"] = "invalid_reference"
        }
        if (errors.isNotEmpty()) invalid(errors)
        val owner = m.memberNumber?.let { usersQueries.memberNumberOwner(it.toLong()).executeAsOneOrNull() }
        if (owner != null && owner != id) conflict(ErrorCodes.DUPLICATE, "Member number already assigned.")
    }

    private fun TabalaDatabase.save(id: String, m: UserCreate, version: Long, now: String): UserBoard {
        usersQueries.saveMember(
            name = m.name.trim(), lastNames = m.lastNames, nickname = m.nickname, birthDate = m.birthDate?.toString(),
            documentId = m.documentId, email = m.email?.let(FieldValidators::normalizeEmail), phone = m.phoneNumber,
            street = m.address?.street, postal = m.address?.postalCode, city = m.address?.city, province = m.address?.province,
            about = m.aboutMe, status = m.status.name.lowercase(), membership = m.membershipType?.name?.lowercase(),
            number = m.memberNumber?.toLong(), joined = m.joinedAt?.toString(), leftAt = m.leftAt?.toString(),
            groupId = m.groupId, height = m.heightCm?.toLong(), weight = m.weightKg?.toLong(),
            shirt = m.sizes?.shirt?.toDbValue(),
            trousers = m.sizes?.trousers, locale = m.preferredLocale.toDbValue(), emergencyName = m.emergencyContact?.name,
            relationship = m.emergencyContact?.relationship?.toDbValue(), emergencyPhone = m.emergencyContact?.phone,
            processing = m.consent.dataProcessing.bit(), publicProfile = m.consent.publicProfile.bit(),
            images = m.consent.imageRights.bit(), whatsapp = m.consent.whatsapp.bit(),
            signedAt = m.consent.signedAt?.toString(), signedBy = m.consent.signedBy, notes = m.notes,
            version = version, now = now, id = id,
        )
        usersQueries.clearGuardians(id)
        m.guardians.forEach { g ->
            usersQueries.addGuardian(id, g.name, g.relationship?.toDbValue(), g.phone, g.email?.lowercase(), g.userId)
        }
        return mapper.board(this, id)
    }

    suspend fun delete(id: String, hard: Boolean, role: AccountRole) {
        if (role != AccountRole.ADMIN && (hard || role != AccountRole.BOARD)) forbidden()
        val avatar = access.mutate {
            val user = authQueries.findUserById(id).executeAsOneOrNull() ?: missing()
            protectLastAdmin(id)
            if (hard) {
                if (usersQueries.linkedDocuments(id).executeAsOne() > 0) conflict(ErrorCodes.IN_USE, "Documents attached.")
                usersQueries.hardDelete(id)
                user.avatar_file_id
            } else {
                val now = clock.instant().toString()
                usersQueries.softDelete(now, id)
                usersQueries.clearHolders(id)
                usersQueries.disableAccount(id)
                authQueries.revokeAllSessionsForUser(now, id)
                null
            }
        }
        sessions.invalidateUser(id)
        avatar?.let { files.deleteStoredFile(it) }
    }

    suspend fun uploadAvatar(id: String, part: PartData.FileItem) = files.storeUserAvatar(id, part)
    suspend fun deleteAvatar(id: String) = files.deleteUserAvatar(id)
}
