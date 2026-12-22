package com.bitdesal.tabala.navigation

import androidx.compose.ui.graphics.vector.ImageVector
import com.bitdesal.tabala.api.Permission
import com.bitdesal.tabala.platform.WebHistoryController
import com.bitdesal.tabala.session.AuthUiState
import com.bitdesal.tabala.shell.ShellTab
import com.bitdesal.tabala.ui.theme.TabalaIcons
import org.jetbrains.compose.resources.StringResource
import tabala.app.shared.generated.resources.Res
import tabala.app.shared.generated.resources.nav_calendar
import tabala.app.shared.generated.resources.nav_config
import tabala.app.shared.generated.resources.nav_contracts
import tabala.app.shared.generated.resources.nav_documents
import tabala.app.shared.generated.resources.nav_figures
import tabala.app.shared.generated.resources.nav_inventory
import tabala.app.shared.generated.resources.nav_members
import tabala.app.shared.generated.resources.nav_org_chart

/** Canonical webapp paths — must match `docs/especificacion-tecnica.md` §7.3.1. */
object ShellRoutes {
    const val LOGIN = "/login"
    const val CONSENT_SETUP = "/consent-setup"

    const val CALENDAR = "/calendar"
    const val CONTRACTS = "/contracts"
    const val MEMBERS = "/members"
    const val ORG_CHART = "/org-chart"
    const val INVENTORY = "/inventory"
    const val FIGURES = "/figures"
    const val FIGURE_TEMPLATES = "/figures/templates"
    const val DOCUMENTS = "/documents"
    const val CONFIG = "/settings"

    const val MY_PROFILE = "/my-profile"
    const val SESSIONS = "/sessions"
}

enum class ShellSection(
    val route: String,
    val labelRes: StringResource,
    val icon: ImageVector,
    val requiredAnyPermissions: Set<String>,
) {
    CALENDAR(
        route = ShellRoutes.CALENDAR,
        labelRes = Res.string.nav_calendar,
        icon = TabalaIcons.Calendar,
        requiredAnyPermissions = setOf(Permission.EVENTS_READ),
    ),
    CONTRACTS(
        route = ShellRoutes.CONTRACTS,
        labelRes = Res.string.nav_contracts,
        icon = TabalaIcons.Contracts,
        requiredAnyPermissions = setOf(Permission.CONTRACTS_READ),
    ),
    MEMBERS(
        route = ShellRoutes.MEMBERS,
        labelRes = Res.string.nav_members,
        icon = TabalaIcons.Members,
        requiredAnyPermissions = setOf(Permission.USERS_READ),
    ),
    ORG_CHART(
        route = ShellRoutes.ORG_CHART,
        labelRes = Res.string.nav_org_chart,
        icon = TabalaIcons.OrgChart,
        requiredAnyPermissions = setOf(Permission.ORG_CHART_READ),
    ),
    INVENTORY(
        route = ShellRoutes.INVENTORY,
        labelRes = Res.string.nav_inventory,
        icon = TabalaIcons.Inventory,
        requiredAnyPermissions = setOf(Permission.INVENTORY_READ),
    ),
    FIGURES(
        route = ShellRoutes.FIGURES,
        labelRes = Res.string.nav_figures,
        icon = TabalaIcons.Figures,
        requiredAnyPermissions = setOf(Permission.FIGURES_READ),
    ),
    DOCUMENTS(
        route = ShellRoutes.DOCUMENTS,
        labelRes = Res.string.nav_documents,
        icon = TabalaIcons.Documents,
        requiredAnyPermissions = setOf(Permission.DOCUMENTS_READ),
    ),
    CONFIG(
        route = ShellRoutes.CONFIG,
        labelRes = Res.string.nav_config,
        icon = TabalaIcons.Settings,
        requiredAnyPermissions = setOf(Permission.CONFIG_WRITE, Permission.ACHIEVEMENTS_WRITE),
    ),
    ;

    fun toShellTab(): ShellTab = ShellTab(
        route = route,
        labelRes = labelRes,
        icon = icon,
    )
}

object ShellNavigationPolicy {

    private val ALWAYS_ALLOWED_AUTHENTICATED_ROUTES = setOf(
        ShellRoutes.MY_PROFILE,
        ShellRoutes.SESSIONS,
    )

    private val NON_PROTECTED_ROUTES = setOf(
        "/",
        ShellRoutes.LOGIN,
        ShellRoutes.CONSENT_SETUP,
    )

    fun normalizePath(rawPath: String?): String {
        val cleaned = rawPath
            ?.substringBefore('?')
            ?.substringBefore('#')
            ?.trim()
            .orEmpty()
        if (cleaned.isEmpty() || cleaned == "/") {
            return "/"
        }
        val withLeadingSlash = if (cleaned.startsWith('/')) cleaned else "/$cleaned"
        return withLeadingSlash.trimEnd('/').ifEmpty { "/" }
    }

    fun visibleSections(permissions: Collection<String>): List<ShellSection> {
        val permSet = permissions.toSet()
        return ShellSection.entries.filter { section ->
            section.requiredAnyPermissions.any { it in permSet }
        }
    }

