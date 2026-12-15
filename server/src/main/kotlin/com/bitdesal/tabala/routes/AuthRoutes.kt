package com.bitdesal.tabala.routes

import com.bitdesal.tabala.api.AuthClientType
import com.bitdesal.tabala.api.AuthConfigResponse
import com.bitdesal.tabala.api.AuthTokenResponse
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.GoogleAuthRequest
import com.bitdesal.tabala.api.RefreshRequest
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.auth.AUTH_JWT_PROVIDER
import com.bitdesal.tabala.auth.AccountLinkingService
import com.bitdesal.tabala.auth.GoogleIdTokenService
import com.bitdesal.tabala.auth.JwtService
import com.bitdesal.tabala.auth.REFRESH_TOKEN_TTL_SECONDS
import com.bitdesal.tabala.auth.SessionService
import com.bitdesal.tabala.auth.extractBearerToken
import com.bitdesal.tabala.auth.requireAuthPrincipal
import com.bitdesal.tabala.config.EnvConfig
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.http.RateLimitScope
import com.bitdesal.tabala.http.RequestUserIdKey
import com.bitdesal.tabala.http.TokenBucketStore
import com.bitdesal.tabala.http.withRateLimit
import com.bitdesal.tabala.model.UserSelf
import io.ktor.http.Cookie
import io.ktor.http.CookieEncoding
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receive
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.util.date.GMTDate

const val REFRESH_COOKIE_NAME = "mux_refresh"
const val REFRESH_COOKIE_PATH = "/api/v1/auth"

fun interface UserSelfLoader {
    suspend fun loadUserSelf(userId: String): UserSelf
}

fun Route.registerAuthRoutes(
    config: EnvConfig,
    googleIdTokenService: GoogleIdTokenService,
    accountLinkingService: AccountLinkingService,
    sessionService: SessionService,
    jwtService: JwtService,
    userSelfLoader: UserSelfLoader,
    rateLimitStore: TokenBucketStore = TokenBucketStore(),
) {
    val allowedOrigins = config.corsOrigins.map(::normalizeOrigin).toSet()
    val secureCookies = config.publicBaseUrl.startsWith("https://", ignoreCase = true)
    val rateLimitingEnabled = config.rateLimitingEnabled

    route("/auth") {
        withRateLimit(RateLimitScope.PUBLIC, rateLimitStore, rateLimitingEnabled) {
            get("/config") {
                call.respond(
                    HttpStatusCode.OK,
                    AuthConfigResponse(googleClientId = config.googleClientIds.first()),
                )
            }
        }

        withRateLimit(RateLimitScope.AUTH_GOOGLE, rateLimitStore, rateLimitingEnabled) {
            post("/google") {
                call.enforceAllowedOrigin(allowedOrigins)

                val request = call.receive<GoogleAuthRequest>()
                val identity = googleIdTokenService.verify(request.idToken, request.nonce)
                val account = accountLinkingService.linkOrResolve(identity)

                val userAgent = request.deviceName?.trim()?.takeIf { it.isNotEmpty() }
                    ?: call.request.headers[HttpHeaders.UserAgent]
                val createdSession = sessionService.createSession(
                    userId = account.userId,
                    clientType = request.client,
                    userAgent = userAgent,
                )
                val issued = jwtService.issue(account.userId, account.role, createdSession.sessionId)
                call.attributes.put(RequestUserIdKey, account.userId)
                val user = userSelfLoader.loadUserSelf(account.userId)

                val responseRefreshToken = when (request.client) {
                    AuthClientType.WEB -> {
                        call.setRefreshCookie(
                            token = createdSession.refreshToken,
                            secure = secureCookies,
                            cookieDomain = config.cookieDomain,
                        )
                        null
                    }
                    AuthClientType.NATIVE -> createdSession.refreshToken
                }

                call.respond(
                    HttpStatusCode.OK,
                    AuthTokenResponse(
                        accessToken = issued.token,
                        expiresIn = issued.expiresInSeconds,
                        user = user,
                        refreshToken = responseRefreshToken,
                    ),
                )
            }
        }

        withRateLimit(RateLimitScope.AUTH_REFRESH, rateLimitStore, rateLimitingEnabled) {
            post("/refresh") {
                call.enforceAllowedOrigin(allowedOrigins)

                val cookieToken = call.request.cookies[REFRESH_COOKIE_NAME]?.takeIf { it.isNotBlank() }
                val isWebCookieMode = cookieToken != null
                val rawRefreshToken = cookieToken
                    ?: call.readOptionalRefreshRequest()?.refreshToken?.takeIf { it.isNotBlank() }
                    ?: throw AppException(
                        httpStatus = HttpStatusCode.Unauthorized,
                        errorCode = ErrorCodes.UNAUTHENTICATED,
                        message = "Falta el token de renovació.",
                    )

                val rotated = try {
                    sessionService.rotateRefreshToken(rawRefreshToken)
                } catch (ex: AppException) {
                    if (isWebCookieMode) {
                        call.clearRefreshCookie(secure = secureCookies, cookieDomain = config.cookieDomain)
                    }
                    throw ex
                }

                val issued = jwtService.issue(rotated.userId, rotated.role, rotated.sessionId)
                call.attributes.put(RequestUserIdKey, rotated.userId)
                val user = userSelfLoader.loadUserSelf(rotated.userId)

                val responseRefreshToken = if (isWebCookieMode) {
                    call.setRefreshCookie(
                        token = rotated.refreshToken,
                        secure = secureCookies,
                        cookieDomain = config.cookieDomain,
                    )
                    null
                } else {
                    rotated.refreshToken
                }

                call.respond(
                    HttpStatusCode.OK,
                    AuthTokenResponse(
                        accessToken = issued.token,
                        expiresIn = issued.expiresInSeconds,
                        user = user,
                        refreshToken = responseRefreshToken,
                    ),
                )
            }
        }

        withRateLimit(RateLimitScope.PUBLIC, rateLimitStore, rateLimitingEnabled) {
            post("/logout") {
                call.enforceAllowedOrigin(allowedOrigins)

                val verifiedBearer = call.extractBearerToken()?.let { jwtService.verify(it) }
                if (verifiedBearer != null) {
                    call.attributes.put(RequestUserIdKey, verifiedBearer.userId)
                    sessionService.revokeSession(verifiedBearer.sessionId)
                } else {
                    val cookieToken = call.request.cookies[REFRESH_COOKIE_NAME]?.takeIf { it.isNotBlank() }
                    val rawRefresh = cookieToken
                        ?: call.readOptionalRefreshRequest()?.refreshToken?.takeIf { it.isNotBlank() }
                    if (rawRefresh != null) {
                        sessionService.revokeSessionByRefreshToken(rawRefresh)
                    }
                }

                call.clearRefreshCookie(secure = secureCookies, cookieDomain = config.cookieDomain)
                call.respond(HttpStatusCode.NoContent)
            }
        }

        authenticate(AUTH_JWT_PROVIDER) {
            post("/logout-all") {
                call.enforceAllowedOrigin(allowedOrigins)

                val principal = call.requireAuthPrincipal()
                sessionService.revokeAllSessionsForUser(principal.userId)
                call.clearRefreshCookie(secure = secureCookies, cookieDomain = config.cookieDomain)
                call.respond(HttpStatusCode.NoContent)
            }
        }
    }
}

