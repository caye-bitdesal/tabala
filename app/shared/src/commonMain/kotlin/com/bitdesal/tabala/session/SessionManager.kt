package com.bitdesal.tabala.session

import com.bitdesal.tabala.api.ApiErrorDetail
import com.bitdesal.tabala.api.ApiErrorResponse
import com.bitdesal.tabala.api.AuthTokenResponse
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.MeResponse
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.api.client.ApiClientException
import com.bitdesal.tabala.api.client.MuixerangaApi
import com.bitdesal.tabala.api.client.createTabalaHttpClient
import com.bitdesal.tabala.di.ApiConfig
import com.bitdesal.tabala.platform.includeBrowserCredentials
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.call.save
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.plugin
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.encodedPath
import io.ktor.http.isSuccess
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

const val PROACTIVE_REFRESH_MARGIN_SECONDS = 60L
private const val AUTH_PATH_PREFIX = "/api/v1/auth/"
private const val AUTH_REFRESH_PATH = "/api/v1/auth/refresh"
private const val BEARER_PREFIX = "Bearer "

private val NO_401_RETRY_PATHS = setOf(
    "/api/v1/auth/config",
    "/api/v1/auth/google",
    "/api/v1/auth/refresh",
    "/api/v1/auth/logout",
)

data class AccessTokenState(
    val token: String,
    val expiresAt: Instant,
)

sealed interface SessionEvent {
    data object SessionExpired : SessionEvent
    data object ConsentRequired : SessionEvent
    data class MeUpdated(val me: MeResponse) : SessionEvent
}

/**
 * Manages the in-memory (RAM-only) access token, single-flight refresh via [Mutex],
 * `credentials: include` cookie forwarding on `/api/v1/auth/` routes, single-retry on HTTP 401,
 * `consent_required` event emission, and authorized binary downloads.
 *
 * Tokens are never persisted to browser storage.
 */
