package com.bitdesal.tabala.shell

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bitdesal.tabala.i18n.label
import com.bitdesal.tabala.model.UserSelf
import com.bitdesal.tabala.model.enums.PreferredLocale
import com.bitdesal.tabala.navigation.ShellRoutes
import com.bitdesal.tabala.ui.theme.TabalaColors
import com.bitdesal.tabala.ui.theme.TabalaIcons
import com.bitdesal.tabala.ui.theme.TabalaTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import tabala.app.shared.generated.resources.Res
import tabala.app.shared.generated.resources.app_name
import tabala.app.shared.generated.resources.app_subtitle
import tabala.app.shared.generated.resources.cd_crest
import tabala.app.shared.generated.resources.cd_primary_action
import tabala.app.shared.generated.resources.cd_user_menu
import tabala.app.shared.generated.resources.nav_calendar
import tabala.app.shared.generated.resources.nav_contracts
import tabala.app.shared.generated.resources.nav_members
import tabala.app.shared.generated.resources.nav_more
import tabala.app.shared.generated.resources.nav_org_chart
import tabala.app.shared.generated.resources.tabala_crest
import tabala.app.shared.generated.resources.user_menu_logout
import tabala.app.shared.generated.resources.user_menu_my_data
import tabala.app.shared.generated.resources.user_menu_profile
import tabala.app.shared.generated.resources.user_menu_sessions

private val COMPACT_BREAKPOINT = 600.dp
private val DESKTOP_BAR_HEIGHT = 64.dp
private val MOBILE_BAR_HEIGHT = 56.dp
private val MOBILE_BOTTOM_BAR_HEIGHT = 64.dp
private val MAX_CONTENT_WIDTH = 1240.dp
private val ACTIVE_INDICATOR_HEIGHT = 3.dp
private val MOBILE_PRIMARY_TAB_LIMIT = 3
private val MOBILE_PREFERRED_PRIMARY_ROUTES = listOf(
    ShellRoutes.CALENDAR,
    ShellRoutes.CONTRACTS,
    ShellRoutes.MEMBERS,
)

data class ShellTab(
    val route: String,
    val labelRes: StringResource,
    val icon: ImageVector,
)

data class ShellUserSummary(
    val displayName: String,
    val initials: String,
    val email: String?,
    val roleLabel: String,
)

fun UserSelf.toShellUserSummary(locale: PreferredLocale = PreferredLocale.CA): ShellUserSummary {
    val fullName = listOfNotNull(name.takeIf { it.isNotBlank() }, lastNames?.takeIf { it.isNotBlank() })
        .joinToString(" ")
        .ifBlank { name }
    val parts = fullName.split(" ").filter { it.isNotBlank() }
    val initials = when {
        parts.size >= 2 -> "${parts.first().first()}${parts.last().first()}"
        parts.size == 1 -> parts.first().take(2)
        else -> "?"
    }.uppercase()
    return ShellUserSummary(
        displayName = fullName,
        initials = initials,
        email = account?.loginEmail ?: email,
        roleLabel = account?.role?.label(locale).orEmpty(),
    )
}

