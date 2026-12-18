package com.bitdesal.tabala.groups

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.PagedResponse
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.files.FileFields
import com.bitdesal.tabala.files.FileOwnerTypes
import com.bitdesal.tabala.files.FileStorageService
import com.bitdesal.tabala.files.MAX_IMAGE_BYTES
import com.bitdesal.tabala.mapping.GroupAchievementMapper
import com.bitdesal.tabala.mapping.GroupNotFoundException
import com.bitdesal.tabala.mapping.asPublic
import com.bitdesal.tabala.mapping.encodeColorList
import com.bitdesal.tabala.model.FileRef
import com.bitdesal.tabala.model.Group
import com.bitdesal.tabala.model.GroupCreate
import com.bitdesal.tabala.model.GroupPatch
import com.bitdesal.tabala.model.GroupPublic
import com.bitdesal.tabala.users.conflict
import com.bitdesal.tabala.users.missing
import com.bitdesal.tabala.users.mutate
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import kotlinx.serialization.json.encodeToJsonElement
import java.time.Clock
import java.time.ZoneId
import java.util.UUID

private val MADRID = ZoneId.of("Europe/Madrid")

class GroupService(
    private val access: DatabaseAccess,
    private val mapper: GroupAchievementMapper,
    private val files: FileStorageService,
    private val clock: Clock = Clock.systemUTC(),
) {
    suspend fun list(filter: GroupListFilter): PagedResponse<Group> = access.read { driver ->
        val db = TabalaDatabase(driver)
        val ids = db.groupsAchievementsQueries.listGroupIds().executeAsList()
        paginate(ids, filter.page, filter.perPage) { mapper.loadGroup(db, it, cutoff()) }
    }

    suspend fun listPublic(filter: GroupListFilter): PagedResponse<GroupPublic> {
        val page = list(filter)
        return PagedResponse(
            items = page.items.map { it.asPublic() },
            page = page.page,
            perPage = page.perPage,
            totalItems = page.totalItems,
            totalPages = page.totalPages,
        )
    }

    suspend fun get(id: String): Group = access.read { driver ->
        loadOrMissing(TabalaDatabase(driver), id)
    }

    suspend fun getPublic(id: String): GroupPublic = get(id).asPublic()

    suspend fun create(input: GroupCreate): Group = access.mutate {
        val group = validatedGroupCreate(input)
        ensureOwnAvailable(group.isOwn, currentId = null)
        val id = UUID.randomUUID().toString()
        val now = clock.instant().toString()
        guardOwn { insertGroup(id, group, version = 1L, createdAt = now, updatedAt = now) }
        mapper.loadGroup(this, id, cutoff())
    }

    suspend fun patch(id: String, patch: GroupPatch): Group = access.mutate {
        val current = loadOrMissing(this, id)
        if (patch.version != current.version) versionConflict(current)
        val group = validatedGroupPatch(current.toWrite(), patch)
        ensureOwnAvailable(group.isOwn, currentId = id)
        guardOwn { replaceGroup(id, group, current.version.toLong(), clock.instant().toString()) }
        mapper.loadGroup(this, id, cutoff())
    }

    suspend fun delete(id: String) {
        val removed: List<String> = access.mutate {
            val row = groupsAchievementsQueries.findGroupById(id).executeAsOneOrNull() ?: missing()
            if (row.is_own != 0L) conflict(ErrorCodes.IN_USE, "The own group cannot be deleted.")
            val media = buildList {
                row.image_file_id?.let(::add)
                row.logo_file_id?.let(::add)
                addAll(groupsAchievementsQueries.achievementLogoIdsForGroup(id).executeAsList())
            }
            groupsAchievementsQueries.deleteGroup(id)
            media
        }
        for (fileId in removed) {
            files.deleteStoredFile(fileId)
        }
    }

    suspend fun uploadLogo(id: String, part: PartData.FileItem): FileRef =
        upload(id, FileFields.LOGO, part)

    suspend fun uploadImage(id: String, part: PartData.FileItem): FileRef =
        upload(id, FileFields.IMAGE, part)

    suspend fun deleteLogo(id: String) {
        clearMedia(id, FileFields.LOGO)
    }

    suspend fun deleteImage(id: String) {
        clearMedia(id, FileFields.IMAGE)
    }

    private suspend fun upload(id: String, field: String, part: PartData.FileItem): FileRef {
        access.read { driver ->
            if (TabalaDatabase(driver).groupsAchievementsQueries.findGroupById(id).executeAsOneOrNull() == null) {
                missing()
            }
        }
        return files.storeImage(
            ownerType = FileOwnerTypes.GROUP,
            ownerId = id,
            field = field,
            maxBytes = MAX_IMAGE_BYTES,
            part = part,
            protectedFlag = false,
            attachInTransaction = { db, file ->
                val row = db.groupsAchievementsQueries.findGroupById(id).executeAsOne()
                val previous = if (field == FileFields.LOGO) row.logo_file_id else row.image_file_id
                val now = clock.instant().toString()
                if (field == FileFields.LOGO) {
                    db.groupsAchievementsQueries.updateGroupLogo(logoFileId = file.id, updatedAt = now, id = id)
                } else {
                    db.groupsAchievementsQueries.updateGroupImage(imageFileId = file.id, updatedAt = now, id = id)
                }
                previous
            },
        )
    }

    private suspend fun clearMedia(id: String, field: String) {
        val removed: String? = access.mutate {
            val row = groupsAchievementsQueries.findGroupById(id).executeAsOneOrNull() ?: missing()
            val previous = if (field == FileFields.LOGO) row.logo_file_id else row.image_file_id
            if (previous == null) return@mutate null
            val now = clock.instant().toString()
            if (field == FileFields.LOGO) {
                groupsAchievementsQueries.updateGroupLogo(logoFileId = null, updatedAt = now, id = id)
            } else {
                groupsAchievementsQueries.updateGroupImage(imageFileId = null, updatedAt = now, id = id)
            }
            previous
        }
        if (removed != null) files.deleteStoredFile(removed)
    }

    private fun cutoff(): String =
        clock.instant().atZone(MADRID).toLocalDate().minusYears(18).toString()

    private fun loadOrMissing(db: TabalaDatabase, id: String): Group = try {
        mapper.loadGroup(db, id, cutoff())
    } catch (_: GroupNotFoundException) {
        missing()
    }

    private fun Group.toWrite(): GroupWrite = GroupWrite(
        name = name,
        subtitle = subtitle,
        contact = contact,
        foundation = foundation,
        history = history,
        location = location,
        faixa = faixa,
        shirt = shirt,
        trousers = trousers,
        isOwn = isOwn,
        website = website,
        socialLinks = socialLinks,
    )

    private fun TabalaDatabase.ensureOwnAvailable(isOwn: Boolean, currentId: String?) {
        if (!isOwn) return
        val existing = authQueries.findOwnGroupId().executeAsOneOrNull()
        if (existing != null && existing != currentId) {
            conflict(ErrorCodes.DUPLICATE, "An own group already exists.")
        }
    }

    private fun TabalaDatabase.insertGroup(
        id: String,
        group: GroupWrite,
        version: Long,
        createdAt: String,
        updatedAt: String,
    ) {
        groupsAchievementsQueries.insertGroup(
            id = id,
            name = group.name,
            subtitle = group.subtitle,
            contact = group.contact,
            foundation = group.foundation?.toLong(),
            history = group.history,
            latitude = group.location?.latitude,
            longitude = group.location?.longitude,
            faixa = encodeColorList(group.faixa),
            shirt = encodeColorList(group.shirt),
            trousers = encodeColorList(group.trousers),
            isOwn = group.isOwn.sqlBit(),
            website = group.website,
            instagram = group.socialLinks?.instagram,
            facebook = group.socialLinks?.facebook,
            socialX = group.socialLinks?.x,
            youtube = group.socialLinks?.youtube,
            version = version,
            createdAt = createdAt,
            updatedAt = updatedAt,
        )
    }

    private fun TabalaDatabase.replaceGroup(id: String, group: GroupWrite, expectedVersion: Long, now: String) {
        val written = groupsAchievementsQueries.updateGroup(
            name = group.name,
            subtitle = group.subtitle,
            contact = group.contact,
            foundation = group.foundation?.toLong(),
            history = group.history,
            latitude = group.location?.latitude,
            longitude = group.location?.longitude,
            faixa = encodeColorList(group.faixa),
            shirt = encodeColorList(group.shirt),
            trousers = encodeColorList(group.trousers),
            isOwn = group.isOwn.sqlBit(),
            website = group.website,
            instagram = group.socialLinks?.instagram,
            facebook = group.socialLinks?.facebook,
            socialX = group.socialLinks?.x,
            youtube = group.socialLinks?.youtube,
            newVersion = expectedVersion + 1,
            updatedAt = now,
            id = id,
            expectedVersion = expectedVersion,
        ).executeAsOneOrNull()
        if (written == null) versionConflict(loadOrMissing(this, id))
    }

    private fun versionConflict(current: Group): Nothing = throw AppException(
        HttpStatusCode.Conflict,
        ErrorCodes.VERSION_CONFLICT,
        "Group changed.",
        current = TabalaJson.encodeToJsonElement(Group.serializer(), current),
    )

    private fun <T> guardOwn(block: () -> T): T = try {
        block()
    } catch (error: Exception) {
        if (error.isOwnGroupConflict()) conflict(ErrorCodes.DUPLICATE, "An own group already exists.")
        throw error
    }
}
