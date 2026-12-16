package com.bitdesal.tabala.session

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bitdesal.tabala.api.AuthClientType
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.GoogleAuthRequest
import com.bitdesal.tabala.api.MeResponse
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.api.client.ApiClientException
import com.bitdesal.tabala.i18n.LanguageManager
import com.bitdesal.tabala.model.enums.PreferredLocale
import com.bitdesal.tabala.platform.GoogleCredentialPayload
import com.bitdesal.tabala.platform.GoogleSignInBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

sealed interface AuthError {
    data class NotInvited(val email: String?) : AuthError
    data object AccountDisabled : AuthError
    data object InvalidGoogleToken : AuthError
    data object ConfigLoadFailed : AuthError
    data object NetworkError : AuthError
    data class ApiError(val code: String) : AuthError
}

sealed interface AuthUiState {
    data object Checking : AuthUiState
    data class LoggedOut(
        val googleClientId: String? = null,
        val isSubmitting: Boolean = false,
        val error: AuthError? = null,
        val gisRenderNonce: Int = 0,
    ) : AuthUiState

    data class ConsentRequired(val me: MeResponse) : AuthUiState
    data class Authenticated(val me: MeResponse) : AuthUiState
}

class AuthViewModel(
    private val sessionManager: SessionManager,
    private val googleSignInBridge: GoogleSignInBridge,
    val languages: LanguageManager = LanguageManager(sessionManager.api),
) : ViewModel() {

    private val _uiState = MutableStateFlow<AuthUiState>(AuthUiState.Checking)
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private val _logoutEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val logoutEvents: SharedFlow<Unit> = _logoutEvents.asSharedFlow()

    private var cachedGoogleClientId: String? = null
    private var renderCounter: Int = 0

    init {
        observeSessionEvents()
        checkSession()
    }

    fun checkSession() {
        viewModelScope.launch {
            _uiState.value = AuthUiState.Checking
            val refreshed = sessionManager.refreshSession()
            if (refreshed != null) {
                loadMeOrLogout()
            } else {
                transitionToLoggedOut(error = null)
            }
        }
    }

    fun onGoogleCredential(payload: GoogleCredentialPayload) {
        viewModelScope.launch {
            googleSignInBridge.setOverlayVisible(false)
            _uiState.update { current ->
                val loggedOut = current as? AuthUiState.LoggedOut
                    ?: AuthUiState.LoggedOut(googleClientId = cachedGoogleClientId, gisRenderNonce = renderCounter)
                loggedOut.copy(isSubmitting = true, error = null)
            }

            try {
                val tokens = sessionManager.api.authGoogle(
                    GoogleAuthRequest(
                        idToken = payload.idToken,
                        client = AuthClientType.WEB,
                        nonce = payload.nonce,
                    ),
                )
                sessionManager.setAccessToken(tokens.accessToken, tokens.expiresIn)
                val me = sessionManager.api.getMe()
                startSession(me, interactive = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (apiEx: ApiClientException) {
                val mappedError = mapLoginApiError(apiEx, payload.idToken)
                transitionToLoggedOut(error = mappedError)
            } catch (_: Exception) {
                transitionToLoggedOut(error = AuthError.NetworkError)
            }
        }
    }

    fun onGisError(@Suppress("UNUSED_PARAMETER") reason: String) {
        _uiState.update { current ->
            val loggedOut = current as? AuthUiState.LoggedOut
                ?: AuthUiState.LoggedOut(googleClientId = cachedGoogleClientId, gisRenderNonce = renderCounter)
            loggedOut.copy(isSubmitting = false, error = AuthError.ConfigLoadFailed)
        }
    }

    /**
     * Hook invoked by `platform-me-rgpd` after initial consent setup or profile edits
     * so `ConsentRequired` transitions directly to `Authenticated` (and vice versa).
     */
    fun onMeUpdated(me: MeResponse) {
        val current = currentMe() ?: return
        if (current.user.id != me.user.id || current.user.version > me.user.version) return
        applyMeResponse(me)
    }

    private fun currentMe(): MeResponse? = when (val state = _uiState.value) {
        is AuthUiState.Authenticated -> state.me
        is AuthUiState.ConsentRequired -> state.me
        else -> null
    }

    fun selectLanguage(locale: PreferredLocale) {
        val signedIn = currentMe() != null
        languages.select(locale, signedIn)
        if (signedIn) syncLanguage()
    }

    fun syncLanguage() = languages.sync(viewModelScope, ::currentMe, ::onMeUpdated)

    private fun startSession(me: MeResponse, interactive: Boolean) {
        val needsSync = languages.startSession(me, interactive)
        applyMeResponse(me)
        if (needsSync) syncLanguage()
    }

    fun tryAnotherAccount() {
        googleSignInBridge.disableAutoSelect()
        viewModelScope.launch {
            val clientId = ensureGoogleClientId()
            renderCounter += 1
            _uiState.value = AuthUiState.LoggedOut(
                googleClientId = clientId,
                isSubmitting = false,
                error = if (clientId == null) AuthError.ConfigLoadFailed else null,
                gisRenderNonce = renderCounter,
            )
        }
    }

    fun retryLoginConfig() {
        viewModelScope.launch {
            cachedGoogleClientId = null
            val clientId = ensureGoogleClientId()
            renderCounter += 1
            _uiState.value = AuthUiState.LoggedOut(
                googleClientId = clientId,
                isSubmitting = false,
                error = if (clientId == null) AuthError.ConfigLoadFailed else null,
                gisRenderNonce = renderCounter,
            )
        }
    }

    fun logout() {
        languages.endSession()
        viewModelScope.launch {
            try {
                sessionManager.api.authLogout()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Local logout still completes even when offline or token already expired.
            }
            completeLocalLogout()
        }
    }

    /** Called when another flow (e.g. SessionsScreen logout-all) already revoked the session server-side. */
    fun onSessionRevokedLocally() {
        viewModelScope.launch {
            completeLocalLogout()
        }
    }

    private fun observeSessionEvents() {
        viewModelScope.launch {
            sessionManager.events.collect { event ->
                when (event) {
                    SessionEvent.SessionExpired -> completeLocalLogout()
                    SessionEvent.ConsentRequired -> {
                        val current = _uiState.value
                        if (current is AuthUiState.Authenticated) {
                            _uiState.value = AuthUiState.ConsentRequired(current.me)
                        }
                    }
                    is SessionEvent.MeUpdated -> onMeUpdated(event.me)
                }
            }
        }
    }

    private suspend fun loadMeOrLogout() {
        try {
            val me = sessionManager.api.getMe()
            startSession(me, interactive = false)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            sessionManager.clearSession()
            transitionToLoggedOut(error = null)
        }
    }

    private fun applyMeResponse(me: MeResponse) {
        googleSignInBridge.setOverlayVisible(false)
        _uiState.value = if (me.user.consent.dataProcessing) {
            AuthUiState.Authenticated(me)
        } else {
            AuthUiState.ConsentRequired(me)
        }
    }

    private suspend fun completeLocalLogout() {
        languages.endSession()
        sessionManager.clearSession()
        googleSignInBridge.disableAutoSelect()
        googleSignInBridge.setOverlayVisible(false)
        _logoutEvents.tryEmit(Unit)
        transitionToLoggedOut(error = null)
    }

    private suspend fun transitionToLoggedOut(error: AuthError?) {
        val clientId = ensureGoogleClientId()
        renderCounter += 1
        _uiState.value = AuthUiState.LoggedOut(
            googleClientId = clientId,
            isSubmitting = false,
            error = error ?: if (clientId == null) AuthError.ConfigLoadFailed else null,
            gisRenderNonce = renderCounter,
        )
    }

    private suspend fun ensureGoogleClientId(): String? {
        val existing = cachedGoogleClientId
        if (!existing.isNullOrBlank()) {
            return existing
        }
        return try {
            val config = sessionManager.api.authConfig()
            val resolved = config.googleClientId.trim().takeIf { it.isNotEmpty() }
            cachedGoogleClientId = resolved
            resolved
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    private fun mapLoginApiError(ex: ApiClientException, idToken: String): AuthError {
        return when (ex.errorResponse.code) {
            ErrorCodes.NOT_INVITED -> AuthError.NotInvited(extractEmailFromJwt(idToken))
            ErrorCodes.ACCOUNT_DISABLED -> AuthError.AccountDisabled
            ErrorCodes.INVALID_GOOGLE_TOKEN -> AuthError.InvalidGoogleToken
            else -> AuthError.ApiError(ex.errorResponse.code)
        }
    }

    companion object {
        @OptIn(ExperimentalEncodingApi::class)
        internal fun extractEmailFromJwt(idToken: String): String? {
            val parts = idToken.split('.')
            if (parts.size < 2) return null
            val payloadSegment = parts[1]
            return try {
                val decodedBytes = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL)
                    .decode(payloadSegment)
                val json = TabalaJson.parseToJsonElement(decodedBytes.decodeToString()).jsonObject
                json["email"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            } catch (_: Exception) {
                null
            }
        }
    }
}