private fun ApplicationCall.enforceAllowedOrigin(allowedOrigins: Set<String>) {
    val origin = request.headers[HttpHeaders.Origin]?.takeIf { it.isNotBlank() } ?: return
    if (normalizeOrigin(origin) !in allowedOrigins) {
        throw AppException(
            httpStatus = HttpStatusCode.Forbidden,
            errorCode = ErrorCodes.FORBIDDEN,
            message = "Origen no permés.",
        )
    }
}

private suspend fun ApplicationCall.readOptionalRefreshRequest(): RefreshRequest? {
    val raw = receiveText().trim()
    if (raw.isEmpty()) return null
    return try {
        TabalaJson.decodeFromString(RefreshRequest.serializer(), raw)
    } catch (_: Exception) {
        throw AppException(
            httpStatus = HttpStatusCode.BadRequest,
            errorCode = ErrorCodes.INVALID_JSON,
            message = "El JSON de la petició no és vàlid.",
        )
    }
}

private fun ApplicationCall.setRefreshCookie(
    token: String,
    secure: Boolean,
    cookieDomain: String?,
) {
    response.cookies.append(
        Cookie(
            name = REFRESH_COOKIE_NAME,
            value = token,
            encoding = CookieEncoding.RAW,
            maxAge = REFRESH_TOKEN_TTL_SECONDS.toInt(),
            domain = cookieDomain?.takeIf { it.isNotBlank() },
            path = REFRESH_COOKIE_PATH,
            secure = secure,
            httpOnly = true,
            extensions = mapOf("SameSite" to "Strict"),
        ),
    )
}

private fun ApplicationCall.clearRefreshCookie(
    secure: Boolean,
    cookieDomain: String?,
) {
    response.cookies.append(
        Cookie(
            name = REFRESH_COOKIE_NAME,
            value = "",
            encoding = CookieEncoding.RAW,
            maxAge = 0,
            expires = GMTDate.START,
            domain = cookieDomain?.takeIf { it.isNotBlank() },
            path = REFRESH_COOKIE_PATH,
            secure = secure,
            httpOnly = true,
            extensions = mapOf("SameSite" to "Strict"),
        ),
    )
}

private fun normalizeOrigin(origin: String): String = origin.trim().trimEnd('/').lowercase()
