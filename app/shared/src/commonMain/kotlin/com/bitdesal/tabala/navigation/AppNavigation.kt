package com.bitdesal.tabala.navigation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.bitdesal.tabala.api.MeResponse
import com.bitdesal.tabala.feature.calendar.CalendarScreen
import com.bitdesal.tabala.feature.contracts.ContractsScreen
import com.bitdesal.tabala.feature.figures.FiguresScreen
import com.bitdesal.tabala.feature.inventory.InventoryScreen
import com.bitdesal.tabala.feature.members.MembersScreen
import com.bitdesal.tabala.feature.orgchart.OrgChartScreen
import com.bitdesal.tabala.i18n.LocalLanguage
import com.bitdesal.tabala.platform.GoogleSignInBridge
import com.bitdesal.tabala.platform.WebHistoryController
import com.bitdesal.tabala.session.AuthUiState
import com.bitdesal.tabala.session.AuthViewModel
import com.bitdesal.tabala.shell.LoginScreen
import com.bitdesal.tabala.shell.MainScaffold
import com.bitdesal.tabala.shell.SessionCheckingScreen
import com.bitdesal.tabala.shell.toShellUserSummary
import com.bitdesal.tabala.ui.components.EmptyState
import com.bitdesal.tabala.ui.components.SectionHeader
import com.bitdesal.tabala.ui.theme.TabalaColors
import com.bitdesal.tabala.ui.theme.TabalaIcons
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import tabala.app.shared.generated.resources.Res
import tabala.app.shared.generated.resources.placeholder_coming_soon
import tabala.app.shared.generated.resources.placeholder_consent_subtitle
import tabala.app.shared.generated.resources.placeholder_consent_title
import tabala.app.shared.generated.resources.placeholder_profile_subtitle
import tabala.app.shared.generated.resources.section_kicker
import tabala.app.shared.generated.resources.user_menu_logout
import tabala.app.shared.generated.resources.user_menu_profile
import tabala.app.shared.generated.resources.user_menu_sessions

private val CONSENT_CARD_MAX_WIDTH = 520.dp

