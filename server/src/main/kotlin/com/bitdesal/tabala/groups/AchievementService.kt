package com.bitdesal.tabala.groups

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.PagedResponse
import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.files.FileFields
import com.bitdesal.tabala.files.FileOwnerTypes
import com.bitdesal.tabala.files.FileStorageService
import com.bitdesal.tabala.files.MAX_IMAGE_BYTES
import com.bitdesal.tabala.mapping.AchievementNotFoundException
import com.bitdesal.tabala.mapping.GroupAchievementMapper
import com.bitdesal.tabala.mapping.asPublic
import com.bitdesal.tabala.model.Achievement
import com.bitdesal.tabala.model.AchievementCreate
import com.bitdesal.tabala.model.AchievementPatch
import com.bitdesal.tabala.model.AchievementPublic
import com.bitdesal.tabala.model.FileRef
import com.bitdesal.tabala.users.invalid
import com.bitdesal.tabala.users.missing
import com.bitdesal.tabala.users.mutate
import com.bitdesal.tabala.validation.FieldValidators
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import kotlinx.serialization.json.encodeToJsonElement
import java.time.Clock
import java.util.UUID

class AchievementService(
    private val access: DatabaseAccess,
    private val mapper: GroupAchievementMapper,
    private val files: FileStorageService,
    private val clock: Clock = Clock.systemUTC(),
) {
    suspend fun list(filter: AchievementListFilter): PagedResponse<Achievement> = access.read { driver ->
        val db = TabalaDatabase(driver)
        val ids = db.groupsAchievementsQueries.listAchievementIds(
            groupId = filter.groupId.trim(),
            year = filter.year?.toLong() ?: -1L,
            ordering = filter.sort,
        ).executeAsList()
        paginate(ids, filter.page, filter.perPage) { mapper.loadAchievement(db, it) }
    }

    suspend fun listPublic(filter: AchievementListFilter): PagedResponse<AchievementPublic> {
        val page = list(filter)
        return PagedResponse(
            items = page.items.map { it.asPublic() },
            page = page.page,
            perPage = page.perPage,
            totalItems = page.totalItems,
            totalPages = page.totalPages,
        )
    }

    suspend fun get(id: String): Achievement = access.read { driver ->
        loadOrMissing(TabalaDatabase(driver), id)
    }

    suspend fun getPublic(id: String): AchievementPublic = get(id).asPublic()

    suspend fun create(input: AchievementCreate): Achievement = access.mutate {
        val item = validatedAchievementWrite(input.title, input.subtitle, input.year, input.groupId, input.eventId)
        requireRefs(item.groupId, item.eventId)
        val id = UUID.randomUUID().toString()
        val now = clock.instant().toString()
        groupsAchievementsQueries.insertAchievement(
            id = id,
            title = item.title,
            subtitle = item.subtitle,
            year = item.year.toLong(),
            groupId = item.groupId,
            eventId = item.eventId,
            version = 1L,
            createdAt = now,
            updatedAt = now,
        )
        mapper.loadAchievement(this, id)
    }

    suspend fun patch(id: String, patch: AchievementPatch): Achievement = access.mutate {
        val current = loadOrMissing(this, id)
        if (patch.version != current.version) versionConflict(current)
        val item = merge(current, patch)
        requireRefs(item.groupId, item.eventId)
        val written = groupsAchievementsQueries.updateAchievement(
            title = item.title,
            subtitle = item.subtitle,
            year = item.year.toLong(),
            groupId = item.groupId,
            eventId = item.eventId,
            newVersion = current.version.toLong() + 1,
            updatedAt = clock.instant().toString(),
            id = id,
            expectedVersion = current.version.toLong(),
        ).executeAsOneOrNull()
        if (written == null) versionConflict(loadOrMissing(this, id))
        mapper.loadAchievement(this, id)
    }

    suspend fun delete(id: String) {
        val logoId: String? = access.mutate {
            val row = groupsAchievementsQueries.findAchievementById(id).executeAsOneOrNull() ?: missing()
            val logo = row.logo_file_id
            groupsAchievementsQueries.deleteAchievement(id)
            logo
        }
        if (logoId != null) files.deleteStoredFile(logoId)
    }

    suspend fun uploadLogo(id: String, part: PartData.FileItem): FileRef {
        access.read { driver ->
            if (TabalaDatabase(driver).groupsAchievementsQueries.findAchievementById(id).executeAsOneOrNull() == null) {
                missing()
            }
        }
        return files.storeImage(
            ownerType = FileOwnerTypes.ACHIEVEMENT,
            ownerId = id,
            field = FileFields.LOGO,
            maxBytes = MAX_IMAGE_BYTES,
            part = part,
            protectedFlag = false,
            attachInTransaction = { db, file ->
                val previous = db.groupsAchievementsQueries.findAchievementById(id).executeAsOne().logo_file_id
                db.groupsAchievementsQueries.updateAchievementLogo(
                    logoFileId = file.id,
                    updatedAt = clock.instant().toString(),
                    id = id,
                )
                previous
            },
        )
    }

    suspend fun deleteLogo(id: String) {
        val removed: String? = access.mutate {
            val row = groupsAchievementsQueries.findAchievementById(id).executeAsOneOrNull() ?: missing()
            val previous = row.logo_file_id ?: return@mutate null
            groupsAchievementsQueries.updateAchievementLogo(
                logoFileId = null,
                updatedAt = clock.instant().toString(),
                id = id,
            )
            previous
        }
        if (removed != null) files.deleteStoredFile(removed)
    }

    private fun loadOrMissing(db: TabalaDatabase, id: String): Achievement = try {
        mapper.loadAchievement(db, id)
    } catch (_: AchievementNotFoundException) {
        missing()
    }

    private fun merge(current: Achievement, patch: AchievementPatch): AchievementWrite {
        val title = when (val field = patch.title) {
            PatchField.Absent -> current.title
            PatchField.Null -> invalid(mapOf("title" to "required"))
            is PatchField.Value -> field.value
        }
        val subtitle = when (val field = patch.subtitle) {
            PatchField.Absent -> current.subtitle
            PatchField.Null -> null
            is PatchField.Value -> field.value
        }
        val year = when (val field = patch.year) {
            PatchField.Absent -> current.year
            PatchField.Null -> invalid(mapOf("year" to "required"))
            is PatchField.Value -> field.value
        }
        val groupId = when (val field = patch.groupId) {
            PatchField.Absent -> current.groupId
            PatchField.Null -> null
            is PatchField.Value -> FieldValidators.trimToNull(field.value)
        }
        val eventId = when (val field = patch.eventId) {
            PatchField.Absent -> current.eventId
            PatchField.Null -> null
            is PatchField.Value -> FieldValidators.trimToNull(field.value)
        }
        return validatedAchievementWrite(title, subtitle, year, groupId, eventId)
    }

    private fun TabalaDatabase.requireRefs(groupId: String?, eventId: String?) {
        if (groupId != null && eventsQueries.groupExists(groupId).executeAsOne() == 0L) {
            invalid(mapOf("groupId" to "unknown"))
        }
        if (eventId != null && eventsQueries.findById(eventId).executeAsOneOrNull() == null) {
            invalid(mapOf("eventId" to "unknown"))
        }
    }

    private fun versionConflict(current: Achievement): Nothing = throw AppException(
        HttpStatusCode.Conflict,
        ErrorCodes.VERSION_CONFLICT,
        "Achievement changed.",
        current = TabalaJson.encodeToJsonElement(Achievement.serializer(), current),
    )
}
