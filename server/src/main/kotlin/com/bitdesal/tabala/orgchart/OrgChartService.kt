package com.bitdesal.tabala.orgchart

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.mapping.OrgChartMapper
import com.bitdesal.tabala.mapping.toDbValue
import com.bitdesal.tabala.model.Area
import com.bitdesal.tabala.model.AreaCreate
import com.bitdesal.tabala.model.AreaPatch
import com.bitdesal.tabala.model.OrgChartResponse
import com.bitdesal.tabala.model.OrgRole
import com.bitdesal.tabala.model.OrgRoleCreate
import com.bitdesal.tabala.model.OrgRoleHoldersUpdate
import com.bitdesal.tabala.model.OrgRolePatch
import com.bitdesal.tabala.model.PublicOrgChartResponse
import com.bitdesal.tabala.model.enums.AreaKind
import com.bitdesal.tabala.users.conflict
import com.bitdesal.tabala.users.invalid
import com.bitdesal.tabala.users.missing
import com.bitdesal.tabala.users.mutate
import com.bitdesal.tabala.validation.OrgAndRepertoireValidator
import io.ktor.http.HttpStatusCode
import kotlinx.datetime.LocalDate
import org.sqlite.SQLiteException
import java.time.Clock
import java.time.ZoneId
import java.util.UUID

enum class OrgChartAudience { MEMBERS, BOARD, PUBLIC }

