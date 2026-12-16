package com.bitdesal.tabala.feature.profile

import com.bitdesal.tabala.api.ApiErrorDetail
import com.bitdesal.tabala.api.ApiErrorResponse
import com.bitdesal.tabala.api.AuthTokenResponse
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.MeExportResponse
import com.bitdesal.tabala.api.MeResponse
import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.api.Permission
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.api.client.ApiClientException
import com.bitdesal.tabala.di.ApiConfig
import com.bitdesal.tabala.model.UserAccount
import com.bitdesal.tabala.model.UserConsent
import com.bitdesal.tabala.model.UserPatchMe
import com.bitdesal.tabala.model.UserSelf
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.model.enums.AccountStatus
import com.bitdesal.tabala.model.enums.MemberStatus
import com.bitdesal.tabala.model.enums.PreferredLocale
import com.bitdesal.tabala.platform.GoogleCredentialPayload
import com.bitdesal.tabala.platform.GoogleSignInBridge
import com.bitdesal.tabala.session.AuthUiState
import com.bitdesal.tabala.session.AuthViewModel
import com.bitdesal.tabala.session.SessionManager
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val jsonHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
    private val now = Instant.parse("2026-08-15T18:00:00Z")

    private val baseUser = UserSelf(
        id = "u-1",
        name = "Toni",
        lastNames = "Pastor",
        nickname = "el Tabaler",
        email = "toni@example.org",
        phoneNumber = "+34600234567",
        status = MemberStatus.ACTIVE,
        preferredLocale = PreferredLocale.CA,
        consent = UserConsent(
            dataProcessing = false,
            publicProfile = false,
            imageRights = false,
            whatsapp = false,
        ),
        account = UserAccount(
            role = AccountRole.BOARD,
            loginEmail = "toni@example.org",
            status = AccountStatus.ACTIVE,
            googleLinked = true,
        ),
        version = 1,
        createdAt = now,
        updatedAt = now,
    )

    private class FakeGoogleSignInBridge : GoogleSignInBridge {
        override fun renderButton(
            clientId: String,
            locale: String,
            onCredential: (GoogleCredentialPayload) -> Unit,
            onError: (String) -> Unit,
        ) = Unit

        override fun setOverlayVisible(visible: Boolean, pushBelowErrorBanner: Boolean) = Unit
        override fun disableAutoSelect() = Unit
    }

    private class FakeProfileRepository(
        private var currentMe: MeResponse,
        private val onPatch: suspend (UserPatchMe) -> MeResponse = { currentMe },
        private val onExport: suspend () -> MeExportResponse = {
            MeExportResponse(exportedAt = Instant.parse("2026-08-15T18:00:00Z"), user = currentMe.user)
        },
    ) : ProfileRepository {
        val patches = mutableListOf<UserPatchMe>()
        var getMeCalls = 0

        override suspend fun getMe(): MeResponse {
            getMeCalls += 1
            return currentMe
        }

        override suspend fun patchMe(patch: UserPatchMe): MeResponse {
            patches += patch
            val updated = onPatch(patch)
            currentMe = updated
            return updated
        }

        override suspend fun exportMe(): MeExportResponse = onExport()
    }

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `consent acceptance refreshes shared Me state in AuthViewModel`() = runTest(testDispatcher) {
        var serverUser = baseUser
        val permissions = listOf(Permission.EVENTS_READ, Permission.USERS_READ)

        val engine = MockEngine(
            MockEngineConfig().apply {
                dispatcher = testDispatcher
                addHandler { request ->
                    when {
                        request.method == HttpMethod.Post && request.url.encodedPath == "/api/v1/auth/refresh" -> respond(
                            TabalaJson.encodeToString(AuthTokenResponse("jwt-1", 900L, serverUser)),
                            HttpStatusCode.OK,
                            jsonHeaders,
                        )
                        request.method == HttpMethod.Get && request.url.encodedPath == "/api/v1/me" -> respond(
                            TabalaJson.encodeToString(MeResponse(serverUser, permissions)),
                            HttpStatusCode.OK,
                            jsonHeaders,
                        )
                        request.method == HttpMethod.Patch && request.url.encodedPath == "/api/v1/me" -> {
                            serverUser = serverUser.copy(
                                version = serverUser.version + 1,
                                consent = UserConsent(
                                    dataProcessing = true,
                                    publicProfile = true,
                                    imageRights = false,
                                    whatsapp = true,
                                    signedAt = now,
                                    signedBy = "Toni Pastor",
                                ),
                            )
                            respond(
                                TabalaJson.encodeToString(serverUser),
                                HttpStatusCode.OK,
                                jsonHeaders,
                            )
                        }
                        else -> error("Unexpected request: ${request.method} ${request.url.encodedPath}")
                    }
                }
            },
        )

        val sessionManager = SessionManager(ApiConfig("http://localhost:8080/api/v1"), engine)
        val authViewModel = AuthViewModel(sessionManager, FakeGoogleSignInBridge())
        advanceUntilIdle()

        val initialAuth = assertIs<AuthUiState.ConsentRequired>(authViewModel.uiState.value)
        val repository = DefaultProfileRepository(sessionManager.api, sessionManager)
        val profileViewModel = ProfileViewModel(repository)
        profileViewModel.bindMe(initialAuth.me)

        // Initially disabled until checkbox is ticked
        assertEquals("Toni Pastor", profileViewModel.uiState.value.setupSignedBy)
        assertFalse(profileViewModel.uiState.value.canSubmitConsentSetup)

        // Ticking privacy checkbox with non-blank signedBy enables submit
        profileViewModel.onSetupDataProcessingChanged(true)
        profileViewModel.onSetupPublicProfileChanged(true)
        profileViewModel.onSetupWhatsappChanged(true)
        assertTrue(profileViewModel.uiState.value.canSubmitConsentSetup)

        // Clearing signedBy disables submit again
        profileViewModel.onSetupSignedByChanged("   ")
        assertFalse(profileViewModel.uiState.value.canSubmitConsentSetup)
        profileViewModel.onSetupSignedByChanged("Toni Pastor")
        assertTrue(profileViewModel.uiState.value.canSubmitConsentSetup)

        profileViewModel.submitConsentSetup()
        advanceUntilIdle()

        val authenticated = assertIs<AuthUiState.Authenticated>(authViewModel.uiState.value)
        assertTrue(authenticated.me.user.consent.dataProcessing)
        assertEquals(2, authenticated.me.user.version)
        assertEquals("Toni Pastor", authenticated.me.user.consent.signedBy)
    }

    @Test
    fun `409 version_conflict sets conflict UI flag and reload refreshes profile`() = runTest(testDispatcher) {
        val consentedUser = baseUser.copy(
            consent = UserConsent(dataProcessing = true, signedAt = now, signedBy = "Toni Pastor"),
            version = 2,
        )
        val latestFromServer = consentedUser.copy(nickname = "Updated elsewhere", version = 3)
        var shouldConflict = true

        val repo = FakeProfileRepository(
            currentMe = MeResponse(latestFromServer, listOf(Permission.EVENTS_READ)),
            onPatch = {
                if (shouldConflict) {
                    throw ApiClientException(
                        status = HttpStatusCode.Conflict,
                        errorResponse = ApiErrorResponse(
                            ApiErrorDetail(
                                code = ErrorCodes.VERSION_CONFLICT,
                                message = "El registre ha sigut modificat.",
                            ),
                        ),
                    )
                } else {
                    MeResponse(latestFromServer, listOf(Permission.EVENTS_READ))
                }
            },
        )

        val viewModel = ProfileViewModel(repo)
        viewModel.bindMe(MeResponse(consentedUser, listOf(Permission.EVENTS_READ)))
        viewModel.onNicknameChanged("My local edit")
        viewModel.saveProfile()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.hasVersionConflict)
        assertFalse(viewModel.uiState.value.isSaving)

        shouldConflict = false
        viewModel.reloadAfterConflict()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.hasVersionConflict)
        assertEquals("Updated elsewhere", viewModel.uiState.value.nickname)
        assertEquals(3, viewModel.uiState.value.me?.user?.version)
    }

    @Test
    fun `client validation blocks invalid phone and valid save sends minimal PatchField diff`() = runTest(testDispatcher) {
        val consentedUser = baseUser.copy(
            consent = UserConsent(dataProcessing = true, signedAt = now, signedBy = "Toni Pastor"),
        )
        val repo = FakeProfileRepository(
            currentMe = MeResponse(consentedUser, listOf(Permission.EVENTS_READ)),
            onPatch = { patch ->
                val nextPhone = (patch.phoneNumber as? PatchField.Value)?.value ?: consentedUser.phoneNumber
                MeResponse(
                    consentedUser.copy(phoneNumber = nextPhone, preferredLocale = PreferredLocale.ES, version = 3),
                    listOf(Permission.EVENTS_READ),
                )
            },
        )

        val viewModel = ProfileViewModel(repo)
        viewModel.bindMe(MeResponse(consentedUser, listOf(Permission.EVENTS_READ)))

        // Invalid phone blocked client-side before API call
        viewModel.onPhoneNumberChanged("abc-123")
        viewModel.saveProfile()
        advanceUntilIdle()

        assertEquals("invalid_phone", viewModel.uiState.value.fieldErrors["phoneNumber"])
        assertTrue(repo.patches.isEmpty())

        // The menu saved only the language; the invalid phone draft and validation must survive.
        viewModel.bindMe(
            MeResponse(consentedUser.copy(preferredLocale = PreferredLocale.ES, version = 2), listOf(Permission.EVENTS_READ)),
        )
        assertEquals("abc-123", viewModel.uiState.value.phoneNumber)
        assertEquals("invalid_phone", viewModel.uiState.value.fieldErrors["phoneNumber"])

        // Valid Spanish local phone normalized to E.164 and only changed fields included
        viewModel.onPhoneNumberChanged("611 222 333")
        viewModel.saveProfile()
        advanceUntilIdle()

        assertEquals(1, repo.patches.size)
        val sent = repo.patches.single()
        assertEquals(2, sent.version)
        assertEquals(PatchField.Absent, sent.nickname)
        assertEquals(PatchField.Value("+34611222333"), sent.phoneNumber)
        assertEquals(PatchField.Absent, sent.preferredLocale)
        assertTrue(viewModel.uiState.value.saveSucceeded)
    }

    @Test
    fun `language sync never submits or resets the consent draft`() = runTest(testDispatcher) {
        val me = MeResponse(baseUser, emptyList())
        val repo = FakeProfileRepository(me)
        val viewModel = ProfileViewModel(repo)
        viewModel.bindMe(me)
        viewModel.onSetupSignedByChanged("Draft")
        viewModel.onSetupDataProcessingChanged(true)
        viewModel.bindMe(me.copy(user = baseUser.copy(preferredLocale = PreferredLocale.EN, version = 2)))
        assertEquals("Draft", viewModel.uiState.value.setupSignedBy)
        assertTrue(viewModel.uiState.value.canSubmitConsentSetup)
        assertFalse(viewModel.uiState.value.me!!.user.consent.dataProcessing)
        assertTrue(repo.patches.isEmpty())
    }

    @Test
    fun `exportMyData downloads dated JSON file with formatVersion 1`() = runTest(testDispatcher) {
        val exported = MeExportResponse(
            exportedAt = now,
            user = baseUser,
        )
        var capturedFilename: String? = null
        var capturedMime: String? = null
        var capturedBytes: ByteArray? = null

        val repo = FakeProfileRepository(
            currentMe = MeResponse(baseUser, listOf(Permission.EVENTS_READ)),
            onExport = { exported },
        )

        val viewModel = ProfileViewModel(
            repository = repo,
            downloadFile = { filename, mimeType, bytes ->
                capturedFilename = filename
                capturedMime = mimeType
                capturedBytes = bytes
            },
        )

        viewModel.exportMyData()
        advanceUntilIdle()

        assertEquals("muixeranga-dades-2026-08-15.json", capturedFilename)
        assertEquals("application/json;charset=utf-8", capturedMime)
        val decoded = TabalaJson.decodeFromString<MeExportResponse>(capturedBytes!!.decodeToString())
        assertEquals(1, decoded.formatVersion)
        assertEquals(exported, decoded)
        assertTrue(viewModel.uiState.value.exportSucceeded)
    }
}
