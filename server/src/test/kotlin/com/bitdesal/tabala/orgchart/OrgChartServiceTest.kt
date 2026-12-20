package com.bitdesal.tabala.orgchart

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.auth.SessionService
import com.bitdesal.tabala.database.openDatabaseAccess
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.files.FileStorageService
import com.bitdesal.tabala.files.ImagePipeline
import com.bitdesal.tabala.mapping.OrgChartMapper
import com.bitdesal.tabala.mapping.UserMapper
import com.bitdesal.tabala.mapping.UserSelfMapper
import com.bitdesal.tabala.model.AreaCreate
import com.bitdesal.tabala.model.AreaPatch
import com.bitdesal.tabala.model.OrgChartResponse
import com.bitdesal.tabala.model.OrgRoleHoldersUpdate
import com.bitdesal.tabala.model.PublicOrgChartResponse
import com.bitdesal.tabala.model.UserConsent
import com.bitdesal.tabala.model.UserCreate
import com.bitdesal.tabala.model.UserGuardian
import com.bitdesal.tabala.model.enums.AreaKind
import com.bitdesal.tabala.testEnvConfig
import com.bitdesal.tabala.users.UserService
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OrgChartServiceTest {
    @get:Rule val temp = TemporaryFolder()
    private val clock = Clock.fixed(Instant.parse("2026-06-15T10:00:00Z"), ZoneOffset.UTC)

    @Test
    fun `seeded chart lists junta first with eight areas and forty roles`() = runBlocking {
        openDatabaseAccess(dbPath()).use { access ->
            val chart = service(access).orgChart(OrgChartAudience.MEMBERS) as OrgChartResponse
            assertEquals(
                listOf("junta", "tecnica", "xicalla", "membres", "marqueting", "esdeveniments", "relacions", "material"),
                chart.areas.map { it.slug },
            )
            assertEquals(AreaKind.BOARD, chart.areas.first().kind)
            assertEquals(40, chart.areas.sumOf { it.roles.size })
            assertTrue(chart.areas.all { it.notes == null })
            assertEquals(listOf("Presidència", "Vicepresidència", "Secretaria", "Tresoreria"), chart.areas.first().roles.map { it.name })
        }
    }

    @Test
    fun `board sees area notes and members do not`() = runBlocking {
        openDatabaseAccess(dbPath()).use { access ->
            val org = service(access)
            val junta = (org.orgChart(OrgChartAudience.BOARD) as OrgChartResponse).areas.first()
            org.patchArea(junta.id, AreaPatch(version = junta.version, notes = PatchField.Value("Només junta")))
            val members = org.orgChart(OrgChartAudience.MEMBERS) as OrgChartResponse
            val board = org.orgChart(OrgChartAudience.BOARD) as OrgChartResponse
            assertNull(members.areas.first().notes)
            assertEquals("Només junta", board.areas.first().notes)
        }
    }

    @Test
    fun `deleting an area with roles or the board returns in_use`() = runBlocking {
        openDatabaseAccess(dbPath()).use { access ->
            val org = service(access)
            val junta = (org.orgChart(OrgChartAudience.BOARD) as OrgChartResponse).areas.first()
            val inUse = assertFailsWith<AppException> { org.deleteArea(junta.id) }
            assertEquals(ErrorCodes.IN_USE, inUse.errorCode)
            val created = org.createArea(AreaCreate(name = "Nova", slug = "nova"))
            org.deleteArea(created.id)
            val missing = assertFailsWith<AppException> { org.getArea(created.id, OrgChartAudience.BOARD) }
            assertEquals(ErrorCodes.NOT_FOUND, missing.errorCode)
            val duplicate = assertFailsWith<AppException> {
                org.createArea(AreaCreate(name = "Altra junta", slug = "altra-junta", kind = AreaKind.BOARD))
            }
            assertEquals(ErrorCodes.DUPLICATE, duplicate.errorCode)
        }
    }

    @Test
    fun `replace holders rejects a stale version and deleted users`() = runBlocking {
        openDatabaseAccess(dbPath()).use { access ->
            val org = service(access)
            val users = users(access)
            val role = (org.orgChart(OrgChartAudience.BOARD) as OrgChartResponse).areas.first().roles.first()
            val adult = users.create(UserCreate("Adult", birthDate = LocalDate.parse("1990-01-01"), consent = UserConsent(dataProcessing = true)))
            val updated = org.replaceHolders(role.id, OrgRoleHoldersUpdate(holderIds = listOf(adult.id), version = role.version))
            assertEquals(listOf(adult.id), updated.holderIds)
            assertFalse(updated.vacant)
            assertEquals(role.version + 1, updated.version)
            val stale = assertFailsWith<AppException> {
                org.replaceHolders(role.id, OrgRoleHoldersUpdate(holderIds = listOf(adult.id), version = role.version))
            }
            assertEquals(ErrorCodes.VERSION_CONFLICT, stale.errorCode)
            val deleted = users.create(UserCreate("Gone", consent = UserConsent(dataProcessing = true)))
            access.writeTransaction { driver ->
                driver.execute(null, "UPDATE users SET status = 'deleted' WHERE id = '${deleted.id}'", 0)
            }
            val rejected = assertFailsWith<AppException> {
                org.replaceHolders(role.id, OrgRoleHoldersUpdate(holderIds = listOf(deleted.id), version = updated.version))
            }
            assertEquals(ErrorCodes.VALIDATION_FAILED, rejected.errorCode)
            assertEquals("deleted", rejected.fields?.get("holderIds[0]"))
        }
    }

    @Test
    fun `public chart keeps only active adult public holders`() = runBlocking {
        openDatabaseAccess(dbPath()).use { access ->
            val org = service(access)
            val users = users(access)
            val role = (org.orgChart(OrgChartAudience.BOARD) as OrgChartResponse).areas.first().roles.first()
            val visible = users.create(
                UserCreate(
                    "Visible",
                    birthDate = LocalDate.parse("1990-01-01"),
                    consent = UserConsent(dataProcessing = true, publicProfile = true),
                ),
            )
            val hidden = users.create(
                UserCreate(
                    "Hidden",
                    birthDate = LocalDate.parse("1991-01-01"),
                    consent = UserConsent(dataProcessing = true, publicProfile = false),
                ),
            )
            val minor = users.create(
                UserCreate(
                    "Minor",
                    birthDate = LocalDate.parse("2015-01-01"),
                    guardians = listOf(UserGuardian(name = "Parent")),
                    consent = UserConsent(dataProcessing = true, publicProfile = true),
                ),
            )
            org.replaceHolders(
                role.id,
                OrgRoleHoldersUpdate(holderIds = listOf(visible.id, hidden.id, minor.id), version = role.version),
            )
            val privateChart = org.orgChart(OrgChartAudience.MEMBERS) as OrgChartResponse
            val publicChart = org.publicOrgChart()
            val privateHolders = privateChart.areas.first().roles.first().holders.map { it.name }
            val publicHolders = publicChart.areas.first().roles.first().holders.map { it.name }
            assertEquals(listOf("Hidden", "Minor", "Visible"), privateHolders.sorted())
            assertEquals(listOf("Visible"), publicHolders)
            val json = TabalaJson.encodeToString(PublicOrgChartResponse.serializer(), publicChart)
            assertFalse(json.contains("vacant"))
            assertFalse(json.contains("notes"))
            assertFalse(json.contains("Minor"))
            assertFalse(json.contains("Hidden"))
        }
    }

    private fun dbPath() = temp.root.resolve("org.db").path

    private fun service(access: com.bitdesal.tabala.database.DatabaseAccess) =
        OrgChartService(access, OrgChartMapper("http://localhost"), clock)

    private fun users(access: com.bitdesal.tabala.database.DatabaseAccess): UserService {
        val config = testEnvConfig(dbPath = dbPath(), filesDir = temp.root.path)
        return UserService(
            access,
            UserMapper(UserSelfMapper(access, clock, config.publicBaseUrl), config.publicBaseUrl),
            SessionService(access, clock),
            FileStorageService(config, access, ImagePipeline(), clock),
            clock,
        )
    }
}
