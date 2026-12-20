package com.bitdesal.tabala.users

import com.bitdesal.tabala.api.AuthClientType
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.auth.SessionService
import com.bitdesal.tabala.auth.SessionValidationResult
import com.bitdesal.tabala.database.openDatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.files.FileStorageService
import com.bitdesal.tabala.files.ImagePipeline
import com.bitdesal.tabala.mapping.UserMapper
import com.bitdesal.tabala.mapping.UserSelfMapper
import com.bitdesal.tabala.model.*
import com.bitdesal.tabala.model.enums.*
import com.bitdesal.tabala.testEnvConfig
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.*

class UserServiceTest {
    @get:Rule val temp = TemporaryFolder()
    private val clock = Clock.fixed(Instant.parse("2026-08-15T22:30:00Z"), ZoneOffset.UTC)
    private val now = clock.instant().toString()
    private val path get() = temp.root.resolve("users.db").path

    @Test
    fun `age cutoff, guardian rule, nested merge and version checks`(): Unit = runBlocking {
        openDatabaseAccess(path).use { access ->
            val service = UserService(access, UserMapper(UserSelfMapper(access, clock), ""), SessionService(access, clock),
                FileStorageService(testEnvConfig(dbPath = path, filesDir = temp.root.path), access, ImagePipeline()), clock)
            val child = UserCreate("Child", birthDate = LocalDate.parse("2008-08-17"), memberNumber = 7)
            assertEquals(422, assertFailsWith<AppException> { service.create(child) }.httpStatus.value)
            val minor = service.create(child.copy(guardians = listOf(UserGuardian(name = "Parent"))))
            val adult = service.create(UserCreate("Adult", birthDate = LocalDate.parse("2008-08-16"),
                consent = UserConsent(dataProcessing = true)))
            assertEquals(listOf(minor.id), service.staffPage(DirectoryFilter(isMinor = true)).items.map { it.id })
            assertEquals(listOf(adult.id), service.boardPage(DirectoryFilter(isMinor = false)).items.map { it.id })
            val patch = Json.parseToJsonElement("""{"version":1,"consent":{"publicProfile":true}}""").jsonObject
            assertTrue(service.patch(adult.id, patch).consent.dataProcessing)
            assertEquals(ErrorCodes.VERSION_CONFLICT, assertFailsWith<AppException> { service.patch(adult.id, patch) }.errorCode)
            assertEquals(ErrorCodes.DUPLICATE, assertFailsWith<AppException> { service.create(UserCreate("Duplicate", memberNumber = 7)) }.errorCode)
        }
    }

    @Test
    fun `soft delete keeps data but strips roles and immediately revokes cached sessions`(): Unit = runBlocking {
        openDatabaseAccess(path).use { access ->
            val sessions = SessionService(access, clock)
            val service = UserService(access, UserMapper(UserSelfMapper(access, clock), ""), sessions,
                FileStorageService(testEnvConfig(dbPath = path, filesDir = temp.root.path), access, ImagePipeline()), clock)
            val id = service.create(UserCreate("Name")).id
            access.writeTransaction { driver ->
                TabalaDatabase(driver).authQueries.insertUserAccount(id, "member", "user@example.org", "active", now, now)
                driver.execute(null, "INSERT INTO areas(id,name,slug,created_at,updated_at) VALUES('a','A','a','$now','$now')", 0)
                driver.execute(null, "INSERT INTO org_roles(id,area_id,name,created_at,updated_at) VALUES('r','a','R','$now','$now')", 0)
                driver.execute(null, "INSERT INTO org_role_holders VALUES('r','$id')", 0)
            }
            val session = sessions.createSession(id, AuthClientType.WEB, null)
            assertIs<SessionValidationResult.Active>(sessions.validate(session.sessionId, id, AccountRole.MEMBER))
            service.delete(id, false, AccountRole.BOARD)
            val deleted = service.board(id)
            assertEquals(MemberStatus.DELETED, deleted.status)
            assertEquals(AccountStatus.DISABLED, deleted.account?.status)
            assertTrue(deleted.orgRoles.isEmpty())
            assertEquals("Name", deleted.name)
            assertIs<SessionValidationResult.Revoked>(sessions.validate(session.sessionId, id, AccountRole.MEMBER))
            assertTrue(service.boardPage(DirectoryFilter()).items.isEmpty())
        }
    }
}
