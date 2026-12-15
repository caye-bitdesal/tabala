package com.bitdesal.tabala.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bitdesal.tabala.api.SessionSummary
import com.bitdesal.tabala.api.client.ApiClientException
import com.bitdesal.tabala.api.client.MuixerangaApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface SessionsError {
    data object LoadFailed : SessionsError
    data object RevokeFailed : SessionsError
    data object LogoutAllFailed : SessionsError
    data class ApiMessage(val message: String) : SessionsError
}

sealed interface SessionsActionEvent {
    data object CurrentSessionRevoked : SessionsActionEvent
    data object AllSessionsRevoked : SessionsActionEvent
}

data class SessionsUiState(
    val isLoading: Boolean = true,
    val sessions: List<SessionSummary> = emptyList(),
    val revokingSessionIds: Set<String> = emptySet(),
    val isLoggingOutAll: Boolean = false,
    val error: SessionsError? = null,
)

class SessionsViewModel(
    private val api: MuixerangaApi,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SessionsUiState())
    val uiState: StateFlow<SessionsUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<SessionsActionEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<SessionsActionEvent> = _events.asSharedFlow()

    init {
        loadSessions()
    }

    fun loadSessions() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                val sorted = api.getMeSessions().sortedWith(
                    compareByDescending<SessionSummary> { it.current }
                        .thenByDescending { it.lastUsedAt },
                )
                _uiState.update { it.copy(isLoading = false, sessions = sorted, error = null) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (apiEx: ApiClientException) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = SessionsError.ApiMessage(apiEx.errorResponse.message),
                    )
                }
            } catch (_: Exception) {
                _uiState.update { it.copy(isLoading = false, error = SessionsError.LoadFailed) }
            }
        }
    }

    fun revokeSession(session: SessionSummary) {
        if (session.id in _uiState.value.revokingSessionIds) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    revokingSessionIds = it.revokingSessionIds + session.id,
                    error = null,
                )
            }
            try {
                api.deleteMeSession(session.id)
                if (session.current) {
                    _events.tryEmit(SessionsActionEvent.CurrentSessionRevoked)
                } else {
                    _uiState.update { state ->
                        state.copy(
                            sessions = state.sessions.filterNot { it.id == session.id },
                            revokingSessionIds = state.revokingSessionIds - session.id,
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (apiEx: ApiClientException) {
                _uiState.update { state ->
                    state.copy(
                        revokingSessionIds = state.revokingSessionIds - session.id,
                        error = SessionsError.ApiMessage(apiEx.errorResponse.message),
                    )
                }
            } catch (_: Exception) {
                _uiState.update { state ->
                    state.copy(
                        revokingSessionIds = state.revokingSessionIds - session.id,
                        error = SessionsError.RevokeFailed,
                    )
                }
            }
        }
    }

    fun logoutAllSessions() {
        if (_uiState.value.isLoggingOutAll) return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoggingOutAll = true, error = null) }
            try {
                api.authLogoutAll()
                _events.tryEmit(SessionsActionEvent.AllSessionsRevoked)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (apiEx: ApiClientException) {
                _uiState.update {
                    it.copy(
                        isLoggingOutAll = false,
                        error = SessionsError.ApiMessage(apiEx.errorResponse.message),
                    )
                }
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isLoggingOutAll = false,
                        error = SessionsError.LogoutAllFailed,
                    )
                }
            }
        }
    }
}
