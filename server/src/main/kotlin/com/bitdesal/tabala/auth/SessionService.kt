package com.bitdesal.tabala.auth

import com.bitdesal.tabala.api.AuthClientType
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.SessionSummary
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.model.enums.AccountRole
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.slf4j.LoggerFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

const val REFRESH_TOKEN_TTL_DAYS = 30L
const val REFRESH_TOKEN_TTL_SECONDS = REFRESH_TOKEN_TTL_DAYS * 86_400L
private const val REFRESH_TOKEN_BYTES = 32
private const val USER_AGENT_MAX_LENGTH = 200
private const val STATUS_CACHE_TTL_SECONDS = 30L
private const val STATUS_CACHE_MAX_ENTRIES = 10_000
private const val REVOKED_SESSION_RETENTION_DAYS = 30L
const val SESSION_PURGE_INTERVAL_MS = 24L * 60L * 60L * 1_000L

private val ISO_UTC_MILLIS: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

private val logger = LoggerFactory.getLogger("SessionService")

data class CreatedSession(
    val sessionId: String,
    val refreshToken: String,
)

data class RotatedSession(
    val sessionId: String,
    val userId: String,
    val role: AccountRole,
    val refreshToken: String,
)

class SessionService(
    private val databaseAccess: DatabaseAccess,
    private val clock: Clock = Clock.systemUTC(),
    private val secureRandom: SecureRandom = SecureRandom(),
) : ActiveSessionValidator {

    private data class CachedStatus(
        val userId: String,
        val role: AccountRole?,
        val sessionExpiresAt: Instant,
        val revoked: Boolean,
        val accountActive: Boolean,
        val cachedAt: Instant,
    )

    private sealed interface RotateOutcome {
        data class Success(val rotated: RotatedSession) : RotateOutcome
        data object InvalidToken : RotateOutcome
        data class SessionRevoked(val sessionId: String) : RotateOutcome
        data class AccountDisabled(val sessionId: String) : RotateOutcome
    }

    private val statusCache = ConcurrentHashMap<String, CachedStatus>()

    suspend fun createSession(
        userId: String,
        clientType: AuthClientType,
        userAgent: String?,
    ): CreatedSession {
        val now = clock.instant()
        val nowIso = formatUtcTimestamp(now)
        val expiresAtIso = formatUtcTimestamp(now.plus(Duration.ofDays(REFRESH_TOKEN_TTL_DAYS)))
        val sessionId = UUID.randomUUID().toString()
        val refreshTokenId = UUID.randomUUID().toString()
        val rawRefreshToken = generateRefreshToken()
        val tokenHash = sha256Hex(rawRefreshToken)
        val normalizedAgent = truncateUserAgent(userAgent)

        databaseAccess.writeTransaction { driver ->
            val db = TabalaDatabase(driver)
            db.transaction {
                db.authQueries.insertSession(
                    id = sessionId,
                    userId = userId,
                    createdAt = nowIso,
                    lastUsedAt = nowIso,
                    expiresAt = expiresAtIso,
                    clientType = clientType.toDbValue(),
                    userAgent = normalizedAgent,
                )
                db.authQueries.insertRefreshToken(
                    id = refreshTokenId,
                    sessionId = sessionId,
                    tokenHash = tokenHash,
                    createdAt = nowIso,
                )
            }
        }
        statusCache.remove(sessionId)

        return CreatedSession(
            sessionId = sessionId,
            refreshToken = rawRefreshToken,
        )
    }

    suspend fun rotateRefreshToken(rawRefreshToken: String): RotatedSession {
        if (rawRefreshToken.isBlank()) {
            throw AppException(
                httpStatus = HttpStatusCode.Unauthorized,
                errorCode = ErrorCodes.UNAUTHENTICATED,
                message = "El token de renovació no és vàlid.",
            )
        }

        val tokenHash = sha256Hex(rawRefreshToken)
        val now = clock.instant()
        val nowIso = formatUtcTimestamp(now)
        val slidingExpiresAtIso = formatUtcTimestamp(now.plus(Duration.ofDays(REFRESH_TOKEN_TTL_DAYS)))

        val outcome = databaseAccess.writeTransaction { driver ->
            val db = TabalaDatabase(driver)
            db.transactionWithResult<RotateOutcome> {
                val q = db.authQueries
                val tokenRow = q.findRefreshTokenByHash(tokenHash).executeAsOneOrNull()
                    ?: return@transactionWithResult RotateOutcome.InvalidToken

                val statusRow = q.findSessionAndAccountStatus(tokenRow.session_id).executeAsOneOrNull()
                    ?: return@transactionWithResult RotateOutcome.InvalidToken

                // Reuse detection: presenting an already-used refresh token revokes the entire session.
                if (tokenRow.used_at != null) {
                    q.revokeSession(revokedAt = nowIso, id = tokenRow.session_id)
                    return@transactionWithResult RotateOutcome.SessionRevoked(tokenRow.session_id)
                }

                if (statusRow.revoked_at != null) {
                    return@transactionWithResult RotateOutcome.SessionRevoked(tokenRow.session_id)
                }

                val sessionExpiresAt = Instant.parse(statusRow.expires_at)
                if (!sessionExpiresAt.isAfter(now)) {
                    return@transactionWithResult RotateOutcome.InvalidToken
                }

                if (statusRow.account_status == "disabled") {
                    q.revokeSession(revokedAt = nowIso, id = tokenRow.session_id)
                    return@transactionWithResult RotateOutcome.AccountDisabled(tokenRow.session_id)
                }
                if (statusRow.account_status != "active") {
                    q.revokeSession(revokedAt = nowIso, id = tokenRow.session_id)
                    return@transactionWithResult RotateOutcome.SessionRevoked(tokenRow.session_id)
                }

                val role = accountRoleFromDbOrNull(statusRow.account_role)
                    ?: return@transactionWithResult RotateOutcome.InvalidToken

                val marked = q.markRefreshTokenUsed(usedAt = nowIso, id = tokenRow.id).value
                if (marked == 0L) {
                    q.revokeSession(revokedAt = nowIso, id = tokenRow.session_id)
                    return@transactionWithResult RotateOutcome.SessionRevoked(tokenRow.session_id)
                }

                val newRawToken = generateRefreshToken()
                val newTokenHash = sha256Hex(newRawToken)
                q.insertRefreshToken(
                    id = UUID.randomUUID().toString(),
                    sessionId = tokenRow.session_id,
                    tokenHash = newTokenHash,
                    createdAt = nowIso,
                )
                q.touchSession(
                    lastUsedAt = nowIso,
                    expiresAt = slidingExpiresAtIso,
                    id = tokenRow.session_id,
                )

                RotateOutcome.Success(
                    RotatedSession(
                        sessionId = tokenRow.session_id,
                        userId = statusRow.user_id,
                        role = role,
                        refreshToken = newRawToken,
                    ),
                )
            }
        }

        return when (outcome) {
            is RotateOutcome.Success -> {
                invalidateSession(outcome.rotated.sessionId)
                outcome.rotated
            }
            RotateOutcome.InvalidToken -> throw AppException(
                httpStatus = HttpStatusCode.Unauthorized,
                errorCode = ErrorCodes.UNAUTHENTICATED,
                message = "El token de renovació no és vàlid o ha caducat.",
            )
            is RotateOutcome.SessionRevoked -> {
                invalidateSession(outcome.sessionId)
                throw AppException(
                    httpStatus = HttpStatusCode.Unauthorized,
                    errorCode = ErrorCodes.SESSION_REVOKED,
                    message = "La sessió ha sigut revocada.",
                )
            }
            is RotateOutcome.AccountDisabled -> {
                invalidateSession(outcome.sessionId)
                throw AppException(
                    httpStatus = HttpStatusCode.Forbidden,
                    errorCode = ErrorCodes.ACCOUNT_DISABLED,
                    message = "El compte està desactivat.",
                )
            }
        }
    }

    override suspend fun validate(
        sessionId: String,
        userId: String,
        tokenRole: AccountRole,
    ): SessionValidationResult {
        val now = clock.instant()
        val cached = statusCache[sessionId]
        if (cached != null && now.isBefore(cached.cachedAt.plusSeconds(STATUS_CACHE_TTL_SECONDS))) {
            return evaluateStatus(cached, userId, now)
        }

        val row = databaseAccess.read { driver ->
            TabalaDatabase(driver).authQueries.findSessionAndAccountStatus(sessionId).executeAsOneOrNull()
        } ?: return SessionValidationResult.Unauthenticated

        val entry = CachedStatus(
            userId = row.user_id,
            role = accountRoleFromDbOrNull(row.account_role),
            sessionExpiresAt = Instant.parse(row.expires_at),
            revoked = row.revoked_at != null,
            accountActive = row.account_status == "active",
            cachedAt = now,
        )
        putCacheEntry(sessionId, entry, now)
        return evaluateStatus(entry, userId, now)
    }

    suspend fun revokeSession(sessionId: String) {
        val nowIso = formatUtcTimestamp(clock.instant())
        databaseAccess.writeTransaction { driver ->
            TabalaDatabase(driver).authQueries.revokeSession(revokedAt = nowIso, id = sessionId)
        }
        invalidateSession(sessionId)
    }

    suspend fun revokeSessionByRefreshToken(rawRefreshToken: String) {
        if (rawRefreshToken.isBlank()) return
        val tokenHash = sha256Hex(rawRefreshToken)
        val nowIso = formatUtcTimestamp(clock.instant())
        val revokedSessionId = databaseAccess.writeTransaction { driver ->
            val db = TabalaDatabase(driver)
            db.transactionWithResult<String?> {
                val tokenRow = db.authQueries.findRefreshTokenByHash(tokenHash).executeAsOneOrNull()
                    ?: return@transactionWithResult null
                db.authQueries.revokeSession(revokedAt = nowIso, id = tokenRow.session_id)
                tokenRow.session_id
            }
        }
        if (revokedSessionId != null) {
            invalidateSession(revokedSessionId)
        }
    }

    suspend fun revokeSessionForUser(sessionId: String, userId: String): Boolean {
        val nowIso = formatUtcTimestamp(clock.instant())
        val owned = databaseAccess.writeTransaction { driver ->
            val db = TabalaDatabase(driver)
            db.transactionWithResult<Boolean> {
                val existing = db.authQueries.findSessionByIdAndUserId(sessionId, userId).executeAsOneOrNull()
                    ?: return@transactionWithResult false
                db.authQueries.revokeSession(revokedAt = nowIso, id = existing.id)
                true
            }
        }
        if (owned) {
            invalidateSession(sessionId)
        }
        return owned
    }

    suspend fun revokeAllSessionsForUser(userId: String) {
        val nowIso = formatUtcTimestamp(clock.instant())
        databaseAccess.writeTransaction { driver ->
            TabalaDatabase(driver).authQueries.revokeAllSessionsForUser(revokedAt = nowIso, userId = userId)
        }
        invalidateUser(userId)
    }

    suspend fun listActiveSessions(userId: String, currentSessionId: String): List<SessionSummary> {
        val nowIso = formatUtcTimestamp(clock.instant())
        val rows = databaseAccess.read { driver ->
            TabalaDatabase(driver).authQueries.listActiveSessionsForUser(userId = userId, now = nowIso).executeAsList()
        }
        return rows.map { row ->
            SessionSummary(
                id = row.id,
                clientType = authClientTypeFromDb(row.client_type),
                userAgent = row.user_agent,
                createdAt = kotlin.time.Instant.parse(row.created_at),
                lastUsedAt = kotlin.time.Instant.parse(row.last_used_at),
                expiresAt = kotlin.time.Instant.parse(row.expires_at),
                current = row.id == currentSessionId,
            )
        }
    }

    suspend fun purgeExpiredAndOldRevokedSessions(): Long {
        val now = clock.instant()
        val nowIso = formatUtcTimestamp(now)
        val revokedBeforeIso = formatUtcTimestamp(now.minus(Duration.ofDays(REVOKED_SESSION_RETENTION_DAYS)))
        return databaseAccess.writeTransaction { driver ->
            TabalaDatabase(driver).authQueries.purgeExpiredAndOldRevokedSessions(
                now = nowIso,
                revokedBefore = revokedBeforeIso,
            ).value
        }
    }

    fun startPurgeJob(
        scope: CoroutineScope,
        intervalMillis: Long = SESSION_PURGE_INTERVAL_MS,
    ): Job = scope.launch {
        while (isActive) {
            try {
                val purged = purgeExpiredAndOldRevokedSessions()
                if (purged > 0L) {
                    logger.info("Purged {} expired or old revoked sessions", purged)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn("Session purge failed: {}", e.message)
            }
            delay(intervalMillis)
        }
    }

    fun invalidateSession(sessionId: String) {
        statusCache.remove(sessionId)
    }

    fun invalidateUser(userId: String) {
        statusCache.entries.removeIf { (_, value) -> value.userId == userId }
    }

    private fun evaluateStatus(
        entry: CachedStatus,
        expectedUserId: String,
        now: Instant,
    ): SessionValidationResult {
        if (entry.userId != expectedUserId) return SessionValidationResult.Unauthenticated
        if (entry.revoked) return SessionValidationResult.Revoked
        if (!entry.sessionExpiresAt.isAfter(now)) return SessionValidationResult.Unauthenticated
        if (!entry.accountActive) return SessionValidationResult.Revoked
        val role = entry.role ?: return SessionValidationResult.Unauthenticated
        return SessionValidationResult.Active(role)
    }

    private fun putCacheEntry(sessionId: String, entry: CachedStatus, now: Instant) {
        if (statusCache.size >= STATUS_CACHE_MAX_ENTRIES) {
            val cutoff = now.minusSeconds(STATUS_CACHE_TTL_SECONDS)
            statusCache.entries.removeIf { (_, value) -> value.cachedAt.isBefore(cutoff) }
        }
        statusCache[sessionId] = entry
    }

    private fun generateRefreshToken(): String {
        val bytes = ByteArray(REFRESH_TOKEN_BYTES)
        secureRandom.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    companion object {
        fun sha256Hex(rawToken: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(rawToken.toByteArray(Charsets.UTF_8))
            val chars = CharArray(digest.size * 2)
            val hex = "0123456789abcdef"
            for (i in digest.indices) {
                val v = digest[i].toInt() and 0xFF
                chars[i * 2] = hex[v ushr 4]
                chars[i * 2 + 1] = hex[v and 0x0F]
            }
            return String(chars)
        }

        internal fun truncateUserAgent(userAgent: String?): String? =
            userAgent?.trim()?.takeIf { it.isNotEmpty() }?.take(USER_AGENT_MAX_LENGTH)

        internal fun formatUtcTimestamp(instant: Instant): String = ISO_UTC_MILLIS.format(instant)
    }
}

fun AuthClientType.toDbValue(): String = when (this) {
    AuthClientType.WEB -> "web"
    AuthClientType.NATIVE -> "native"
}

fun authClientTypeFromDb(value: String): AuthClientType = when (value) {
    "web" -> AuthClientType.WEB
    "native" -> AuthClientType.NATIVE
    else -> error("Unknown AuthClientType in database: $value")
}
