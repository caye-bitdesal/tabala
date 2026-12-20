package com.bitdesal.tabala.users

import com.bitdesal.tabala.api.*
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
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.*

class AccountAdminServiceTest {
    @get:Rule val temp = TemporaryFolder()
    private val now = "2026-08-01T00:00:00Z"

    @Test
    fun `last active administrator survives every removal path`(): Unit = runBlocking {
        val path = temp.root.resolve("admin.db").path
        openDatabaseAccess(path).use { access ->
            val sessions = SessionService(access)
            val mapper = UserMapper(UserSelfMapper(access), "")
            val files = FileStorageService(testEnvConfig(dbPath = path, filesDir = temp.root.path), access, ImagePipeline())
            val users = UserService(access, mapper, sessions, files)
            val accounts = AccountAdminService(access, mapper, sessions, files)
            val id = users.create(UserCreate("Admin")).id
            access.mutate { authQueries.insertUserAccount(id, "admin", "owner@example.org", "active", now, now) }
            val other = users.create(UserCreate("Other")).id
            accounts.invite(other, AccountCreate("Other@example.org", AccountRole.ADMIN))
            val operations = listOf<suspend () -> Unit>(
                { accounts.patch(id, AccountPatch(1, role = PatchField.Value(AccountRole.MEMBER))) },
                { accounts.patch(id, AccountPatch(1, status = PatchField.Value(AccountStatus.DISABLED))) },
                { accounts.unlink(id) }, { accounts.remove(id) }, { accounts.anonymize(id, true) },
                { users.delete(id, false, AccountRole.BOARD) }, { users.delete(id, true, AccountRole.ADMIN) },
            )
            operations.forEach { assertEquals(ErrorCodes.IN_USE, assertFailsWith<AppException> { it() }.errorCode) }
            assertEquals(AccountStatus.ACTIVE, users.board(id).account?.status)
        }
    }

    @Test
    fun `erasure removes identifiers and account but preserves history`(): Unit = runBlocking {
        val path = temp.root.resolve("history.db").path
        openDatabaseAccess(path).use { access ->
            val sessions = SessionService(access)
            val mapper = UserMapper(UserSelfMapper(access), "")
            val files = FileStorageService(testEnvConfig(dbPath = path, filesDir = temp.root.path), access, ImagePipeline())
            val users = UserService(access, mapper, sessions, files)
            val accounts = AccountAdminService(access, mapper, sessions, files)
            val id = users.create(UserCreate("Person", notes = "private", email = "person@example.org",
                guardians = listOf(UserGuardian(name = "Parent")), consent = UserConsent(publicProfile = true))).id
            assertEquals("person@example.org", accounts.invite(id, AccountCreate("PERSON@example.org", AccountRole.MEMBER)).loginEmail)
            access.writeTransaction { driver ->
                val auth = TabalaDatabase(driver).authQueries
                auth.insertGoogleIdentity(id, "linked", now)
                auth.activateAccountAndTouchLogin(now, id)
                driver.execute(null, "INSERT INTO events(id,name,date,type,category,created_at,updated_at) VALUES('e','Event','$now','actuacio','actuacio','$now','$now')", 0)
                driver.execute(null, "INSERT INTO attendance(id,event_id,user_id,status,created_at,updated_at) VALUES('a','e','$id','yes','$now','$now')", 0)
                driver.execute(null, "INSERT INTO stored_files(id,owner_type,owner_id,field,original_name,storage_key,content_type,size,created_at) VALUES('f','document','d','file','file','key','application/pdf',1,'$now')", 0)
                driver.execute(null, "INSERT INTO documents(id,title,kind,file_id,user_id,created_at,updated_at) VALUES('d','Record','minutes','f','$id','$now','$now')", 0)
            }
            val session = sessions.createSession(id, AuthClientType.WEB, null)
            assertIs<SessionValidationResult.Active>(sessions.validate(session.sessionId, id, AccountRole.MEMBER))
            assertEquals(409, assertFailsWith<AppException> { users.delete(id, true, AccountRole.ADMIN) }.httpStatus.value)
            assertEquals(422, assertFailsWith<AppException> { accounts.anonymize(id, false) }.httpStatus.value)
            accounts.anonymize(id, true)
            val erased = users.board(id)
            assertEquals(MemberStatus.DELETED, erased.status)
            assertEquals("Persona eliminada", erased.name)
            assertNull(erased.notes)
            assertNull(erased.email)
            assertNull(erased.account)
            assertTrue(erased.guardians.isEmpty())
            assertEquals(UserConsent(), erased.consent)
            assertIs<SessionValidationResult.Unauthenticated>(sessions.validate(session.sessionId, id, AccountRole.MEMBER))
            access.read { driver ->
                val db = TabalaDatabase(driver)
                assertEquals("a", db.meExportQueries.findAttendanceForExport(id).executeAsOne().id)
                assertEquals("d", db.meExportQueries.findDocumentsForExport(id).executeAsOne().id)
                assertNull(db.authQueries.findAccountByGoogleSub("linked").executeAsOneOrNull())
            }
        }
    }
}
