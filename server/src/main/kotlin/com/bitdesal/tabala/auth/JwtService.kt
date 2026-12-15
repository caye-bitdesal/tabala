package com.bitdesal.tabala.auth

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.bitdesal.tabala.api.ApiErrorDetail
import com.bitdesal.tabala.api.ApiErrorResponse
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.config.EnvConfig
import com.bitdesal.tabala.http.RequestUserIdKey
import com.bitdesal.tabala.model.enums.AccountRole
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.auth.HttpAuthHeader
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.AuthenticationConfig
import io.ktor.server.auth.AuthenticationContext
import io.ktor.server.auth.AuthenticationFailedCause
import io.ktor.server.auth.AuthenticationProvider
import io.ktor.server.auth.parseAuthorizationHeader
import io.ktor.server.auth.principal
import io.ktor.server.response.header
import io.ktor.server.response.respond
import java.time.Clock
import java.time.Instant
import java.util.Base64

const val AUTH_JWT_PROVIDER = "auth-jwt"
const val ACCESS_TOKEN_TTL_SECONDS = 900L
private const val JWT_LEEWAY_SECONDS = 30L
private const val JWT_CHALLENGE_KEY = "TabalaJwtBearer"
private const val CLAIM_ROLE = "role"
private const val CLAIM_SID = "sid"

data class AuthPrincipal(
    val userId: String,
    val role: AccountRole,
    val sessionId: String,
)

data class IssuedAccessToken(
    val token: String,
    val expiresInSeconds: Long,
)

data class VerifiedAccessToken(
    val userId: String,
    val role: AccountRole,
    val sessionId: String,
)

sealed interface SessionValidationResult {
    data class Active(val role: AccountRole) : SessionValidationResult
    data object Revoked : SessionValidationResult
    data object Unauthenticated : SessionValidationResult
}

fun interface ActiveSessionValidator {
    suspend fun validate(sessionId: String, userId: String, tokenRole: AccountRole): SessionValidationResult
}

