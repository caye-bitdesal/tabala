package com.bitdesal.tabala.auth

import com.bitdesal.tabala.api.AuthClientType
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.database.openDatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.model.enums.AccountRole
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionServiceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class MutableClock(var current: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId?): Clock = this
        override fun instant(): Instant = current
    }

    private fun dbPath() = tempFolder.root.resolve("session-service.db").path

    private suspend fun seedUser(
        access: DatabaseAccess,
        userId: String = "u-1",
        role: String = "member",
        status: String = "active",
    ) {
        val ts = "2026-08-15T18:00:00.000Z"
        access.writeTransaction { driver ->
            val db = TabalaDatabase(driver)
            db.authQueries.insertMinimalUser(
                id = userId,
                name = "Laia",
                email = "$userId@example.com",
                groupId = null,
                createdAt = ts,
                updatedAt = ts,
            )
            db.authQueries.insertUserAccount(
                userId = userId,
                role = role,
                loginEmail = "$userId@example.com",
                status = status,
                invitedAt = ts,
                lastLoginAt = ts,
            )
        }
    }

    @Test
    fun `rotates refresh token with sliding expiry and revokes session on reuse`(): Unit = runBlocking {
        openDatabaseAccess(dbPath()).use { access ->
            seedUser(access)
            val clock = MutableClock(Instant.parse("2026-08-15T18:00:00Z"))
            val service = SessionService(access, clock)

            val longAgent = "A".repeat(250)
            val created = service.createSession("u-1", AuthClientType.WEB, longAgent)

            // Verify userAgent was truncated to 200 chars and only SHA-256 hash is persisted.
            access.read { driver ->
                val db = TabalaDatabase(driver)
                val row = db.authQueries.findSessionById(created.sessionId).executeAsOne()
                assertEquals(200, row.user_agent?.length)
                assertNull(db.authQueries.findRefreshTokenByHash(created.refreshToken).executeAsOneOrNull())
                assertNotNull(
                    db.authQueries.findRefreshTokenByHash(SessionService.sha256Hex(created.refreshToken))
                        .executeAsOneOrNull(),
                )
            }

            // Advance 10 days and rotate -> sliding 30-day expiry moves forward.
            clock.current = clock.current.plus(Duration.ofDays(10))
            val rotated = service.rotateRefreshToken(created.refreshToken)
            assertEquals(created.sessionId, rotated.sessionId)
            assertEquals("u-1", rotated.userId)
            assertEquals(AccountRole.MEMBER, rotated.role)
            assertNotEquals(created.refreshToken, rotated.refreshToken)

            access.read { driver ->
                val row = TabalaDatabase(driver).authQueries.findSessionById(created.sessionId).executeAsOne()
                assertEquals(
                    SessionService.formatUtcTimestamp(clock.current.plus(Duration.ofDays(30))),
                    row.expires_at,
                )
            }

            // Reusing the already-used token revokes the entire session and returns 401 session_revoked.
            val reuseEx = assertFailsWith<AppException> {
                service.rotateRefreshToken(created.refreshToken)
            }
            assertEquals(HttpStatusCode.Unauthorized, reuseEx.httpStatus)
            assertEquals(ErrorCodes.SESSION_REVOKED, reuseEx.errorCode)

            // Even the newly rotated token can no longer be used because the whole session is revoked.
            val afterRevokeEx = assertFailsWith<AppException> {
                service.rotateRefreshToken(rotated.refreshToken)
            }
            assertEquals(HttpStatusCode.Unauthorized, afterRevokeEx.httpStatus)
            assertEquals(ErrorCodes.SESSION_REVOKED, afterRevokeEx.errorCode)

            // Active status check reflects immediate invalidation.
            assertEquals(
                SessionValidationResult.Revoked,
                service.validate(created.sessionId, "u-1", AccountRole.MEMBER),
            )
        }
    }

    @Test
    fun `refresh fails when account status became disabled`(): Unit = runBlocking {
        openDatabaseAccess(dbPath()).use { access ->
            seedUser(access)
            val clock = MutableClock(Instant.parse("2026-08-15T18:00:00Z"))
            val service = SessionService(access, clock)
            val created = service.createSession("u-1", AuthClientType.NATIVE, "TabalaApp/1.0")

            // Disable account directly in DB.
            access.writeTransaction { driver ->
                driver.execute(null, "UPDATE user_accounts SET status = 'disabled' WHERE user_id = 'u-1'", 0)
            }

            val ex = assertFailsWith<AppException> {
                service.rotateRefreshToken(created.refreshToken)
            }
            assertEquals(HttpStatusCode.Forbidden, ex.httpStatus)
            assertEquals(ErrorCodes.ACCOUNT_DISABLED, ex.errorCode)
        }
    }

    @Test
    fun `status cache respects 30s TTL and supports immediate invalidation`(): Unit = runBlocking {
        openDatabaseAccess(dbPath()).use { access ->
            seedUser(access)
            val clock = MutableClock(Instant.parse("2026-08-15T18:00:00Z"))
            val service = SessionService(access, clock)
            val created = service.createSession("u-1", AuthClientType.WEB, null)

            assertEquals(
                SessionValidationResult.Active(AccountRole.MEMBER),
                service.validate(created.sessionId, "u-1", AccountRole.MEMBER),
            )

            // Disable in DB without invalidating cache: within 30s cache returns cached Active.
            access.writeTransaction { driver ->
                driver.execute(null, "UPDATE user_accounts SET status = 'disabled' WHERE user_id = 'u-1'", 0)
            }
            clock.current = clock.current.plusSeconds(10)
            assertEquals(
                SessionValidationResult.Active(AccountRole.MEMBER),
                service.validate(created.sessionId, "u-1", AccountRole.MEMBER),
            )

            // Immediate invalidation by userId takes effect right away.
            service.invalidateUser("u-1")
            assertEquals(
                SessionValidationResult.Revoked,
                service.validate(created.sessionId, "u-1", AccountRole.MEMBER),
            )
        }
    }

    @Test
    fun `purge deletes expired and old revoked sessions`(): Unit =
        runBlocking {
            openDatabaseAccess(dbPath()).use { access ->
                seedUser(access)
                val baseTime = Instant.parse("2026-08-15T18:00:00Z")
                val clock = MutableClock(baseTime)
                val service = SessionService(access, clock)

                // Session 1: active
                val active = service.createSession("u-1", AuthClientType.WEB, "active")

                // Session 2: revoked 35 days ago (should be purged)
                clock.current = baseTime.minus(Duration.ofDays(35))
                val oldRevoked = service.createSession("u-1", AuthClientType.WEB, "old-revoked")
                service.revokeSession(oldRevoked.sessionId)

                // Session 3: revoked 5 days ago with future expiry (should be retained)
                clock.current = baseTime.minus(Duration.ofDays(5))
                val recentRevoked = service.createSession("u-1", AuthClientType.WEB, "recent-revoked")
                service.revokeSession(recentRevoked.sessionId)

                // Session 4: expired 2 days ago (created 32 days ago, should be purged)
                clock.current = baseTime.minus(Duration.ofDays(32))
                val expired = service.createSession("u-1", AuthClientType.NATIVE, "expired")

                clock.current = baseTime
                val purgedCount = service.purgeExpiredAndOldRevokedSessions()
                assertEquals(2L, purgedCount)

                access.read { driver ->
                    val q = TabalaDatabase(driver).authQueries
                    assertNotNull(q.findSessionById(active.sessionId).executeAsOneOrNull())
                    assertNotNull(q.findSessionById(recentRevoked.sessionId).executeAsOneOrNull())
                    assertNull(q.findSessionById(oldRevoked.sessionId).executeAsOneOrNull())
                    assertNull(q.findSessionById(expired.sessionId).executeAsOneOrNull())
                }

                val listed = service.listActiveSessions("u-1", active.sessionId)
                assertEquals(1, listed.size)
                assertTrue(listed.single().current)
            }
        }
}
