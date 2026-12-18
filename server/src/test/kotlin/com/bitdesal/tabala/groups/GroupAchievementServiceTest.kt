package com.bitdesal.tabala.groups

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.database.openDatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.files.FileStorageService
import com.bitdesal.tabala.files.ImagePipeline
import com.bitdesal.tabala.mapping.GroupAchievementMapper
import com.bitdesal.tabala.model.AchievementCreate
import com.bitdesal.tabala.model.GroupCreate
import com.bitdesal.tabala.model.GroupPatch
import com.bitdesal.tabala.model.SocialLinks
import com.bitdesal.tabala.testEnvConfig
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val OWN_GROUP_ID = "00000000-0000-7000-8000-000000000001"

class GroupAchievementServiceTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `own group is editable, unique, and protected from deletion`() = runBlocking {
        val groups = harness().groups
        val own = groups.get(OWN_GROUP_ID)
        assertEquals("Muixeranga d'Elx", own.name)
        assertTrue(own.isOwn)

        val edited = groups.patch(
            own.id,
            GroupPatch(version = own.version, subtitle = PatchField.Value("Nova subtítol")),
        )
        assertEquals("Nova subtítol", edited.subtitle)
        assertEquals(own.version + 1, edited.version)
        assertTrue(edited.isOwn)

        val denied = assertFailsWith<AppException> { groups.delete(own.id) }
        assertEquals(HttpStatusCode.Conflict, denied.httpStatus)
        assertEquals(ErrorCodes.IN_USE, denied.errorCode)
        assertEquals(edited.name, groups.get(own.id).name)

        val duplicate = assertFailsWith<AppException> {
            groups.create(GroupCreate(name = "Altra colla", isOwn = true))
        }
        assertEquals(HttpStatusCode.Conflict, duplicate.httpStatus)
        assertEquals(ErrorCodes.DUPLICATE, duplicate.errorCode)

        val guest = groups.create(GroupCreate(name = "Colla convidada"))
        val promoted = assertFailsWith<AppException> {
            groups.patch(guest.id, GroupPatch(version = guest.version, isOwn = PatchField.Value(true)))
        }
        assertEquals(ErrorCodes.DUPLICATE, promoted.errorCode)