class JwtService(
    private val issuer: String,
    primarySecret: String,
    previousSecret: String? = null,
    private val clock: Clock = Clock.systemUTC(),
) {
    constructor(
        config: EnvConfig,
        clock: Clock = Clock.systemUTC(),
    ) : this(
        issuer = config.publicBaseUrl.trimEnd('/'),
        primarySecret = config.jwtSecret,
        previousSecret = config.jwtSecretPrevious,
        clock = clock,
    )

    private val primaryAlgorithm = Algorithm.HMAC256(decodeSecretBytes(primarySecret))
    private val previousAlgorithm = previousSecret
        ?.takeIf { it.isNotBlank() }
        ?.let { Algorithm.HMAC256(decodeSecretBytes(it)) }

    fun issue(userId: String, role: AccountRole, sessionId: String): IssuedAccessToken {
        val now = clock.instant()
        val expiresAt = now.plusSeconds(ACCESS_TOKEN_TTL_SECONDS)
        val token = JWT.create()
            .withIssuer(issuer)
            .withSubject(userId)
            .withClaim(CLAIM_ROLE, role.toDbValue())
            .withClaim(CLAIM_SID, sessionId)
            .withIssuedAt(now)
            .withExpiresAt(expiresAt)
            .sign(primaryAlgorithm)
        return IssuedAccessToken(token = token, expiresInSeconds = ACCESS_TOKEN_TTL_SECONDS)
    }

    fun verify(token: String): VerifiedAccessToken? {
        if (token.isBlank()) return null

        val decoded = try {
            JWT.decode(token)
        } catch (_: Exception) {
            return null
        }

        if (decoded.algorithm != "HS256") return null
        if (!verifySignature(decoded)) return null
        if (decoded.issuer != issuer) return null

        val now = clock.instant()
        val expiresAt = decoded.expiresAtAsInstant ?: return null
        val issuedAt = decoded.issuedAtAsInstant ?: return null
        if (expiresAt.isBefore(now.minusSeconds(JWT_LEEWAY_SECONDS))) return null
        if (issuedAt.isAfter(now.plusSeconds(JWT_LEEWAY_SECONDS))) return null

        val userId = decoded.subject?.takeIf { it.isNotBlank() } ?: return null
        val roleRaw = decoded.getClaim(CLAIM_ROLE).asString() ?: return null
        val role = accountRoleFromDbOrNull(roleRaw) ?: return null
        val sessionId = decoded.getClaim(CLAIM_SID).asString()?.takeIf { it.isNotBlank() } ?: return null

        return VerifiedAccessToken(
            userId = userId,
            role = role,
            sessionId = sessionId,
        )
    }

    private fun verifySignature(decoded: com.auth0.jwt.interfaces.DecodedJWT): Boolean {
        val primaryOk = try {
            primaryAlgorithm.verify(decoded)
            true
        } catch (_: Exception) {
            false
        }
        if (primaryOk) return true

        val fallback = previousAlgorithm ?: return false
        return try {
            fallback.verify(decoded)
            true
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        internal fun decodeSecretBytes(secret: String): ByteArray =
            try {
                val decoded = Base64.getDecoder().decode(secret)
                if (decoded.isNotEmpty()) decoded else secret.toByteArray(Charsets.UTF_8)
            } catch (_: IllegalArgumentException) {
                secret.toByteArray(Charsets.UTF_8)
            }
    }
}

fun Application.installJwtAuthentication(
    jwtService: JwtService,
    sessionValidator: ActiveSessionValidator = ActiveSessionValidator { _, _, role ->
        SessionValidationResult.Active(role)
    },
) {
    install(Authentication) {
        registerTabalaJwt(
            name = AUTH_JWT_PROVIDER,
            jwtService = jwtService,
            sessionValidator = sessionValidator,
        )
    }
}

fun AuthenticationConfig.registerTabalaJwt(
    name: String = AUTH_JWT_PROVIDER,
    jwtService: JwtService,
    sessionValidator: ActiveSessionValidator,
) {
    val config = TabalaJwtAuthConfig(name)
    register(TabalaJwtAuthenticationProvider(config, jwtService, sessionValidator))
}

private class TabalaJwtAuthConfig(name: String) : AuthenticationProvider.Config(name)

private class TabalaJwtAuthenticationProvider(
    config: TabalaJwtAuthConfig,
    private val jwtService: JwtService,
    private val sessionValidator: ActiveSessionValidator,
) : AuthenticationProvider(config) {

    override suspend fun onAuthenticate(context: AuthenticationContext) {
        val call = context.call
        val rawToken = call.extractBearerToken()
        if (rawToken == null) {
            context.challenge(JWT_CHALLENGE_KEY, AuthenticationFailedCause.NoCredentials) { challenge, challengeCall ->
                challengeCall.respondUnauthenticated(ErrorCodes.UNAUTHENTICATED, "Cal iniciar sessió.")
                challenge.complete()
            }
            return
        }

        val verified = jwtService.verify(rawToken)
        if (verified == null) {
            context.challenge(JWT_CHALLENGE_KEY, AuthenticationFailedCause.InvalidCredentials) { challenge, challengeCall ->
                challengeCall.respondUnauthenticated(ErrorCodes.UNAUTHENTICATED, "El token d'accés no és vàlid o ha caducat.")
                challenge.complete()
            }
            return
        }

        when (val validation = sessionValidator.validate(verified.sessionId, verified.userId, verified.role)) {
            is SessionValidationResult.Active -> {
                call.attributes.put(RequestUserIdKey, verified.userId)
                context.principal(
                    AuthPrincipal(
                        userId = verified.userId,
                        role = validation.role,
                        sessionId = verified.sessionId,
                    ),
                )
            }
            SessionValidationResult.Revoked -> {
                context.challenge(JWT_CHALLENGE_KEY, AuthenticationFailedCause.InvalidCredentials) { challenge, challengeCall ->
                    challengeCall.respondUnauthenticated(ErrorCodes.SESSION_REVOKED, "La sessió ha sigut revocada.")
                    challenge.complete()
                }
            }
            SessionValidationResult.Unauthenticated -> {
                context.challenge(JWT_CHALLENGE_KEY, AuthenticationFailedCause.InvalidCredentials) { challenge, challengeCall ->
                    challengeCall.respondUnauthenticated(ErrorCodes.UNAUTHENTICATED, "Cal iniciar sessió.")
                    challenge.complete()
                }
            }
        }
    }
}

fun ApplicationCall.extractBearerToken(): String? {
    val header = try {
        request.parseAuthorizationHeader()
    } catch (_: Exception) {
        return null
    }
    val single = header as? HttpAuthHeader.Single ?: return null
    if (!single.authScheme.equals("Bearer", ignoreCase = true)) return null
    return single.blob.takeIf { it.isNotBlank() }
}

fun ApplicationCall.requireAuthPrincipal(): AuthPrincipal =
    principal<AuthPrincipal>()
        ?: error("AuthPrincipal missing — ensure route is inside authenticate(AUTH_JWT_PROVIDER)")

private suspend fun ApplicationCall.respondUnauthenticated(code: String, message: String) {
    response.header(HttpHeaders.WWWAuthenticate, "Bearer")
    respond(
        HttpStatusCode.Unauthorized,
        ApiErrorResponse(ApiErrorDetail(code = code, message = message)),
    )
}

fun AccountRole.toDbValue(): String = when (this) {
    AccountRole.MEMBER -> "member"
    AccountRole.TECHNICAL -> "technical"
    AccountRole.BOARD -> "board"
    AccountRole.ADMIN -> "admin"
}

fun accountRoleFromDbOrNull(value: String): AccountRole? = when (value) {
    "member" -> AccountRole.MEMBER
    "technical" -> AccountRole.TECHNICAL
    "board" -> AccountRole.BOARD
    "admin" -> AccountRole.ADMIN
    else -> null
}