class OrgChartService(
    private val access: DatabaseAccess,
    private val mapper: OrgChartMapper,
    private val clock: Clock = Clock.systemUTC(),
) {
    suspend fun orgChart(audience: OrgChartAudience): Any = when (audience) {
        OrgChartAudience.PUBLIC -> publicOrgChart()
        else -> access.read { driver ->
            OrgChartResponse(mapper.privateAreas(TabalaDatabase(driver), audience.includeNotes()))
        }
    }

    suspend fun publicOrgChart(): PublicOrgChartResponse = access.read { driver ->
        PublicOrgChartResponse(mapper.publicAreas(TabalaDatabase(driver), today()))
    }

    suspend fun listAreas(audience: OrgChartAudience): List<Area> = access.read { driver ->
        mapper.privateAreas(TabalaDatabase(driver), audience.includeNotes())
    }

    suspend fun getArea(id: String, audience: OrgChartAudience): Area = access.read { driver ->
        mapper.area(TabalaDatabase(driver), id, audience.includeNotes()) ?: missing()
    }

    suspend fun createArea(input: AreaCreate): Area = access.mutate {
        val errors = OrgAndRepertoireValidator.validateAreaCreate(input).errors
        if (errors.isNotEmpty()) invalid(errors)
        val name = input.name.trim()
        val slug = input.slug.trim()
        ensureSlugAvailable(slug, excludeId = null)
        if (input.kind == AreaKind.BOARD) ensureBoardAvailable(excludeId = null)
        val id = UUID.randomUUID().toString()
        val now = now()
        guarded {
            orgChartQueries.insertArea(
                id = id,
                name = name,
                slug = slug,
                kind = input.kind.toDbValue(),
                description = input.description.blankToNull(),
                status = input.status.toDbValue(),
                whatsappGroup = input.whatsappGroup.blankToNull(),
                meetingFrequency = input.meetingFrequency?.toDbValue(),
                sortOrder = input.order?.toLong(),
                color = input.color.blankToNull(),
                notes = input.notes.blankToNull(),
                version = 1L,
                createdAt = now,
                updatedAt = now,
            )
        }
        mapper.area(this, id, includeNotes = true) ?: missing()
    }

    suspend fun patchArea(id: String, patch: AreaPatch): Area = access.mutate {
        val current = mapper.area(this, id, includeNotes = true) ?: missing()
        if (patch.version != current.version) versionConflict(current)
        val errors = OrgAndRepertoireValidator.validateAreaPatch(patch).errors
        if (errors.isNotEmpty()) invalid(errors)
        val name = patch.name.resolveRequired(current.name, "name").trim()
        val slug = patch.slug.resolveRequired(current.slug, "slug").trim()
        val kind = patch.kind.resolve(current.kind)
        ensureSlugAvailable(slug, excludeId = id)
        if (kind == AreaKind.BOARD) ensureBoardAvailable(excludeId = id)
        val now = now()
        guarded {
            orgChartQueries.updateArea(
                name = name,
                slug = slug,
                kind = kind.toDbValue(),
                description = patch.description.resolveNullable(current.description).blankToNull(),
                status = patch.status.resolve(current.status).toDbValue(),
                whatsappGroup = patch.whatsappGroup.resolveNullable(current.whatsappGroup).blankToNull(),
                meetingFrequency = patch.meetingFrequency.resolveNullable(current.meetingFrequency)?.toDbValue(),
                sortOrder = patch.order.resolveNullable(current.order)?.toLong(),
                color = patch.color.resolveNullable(current.color).blankToNull(),
                notes = patch.notes.resolveNullable(current.notes).blankToNull(),
                newVersion = current.version + 1L,
                updatedAt = now,
                id = id,
                expectedVersion = current.version.toLong(),
            )
        }
        val saved = mapper.area(this, id, includeNotes = true) ?: missing()
        if (saved.version != current.version + 1) versionConflict(saved)
        saved
    }

    suspend fun deleteArea(id: String) {
        access.mutate {
            val area = orgChartQueries.findArea(id).executeAsOneOrNull() ?: missing()
            if (area.kind == AreaKind.BOARD.toDbValue() || orgChartQueries.roleCountForArea(id).executeAsOne() > 0L) {
                conflict(ErrorCodes.IN_USE, "Area is in use.")
            }
            guarded { orgChartQueries.deleteArea(id) }
        }
    }

    suspend fun listRoles(areaId: String?): List<OrgRole> = access.read { driver ->
        mapper.roles(TabalaDatabase(driver), areaId?.trim()?.ifEmpty { null })
    }

    suspend fun getRole(id: String): OrgRole = access.read { driver ->
        mapper.role(TabalaDatabase(driver), id) ?: missing()
    }

    suspend fun createRole(input: OrgRoleCreate): OrgRole = access.mutate {
        val errors = OrgAndRepertoireValidator.validateOrgRoleCreate(input).errors
        if (errors.isNotEmpty()) invalid(errors)
        val areaId = input.areaId.trim()
        val name = input.name.trim()
        if (orgChartQueries.findArea(areaId).executeAsOneOrNull() == null) invalid(mapOf("areaId" to "unknown"))
        ensureRoleNameAvailable(areaId, name, excludeId = null)
        validateHolders(input.holderIds)
        val id = UUID.randomUUID().toString()
        val now = now()
        guarded {
            orgChartQueries.insertRole(
                id = id,
                areaId = areaId,
                name = name,
                description = input.description.blankToNull(),
                isLead = if (input.isLead) 1L else 0L,
                sortOrder = input.order?.toLong(),
                version = 1L,
                createdAt = now,
                updatedAt = now,
            )
            input.holderIds.distinct().forEach { orgChartQueries.addRoleHolder(id, it) }
        }
        mapper.role(this, id) ?: missing()
    }

    suspend fun patchRole(id: String, patch: OrgRolePatch): OrgRole = access.mutate {
        val current = mapper.role(this, id) ?: missing()
        if (patch.version != current.version) versionConflict(current)
        val errors = OrgAndRepertoireValidator.validateOrgRolePatch(patch).errors
        if (errors.isNotEmpty()) invalid(errors)
        val areaId = patch.areaId.resolveRequired(current.areaId, "areaId").trim()
        val name = patch.name.resolveRequired(current.name, "name").trim()
        if (orgChartQueries.findArea(areaId).executeAsOneOrNull() == null) invalid(mapOf("areaId" to "unknown"))
        ensureRoleNameAvailable(areaId, name, excludeId = id)
        val now = now()
        guarded {
            orgChartQueries.updateRole(
                areaId = areaId,
                name = name,
                description = patch.description.resolveNullable(current.description).blankToNull(),
                isLead = if (patch.isLead.resolve(current.isLead)) 1L else 0L,
                sortOrder = patch.order.resolveNullable(current.order)?.toLong(),
                newVersion = current.version + 1L,
                updatedAt = now,
                id = id,
                expectedVersion = current.version.toLong(),
            )
        }
        val saved = mapper.role(this, id) ?: missing()
        if (saved.version != current.version + 1) versionConflict(saved)
        saved
    }

    suspend fun deleteRole(id: String) {
        access.mutate {
            if (orgChartQueries.findRole(id).executeAsOneOrNull() == null) missing()
            orgChartQueries.deleteRole(id)
        }
    }

    suspend fun replaceHolders(id: String, update: OrgRoleHoldersUpdate): OrgRole = access.mutate {
        val current = mapper.role(this, id) ?: missing()
        if (update.version != current.version) versionConflict(current)
        val holderIds = update.holderIds.distinct()
        validateHolders(holderIds)
        val now = now()
        guarded {
            orgChartQueries.clearRoleHolders(id)
            holderIds.forEach { orgChartQueries.addRoleHolder(id, it) }
            orgChartQueries.bumpRoleVersion(
                newVersion = current.version + 1L,
                updatedAt = now,
                id = id,
                expectedVersion = current.version.toLong(),
            )
        }
        val saved = mapper.role(this, id) ?: missing()
        if (saved.version != current.version + 1) versionConflict(saved)
        saved
    }

    private fun TabalaDatabase.ensureSlugAvailable(slug: String, excludeId: String?) {
        val owner = orgChartQueries.areaBySlug(slug).executeAsOneOrNull()
        if (owner != null && owner != excludeId) conflict(ErrorCodes.DUPLICATE, "Slug already exists.")
    }

    private fun TabalaDatabase.ensureBoardAvailable(excludeId: String?) {
        val board = orgChartQueries.boardAreaId().executeAsOneOrNull()
        if (board != null && board != excludeId) conflict(ErrorCodes.DUPLICATE, "A board area already exists.")
    }

    private fun TabalaDatabase.ensureRoleNameAvailable(areaId: String, name: String, excludeId: String?) {
        val owner = orgChartQueries.roleByAreaAndName(areaId, name).executeAsOneOrNull()
        if (owner != null && owner != excludeId) conflict(ErrorCodes.DUPLICATE, "Role name already exists in this area.")
    }

    private fun TabalaDatabase.validateHolders(holderIds: List<String>) {
        val errors = mutableMapOf<String, String>()
        holderIds.distinct().forEachIndexed { index, holderId ->
            val status = orgChartQueries.userStatus(holderId).executeAsOneOrNull()
            if (status == null) errors["holderIds[$index]"] = "unknown"
            else if (status == "deleted") errors["holderIds[$index]"] = "deleted"
        }
        if (errors.isNotEmpty()) invalid(errors)
    }

    private fun versionConflict(area: Area): Nothing = throw AppException(
        HttpStatusCode.Conflict,
        ErrorCodes.VERSION_CONFLICT,
        "Area changed.",
        current = TabalaJson.encodeToJsonElement(Area.serializer(), area),
    )

    private fun versionConflict(role: OrgRole): Nothing = throw AppException(
        HttpStatusCode.Conflict,
        ErrorCodes.VERSION_CONFLICT,
        "Org role changed.",
        current = TabalaJson.encodeToJsonElement(OrgRole.serializer(), role),
    )

    private fun now(): String = clock.instant().toString()

    private fun today(): LocalDate {
        val madrid = clock.instant().atZone(MADRID).toLocalDate()
        return LocalDate(madrid.year, madrid.monthValue, madrid.dayOfMonth)
    }
}

private fun OrgChartAudience.includeNotes(): Boolean = this == OrgChartAudience.BOARD

private fun String?.blankToNull(): String? = this?.trim()?.ifEmpty { null }

private fun <T> guarded(block: () -> T): T = try {
    block()
} catch (e: SQLiteException) {
    if (e.message?.contains("UNIQUE", ignoreCase = true) == true) {
        conflict(ErrorCodes.DUPLICATE, "Duplicate value.")
    }
    throw e
}

private fun <T> PatchField<T>.resolve(current: T): T = when (this) {
    PatchField.Absent -> current
    PatchField.Null -> invalid()
    is PatchField.Value -> value
}

private fun <T> PatchField<T>.resolveNullable(current: T?): T? = when (this) {
    PatchField.Absent -> current
    PatchField.Null -> null
    is PatchField.Value -> value
}

private fun PatchField<String>.resolveRequired(current: String, field: String): String = when (this) {
    PatchField.Absent -> current
    PatchField.Null -> invalid(mapOf(field to "required"))
    is PatchField.Value -> value
}

private val MADRID: ZoneId = ZoneId.of("Europe/Madrid")