class SessionManager(
    private val apiConfig: ApiConfig,
    engine: HttpClientEngine,
    private val clock: Clock = Clock.System,
) {
    private val refreshMutex = Mutex()
    private val _accessToken = MutableStateFlow<AccessTokenState?>(null)
    val accessToken: StateFlow<AccessTokenState?> = _accessToken.asStateFlow()

    private val _events = MutableSharedFlow<SessionEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<SessionEvent> = _events.asSharedFlow()

    private var lastRefreshResponse: AuthTokenResponse? = null
    private var lastKnownMe: MeResponse? = null

    private val rawHttpClient: HttpClient = createTabalaHttpClient(engine)

    val httpClient: HttpClient = createTabalaHttpClient(engine).also { client ->
        installAuthInterceptor(client)
    }

    val api: MuixerangaApi = MuixerangaApi(
        baseUrl = apiConfig.serverOrigin,
        httpClient = httpClient,
        accessTokenProvider = ::getValidAccessToken,
    )

    fun setAccessToken(token: String, expiresInSeconds: Long) {
        val safeTtl = expiresInSeconds.coerceAtLeast(0L)
        _accessToken.value = AccessTokenState(
            token = token,
            expiresAt = clock.now() + safeTtl.seconds,
        )
    }

    fun clearSession() {
        _accessToken.value = null
        lastRefreshResponse = null
        lastKnownMe = null
    }

    fun lastKnownPermissions(): List<String> = lastKnownMe?.permissions.orEmpty()

    fun notifyMeUpdated(me: MeResponse) {
        lastKnownMe = me
        _events.tryEmit(SessionEvent.MeUpdated(me))
    }

    suspend fun getValidAccessToken(): String? {
        val current = _accessToken.value ?: return null
        if (!isExpiringSoon(current)) {
            return current.token
        }
        val refreshed = refreshSession(failedToken = current.token)
        return refreshed?.accessToken
    }

    /**
     * Single-flight refresh using the HttpOnly `mux_refresh` cookie (`credentials: include`).
     *
     * When [failedToken] is provided (401 or proactive refresh), concurrent callers that
     * acquire [refreshMutex] after a winning refresh reuse the newly rotated token without
     * issuing a duplicate `/api/v1/auth/refresh` request (which would trigger reuse detection).
     */
    suspend fun refreshSession(failedToken: String? = null): AuthTokenResponse? {
        return refreshMutex.withLock {
            val current = _accessToken.value
            if (failedToken != null) {
                if (current == null) {
                    return@withLock null
                }
                if (current.token != failedToken && !isExpiringSoon(current)) {
                    return@withLock lastRefreshResponse
                }
            } else if (current != null && !isExpiringSoon(current) && lastRefreshResponse != null) {
                return@withLock lastRefreshResponse
            }

            performRefreshLocked(emitExpiredEvent = failedToken != null)
        }
    }

    /**
     * Fetches protected binary assets (images, avatars, documents) with `Authorization: Bearer`
     * and automatic 401 refresh retry.
     */
    suspend fun fetchAuthorizedBytes(url: String): ByteArray {
        val resolvedUrl = resolveAssetUrl(url)
        val token = getValidAccessToken()
        val response = httpClient.get(resolvedUrl) {
            if (!token.isNullOrBlank()) {
                header(HttpHeaders.Authorization, "$BEARER_PREFIX$token")
            }
        }
        if (!response.status.isSuccess()) {
            val rawBody = response.bodyAsText()
            val errorResponse = parseErrorResponse(rawBody, response.status)
            throw ApiClientException(response.status, errorResponse)
        }
        return response.readRawBytes()
    }

    private suspend fun performRefreshLocked(emitExpiredEvent: Boolean): AuthTokenResponse? {
        val refreshUrl = "${apiConfig.serverOrigin}$AUTH_REFRESH_PATH"
        return try {
            val response = rawHttpClient.post(refreshUrl) {
                includeBrowserCredentials()
            }
            if (!response.status.isSuccess()) {
                clearSession()
                if (emitExpiredEvent) {
                    _events.tryEmit(SessionEvent.SessionExpired)
                }
                null
            } else {
                val payload = response.body<AuthTokenResponse>()
                setAccessToken(payload.accessToken, payload.expiresIn)
                lastRefreshResponse = payload
                payload
            }
        } catch (_: Exception) {
            clearSession()
            if (emitExpiredEvent) {
                _events.tryEmit(SessionEvent.SessionExpired)
            }
            null
        }
    }

    private fun installAuthInterceptor(client: HttpClient) {
        client.plugin(HttpSend).intercept { request ->
            val path = request.url.encodedPath
            if (path.startsWith(AUTH_PATH_PREFIX)) {
                request.includeBrowserCredentials()
            }

            var call = execute(request)

            if (call.response.status == HttpStatusCode.Unauthorized && path !in NO_401_RETRY_PATHS) {
                val sentToken = request.headers[HttpHeaders.Authorization]
                    ?.removePrefix(BEARER_PREFIX)
                    ?.takeIf { it.isNotBlank() }

                val refreshed = refreshSession(failedToken = sentToken)
                if (refreshed != null) {
                    request.headers.remove(HttpHeaders.Authorization)
                    request.headers.append(HttpHeaders.Authorization, "$BEARER_PREFIX${refreshed.accessToken}")
                    call = execute(request)
                    if (call.response.status == HttpStatusCode.Unauthorized) {
                        clearSession()
                        _events.tryEmit(SessionEvent.SessionExpired)
                    }
                }
            }

            if (call.response.status == HttpStatusCode.Forbidden) {
                call = call.save()
                val rawBody = call.response.bodyAsText()
                val error = parseErrorResponse(rawBody, call.response.status)
                if (error.code == ErrorCodes.CONSENT_REQUIRED) {
                    _events.tryEmit(SessionEvent.ConsentRequired)
                }
            }

            call
        }
    }

    private fun isExpiringSoon(state: AccessTokenState): Boolean {
        return clock.now() + PROACTIVE_REFRESH_MARGIN_SECONDS.seconds >= state.expiresAt
    }

    private fun resolveAssetUrl(url: String): String {
        val trimmed = url.trim()
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "${apiConfig.serverOrigin}/${trimmed.trimStart('/')}"
        }
    }

    private fun parseErrorResponse(rawBody: String, status: HttpStatusCode): ApiErrorResponse {
        if (rawBody.isNotBlank()) {
            try {
                return TabalaJson.decodeFromString<ApiErrorResponse>(rawBody)
            } catch (_: Exception) {
                // Non-JSON bodies (e.g. HTML gateway errors) fall back to synthetic error response.
            }
        }
        return ApiErrorResponse(
            error = ApiErrorDetail(
                code = ErrorCodes.INTERNAL_ERROR,
                message = rawBody.ifBlank { status.description },
            ),
        )
    }
}
