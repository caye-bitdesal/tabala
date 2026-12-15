package com.bitdesal.tabala.auth

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.model.enums.AccountRole
import io.ktor.http.HttpStatusCode
import java.time.Clock

data class LinkedAccount(
    val userId: String,
    val role: AccountRole,
)

class AccountLinkingService(
    private val databaseAccess: DatabaseAccess,
    private val clock: Clock = Clock.systemUTC(),
) {

    private sealed interface LinkOutcome {
        data class Linked(val account: LinkedAccount) : LinkOutcome
        data object NotInvited : LinkOutcome
        data object AccountDisabled : LinkOutcome
    }

    suspend fun linkOrResolve(identity: VerifiedGoogleIdentity): LinkedAccount {
        val nowIso = SessionService.formatUtcTimestamp(clock.instant())
        val normalizedEmail = identity.email.trim().lowercase()

        val outcome = databaseAccess.writeTransaction { driver ->
            val db = TabalaDatabase(driver)
            db.transactionWithResult<LinkOutcome> {
                val q = db.authQueries

                val bySub = q.findAccountByGoogleSub(identity.googleSub).executeAsOneOrNull()
                if (bySub != null) {
                    if (bySub.status == "disabled") {
                        return@transactionWithResult LinkOutcome.AccountDisabled
                    }
                    val role = accountRoleFromDbOrNull(bySub.role)
                        ?: return@transactionWithResult LinkOutcome.NotInvited
                    if (bySub.status == "invited") {
                        q.activateAccountAndTouchLogin(lastLoginAt = nowIso, userId = bySub.user_id)
                    } else {
                        q.updateLastLoginAt(lastLoginAt = nowIso, userId = bySub.user_id)
                    }
                    return@transactionWithResult LinkOutcome.Linked(
                        LinkedAccount(userId = bySub.user_id, role = role),
                    )
                }

                val byEmail = q.findAccountByLoginEmail(normalizedEmail).executeAsOneOrNull()
                    ?: return@transactionWithResult LinkOutcome.NotInvited

                if (byEmail.status == "disabled") {
                    return@transactionWithResult LinkOutcome.AccountDisabled
                }

                // Invite-only first login: must be invited and not already linked to another Google sub.
                if (byEmail.status != "invited" || byEmail.google_sub != null) {
                    return@transactionWithResult LinkOutcome.NotInvited
                }

                val role = accountRoleFromDbOrNull(byEmail.role)
                    ?: return@transactionWithResult LinkOutcome.NotInvited

                q.insertGoogleIdentity(
                    userId = byEmail.user_id,
                    googleSub = identity.googleSub,
                    linkedAt = nowIso,
                )
                q.activateAccountAndTouchLogin(lastLoginAt = nowIso, userId = byEmail.user_id)

                LinkOutcome.Linked(
                    LinkedAccount(userId = byEmail.user_id, role = role),
                )
            }
        }

        return when (outcome) {
            is LinkOutcome.Linked -> outcome.account
            LinkOutcome.NotInvited -> throw AppException(
                httpStatus = HttpStatusCode.Forbidden,
                errorCode = ErrorCodes.NOT_INVITED,
                message = "Aquest compte de Google no té accés. Demana invitació a administració.",
            )
            LinkOutcome.AccountDisabled -> throw AppException(
                httpStatus = HttpStatusCode.Forbidden,
                errorCode = ErrorCodes.ACCOUNT_DISABLED,
                message = "El compte està desactivat.",
            )
        }
    }
}
