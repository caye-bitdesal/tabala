package com.bitdesal.tabala.api

import com.bitdesal.tabala.model.enums.AccountRole

object Permission {
    const val ORG_CHART_READ = "org-chart:read"
    const val EVENTS_READ = "events:read"
    const val EVENTS_WRITE = "events:write"
    const val CONTRACTS_READ = "contracts:read"
    const val CONTRACTS_WRITE = "contracts:write"
    const val INVENTORY_READ = "inventory:read"
    const val INVENTORY_WRITE = "inventory:write"
    const val USERS_READ = "users:read"
    const val USERS_WRITE = "users:write"
    const val FIGURES_READ = "figures:read"
    const val FIGURES_WRITE = "figures:write"
    const val POSITION_TYPES_WRITE = "position-types:write"
    const val DOCUMENTS_READ = "documents:read"
    const val DOCUMENTS_WRITE = "documents:write"
    const val GROUPS_READ = "groups:read"
    const val GROUPS_WRITE = "groups:write"
    const val ACHIEVEMENTS_WRITE = "achievements:write"
    const val ATTENDANCE_WRITE = "attendance:write"
    const val ACCOUNTS_ADMIN = "accounts:admin"
    const val CONFIG_WRITE = "config:write"

    val ALL: Set<String> = setOf(
        ORG_CHART_READ,
        EVENTS_READ,
        EVENTS_WRITE,
        CONTRACTS_READ,
        CONTRACTS_WRITE,
        INVENTORY_READ,
        INVENTORY_WRITE,
        USERS_READ,
        USERS_WRITE,
        FIGURES_READ,
        FIGURES_WRITE,
        POSITION_TYPES_WRITE,
        DOCUMENTS_READ,
        DOCUMENTS_WRITE,
        GROUPS_READ,
        GROUPS_WRITE,
        ACHIEVEMENTS_WRITE,
        ATTENDANCE_WRITE,
        ACCOUNTS_ADMIN,
        CONFIG_WRITE,
    )
}

private val MEMBER_PERMISSIONS: Set<String> = setOf(
    Permission.ORG_CHART_READ,
    Permission.EVENTS_READ,
    Permission.FIGURES_READ,
    Permission.GROUPS_READ,
)

private val TECHNICAL_PERMISSIONS: Set<String> = MEMBER_PERMISSIONS + setOf(
    Permission.EVENTS_WRITE,
    Permission.USERS_READ,
    Permission.FIGURES_WRITE,
    Permission.POSITION_TYPES_WRITE,
    Permission.ACHIEVEMENTS_WRITE,
    Permission.ATTENDANCE_WRITE,
)

private val BOARD_PERMISSIONS: Set<String> = MEMBER_PERMISSIONS + setOf(
    Permission.EVENTS_WRITE,
    Permission.CONTRACTS_READ,
    Permission.CONTRACTS_WRITE,
    Permission.INVENTORY_READ,
    Permission.INVENTORY_WRITE,
    Permission.USERS_READ,
    Permission.USERS_WRITE,
    Permission.FIGURES_WRITE,
    Permission.DOCUMENTS_READ,
    Permission.DOCUMENTS_WRITE,
    Permission.GROUPS_WRITE,
    Permission.ACHIEVEMENTS_WRITE,
    Permission.ATTENDANCE_WRITE,
    Permission.CONFIG_WRITE,
)

fun permissionsForRole(role: AccountRole): Set<String> = when (role) {
    AccountRole.MEMBER -> MEMBER_PERMISSIONS
    AccountRole.TECHNICAL -> TECHNICAL_PERMISSIONS
    AccountRole.BOARD -> BOARD_PERMISSIONS
    AccountRole.ADMIN -> Permission.ALL
}
