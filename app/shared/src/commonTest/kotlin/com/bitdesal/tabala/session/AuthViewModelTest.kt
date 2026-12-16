package com.bitdesal.tabala.session

import com.bitdesal.tabala.api.ApiErrorDetail
import com.bitdesal.tabala.api.ApiErrorResponse
import com.bitdesal.tabala.api.AuthConfigResponse
import com.bitdesal.tabala.api.AuthTokenResponse
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.MeResponse
import com.bitdesal.tabala.api.Permission
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.di.ApiConfig
import com.bitdesal.tabala.model.UserConsent
import com.bitdesal.tabala.model.UserSelf
import com.bitdesal.tabala.model.enums.MemberStatus
import com.bitdesal.tabala.model.enums.PreferredLocale
import com.bitdesal.tabala.platform.GoogleCredentialPayload
import com.bitdesal.tabala.platform.GoogleSignInBridge
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.client.request.get
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val jsonHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
    private val now = Instant.parse("2026-08-15T18:00:00Z")

    private class FakeGoogleSignInBridge : GoogleSignInBridge {
        var disableAutoSelectCalls = 0
        var lastOverlayVisible: Boolean? = null

        override fun renderButton(
            clientId: String,
            locale: String,
            onCredential: (GoogleCredentialPayload) -> Unit,
            onError: (String) -> Unit,
        ) = Unit

        override fun setOverlayVisible(visible: Boolean, pushBelowErrorBanner: Boolean) {
            lastOverlayVisible = visible
        }

        override fun disableAutoSelect() {
            disableAutoSelectCalls += 1
        }
    }

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun sampleUser(consentAccepted: Boolean = true): UserSelf = UserSelf(
        id = "u-1",
        name = "Toni",
        lastNames = "Pastor",
        status = MemberStatus.ACTIVE,
        preferredLocale = PreferredLocale.CA,
        consent = UserConsent(dataProcessing = consentAccepted),
        version = 1,
        createdAt = now,
        updatedAt = now,
    )

    @OptIn(ExperimentalEncodingApi::class)
    private fun fakeIdTokenWithEmail(email: String): String {
        val header = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
            .encode("""{"alg":"RS256"}""".encodeToByteArray())
        val payload = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
            .encode("""{"sub":"sub-1","email":"$email"}""".encodeToByteArray())
        return "$header.$payload.sig"
    }

    private fun testMockEngine(
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): MockEngine = MockEngine(
        MockEngineConfig().apply {
            dispatcher = testDispatcher
            addHandler(handler)
        },
    )

    @Test
    fun `maps not_invited error and extracts Google email from ID token`() = runTest(testDispatcher) {
        val engine = testMockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/auth/refresh" -> respond("", HttpStatusCode.Unauthorized)
                "/api/v1/auth/config" -> respond(
                    TabalaJson.encodeToString(AuthConfigResponse("google-client-1")),
                    HttpStatusCode.OK,
                    jsonHeaders,
                )
                "/api/v1/auth/google" -> respond(
                    TabalaJson.encodeToString(
                        ApiErrorResponse(ApiErrorDetail(ErrorCodes.NOT_INVITED, "Not invited")),
                    ),
                    HttpStatusCode.Forbidden,
                    jsonHeaders,
                )
                else -> error("Unexpected path: ${request.url.encodedPath}")
            }
        }

        val bridge = FakeGoogleSignInBridge()
        val viewModel = AuthViewModel(
            sessionManager = SessionManager(ApiConfig("http://localhost:8080/api/v1"), engine),
            googleSignInBridge = bridge,
        )
        advanceUntilIdle()

        viewModel.onGoogleCredential(
            GoogleCredentialPayload(
                idToken = fakeIdTokenWithEmail("convidat@exemple.com"),
                nonce = "nonce-123",
            ),
        )
        advanceUntilIdle()

        val state = assertIs<AuthUiState.LoggedOut>(viewModel.uiState.value)
        assertEquals(AuthError.NotInvited("convidat@exemple.com"), state.error)

        viewModel.tryAnotherAccount()
        advanceUntilIdle()

        assertEquals(1, bridge.disableAutoSelectCalls)
        val afterRetry = assertIs<AuthUiState.LoggedOut>(viewModel.uiState.value)
        assertNull(afterRetry.error)
    }

    @Test
    fun `maps account_disabled and network failures cleanly`() = runTest(testDispatcher) {
        var nextAction = "disabled"
        val engine = testMockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/auth/refresh" -> respond("", HttpStatusCode.Unauthorized)
                "/api/v1/auth/config" -> respond(
                    TabalaJson.encodeToString(AuthConfigResponse("google-client-1")),
                    HttpStatusCode.OK,
                    jsonHeaders,
                )
                "/api/v1/auth/google" -> {
                    if (nextAction == "disabled") {
                        respond(
                            TabalaJson.encodeToString(
                                ApiErrorResponse(ApiErrorDetail(ErrorCodes.ACCOUNT_DISABLED, "Disabled")),
                            ),
                            HttpStatusCode.Forbidden,
                            jsonHeaders,
                        )
                    } else {
                        throw IllegalStateException("Connection refused")
                    }
                }
                else -> error("Unexpected path: ${request.url.encodedPath}")
            }
        }

        val viewModel = AuthViewModel(
            sessionManager = SessionManager(ApiConfig("http://localhost:8080/api/v1"), engine),
            googleSignInBridge = FakeGoogleSignInBridge(),
        )
        advanceUntilIdle()

        viewModel.onGoogleCredential(GoogleCredentialPayload("tok", "nonce-1"))
        advanceUntilIdle()
        assertEquals(AuthError.AccountDisabled, assertIs<AuthUiState.LoggedOut>(viewModel.uiState.value).error)

        nextAction = "network"
        viewModel.onGoogleCredential(GoogleCredentialPayload("tok", "nonce-2"))
        advanceUntilIdle()
        assertEquals(AuthError.NetworkError, assertIs<AuthUiState.LoggedOut>(viewModel.uiState.value).error)
    }

    @Test
    fun `onMeUpdated transitions ConsentRequired to Authenticated and logout disables auto-select`() = runTest(testDispatcher) {
        val unconsentedUser = sampleUser(consentAccepted = false)
        val engine = testMockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/auth/refresh" -> respond(
                    TabalaJson.encodeToString(AuthTokenResponse("access-1", 900L, unconsentedUser)),
                    HttpStatusCode.OK,
                    jsonHeaders,
                )
                "/api/v1/me" -> respond(
                    TabalaJson.encodeToString(MeResponse(unconsentedUser, listOf(Permission.EVENTS_READ))),
                    HttpStatusCode.OK,
                    jsonHeaders,
                )
                "/api/v1/auth/logout" -> respond("", HttpStatusCode.NoContent)
                "/api/v1/auth/config" -> respond(
                    TabalaJson.encodeToString(AuthConfigResponse("google-client-1")),
                    HttpStatusCode.OK,
                    jsonHeaders,
                )
                else -> error("Unexpected path: ${request.url.encodedPath}")
            }
        }

        val bridge = FakeGoogleSignInBridge()
        val manager = SessionManager(ApiConfig("http://localhost:8080/api/v1"), engine)
        val viewModel = AuthViewModel(sessionManager = manager, googleSignInBridge = bridge)
        advanceUntilIdle()

        assertIs<AuthUiState.ConsentRequired>(viewModel.uiState.value)

        val consentedMe = MeResponse(sampleUser(consentAccepted = true), listOf(Permission.EVENTS_READ))
        viewModel.onMeUpdated(consentedMe)

        val authenticated = assertIs<AuthUiState.Authenticated>(viewModel.uiState.value)
        assertEquals(consentedMe, authenticated.me)

        viewModel.logout()
        advanceUntilIdle()

        assertIs<AuthUiState.LoggedOut>(viewModel.uiState.value)
        assertNull(manager.accessToken.value)
        assertEquals(1, bridge.disableAutoSelectCalls)
    }

    @Test
    fun `403 consent_required redirects to ConsentRequired and notifyMeUpdated recovers`() = runTest(testDispatcher) {
        val consentedUser = sampleUser(consentAccepted = true)
        val engine = testMockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/auth/refresh" -> respond(
                    TabalaJson.encodeToString(AuthTokenResponse("access-1", 900L, consentedUser)),
                    HttpStatusCode.OK,
                    jsonHeaders,
                )
                "/api/v1/me" -> respond(
                    TabalaJson.encodeToString(MeResponse(consentedUser, listOf(Permission.EVENTS_READ))),
                    HttpStatusCode.OK,
                    jsonHeaders,
                )
                "/api/v1/events" -> respond(
                    TabalaJson.encodeToString(
                        ApiErrorResponse(ApiErrorDetail(ErrorCodes.CONSENT_REQUIRED, "Consent required")),
                    ),
                    HttpStatusCode.Forbidden,
                    jsonHeaders,
                )
                else -> error("Unexpected path: ${request.url.encodedPath}")
            }
        }

        val manager = SessionManager(ApiConfig("http://localhost:8080/api/v1"), engine)
        val viewModel = AuthViewModel(sessionManager = manager, googleSignInBridge = FakeGoogleSignInBridge())
        advanceUntilIdle()

        assertIs<AuthUiState.Authenticated>(viewModel.uiState.value)

        // Real 403 consent_required intercepted by SessionManager's HttpClient plugin
        manager.httpClient.get("http://localhost:8080/api/v1/events")
        advanceUntilIdle()
        assertIs<AuthUiState.ConsentRequired>(viewModel.uiState.value)

        // Completing consent via ProfileViewModel notifies SessionManager
        val refreshedMe = MeResponse(sampleUser(consentAccepted = true), listOf(Permission.EVENTS_READ))
        manager.notifyMeUpdated(refreshedMe)
        advanceUntilIdle()
        assertEquals(refreshedMe, assertIs<AuthUiState.Authenticated>(viewModel.uiState.value).me)
    }
}
