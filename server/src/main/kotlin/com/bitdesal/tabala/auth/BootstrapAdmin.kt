package com.bitdesal.tabala.auth

import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.validation.USER_NAME_MAX_LENGTH
import org.slf4j.LoggerFactory
import java.time.Clock
import java.util.UUID

private const val DEFAULT_BOOTSTRAP_ADMIN_NAME = "Administració"
private val logger = LoggerFactory.getLogger("BootstrapAdmin")

class BootstrapAdmin(
    private val databaseAccess: DatabaseAccess,
    private val clock: Clock = Clock.systemUTC(),
) {

    suspend fun runIfNeeded(bootstrapAdminEmail: String?): Boolean {
        val email = bootstrapAdminEmail?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return false
        val nowIso = SessionService.formatUtcTimestamp(clock.instant())
        val name = email.substringBefore('@')
            .trim()
            .takeIf { it.isNotEmpty() }
            ?.take(USER_NAME_MAX_LENGTH)
            ?: DEFAULT_BOOTSTRAP_ADMIN_NAME

        val createdUserId = databaseAccess.writeTransaction { driver ->
            val db = TabalaDatabase(driver)
            db.transactionWithResult<String?> {
                val q = db.authQueries
                if (q.countAdminAccounts().executeAsOne() > 0L) {
                    return@transactionWithResult null
                }
                if (q.findAccountByLoginEmail(email).executeAsOneOrNull() != null) {
                    return@transactionWithResult null
                }

                val userId = UUID.randomUUID().toString()
                val ownGroupId = q.findOwnGroupId().executeAsOneOrNull()

                q.insertMinimalUser(
                    id = userId,
                    name = name,
                    email = email,
                    groupId = ownGroupId,
                    createdAt = nowIso,
                    updatedAt = nowIso,
                )
                q.insertUserAccount(
                    userId = userId,
                    role = "admin",
                    loginEmail = email,
                    status = "invited",
                    invitedAt = nowIso,
                    lastLoginAt = null,
                )
                userId
            }
        }

        if (createdUserId != null) {
            logger.info("Created bootstrap admin account userId={}", createdUserId)
            return true
        }
        return false
    }
}