@Composable
fun MainScaffold(
    tabs: List<ShellTab>,
    activeRoute: String,
    user: ShellUserSummary,
    onSelectTab: (String) -> Unit,
    onOpenProfile: () -> Unit,
    onOpenSessions: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
    onExportMyData: (() -> Unit)? = null,
    mobileTitleRes: StringResource? = null,
    mobileTitleIcon: ImageVector? = null,
    onPrimaryAction: (() -> Unit)? = null,
    content: @Composable (isCompact: Boolean) -> Unit,
) {
    var showMoreSheet by remember { mutableStateOf(false) }

    BoxWithConstraints(modifier = modifier.fillMaxSize().background(TabalaColors.White)) {
        val isCompact = maxWidth < COMPACT_BREAKPOINT
        val activeTab = tabs.firstOrNull { it.route == activeRoute }
        val mobilePrimaryTabs = remember(tabs) { selectMobilePrimaryTabs(tabs) }
        val mobileSecondaryTabs = remember(tabs, mobilePrimaryTabs) {
            val primaryRoutes = mobilePrimaryTabs.map { it.route }.toSet()
            tabs.filterNot { it.route in primaryRoutes }
        }

        if (showMoreSheet) {
            MobileMoreSheet(
                secondaryTabs = mobileSecondaryTabs,
                activeRoute = activeRoute,
                onSelectTab = { route ->
                    showMoreSheet = false
                    onSelectTab(route)
                },
                onOpenProfile = {
                    showMoreSheet = false
                    onOpenProfile()
                },
                onOpenSessions = {
                    showMoreSheet = false
                    onOpenSessions()
                },
                onExportMyData = onExportMyData?.let { action ->
                    {
                        showMoreSheet = false
                        action()
                    }
                },
                onLogout = {
                    showMoreSheet = false
                    onLogout()
                },
                onDismiss = { showMoreSheet = false },
            )
        }

        Scaffold(
            containerColor = TabalaColors.White,
            topBar = {
                if (isCompact) {
                    MobileTopBar(
                        title = mobileTitleRes?.let { stringResource(it) }
                            ?: activeTab?.let { stringResource(it.labelRes) }
                            ?: stringResource(Res.string.app_name),
                        titleIcon = mobileTitleIcon ?: activeTab?.icon,
                        user = user,
                        onOpenProfile = onOpenProfile,
                        onOpenSessions = onOpenSessions,
                        onExportMyData = onExportMyData,
                        onLogout = onLogout,
                    )
                } else {
                    DesktopTopBar(
                        tabs = tabs,
                        activeRoute = activeRoute,
                        user = user,
                        onSelectTab = onSelectTab,
                        onOpenProfile = onOpenProfile,
                        onOpenSessions = onOpenSessions,
                        onExportMyData = onExportMyData,
                        onLogout = onLogout,
                    )
                }
            },
            bottomBar = {
                if (isCompact && tabs.isNotEmpty()) {
                    MobileBottomBar(
                        primaryTabs = mobilePrimaryTabs,
                        activeRoute = activeRoute,
                        isMoreActive = mobileSecondaryTabs.any { it.route == activeRoute },
                        onSelectTab = onSelectTab,
                        onOpenMore = { showMoreSheet = true },
                    )
                }
            },
            floatingActionButton = {
                if (isCompact && onPrimaryAction != null) {
                    FloatingActionButton(
                        onClick = onPrimaryAction,
                        containerColor = TabalaColors.Red,
                        contentColor = TabalaColors.White,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.size(52.dp),
                    ) {
                        Icon(
                            imageVector = TabalaIcons.Add,
                            contentDescription = stringResource(Res.string.cd_primary_action),
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = MAX_CONTENT_WIDTH)
                        .padding(
                            horizontal = if (isCompact) 16.dp else 24.dp,
                            vertical = if (isCompact) 16.dp else 24.dp,
                        ),
                ) {
                    content(isCompact)
                }
            }
        }
    }
}

private fun selectMobilePrimaryTabs(tabs: List<ShellTab>): List<ShellTab> {
    val preferred = MOBILE_PREFERRED_PRIMARY_ROUTES.mapNotNull { route ->
        tabs.firstOrNull { it.route == route }
    }
    if (preferred.size >= MOBILE_PRIMARY_TAB_LIMIT) {
        return preferred.take(MOBILE_PRIMARY_TAB_LIMIT)
    }
    val remaining = tabs.filterNot { tab -> preferred.any { it.route == tab.route } }
    return (preferred + remaining).take(MOBILE_PRIMARY_TAB_LIMIT)
}

@Composable
private fun DesktopTopBar(
    tabs: List<ShellTab>,
    activeRoute: String,
    user: ShellUserSummary,
    onSelectTab: (String) -> Unit,
    onOpenProfile: () -> Unit,
    onOpenSessions: () -> Unit,
    onExportMyData: (() -> Unit)?,
    onLogout: () -> Unit,
) {
    var showUserMenu by remember { mutableStateOf(false) }

    Surface(
        color = TabalaColors.Red,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth().height(DESKTOP_BAR_HEIGHT),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = MAX_CONTENT_WIDTH)
                    .padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                // Brand crest + title
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { tabs.firstOrNull()?.let { onSelectTab(it.route) } }
                        .padding(end = 12.dp, top = 4.dp, bottom = 4.dp),
                ) {
                    Image(
                        painter = painterResource(Res.drawable.tabala_crest),
                        contentDescription = stringResource(Res.string.cd_crest),
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(TabalaColors.Yellow),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = stringResource(Res.string.app_name),
                            color = TabalaColors.White,
                            style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp),
                            maxLines = 1,
                        )
                        Text(
                            text = stringResource(Res.string.app_subtitle),
                            color = TabalaColors.White.copy(alpha = 0.85f),
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            maxLines = 1,
                        )
                    }
                }

                // Centered horizontal tabs
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    tabs.forEach { tab ->
                        DesktopNavTab(
                            tab = tab,
                            selected = tab.route == activeRoute,
                            onClick = { onSelectTab(tab.route) },
                        )
                    }
                }

                // Right navy user pill with elevated dropdown popup
                Box {
                    Surface(
                        onClick = { showUserMenu = true },
                        color = TabalaColors.NavyPill,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, TabalaColors.White.copy(alpha = 0.14f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(TabalaColors.NavyAvatar),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = user.initials,
                                    color = TabalaColors.White,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.widthIn(max = 150.dp)) {
                                Text(
                                    text = user.displayName,
                                    color = TabalaColors.White,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (user.roleLabel.isNotBlank()) {
                                    Text(
                                        text = user.roleLabel,
                                        color = TabalaColors.White.copy(alpha = 0.75f),
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                imageVector = TabalaIcons.ChevronDown,
                                contentDescription = stringResource(Res.string.cd_user_menu),
                                tint = TabalaColors.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }

                    UserDropdownMenu(
                        expanded = showUserMenu,
                        user = user,
                        onDismiss = { showUserMenu = false },
                        onOpenProfile = {
                            showUserMenu = false
                            onOpenProfile()
                        },
                        onOpenSessions = {
                            showUserMenu = false
                            onOpenSessions()
                        },
                        onExportMyData = onExportMyData?.let { action ->
                            {
                                showUserMenu = false
                                action()
                            }
                        },
                        onLogout = {
                            showUserMenu = false
                            onLogout()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DesktopNavTab(
    tab: ShellTab,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val contentColor = if (selected) TabalaColors.Yellow else TabalaColors.White.copy(alpha = 0.9f)
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = tab.icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(tab.labelRes),
                color = contentColor,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                ),
                maxLines = 1,
            )
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(ACTIVE_INDICATOR_HEIGHT)
                    .background(TabalaColors.Yellow),
            )
        }
    }
}

@Composable
private fun MobileTopBar(
    title: String,
    titleIcon: ImageVector?,
    user: ShellUserSummary,
    onOpenProfile: () -> Unit,
    onOpenSessions: () -> Unit,
    onExportMyData: (() -> Unit)?,
    onLogout: () -> Unit,
) {
    var showUserMenu by remember { mutableStateOf(false) }

    Surface(
        color = TabalaColors.Red,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth().height(MOBILE_BAR_HEIGHT),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
        ) {
            Row(
                modifier = Modifier.align(Alignment.CenterStart),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Image(
                    painter = painterResource(Res.drawable.tabala_crest),
                    contentDescription = stringResource(Res.string.cd_crest),
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(TabalaColors.Yellow),
                )
                Box {
                    val menuLabel = stringResource(Res.string.cd_user_menu)
                    Surface(
                        onClick = { showUserMenu = true },
                        color = TabalaColors.NavyPill,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.size(34.dp).semantics { contentDescription = menuLabel },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = user.initials,
                                color = TabalaColors.White,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            )
                        }
                    }

                    UserDropdownMenu(
                        expanded = showUserMenu,
                        user = user,
                        onDismiss = { showUserMenu = false },
                        onOpenProfile = {
                            showUserMenu = false
                            onOpenProfile()
                        },
                        onOpenSessions = {
                            showUserMenu = false
                            onOpenSessions()
                        },
                        onExportMyData = onExportMyData?.let { action ->
                            {
                                showUserMenu = false
                                action()
                            }
                        },
                        onLogout = {
                            showUserMenu = false
                            onLogout()
                        },
                    )
                }
            }

            Row(
                modifier = Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (titleIcon != null) {
                    Icon(
                        imageVector = titleIcon,
                        contentDescription = null,
                        tint = TabalaColors.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Text(
                    text = title,
                    color = TabalaColors.White,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MobileBottomBar(
    primaryTabs: List<ShellTab>,
    activeRoute: String,
    isMoreActive: Boolean,
    onSelectTab: (String) -> Unit,
    onOpenMore: () -> Unit,
) {
    Surface(
        color = TabalaColors.White,
        shadowElevation = 4.dp,
        modifier = Modifier.fillMaxWidth().height(MOBILE_BOTTOM_BAR_HEIGHT),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            HorizontalDivider(color = TabalaColors.BorderLight, thickness = 1.dp)
            Row(modifier = Modifier.fillMaxSize()) {
                primaryTabs.forEach { tab ->
                    MobileBottomTab(
                        label = stringResource(tab.labelRes),
                        icon = tab.icon,
                        selected = tab.route == activeRoute,
                        onClick = { onSelectTab(tab.route) },
                        modifier = Modifier.weight(1f),
                    )
                }
                MobileBottomTab(
                    label = stringResource(Res.string.nav_more),
                    icon = TabalaIcons.Menu,
                    selected = isMoreActive,
                    onClick = onOpenMore,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun MobileBottomTab(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tint = if (selected) TabalaColors.Red else TabalaColors.InkSecondary
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clickable(onClick = onClick),
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(0.55f)
                    .height(ACTIVE_INDICATOR_HEIGHT)
                    .background(TabalaColors.Red),
            )
        }
        Column(
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = label,
                color = tint,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    letterSpacing = 0.sp,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun UserDropdownMenu(
    expanded: Boolean,
    user: ShellUserSummary,
    onDismiss: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenSessions: () -> Unit,
    onExportMyData: (() -> Unit)?,
    onLogout: () -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = TabalaColors.White,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, TabalaColors.BorderLight),
        modifier = Modifier.widthIn(min = 220.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text(
                text = user.displayName,
                style = MaterialTheme.typography.titleSmall,
                color = TabalaColors.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!user.email.isNullOrBlank()) {
                Text(
                    text = user.email,
                    style = MaterialTheme.typography.bodySmall,
                    color = TabalaColors.InkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        HorizontalDivider(color = TabalaColors.BorderLight)
        DropdownMenuItem(
            text = { Text(stringResource(Res.string.user_menu_profile), color = TabalaColors.Black) },
            leadingIcon = {
                Icon(
                    imageVector = TabalaIcons.Person,
                    contentDescription = null,
                    tint = TabalaColors.InkSecondary,
                    modifier = Modifier.size(18.dp),
                )
            },
            onClick = onOpenProfile,
        )
        DropdownMenuItem(
            text = { Text(stringResource(Res.string.user_menu_sessions), color = TabalaColors.Black) },
            leadingIcon = {
                Icon(
                    imageVector = TabalaIcons.Devices,
                    contentDescription = null,
                    tint = TabalaColors.InkSecondary,
                    modifier = Modifier.size(18.dp),
                )
            },
            onClick = onOpenSessions,
        )
        if (onExportMyData != null) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.user_menu_my_data), color = TabalaColors.Black) },
                leadingIcon = {
                    Icon(
                        imageVector = TabalaIcons.Download,
                        contentDescription = null,
                        tint = TabalaColors.InkSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                },
                onClick = onExportMyData,
            )
        }
        UserLanguageSelector(onDismiss)
        HorizontalDivider(color = TabalaColors.BorderLight)
        DropdownMenuItem(
            text = {
                Text(
                    text = stringResource(Res.string.user_menu_logout),
                    color = TabalaColors.Red,
                    fontWeight = FontWeight.Medium,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = TabalaIcons.Logout,
                    contentDescription = null,
                    tint = TabalaColors.Red,
                    modifier = Modifier.size(18.dp),
                )
            },
            onClick = onLogout,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MobileMoreSheet(
    secondaryTabs: List<ShellTab>,
    activeRoute: String,
    onSelectTab: (String) -> Unit,
    onOpenProfile: () -> Unit,
    onOpenSessions: () -> Unit,
    onExportMyData: (() -> Unit)?,
    onLogout: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = TabalaColors.White,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            secondaryTabs.forEach { tab ->
                val selected = tab.route == activeRoute
                MobileSheetRow(
                    label = stringResource(tab.labelRes),
                    icon = tab.icon,
                    tint = if (selected) TabalaColors.Red else TabalaColors.Black,
                    backgroundColor = if (selected) TabalaColors.RedSoft else Color.Transparent,
                    onClick = { onSelectTab(tab.route) },
                )
            }
            if (secondaryTabs.isNotEmpty()) {
                HorizontalDivider(
                    color = TabalaColors.BorderLight,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
            MobileSheetRow(
                label = stringResource(Res.string.user_menu_profile),
                icon = TabalaIcons.Person,
                tint = TabalaColors.Black,
                onClick = onOpenProfile,
            )
            MobileSheetRow(
                label = stringResource(Res.string.user_menu_sessions),
                icon = TabalaIcons.Devices,
                tint = TabalaColors.Black,
                onClick = onOpenSessions,
            )
            if (onExportMyData != null) {
                MobileSheetRow(
                    label = stringResource(Res.string.user_menu_my_data),
                    icon = TabalaIcons.Download,
                    tint = TabalaColors.Black,
                    onClick = onExportMyData,
                )
            }
            UserLanguageSelector(onDismiss)
            MobileSheetRow(
                label = stringResource(Res.string.user_menu_logout),
                icon = TabalaIcons.Logout,
                tint = TabalaColors.Red,
                onClick = onLogout,
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun MobileSheetRow(
    label: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
    backgroundColor: Color = Color.Transparent,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(backgroundColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            color = tint,
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

@Preview
@Composable
private fun MainScaffoldPreview() {
    TabalaTheme {
        MainScaffold(
            tabs = listOf(
                ShellTab(ShellRoutes.CALENDAR, Res.string.nav_calendar, TabalaIcons.Calendar),
                ShellTab(ShellRoutes.CONTRACTS, Res.string.nav_contracts, TabalaIcons.Contracts),
                ShellTab(ShellRoutes.MEMBERS, Res.string.nav_members, TabalaIcons.Members),
                ShellTab(ShellRoutes.ORG_CHART, Res.string.nav_org_chart, TabalaIcons.OrgChart),
            ),
            activeRoute = ShellRoutes.CALENDAR,
            user = ShellUserSummary(
                displayName = "Toni Pastor",
                initials = "TP",
                email = "toni@exemple.com",
                roleLabel = "Junta",
            ),
            onSelectTab = {},
            onOpenProfile = {},
            onOpenSessions = {},
            onLogout = {},
            onPrimaryAction = {},
        ) {
            Text("Preview content")
        }
    }
}
