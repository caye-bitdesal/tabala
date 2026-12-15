package com.bitdesal.tabala.database

import com.bitdesal.tabala.db.TabalaDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private const val T0 = "2026-08-15T18:00:00.000Z"
private const val T1 = "2026-08-15T18:10:00.000Z"
private const val T_FUTURE = "2026-09-14T18:00:00.000Z"
private const val T_PAST = "2026-07-01T18:00:00.000Z"

class AuthQueriesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun dbPath() = tempFolder.root.resolve("auth-queries.db").path

    @Test
    fun `persists account linking, sessions, refresh token hashes, and cascades on purge`(): Unit = runBlocking {
        openDatabaseAccess(dbPath()).use { access ->
            access.writeTransaction { driver ->
                val db = TabalaDatabase(driver)
                val q = db.authQueries

                val ownGroupId = q.findOwnGroupId().executeAsOneOrNull()
                q.insertMinimalUser(
                    id = "u-1",
                    name = "Laia",
                    email = "laia@example.com",
                    groupId = ownGroupId,
                    createdAt = T0,
                    updatedAt = T0,
                )
                q.insertUserAccount(
                    userId = "u-1",
                    role = "member",
                    loginEmail = "laia@example.com",
                    status = "invited",
                    invitedAt = T0,
                    lastLoginAt = null,
                )

                val invited = q.findAccountByLoginEmail("laia@example.com").executeAsOneOrNull()
                assertNotNull(invited)
                assertEquals("invited", invited.status)
                assertNull(invited.google_sub)

                q.insertGoogleIdentity(userId = "u-1", googleSub = "google-sub-1", linkedAt = T0)
                q.activateAccountAndTouchLogin(lastLoginAt = T0, userId = "u-1")

                val linked = q.findAccountByGoogleSub("google-sub-1").executeAsOneOrNull()
                assertNotNull(linked)
                assertEquals("active", linked.status)
                assertEquals(T0, linked.last_login_at)

                q.insertSession(
                    id = "s-active",
                    userId = "u-1",
                    createdAt = T0,
                    lastUsedAt = T0,
                    expiresAt = T_FUTURE,
                    clientType = "web",
                    userAgent = "TestBrowser/1.0",
                )
                q.insertRefreshToken(
                    id = "rt-1",
                    sessionId = "s-active",
                    tokenHash = "sha256-hash-1",
                    createdAt = T0,
                )

                val storedToken = q.findRefreshTokenByHash("sha256-hash-1").executeAsOneOrNull()
                assertNotNull(storedToken)
                assertEquals("s-active", storedToken.session_id)
                assertNull(storedToken.used_at)

                q.markRefreshTokenUsed(usedAt = T1, id = "rt-1")
                assertEquals(T1, q.findRefreshTokenByHash("sha256-hash-1").executeAsOne().used_at)

                val statusRow = q.findSessionAndAccountStatus("s-active").executeAsOneOrNull()
                assertNotNull(statusRow)
                assertEquals("active", statusRow.account_status)
                assertEquals("member", statusRow.account_role)

                // Insert an expired session + refresh token to verify purge and cascade.
                q.insertSession(
                    id = "s-expired",
                    userId = "u-1",
                    createdAt = T_PAST,
                    lastUsedAt = T_PAST,
                    expiresAt = T_PAST,
                    clientType = "native",
                    userAgent = null,
                )
                q.insertRefreshToken(
                    id = "rt-expired",
                    sessionId = "s-expired",
                    tokenHash = "sha256-hash-expired",
                    createdAt = T_PAST,
                )

                q.purgeExpiredAndOldRevokedSessions(now = T0, revokedBefore = T_PAST)
                assertNull(q.findSessionById("s-expired").executeAsOneOrNull())
                assertNull(q.findRefreshTokenByHash("sha256-hash-expired").executeAsOneOrNull())
                assertNotNull(q.findSessionById("s-active").executeAsOneOrNull())
            }
        }
    }

    @Test
    fun `updateUserSelf increments version and enforces optimistic locking`(): Unit = runBlocking {
        openDatabaseAccess(dbPath()).use { access ->
            access.writeTransaction { driver ->
                val db = TabalaDatabase(driver)
                val q = db.authQueries

                q.insertMinimalUser(
                    id = "u-2",
                    name = "Marc",
                    email = "marc@example.com",
                    groupId = null,
                    createdAt = T0,
                    updatedAt = T0,
                )

                val updatedRows = q.updateUserSelf(
                    nickname = "Marquet",
                    phoneNumber = "+34600000001",
                    aboutMe = "Base de la colla",
                    addressStreet = "Carrer Major 1",
                    addressPostalCode = "03201",
                    addressCity = "Elx",
                    addressProvince = "Alacant",
                    emergencyContactName = "Anna",
                    emergencyContactRelationship = "partner",
                    emergencyContactPhone = "+34600000002",
                    sizeShirt = "m",
                    sizeTrousers = "42",
                    preferredLocale = "ca",
                    consentDataProcessing = 1L,
                    consentPublicProfile = 1L,
                    consentImageRights = 0L,
                    consentWhatsapp = 1L,
                    consentSignedAt = T1,
                    consentSignedBy = "Marc",
                    updatedAt = T1,
                    id = "u-2",
                    expectedVersion = 1L,
                ).value
                assertEquals(1L, updatedRows)

                val updated = q.findUserById("u-2").executeAsOne()
                assertEquals(2L, updated.version)
                assertEquals("Marquet", updated.nickname)
                assertEquals(1L, updated.consent_data_processing)

                // Stale expectedVersion should update 0 rows.
                val staleRows = q.updateUserSelf(
                    nickname = "Stale",
                    phoneNumber = null,
                    aboutMe = null,
                    addressStreet = null,
                    addressPostalCode = null,
                    addressCity = null,
                    addressProvince = null,
                    emergencyContactName = null,
                    emergencyContactRelationship = null,
                    emergencyContactPhone = null,
                    sizeShirt = null,
                    sizeTrousers = null,
                    preferredLocale = "ca",
                    consentDataProcessing = 1L,
                    consentPublicProfile = 0L,
                    consentImageRights = 0L,
                    consentWhatsapp = 0L,
                    consentSignedAt = null,
                    consentSignedBy = null,
                    updatedAt = T1,
                    id = "u-2",
                    expectedVersion = 1L,
                ).value
                assertEquals(0L, staleRows)
                assertEquals("Marquet", q.findUserById("u-2").executeAsOne().nickname)
            }
        }
    }
}
