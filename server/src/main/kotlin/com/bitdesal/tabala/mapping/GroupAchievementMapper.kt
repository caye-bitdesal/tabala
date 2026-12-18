package com.bitdesal.tabala.mapping

import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.files.buildFileRef
import com.bitdesal.tabala.model.Achievement
import com.bitdesal.tabala.model.AchievementPublic
import com.bitdesal.tabala.model.FileRef
import com.bitdesal.tabala.model.GeoPoint
import com.bitdesal.tabala.model.Group
import com.bitdesal.tabala.model.GroupPublic
import com.bitdesal.tabala.model.SocialLinks
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import migrations.Achievements
import migrations.Groups
import kotlin.time.Instant

class GroupNotFoundException : RuntimeException()

class AchievementNotFoundException : RuntimeException()

private val colorListSerializer = ListSerializer(String.serializer())

internal fun encodeColorList(colors: List<String>): String =
    TabalaJson.encodeToString(colorListSerializer, colors)

internal fun decodeColorList(raw: String): List<String> =
    TabalaJson.decodeFromString(colorListSerializer, raw)

class GroupAchievementMapper(private val publicBaseUrl: String) {
    fun loadGroup(db: TabalaDatabase, id: String, cutoff: String): Group {
        val row = db.groupsAchievementsQueries.findGroupById(id).executeAsOneOrNull()
            ?: throw GroupNotFoundException()
        return toGroup(db, row, cutoff)
    }

    fun loadAchievement(db: TabalaDatabase, id: String): Achievement {
        val row = db.groupsAchievementsQueries.findAchievementById(id).executeAsOneOrNull()
            ?: throw AchievementNotFoundException()
        return toAchievement(db, row)
    }

    fun toGroup(db: TabalaDatabase, row: Groups, cutoff: String): Group {
        val queries = db.groupsAchievementsQueries
        val memberIds = if (row.is_own == 0L) {
            emptyList<String>()
        } else {
            queries.publicMemberIds(cutoff).executeAsList()
        }
        return Group(
            id = row.id,
            name = row.name,
            subtitle = row.subtitle,
            contact = row.contact,
            foundation = row.foundation?.toInt(),
            history = row.history,
            image = db.fileRef(row.image_file_id),
            logo = db.fileRef(row.logo_file_id),
            location = row.location(),
            faixa = decodeColorList(row.faixa),
            shirt = decodeColorList(row.shirt),
            trousers = decodeColorList(row.trousers),
            isOwn = row.is_own != 0L,
            website = row.website,
            socialLinks = row.socialLinks(),
            eventIds = queries.publishedEventIds(row.id).executeAsList(),
            achievementIds = queries.achievementIdsForGroup(row.id).executeAsList(),
            memberIds = memberIds,
            version = row.version.toInt(),
            createdAt = Instant.parse(row.created_at),
            updatedAt = Instant.parse(row.updated_at),
        )
    }

    fun toAchievement(db: TabalaDatabase, row: Achievements): Achievement = Achievement(
        id = row.id,
        title = row.title,
        subtitle = row.subtitle,
        year = row.year.toInt(),
        logo = db.fileRef(row.logo_file_id),
        groupId = row.group_id,
        eventId = row.event_id,
        version = row.version.toInt(),
        createdAt = Instant.parse(row.created_at),
        updatedAt = Instant.parse(row.updated_at),
    )

    private fun TabalaDatabase.fileRef(fileId: String?): FileRef? =
        fileId?.let { id ->
            authQueries.findStoredFileById(id).executeAsOneOrNull()?.let { buildFileRef(publicBaseUrl, it) }
        }
}

internal fun Group.asPublic(): GroupPublic = GroupPublic(
    id = id,
    name = name,
    subtitle = subtitle,
    contact = contact,
    foundation = foundation,
    history = history,
    image = image,
    logo = logo,
    location = location,
    faixa = faixa,
    shirt = shirt,
    trousers = trousers,
    isOwn = isOwn,
    website = website,
    socialLinks = socialLinks,
    eventIds = eventIds,
    achievementIds = achievementIds,
    memberIds = memberIds,
)

internal fun Achievement.asPublic(): AchievementPublic = AchievementPublic(
    id = id,
    title = title,
    subtitle = subtitle,
    year = year,
    logo = logo,
    groupId = groupId,
    eventId = eventId,
)

private fun Groups.location(): GeoPoint? {
    val latitude = location_latitude ?: return null
    val longitude = location_longitude ?: return null
    return GeoPoint(latitude, longitude)
}

private fun Groups.socialLinks(): SocialLinks? {
    val links = SocialLinks(
        instagram = social_instagram,
        facebook = social_facebook,
        x = social_x,
        youtube = social_youtube,
    )
    return links.takeUnless {
        it.instagram == null && it.facebook == null && it.x == null && it.youtube == null
    }
}