@Composable
fun AppNavigation(
    authViewModel: AuthViewModel,
    googleSignInBridge: GoogleSignInBridge,
    historyController: WebHistoryController,
    modifier: Modifier = Modifier,
    sessionsContent: @Composable (onSessionRevoked: () -> Unit) -> Unit = {
        PlaceholderScreen(
            title = stringResource(Res.string.user_menu_sessions),
            subtitle = stringResource(Res.string.placeholder_coming_soon),
        )
    },
    profileContent: @Composable (
        me: MeResponse,
        onMeUpdated: (MeResponse) -> Unit,
    ) -> Unit = { _, _ ->
        PlaceholderScreen(
            title = stringResource(Res.string.user_menu_profile),
            subtitle = stringResource(Res.string.placeholder_profile_subtitle),
        )
    },
    onExportMyData: (() -> Unit)? = null,
    consentSetupContent: @Composable (
        me: MeResponse,
        onMeUpdated: (MeResponse) -> Unit,
        onLogout: () -> Unit,
    ) -> Unit = { _, _, onLogout ->
        ConsentSetupPlaceholderScreen(onLogout = onLogout)
    },
) {
    val authState by authViewModel.uiState.collectAsStateWithLifecycle()
    val latestAuthState by rememberUpdatedState(authState)

    // Preserve initial deep link across cold-start Checking -> Authenticated silent refresh.
    var pendingDeepLink by remember {
        mutableStateOf(ShellNavigationPolicy.extractPendingDeepLink(historyController.currentPath()))
    }

    LaunchedEffect(authViewModel) {
        authViewModel.logoutEvents.collect {
            pendingDeepLink = null
            ShellNavigationPolicy.applyLogoutHistoryGuard(historyController)
        }
    }

    // Sync browser URL on auth-gate transitions (except Checking, which preserves reload URL).
    LaunchedEffect(authState) {
        when (authState) {
            is AuthUiState.Checking -> Unit
            is AuthUiState.LoggedOut -> {
                if (ShellNavigationPolicy.normalizePath(historyController.currentPath()) != ShellRoutes.LOGIN) {
                    historyController.replacePath(ShellRoutes.LOGIN)
                }
            }
            is AuthUiState.ConsentRequired -> {
                if (ShellNavigationPolicy.normalizePath(historyController.currentPath()) != ShellRoutes.CONSENT_SETUP) {
                    historyController.replacePath(ShellRoutes.CONSENT_SETUP)
                }
            }
            is AuthUiState.Authenticated -> Unit
        }
    }

    // Guard browser Back/Forward while unauthenticated or waiting for consent.
    DisposableEffect(historyController) {
        val dispose = historyController.addPopStateListener { poppedPath ->
            if (latestAuthState !is AuthUiState.Authenticated) {
                ShellNavigationPolicy.handleBrowserPopState(
                    authState = latestAuthState,
                    poppedPath = poppedPath,
                    historyController = historyController,
                    onNavigateAuthenticated = {},
                )
            }
        }
        onDispose(dispose)
    }

    when (val current = authState) {
        is AuthUiState.Checking -> {
            SessionCheckingScreen(modifier = modifier)
        }

        is AuthUiState.LoggedOut -> {
            LoginScreen(
                state = current,
                googleSignInBridge = googleSignInBridge,
                onGoogleCredential = authViewModel::onGoogleCredential,
                onGisError = authViewModel::onGisError,
                onTryAnotherAccount = authViewModel::tryAnotherAccount,
                onRetryConfig = authViewModel::retryLoginConfig,
                modifier = modifier,
            )
        }

        is AuthUiState.ConsentRequired -> {
            consentSetupContent(
                current.me,
                authViewModel::onMeUpdated,
                authViewModel::logout,
            )
        }

        is AuthUiState.Authenticated -> {
            AuthenticatedShellHost(
                me = current.me,
                initialRequestedPath = pendingDeepLink,
                historyController = historyController,
                onDeepLinkConsumed = { pendingDeepLink = null },
                onMeUpdated = authViewModel::onMeUpdated,
                onLogout = authViewModel::logout,
                onSessionRevoked = authViewModel::onSessionRevokedLocally,
                onExportMyData = onExportMyData,
                sessionsContent = sessionsContent,
                profileContent = profileContent,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun AuthenticatedShellHost(
    me: MeResponse,
    initialRequestedPath: String?,
    historyController: WebHistoryController,
    onDeepLinkConsumed: () -> Unit,
    onMeUpdated: (MeResponse) -> Unit,
    onLogout: () -> Unit,
    onSessionRevoked: () -> Unit,
    onExportMyData: (() -> Unit)?,
    sessionsContent: @Composable (onSessionRevoked: () -> Unit) -> Unit,
    profileContent: @Composable (me: MeResponse, onMeUpdated: (MeResponse) -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()
    val visibleTabs = remember(me.permissions) {
        ShellNavigationPolicy.visibleTabs(me.permissions)
    }
    val locale = LocalLanguage.current
    val userSummary = remember(me.user, locale) {
        me.user.toShellUserSummary(locale)
    }
    val startDestination = remember(me.user.id, me.permissions) {
        ShellNavigationPolicy.resolvePostAuthRoute(
            requestedPath = initialRequestedPath ?: historyController.currentPath(),
            permissions = me.permissions,
        )
    }

    LaunchedEffect(startDestination) {
        historyController.replacePath(startDestination)
        onDeepLinkConsumed()
    }

    val latestMe by rememberUpdatedState(me)
    // Detail is a drawer over the same directory entry. Keep filters and scroll position on Back.
    var figuresRoute by remember(startDestination) {
        mutableStateOf(
            if (ShellNavigationPolicy.sectionPath(startDestination) == ShellRoutes.FIGURES) {
                startDestination
            } else {
                ShellRoutes.FIGURES
            },
        )
    }
    var memberId by remember(startDestination) { mutableStateOf(ShellNavigationPolicy.memberId(startDestination)) }
    var calendarEventId by remember(startDestination) { mutableStateOf(ShellNavigationPolicy.eventId(startDestination)) }
    var contractId by remember(startDestination) { mutableStateOf(ShellNavigationPolicy.contractId(startDestination)) }

    DisposableEffect(historyController, navController) {
        val dispose = historyController.addPopStateListener { poppedPath ->
            ShellNavigationPolicy.handleBrowserPopState(
                authState = AuthUiState.Authenticated(latestMe),
                poppedPath = poppedPath,
                historyController = historyController,
                onNavigateAuthenticated = { targetRoute ->
                    if (ShellNavigationPolicy.sectionPath(targetRoute) == ShellRoutes.FIGURES) {
                        figuresRoute = targetRoute
                    }
                    memberId = ShellNavigationPolicy.memberId(targetRoute)
                    calendarEventId = ShellNavigationPolicy.eventId(targetRoute)
                    contractId = ShellNavigationPolicy.contractId(targetRoute)
                    val section = ShellNavigationPolicy.sectionPath(targetRoute)
                    if (navController.currentDestination?.route != section) {
                        navController.navigate(section) {
                            launchSingleTop = true
                        }
                    }
                },
            )
        }
        onDispose(dispose)
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val activeRoute = backStackEntry?.destination?.route ?: ShellNavigationPolicy.sectionPath(startDestination)

    fun navigateTo(route: String) {
        val resolved = ShellNavigationPolicy.resolvePostAuthRoute(route, me.permissions)
        val section = ShellNavigationPolicy.sectionPath(resolved)
        val nextMemberId = ShellNavigationPolicy.memberId(resolved)
        val nextEventId = ShellNavigationPolicy.eventId(resolved)
        val nextContractId = ShellNavigationPolicy.contractId(resolved)
        val nextFiguresRoute = if (ShellNavigationPolicy.sectionPath(resolved) == ShellRoutes.FIGURES) resolved else figuresRoute
        val detailChanged = memberId != nextMemberId || calendarEventId != nextEventId ||
            contractId != nextContractId || figuresRoute != nextFiguresRoute
        if (navController.currentDestination?.route != section || detailChanged) {
            figuresRoute = nextFiguresRoute
            memberId = nextMemberId
            calendarEventId = nextEventId
            contractId = nextContractId
            historyController.pushPath(resolved)
        }
        if (navController.currentDestination?.route != section) {
            navController.navigate(section) {
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    val mobileTitleMeta = resolveMobileHeaderMeta(activeRoute)

    MainScaffold(
        tabs = visibleTabs,
        activeRoute = activeRoute,
        user = userSummary,
        onSelectTab = ::navigateTo,
        onOpenProfile = { navigateTo(ShellRoutes.MY_PROFILE) },
        onOpenSessions = { navigateTo(ShellRoutes.SESSIONS) },
        onExportMyData = onExportMyData,
        onLogout = onLogout,
        mobileTitleRes = mobileTitleMeta?.first,
        mobileTitleIcon = mobileTitleMeta?.second,
        modifier = modifier,
    ) {
        NavHost(
            navController = navController,
            startDestination = ShellNavigationPolicy.sectionPath(startDestination),
            modifier = Modifier.fillMaxSize(),
        ) {
            ShellSection.entries.forEach { section ->
                composable(route = section.route) {
                    if (section == ShellSection.MEMBERS) {
                        if (ShellNavigationPolicy.canAccessRoute(section.route, latestMe.permissions)) {
                            MembersScreen(latestMe, memberId) { id ->
                                navigateTo(if (id == null) ShellRoutes.MEMBERS else "${ShellRoutes.MEMBERS}/$id")
                            }
                        }
                    } else if (section == ShellSection.CALENDAR) {
                        if (ShellNavigationPolicy.canAccessRoute(section.route, latestMe.permissions)) {
                            CalendarScreen(latestMe, calendarEventId) { id ->
                                navigateTo(if (id == null) ShellRoutes.CALENDAR else "${ShellRoutes.CALENDAR}/$id")
                            }
                        }
                    } else if (section == ShellSection.ORG_CHART) {
                        if (ShellNavigationPolicy.canAccessRoute(section.route, latestMe.permissions)) {
                            OrgChartScreen(latestMe)
                        }
                    } else if (section == ShellSection.FIGURES) {
                        if (ShellNavigationPolicy.canAccessRoute(section.route, latestMe.permissions)) {
                            FiguresScreen(latestMe, ShellNavigationPolicy.figuresDestination(figuresRoute), ::navigateTo)
                        }
                    } else if (section == ShellSection.INVENTORY) {
                        if (ShellNavigationPolicy.canAccessRoute(section.route, latestMe.permissions)) {
                            InventoryScreen(latestMe)
                        }
                    } else if (section == ShellSection.CONTRACTS) {
                        if (ShellNavigationPolicy.canAccessRoute(section.route, latestMe.permissions)) {
                            ContractsScreen(
                                me = latestMe,
                                contractId = contractId,
                                onOpenContract = { id ->
                                    val route = if (id == null) {
                                        ShellRoutes.CONTRACTS
                                    } else {
                                        "${ShellRoutes.CONTRACTS}/$id"
                                    }
                                    navigateTo(route)
                                },
                                onOpenEvent = { id -> navigateTo("${ShellRoutes.CALENDAR}/$id") },
                            )
                        }
                    } else {
                        PlaceholderScreen(
                            title = stringResource(section.labelRes),
                            subtitle = stringResource(Res.string.placeholder_coming_soon),
                        )
                    }
                }
            }
            composable(route = ShellRoutes.MY_PROFILE) {
                profileContent(latestMe, onMeUpdated)
            }
            composable(route = ShellRoutes.SESSIONS) {
                sessionsContent(onSessionRevoked)
            }
        }
    }
}

private fun resolveMobileHeaderMeta(route: String): Pair<StringResource, ImageVector>? {
    return when (route) {
        ShellRoutes.MY_PROFILE -> Res.string.user_menu_profile to TabalaIcons.Person
        ShellRoutes.SESSIONS -> Res.string.user_menu_sessions to TabalaIcons.Devices
        else -> null
    }
}

@Composable
fun PlaceholderScreen(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        SectionHeader(
            title = title,
            subtitle = subtitle,
        )
        EmptyState(
            title = title,
            description = subtitle,
        )
    }
}

@Composable
private fun ConsentSetupPlaceholderScreen(
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(TabalaColors.SurfaceMuted)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = TabalaColors.White,
            shape = RoundedCornerShape(8.dp),
            shadowElevation = 4.dp,
            border = BorderStroke(1.dp, TabalaColors.BorderLight),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = CONSENT_CARD_MAX_WIDTH),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(TabalaColors.Red),
                )
                Column(
                    modifier = Modifier.fillMaxWidth().padding(28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(Res.string.section_kicker),
                        color = TabalaColors.Red,
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Text(
                        text = stringResource(Res.string.placeholder_consent_title),
                        color = TabalaColors.Navy,
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Text(
                        text = stringResource(Res.string.placeholder_consent_subtitle),
                        color = TabalaColors.InkSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onLogout,
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(1.dp, TabalaColors.Black),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TabalaColors.Black),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = stringResource(Res.string.user_menu_logout),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
    }
}
