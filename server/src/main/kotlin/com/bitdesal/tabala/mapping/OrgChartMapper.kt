package com.bitdesal.tabala.mapping

import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.files.buildFileRef
import com.bitdesal.tabala.model.Area
import com.bitdesal.tabala.model.AreaPublic
import com.bitdesal.tabala.model.OrgRole
import com.bitdesal.tabala.model.OrgRoleHolder
import com.bitdesal.tabala.model.OrgRolePublic
import com.bitdesal.tabala.model.enums.AreaKind
import com.bitdesal.tabala.model.enums.AreaStatus
import com.bitdesal.tabala.model.enums.MeetingFrequency
import com.bitdesal.tabala.validation.FieldValidators
import kotlinx.datetime.LocalDate
import migrations.Areas
import migrations.Org_roles
import kotlin.time.Instant

internal fun AreaKind.toDbValue(): String = name.lowercase()
internal fun AreaStatus.toDbValue(): String = name.lowercase()
internal fun MeetingFrequency.toDbValue(): String = name.lowercase()

private fun String.toAreaKind(): AreaKind = AreaKind.entries.first { it.name.lowercase() == this }
private fun String.toAreaStatus(): AreaStatus = AreaStatus.entries.first { it.name.lowercase() == this }
private fun String.toMeetingFrequency(): MeetingFrequency =
    MeetingFrequency.entries.first { it.name.lowercase() == this }

class OrgChartMapper(private val publicBaseUrl: String) {
    fun privateAreas(db: TabalaDatabase, includeNotes: Boolean): List<Area> =
        db.orgChartQueries.listAreas().executeAsList().map { area(db, it, includeNotes) }

    fun publicAreas(db: TabalaDatabase, today: LocalDate): List<AreaPublic> =
        db.orgChartQueries.listAreas().executeAsList().map { row ->
            AreaPublic(
                id = row.id,
                name = row.name,
                slug = row.slug,
                kind = row.kind.toAreaKind(),
                order = row.sort_order?.toInt(),
                roles = db.orgChartQueries.rolesForArea(row.id).executeAsList().map { publicRole(db, it, today) },
            )
        }

    fun area(db: TabalaDatabase, id: String, includeNotes: Boolean): Area? =
        db.orgChartQueries.findArea(id).executeAsOneOrNull()?.let { area(db, it, includeNotes) }

    fun roles(db: TabalaDatabase, areaId: String?): List<OrgRole> =
        db.orgChartQueries.listRoles(areaId.orEmpty()).executeAsList().map { role(db, it) }

    fun role(db: TabalaDatabase, id: String): OrgRole? =
        db.orgChartQueries.findRole(id).executeAsOneOrNull()?.let { role(db, it) }

    private fun area(db: TabalaDatabase, row: Areas, includeNotes: Boolean): Area {
        val roles = db.orgChartQueries.rolesForArea(row.id).executeAsList().map { role(db, it) }
        return Area(
            id = row.id,
            name = row.name,
            slug = row.slug,
            kind = row.kind.toAreaKind(),
            description = row.description,
            status = row.status.toAreaStatus(),
            order = row.sort_order?.toInt(),
            color = row.color,
            whatsappGroup = row.whatsapp_group,
            meetingFrequency = row.meeting_frequency?.toMeetingFrequency(),
            notes = if (includeNotes) row.notes else null,
            roles = roles,
            version = row.version.toInt(),
            createdAt = Instant.parse(row.created_at),
            updatedAt = Instant.parse(row.updated_at),
        )
    }

    private fun role(db: TabalaDatabase, row: Org_roles): OrgRole {
        val holders = visibleHolders(db, row.id, publicOnly = false, today = null)
        return OrgRole(
            id = row.id,
            areaId = row.area_id,
            name = row.name,
            description = row.description,
            isLead = row.is_lead != 0L,
            order = row.sort_order?.toInt(),
            holderIds = holders.map { it.id },
            holders = holders,
            vacant = holders.isEmpty(),
            version = row.version.toInt(),
            createdAt = Instant.parse(row.created_at),
            updatedAt = Instant.parse(row.updated_at),
        )
    }

    private fun publicRole(db: TabalaDatabase, row: Org_roles, today: LocalDate): OrgRolePublic {
        val holders = visibleHolders(db, row.id, publicOnly = true, today = today)
        return OrgRolePublic(
            id = row.id,
            areaId = row.area_id,
            name = row.name,
            isLead = row.is_lead != 0L,
            order = row.sort_order?.toInt(),
            holders = holders,
        )
    }

    private fun visibleHolders(
        db: TabalaDatabase,
        roleId: String,
        publicOnly: Boolean,
        today: LocalDate?,
    ): List<OrgRoleHolder> =
        db.orgChartQueries.holdersForRole(roleId).executeAsList().mapNotNull { row ->
            if (publicOnly && !isPublicHolder(row, checkNotNull(today))) return@mapNotNull null
            val avatar = row.avatar_file_id?.let { fileId ->
                db.authQueries.findStoredFileById(fileId).executeAsOneOrNull()?.let { buildFileRef(publicBaseUrl, it) }
            }
            OrgRoleHolder(
                id = row.id,
                name = row.name,
                lastNames = row.last_names,
                nickname = row.nickname,
                avatar = avatar,
            )
        }

    private fun isPublicHolder(row: com.bitdesal.tabala.db.HoldersForRole, today: LocalDate): Boolean {
        if (row.status != "active" || row.consent_public_profile != 1L) return false
        val birthDate = row.birth_date?.let(LocalDate::parse)
        return !FieldValidators.isMinorOnDate(birthDate, today)
    }
}
