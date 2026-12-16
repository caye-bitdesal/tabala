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
import com.bitdesal.tabala.i18n.LanguageManager
import com.bitdesal.tabala.i18n.LanguagePlatform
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
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.client.request.get
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.jsonObject
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val jsonHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
    private val now = Instant.parse("2026-08-15T18:00:00Z")

    private class Storage(var cached: String?) : LanguagePlatform {
        override fun readCode(): String? = cached
        override fun saveCode(code: String) {
            cached = code
        }
    }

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
    fun `explicit login choice beats account once, but cached code never overrides next account`() =
        runTest(testDispatcher) {
            val storage = Storage("es")
            var user = sampleUser(consentAccepted = false).copy(preferredLocale = PreferredLocale.EN)
            val writes = mutableListOf<String>()
            val engine = testMockEngine { request ->
                val json = when (request.url.encodedPath) {
                    "/api/v1/auth/refresh" -> return@testMockEngine respond("", HttpStatusCode.Unauthorized)
                    "/api/v1/auth/config" -> TabalaJson.encodeToString(AuthConfigResponse("client"))
                    "/api/v1/auth/google" -> TabalaJson.encodeToString(AuthTokenResponse("access", 900L, user))
                    "/api/v1/auth/logout" -> return@testMockEngine respond("", HttpStatusCode.NoContent)
                    "/api/v1/me" -> if (request.method == HttpMethod.Patch) {
                        writes += request.body.toByteArray().decodeToString()
                        user = user.copy(preferredLocale = PreferredLocale.ES, version = 2)
                        TabalaJson.encodeToString(user)
                    } else {
                        TabalaJson.encodeToString(MeResponse(user, emptyList()))
                    }
                    else -> error("Unexpected request")
                }
                respond(json, HttpStatusCode.OK, jsonHeaders)
            }
            val session = SessionManager(ApiConfig(), engine)
            val languages = LanguageManager(session.api, storage)
            val vm = AuthViewModel(session, FakeGoogleSignInBridge(), languages)
            advanceUntilIdle()
            assertEquals(PreferredLocale.ES, languages.language.value)
            vm.selectLanguage(PreferredLocale.ES)
            assertTrue(writes.isEmpty())
            vm.onGoogleCredential(GoogleCredentialPayload("google", "nonce"))
            advanceUntilIdle()
            assertEquals(2, assertIs<AuthUiState.ConsentRequired>(vm.uiState.value).me.user.version)
            assertEquals(
                TabalaJson.parseToJsonElement("""{"preferredLocale":"es","version":1}"""),
                TabalaJson.parseToJsonElement(writes.single()),
            )
            vm.logout()
            advanceUntilIdle()
            assertEquals("es", storage.cached)
            user = sampleUser().copy(id = "second", preferredLocale = PreferredLocale.EN)
            vm.onGoogleCredential(GoogleCredentialPayload("google", "nonce"))
            advanceUntilIdle()
            assertEquals(PreferredLocale.EN, languages.language.value)
            assertEquals("en", storage.cached)
            assertEquals(1, writes.size)
        }

    @Test
    fun `refresh uses account preference and conflict retry syncs only the language with fresh version`() =
        runTest(testDispatcher) {
            val storage = Storage("unsupported")
            var serverUser = sampleUser().copy(preferredLocale = PreferredLocale.EN)
            val writes = mutableListOf<String>()
            val session = SessionManager(ApiConfig(), testMockEngine { request ->
                val json = when {
                    request.url.encodedPath.endsWith("/refresh") ->
                        TabalaJson.encodeToString(AuthTokenResponse("access", 900L, serverUser))
                    request.method == HttpMethod.Get ->
                        TabalaJson.encodeToString(MeResponse(serverUser, emptyList()))
                    else -> {
                        writes += request.body.toByteArray().decodeToString()
                        if (writes.size == 1) {
                            serverUser = serverUser.copy(version = 4)
                            return@testMockEngine respond(
                                TabalaJson.encodeToString(ApiErrorResponse(ApiErrorDetail(ErrorCodes.VERSION_CONFLICT, ""))),
                                HttpStatusCode.Conflict,
                                jsonHeaders,
                            )
                        }
                        serverUser = serverUser.copy(preferredLocale = PreferredLocale.ES, version = 5)
                        TabalaJson.encodeToString(serverUser)
                    }
                }
                respond(json, HttpStatusCode.OK, jsonHeaders)
            })
            val languages = LanguageManager(session.api, storage)
            assertEquals(PreferredLocale.CA, languages.language.value)
            val vm = AuthViewModel(session, FakeGoogleSignInBridge(), languages)
            advanceUntilIdle()
            assertEquals(PreferredLocale.EN, languages.language.value)
            assertTrue(writes.isEmpty())
            vm.selectLanguage(PreferredLocale.ES)
            assertEquals("es", storage.cached)
            advanceUntilIdle()
            assertTrue(languages.syncFailed.value)
            assertEquals(PreferredLocale.ES, languages.language.value)
            vm.syncLanguage()
            advanceUntilIdle()
            assertEquals(2, writes.size)
            assertEquals(
                TabalaJson.parseToJsonElement("""{"version":4,"preferredLocale":"es"}"""),
                TabalaJson.parseToJsonElement(writes.last()),
            )
            assertFalse(languages.syncFailed.value)
            assertFalse(languages.isSyncing.value)
            assertEquals(5, assertIs<AuthUiState.Authenticated>(vm.uiState.value).me.user.version)
        }

    @Test
    fun `rapid changes serialize writes even when selecting the original language again`() = runTest(testDispatcher) {
        val resume = CompletableDeferred<Unit>()
        val user = sampleUser()
        val codes = mutableListOf<String>()
        val session = SessionManager(ApiConfig(), testMockEngine { request ->
            val json = when {
                request.url.encodedPath.endsWith("/refresh") ->
                    TabalaJson.encodeToString(AuthTokenResponse("access", 900L, user))
                request.method == HttpMethod.Get -> TabalaJson.encodeToString(MeResponse(user, emptyList()))
                else -> {
                    val patch = TabalaJson.parseToJsonElement(request.body.toByteArray().decodeToString()).jsonObject
                    codes += patch.getValue("preferredLocale").toString()
                    resume.await()
                    val lang = if (codes.size == 1) PreferredLocale.ES else PreferredLocale.CA
                    TabalaJson.encodeToString(user.copy(version = 1 + codes.size, preferredLocale = lang))
                }
            }
            respond(json, HttpStatusCode.OK, jsonHeaders)
        })
        val vm = AuthViewModel(session, FakeGoogleSignInBridge())
        advanceUntilIdle()
        vm.selectLanguage(PreferredLocale.ES)
        advanceUntilIdle()
        vm.selectLanguage(PreferredLocale.EN)
        vm.selectLanguage(PreferredLocale.CA)
        resume.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("\"es\"", "\"ca\""), codes)
        assertEquals(PreferredLocale.CA, vm.languages.language.value)
        assertEquals(3, assertIs<AuthUiState.Authenticated>(vm.uiState.value).me.user.version)
    }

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