        val listed = groups.list(GroupListFilter(perPage = 1))
        assertEquals(OWN_GROUP_ID, listed.items.single().id)
        assertTrue(listed.totalItems >= 2)
    }

    @Test
    fun `invalid colors, website, and foundation return 422`() = runBlocking {
        val groups = harness().groups
        val colors = assertFailsWith<AppException> {
            groups.create(GroupCreate(name = "Guest", faixa = listOf("#14005E", "red")))
        }
        assertEquals(HttpStatusCode.UnprocessableEntity, colors.httpStatus)
        assertEquals(ErrorCodes.VALIDATION_FAILED, colors.errorCode)
        assertEquals("invalid_color", colors.fields?.get("faixa[1]"))

        val website = assertFailsWith<AppException> {
            groups.create(GroupCreate(name = "Guest", website = "not a url"))
        }
        assertEquals("invalid_url", website.fields?.get("website"))

        val year = assertFailsWith<AppException> {
            groups.patch(
                OWN_GROUP_ID,
                GroupPatch(version = groups.get(OWN_GROUP_ID).version, foundation = PatchField.Value(20)),
            )
        }
        assertEquals("invalid_year", year.fields?.get("foundation"))

        val saved = groups.patch(
            OWN_GROUP_ID,
            GroupPatch(
                version = groups.get(OWN_GROUP_ID).version,
                faixa = PatchField.Value(listOf("#14005E", "#FFFFFF")),
                website = PatchField.Value("https://muixerangadelx.com"),
                socialLinks = PatchField.Value(SocialLinks(instagram = "@muixeranga")),
            ),
        )
        assertEquals(listOf("#14005E", "#FFFFFF"), saved.faixa)
        assertEquals("https://muixerangadelx.com", saved.website)
        assertEquals("@muixeranga", saved.socialLinks?.instagram)
    }

    @Test
    fun `member ids stay on the own group and exclude minors and non-public members`() = runBlocking {
        val harness = harness()
        val groups = harness.groups
        val achievements = harness.achievements
        val now = "2026-06-15T12:00:00Z"
        harness.db.writeTransaction { driver ->
            val auth = TabalaDatabase(driver).authQueries
            fun user(id: String, name: String, update: String) {
                auth.insertMinimalUser(id, name, "$id@example.com", null, now, now)
                driver.execute(null, update, 0)
            }
            user(
                "adult",
                "Adult",
                "UPDATE users SET birth_date = '1990-01-01', consent_public_profile = 1 WHERE id = 'adult'",
            )
            user(
                "nobirth",
                "NoBirth",
                "UPDATE users SET consent_public_profile = 1 WHERE id = 'nobirth'",
            )
            user(
                "minor",
                "Minor",
                "UPDATE users SET birth_date = '2015-01-01', consent_public_profile = 1 WHERE id = 'minor'",
            )
            user(
                "private",
                "Private",
                "UPDATE users SET birth_date = '1990-01-01', consent_public_profile = 0 WHERE id = 'private'",
            )
            user(
                "inactive",
                "Inactive",
                "UPDATE users SET birth_date = '1980-01-01', consent_public_profile = 1, status = 'inactive' WHERE id = 'inactive'",
            )
            driver.execute(
                null,
                """
                INSERT INTO events (id, name, date, type, category, published, created_at, updated_at)
                VALUES
                    ('evt-pub', 'Diada', '2026-05-01T10:00:00Z', 'actuacio', 'diada', 1, '$now', '$now'),
                    ('evt-draft', 'Assaig', '2026-05-02T10:00:00Z', 'assaig', 'assaig', 0, '$now', '$now')
                """.trimIndent(),
                0,
            )
            driver.execute(
                null,
                """
                INSERT INTO event_groups (event_id, group_id) VALUES
                    ('evt-pub', '$OWN_GROUP_ID'),
                    ('evt-draft', '$OWN_GROUP_ID')
                """.trimIndent(),
                0,
            )
        }

        val own = groups.get(OWN_GROUP_ID)
        assertEquals(listOf("adult", "nobirth"), own.memberIds)
        assertFalse(own.memberIds.contains("minor"))
        assertFalse(own.memberIds.contains("private"))
        assertFalse(own.memberIds.contains("inactive"))
        assertEquals(listOf("evt-pub"), own.eventIds)

        val guest = groups.create(GroupCreate(name = "Convidada"))
        assertEquals(emptyList(), guest.memberIds)

        val older = achievements.create(AchievementCreate(title = "Segon", year = 2020, groupId = OWN_GROUP_ID))
        val newer = achievements.create(AchievementCreate(title = "Primer", year = 2024, groupId = OWN_GROUP_ID))
        val alpha = achievements.create(
            AchievementCreate(title = "Alfa", year = 2024, groupId = OWN_GROUP_ID, eventId = "evt-pub"),
        )
        val unknownGroup = assertFailsWith<AppException> {
            achievements.create(AchievementCreate(title = "Fora", year = 2024, groupId = "missing"))
        }
        assertEquals("unknown", unknownGroup.fields?.get("groupId"))
        val unknownEvent = assertFailsWith<AppException> {
            achievements.create(AchievementCreate(title = "Fora", year = 2024, eventId = "missing"))
        }
        assertEquals("unknown", unknownEvent.fields?.get("eventId"))
        val badYear = assertFailsWith<AppException> {
            achievements.create(AchievementCreate(title = "Fora", year = 0))
        }
        assertEquals("invalid_year", badYear.fields?.get("year"))

        val reloaded = groups.get(OWN_GROUP_ID)
        assertEquals(listOf(alpha.id, newer.id, older.id), reloaded.achievementIds)
        val listed = achievements.list(AchievementListFilter(groupId = OWN_GROUP_ID))
        assertEquals(listOf(alpha.id, newer.id, older.id), listed.items.map { it.id })

        achievements.delete(older.id)
        val missingAchievement = assertFailsWith<AppException> { achievements.get(older.id) }
        assertEquals(HttpStatusCode.NotFound, missingAchievement.httpStatus)
        groups.delete(guest.id)
        val missingGuest = assertFailsWith<AppException> { groups.get(guest.id) }
        assertEquals(HttpStatusCode.NotFound, missingGuest.httpStatus)
    }

    private fun harness(): Harness {
        val config = testEnvConfig(
            dbPath = temp.root.resolve("groups.db").path,
            filesDir = temp.newFolder("files").path,
        )
        val db = openDatabaseAccess(config.dbPath)
        val clock = Clock.fixed(Instant.parse("2026-06-15T12:00:00Z"), ZoneOffset.UTC)
        val mapper = GroupAchievementMapper(config.publicBaseUrl)
        val storage = FileStorageService(config, db, ImagePipeline(), clock)
        return Harness(
            db = db,
            groups = GroupService(db, mapper, storage, clock),
            achievements = AchievementService(db, mapper, storage, clock),
        )
    }

    private data class Harness(
        val db: DatabaseAccess,
        val groups: GroupService,
        val achievements: AchievementService,
    )
}
