package com.bitdesal.tabala.shell

import com.bitdesal.tabala.api.AuthClientType
import com.bitdesal.tabala.api.SessionSummary
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.api.client.MuixerangaApi
import com.bitdesal.tabala.api.client.createTabalaHttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class SessionsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val jsonHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())

    private val olderSession = SessionSummary(
        id = "s-old",
        clientType = AuthClientType.NATIVE,
        userAgent = "Tabala Android",
        createdAt = Instant.parse("2026-08-10T10:00:00Z"),
        lastUsedAt = Instant.parse("2026-08-14T10:00:00Z"),
        expiresAt = Instant.parse("2026-09-10T10:00:00Z"),
        current = false,
    )
    private val currentSession = SessionSummary(
        id = "s-cur",
        clientType = AuthClientType.WEB,
        userAgent = "Chrome",
        createdAt = Instant.parse("2026-08-12T10:00:00Z"),
        lastUsedAt = Instant.parse("2026-08-15T18:00:00Z"),
        expiresAt = Instant.parse("2026-09-12T10:00:00Z"),
        current = true,
    )

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun testApi(
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): MuixerangaApi {
        val engine = MockEngine(
            MockEngineConfig().apply {
                dispatcher = testDispatcher
                addHandler(handler)
            },
        )
        return MuixerangaApi(
            baseUrl = "http://localhost:8080",
            httpClient = createTabalaHttpClient(engine),
            accessTokenProvider = { "token-1" },
        )
    }

    @Test
    fun `loads sessions sorted with current first and revokes non-current session`() = runTest(testDispatcher) {
        val deletedIds = mutableListOf<String>()
        val api = testApi { request ->
            when {
                request.method == HttpMethod.Get && request.url.encodedPath == "/api/v1/me/sessions" -> respond(
                    TabalaJson.encodeToString(listOf(olderSession, currentSession)),
                    HttpStatusCode.OK,
                    jsonHeaders,
                )
                request.method == HttpMethod.Delete && request.url.encodedPath == "/api/v1/me/sessions/s-old" -> {
                    deletedIds += "s-old"
                    respond("", HttpStatusCode.NoContent)
                }
                else -> error("Unexpected request: ${request.method} ${request.url.encodedPath}")
            }
        }

        val viewModel = SessionsViewModel(api)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals(listOf("s-cur", "s-old"), viewModel.uiState.value.sessions.map { it.id })

        viewModel.revokeSession(olderSession)
        advanceUntilIdle()

        assertEquals(listOf("s-old"), deletedIds)
        assertEquals(listOf("s-cur"), viewModel.uiState.value.sessions.map { it.id })
    }

    @Test
    fun `revoking current session and logoutAll emit local logout action events`() = runTest(testDispatcher) {
        var logoutAllCalled = false
        val api = testApi { request ->
            when {
                request.method == HttpMethod.Get && request.url.encodedPath == "/api/v1/me/sessions" -> respond(
                    TabalaJson.encodeToString(listOf(currentSession)),
                    HttpStatusCode.OK,
                    jsonHeaders,
                )
                request.method == HttpMethod.Delete && request.url.encodedPath == "/api/v1/me/sessions/s-cur" ->
                    respond("", HttpStatusCode.NoContent)
                request.method == HttpMethod.Post && request.url.encodedPath == "/api/v1/auth/logout-all" -> {
                    logoutAllCalled = true
                    respond("", HttpStatusCode.NoContent)
                }
                else -> error("Unexpected request: ${request.method} ${request.url.encodedPath}")
            }
        }

        val viewModel = SessionsViewModel(api)
        advanceUntilIdle()

        val events = mutableListOf<SessionsActionEvent>()
        val firstJob = launch { events += viewModel.events.first() }
        advanceUntilIdle()

        viewModel.revokeSession(currentSession)
        advanceUntilIdle()
        firstJob.join()
        assertEquals(listOf<SessionsActionEvent>(SessionsActionEvent.CurrentSessionRevoked), events)

        val secondJob = launch { events += viewModel.events.first() }
        advanceUntilIdle()

        viewModel.logoutAllSessions()
        advanceUntilIdle()
        secondJob.join()
        assertEquals(true, logoutAllCalled)
        assertEquals(
            listOf(SessionsActionEvent.CurrentSessionRevoked, SessionsActionEvent.AllSessionsRevoked),
            events,
        )
    }
}
