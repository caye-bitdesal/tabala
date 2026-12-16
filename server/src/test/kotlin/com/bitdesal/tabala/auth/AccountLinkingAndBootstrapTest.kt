package com.bitdesal.tabala.auth

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.database.openDatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.model.enums.AccountRole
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

class AccountLinkingAndBootstrapTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun dbPath() = tempFolder.root.resolve("linking.db").path

    @Test
    fun `bootstrap admin creates one invited admin on empty DB and is idempotent`(): Unit = runBlocking {
        openDatabaseAccess(dbPath()).use { access ->
            val clock = Clock.fixed(Instant.parse("2026-08-15T18:00:00Z"), ZoneOffset.UTC)
            val bootstrap = BootstrapAdmin(access, clock)

            assertFalse(bootstrap.runIfNeeded(null))
            assertTrue(bootstrap.runIfNeeded("  Admin.Colla@Example.COM "))
            // Second run (even with a different email) must be a no-op because an admin already exists.
            assertFalse(bootstrap.runIfNeeded("other-admin@example.com"))

            access.read { driver ->
                val q = TabalaDatabase(driver).authQueries
                assertEquals(1L, q.countAdminAccounts().executeAsOne())
                val account = q.findAccountByLoginEmail("admin.colla@example.com").executeAsOne()
                assertEquals("admin", account.role)
                assertEquals("invited", account.status)
                val user = q.findUserById(account.user_id).executeAsOne()
                assertEquals("admin.colla", user.name)
            }
        }
    }

    @Test
    fun `links invited account and rejects uninvited or disabled`(): Unit =
        runBlocking {
            openDatabaseAccess(dbPath()).use { access ->
                val clock = Clock.fixed(Instant.parse("2026-08-15T18:00:00Z"), ZoneOffset.UTC)
                val bootstrap = BootstrapAdmin(access, clock)
                val linking = AccountLinkingService(access, clock)

                // Uninvited email -> 403 not_invited
                val uninvitedEx = assertFailsWith<AppException> {
                    linking.linkOrResolve(VerifiedGoogleIdentity("sub-stranger", "stranger@example.com"))
                }
                assertEquals(HttpStatusCode.Forbidden, uninvitedEx.httpStatus)
                assertEquals(ErrorCodes.NOT_INVITED, uninvitedEx.errorCode)

                // Seed bootstrap admin and perform first login
                assertTrue(bootstrap.runIfNeeded("admin@example.com"))
                val firstLogin = linking.linkOrResolve(
                    VerifiedGoogleIdentity(googleSub = "google-sub-admin", email = "ADMIN@example.com"),
                )
                assertEquals(AccountRole.ADMIN, firstLogin.role)

                // Subsequent login matches by googleSub even when Google email changed; login_email stays untouched.
                val secondLogin = linking.linkOrResolve(
                    VerifiedGoogleIdentity(googleSub = "google-sub-admin", email = "new-google-email@example.com"),
                )
                assertEquals(firstLogin.userId, secondLogin.userId)
                access.read { driver ->
                    val account = TabalaDatabase(driver).authQueries
                        .findAccountByUserId(firstLogin.userId)
                        .executeAsOne()
                    assertEquals("admin@example.com", account.login_email)
                    assertEquals("active", account.status)
                    assertEquals("google-sub-admin", account.google_sub)
                }

                // Another Google account presenting the same loginEmail cannot hijack an already-linked account.
                val hijackEx = assertFailsWith<AppException> {
                    linking.linkOrResolve(VerifiedGoogleIdentity("other-sub", "admin@example.com"))
                }
                assertEquals(HttpStatusCode.Forbidden, hijackEx.httpStatus)
                assertEquals(ErrorCodes.NOT_INVITED, hijackEx.errorCode)

                // Disabled account -> 403 account_disabled
                access.writeTransaction { driver ->
                    driver.execute(
                        null,
                        "UPDATE user_accounts SET status = 'disabled' WHERE user_id = '${firstLogin.userId}'",
                        0,
                    )
                }
                val disabledEx = assertFailsWith<AppException> {
                    linking.linkOrResolve(VerifiedGoogleIdentity("google-sub-admin", "admin@example.com"))
                }
                assertEquals(HttpStatusCode.Forbidden, disabledEx.httpStatus)
                assertEquals(ErrorCodes.ACCOUNT_DISABLED, disabledEx.errorCode)
            }
        }
}