    fun visibleTabs(permissions: Collection<String>): List<ShellTab> =
        visibleSections(permissions).map { it.toShellTab() }

    private val figurePath = Regex("${ShellRoutes.FIGURES}/(?!templates(?:/|$))([A-Za-z0-9_-]+)")
    private val templatePath = Regex("${ShellRoutes.FIGURE_TEMPLATES}/([A-Za-z0-9_-]+)")
    private val memberPath = Regex("${ShellRoutes.MEMBERS}/([A-Za-z0-9_-]+)")
    private val eventPath = Regex("${ShellRoutes.CALENDAR}/([A-Za-z0-9_-]+)")
    private val contractPath = Regex("${ShellRoutes.CONTRACTS}/([A-Za-z0-9_-]+)")

    fun figureId(route: String): String? = figurePath.matchEntire(normalizePath(route))?.groupValues?.get(1)

    fun templateId(route: String): String? = templatePath.matchEntire(normalizePath(route))?.groupValues?.get(1)

    fun figuresDestination(route: String): com.bitdesal.tabala.feature.figures.FiguresDestination {
        val normalized = normalizePath(route)
        templateId(normalized)?.let { return com.bitdesal.tabala.feature.figures.FiguresDestination.TemplateDetail(it) }
        figureId(normalized)?.let { return com.bitdesal.tabala.feature.figures.FiguresDestination.FigureDetail(it) }
        return if (normalized == ShellRoutes.FIGURE_TEMPLATES) {
            com.bitdesal.tabala.feature.figures.FiguresDestination.Templates
        } else {
            com.bitdesal.tabala.feature.figures.FiguresDestination.Repertoire
        }
    }

    fun memberId(route: String): String? = memberPath.matchEntire(normalizePath(route))?.groupValues?.get(1)

    fun eventId(route: String): String? = eventPath.matchEntire(normalizePath(route))?.groupValues?.get(1)

    fun contractId(route: String): String? = contractPath.matchEntire(normalizePath(route))?.groupValues?.get(1)

    fun sectionPath(route: String): String {
        val normalized = normalizePath(route)
        return when {
            figureId(normalized) != null || templateId(normalized) != null ||
                normalized == ShellRoutes.FIGURE_TEMPLATES -> ShellRoutes.FIGURES
            memberId(normalized) != null -> ShellRoutes.MEMBERS
            eventId(normalized) != null -> ShellRoutes.CALENDAR
            contractId(normalized) != null -> ShellRoutes.CONTRACTS
            else -> normalized
        }
    }

    fun canAccessRoute(route: String, permissions: Collection<String>): Boolean {
        val normalized = normalizePath(route)
        if (normalized in ALWAYS_ALLOWED_AUTHENTICATED_ROUTES) {
            return true
        }
        val path = sectionPath(normalized)
        val section = ShellSection.entries.firstOrNull { it.route == path } ?: return false
        val permSet = permissions.toSet()
        return section.requiredAnyPermissions.any { it in permSet }
    }

    fun defaultAuthenticatedRoute(permissions: Collection<String>): String {
        return visibleSections(permissions).firstOrNull()?.route ?: ShellRoutes.MY_PROFILE
    }

    fun resolvePostAuthRoute(requestedPath: String?, permissions: Collection<String>): String {
        val normalized = normalizePath(requestedPath)
        if (normalized !in NON_PROTECTED_ROUTES && canAccessRoute(normalized, permissions)) {
            return normalized
        }
        return defaultAuthenticatedRoute(permissions)
    }

    fun extractPendingDeepLink(initialPath: String?): String? {
        val normalized = normalizePath(initialPath)
        return normalized.takeIf { it !in NON_PROTECTED_ROUTES }
    }

    /**
     * Enforces auth/consent/permission invariants on browser `popstate` events (§10.2).
     * When logged out, pressing browser Back immediately replaces history back to `/login`
     * so protected screens can never reappear.
     */
    fun handleBrowserPopState(
        authState: AuthUiState,
        poppedPath: String,
        historyController: WebHistoryController,
        onNavigateAuthenticated: (String) -> Unit,
    ) {
        val normalized = normalizePath(poppedPath)
        when (authState) {
            is AuthUiState.Checking -> Unit
            is AuthUiState.LoggedOut -> {
                if (normalized != ShellRoutes.LOGIN) {
                    historyController.replacePath(ShellRoutes.LOGIN)
                }
            }
            is AuthUiState.ConsentRequired -> {
                if (normalized != ShellRoutes.CONSENT_SETUP) {
                    historyController.replacePath(ShellRoutes.CONSENT_SETUP)
                }
            }
            is AuthUiState.Authenticated -> {
                val target = resolvePostAuthRoute(normalized, authState.me.permissions)
                if (target != normalized) {
                    historyController.replacePath(target)
                }
                onNavigateAuthenticated(target)
            }
        }
    }

    fun applyLogoutHistoryGuard(historyController: WebHistoryController) {
        historyController.replacePath(ShellRoutes.LOGIN)
    }
}
