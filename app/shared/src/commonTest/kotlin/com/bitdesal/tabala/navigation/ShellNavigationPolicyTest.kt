package com.bitdesal.tabala.navigation

import com.bitdesal.tabala.api.MeResponse
import com.bitdesal.tabala.api.permissionsForRole
import com.bitdesal.tabala.model.UserConsent
import com.bitdesal.tabala.model.UserSelf
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.model.enums.MemberStatus
import com.bitdesal.tabala.model.enums.PreferredLocale
import com.bitdesal.tabala.platform.WebHistoryController
import com.bitdesal.tabala.session.AuthUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class ShellNavigationPolicyTest {

    private val now = Instant.parse("2026-08-15T18:00:00Z")

    private class FakeWebHistoryController(initialPath: String = "/") : WebHistoryController {
        val history = mutableListOf(initialPath)
        private val listeners = mutableListOf<(String) -> Unit>()

        override fun currentPath(): String = history.last()

        override fun pushPath(path: String) {
            history += path
        }

        override fun replacePath(path: String) {
            history[history.lastIndex] = path
        }

        override fun addPopStateListener(listener: (String) -> Unit): () -> Unit {
            listeners += listener
            return { listeners.remove(listener) }
        }

        fun simulateBrowserBack(poppedPath: String) {
            history += poppedPath
            listeners.toList().forEach { it(poppedPath) }
        }
    }

    private fun sampleMe(role: AccountRole): MeResponse = MeResponse(
        user = UserSelf(
            id = "u-1",
            name = "Toni",
            status = MemberStatus.ACTIVE,
            preferredLocale = PreferredLocale.CA,
            consent = UserConsent(dataProcessing = true),
            version = 1,
            createdAt = now,
            updatedAt = now,
        ),
        permissions = permissionsForRole(role).toList(),
    )

    @Test
    fun `member detail keeps the directory gate and restores the selected id`() {
        val path = "/members/member-42"
        val staff = permissionsForRole(AccountRole.TECHNICAL)
        assertEquals(path, ShellNavigationPolicy.resolvePostAuthRoute("$path?from=email", staff))
        assertEquals("member-42", ShellNavigationPolicy.memberId(path))
        assertEquals(ShellRoutes.MEMBERS, ShellNavigationPolicy.sectionPath(path))
        assertFalse(ShellNavigationPolicy.canAccessRoute(path, permissionsForRole(AccountRole.MEMBER)))
        assertFalse(ShellNavigationPolicy.canAccessRoute("$path/invalid", staff))
        assertFalse(ShellNavigationPolicy.canAccessRoute("/members/..", staff))
    }

    @Test
    fun `contract detail keeps the contracts gate and restores the selected id`() {
        val path = "/contracts/contract-42"
        val board = permissionsForRole(AccountRole.BOARD)
        assertEquals(path, ShellNavigationPolicy.resolvePostAuthRoute(path, board))
        assertEquals("contract-42", ShellNavigationPolicy.contractId(path))
        assertEquals(ShellRoutes.CONTRACTS, ShellNavigationPolicy.sectionPath(path))
        assertNull(ShellNavigationPolicy.contractId(ShellRoutes.CONTRACTS))
        assertFalse(ShellNavigationPolicy.canAccessRoute(path, permissionsForRole(AccountRole.MEMBER)))
        assertFalse(ShellNavigationPolicy.canAccessRoute("$path/extra", board))
    }

    @Test
    fun `member cannot see Contracts, Inventory, Members, Documents, or Config`() {
        val routes = ShellNavigationPolicy.visibleTabs(permissionsForRole(AccountRole.MEMBER))
            .map { it.route }
            .toSet()

        assertTrue(ShellRoutes.CALENDAR in routes)
        assertTrue(ShellRoutes.ORG_CHART in routes)
        assertTrue(ShellRoutes.FIGURES in routes)
        assertFalse(ShellRoutes.CONTRACTS in routes)
        assertFalse(ShellRoutes.INVENTORY in routes)
        assertFalse(ShellRoutes.MEMBERS in routes)
        assertFalse(ShellRoutes.DOCUMENTS in routes)
        assertFalse(ShellRoutes.CONFIG in routes)
    }

    @Test
    fun `technical sees Config via achievements write and Members, but not Contracts or Inventory`() {
        val routes = ShellNavigationPolicy.visibleTabs(permissionsForRole(AccountRole.TECHNICAL))
            .map { it.route }
            .toSet()

        assertTrue(ShellRoutes.CONFIG in routes)
        assertTrue(ShellRoutes.MEMBERS in routes)
        assertTrue(ShellRoutes.CALENDAR in routes)
        assertTrue(ShellRoutes.ORG_CHART in routes)
        assertTrue(ShellRoutes.FIGURES in routes)
        assertFalse(ShellRoutes.CONTRACTS in routes)
        assertFalse(ShellRoutes.INVENTORY in routes)
        assertFalse(ShellRoutes.DOCUMENTS in routes)
    }

    @Test
    fun `board and admin see Contracts, Inventory, Documents, and Config`() {
        listOf(AccountRole.BOARD, AccountRole.ADMIN).forEach { role ->
            val routes = ShellNavigationPolicy.visibleTabs(permissionsForRole(role))
                .map { it.route }
                .toSet()

            assertTrue(ShellRoutes.CONTRACTS in routes, "Expected Contracts for $role")
            assertTrue(ShellRoutes.INVENTORY in routes, "Expected Inventory for $role")
            assertTrue(ShellRoutes.DOCUMENTS in routes, "Expected Documents for $role")
            assertTrue(ShellRoutes.CONFIG in routes, "Expected Config for $role")
            assertTrue(ShellRoutes.CALENDAR in routes, "Expected Calendar for $role")
            assertTrue(ShellRoutes.MEMBERS in routes, "Expected Members for $role")
        }
    }

    @Test
    fun `reloading deep link restores permitted route after silent refresh and redirects forbidden routes`() {
        val memberPermissions = permissionsForRole(AccountRole.MEMBER)
        val boardPermissions = permissionsForRole(AccountRole.BOARD)

        assertEquals(
            ShellRoutes.CALENDAR,
            ShellNavigationPolicy.resolvePostAuthRoute("/calendar", memberPermissions),
        )
        assertEquals(
            ShellRoutes.SESSIONS,
            ShellNavigationPolicy.resolvePostAuthRoute("/sessions", memberPermissions),
        )
        assertEquals(
            ShellRoutes.CALENDAR,
            ShellNavigationPolicy.resolvePostAuthRoute("/contracts", memberPermissions),
        )
        assertEquals(
            ShellRoutes.CONTRACTS,
            ShellNavigationPolicy.resolvePostAuthRoute("/contracts", boardPermissions),
        )
    }

    @Test
    fun `browser Back after logout remains on login route and never navigates to protected UI`() {
        val history = FakeWebHistoryController(ShellRoutes.CALENDAR)
        history.pushPath(ShellRoutes.MEMBERS)

        // Logout replaces current history entry with /login
        ShellNavigationPolicy.applyLogoutHistoryGuard(history)
        assertEquals(ShellRoutes.LOGIN, history.currentPath())

        // User presses browser Back button toward /calendar while logged out
        var navigatedProtectedRoute: String? = null
        ShellNavigationPolicy.handleBrowserPopState(
            authState = AuthUiState.LoggedOut(googleClientId = "cid"),
            poppedPath = ShellRoutes.CALENDAR,
            historyController = history,
            onNavigateAuthenticated = { navigatedProtectedRoute = it },
        )

        assertEquals(null, navigatedProtectedRoute)
        assertEquals(ShellRoutes.LOGIN, history.currentPath())
    }

    @Test
    fun `browser popstate while authenticated navigates to permitted route or replaces forbidden route`() {
        val history = FakeWebHistoryController(ShellRoutes.CALENDAR)
        val memberState = AuthUiState.Authenticated(sampleMe(AccountRole.MEMBER))
        var navigated: String? = null

        ShellNavigationPolicy.handleBrowserPopState(
            authState = memberState,
            poppedPath = ShellRoutes.ORG_CHART,
            historyController = history,
            onNavigateAuthenticated = { navigated = it },
        )
        assertEquals(ShellRoutes.ORG_CHART, navigated)

        // Attempt to popstate to forbidden /contracts as member
        ShellNavigationPolicy.handleBrowserPopState(
            authState = memberState,
            poppedPath = ShellRoutes.CONTRACTS,
            historyController = history,
            onNavigateAuthenticated = { navigated = it },
        )
        assertEquals(ShellRoutes.CALENDAR, navigated)
        assertEquals(ShellRoutes.CALENDAR, history.currentPath())
    }

    @Test
    fun `browser popstate while ConsentRequired forces user back to consent-setup`() {
        val history = FakeWebHistoryController(ShellRoutes.CONSENT_SETUP)
        val consentState = AuthUiState.ConsentRequired(sampleMe(AccountRole.MEMBER))
        var navigated: String? = null

        ShellNavigationPolicy.handleBrowserPopState(
            authState = consentState,
            poppedPath = ShellRoutes.MY_PROFILE,
            historyController = history,
            onNavigateAuthenticated = { navigated = it },
        )

        assertEquals(null, navigated)
        assertEquals(ShellRoutes.CONSENT_SETUP, history.currentPath())
    }
}
