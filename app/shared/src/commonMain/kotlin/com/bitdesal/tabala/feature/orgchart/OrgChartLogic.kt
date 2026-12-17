package com.bitdesal.tabala.feature.orgchart

import com.bitdesal.tabala.model.Area
import com.bitdesal.tabala.model.OrgChartResponse
import com.bitdesal.tabala.model.OrgRole
import com.bitdesal.tabala.model.OrgRoleHolder

data class OrgChartSummary(
    val areaCount: Int = 0,
    val roleCount: Int = 0,
    val vacantCount: Int = 0,
    val peopleWithRolesCount: Int = 0,
)

data class OrgChartPersonMatch(
    val name: String,
    val roleNames: List<String>,
)

data class OrgChartProjection(
    val summary: OrgChartSummary = OrgChartSummary(),
    val visibleAreas: List<Area> = emptyList(),
    val highlightedRoleIds: Set<String> = emptySet(),
    val personMatch: OrgChartPersonMatch? = null,
)

fun projectOrgChart(
    chart: OrgChartResponse?,
    personQuery: String,
    vacantOnly: Boolean,
): OrgChartProjection {
    val areas = chart?.areas.orEmpty()
    val roles = areas.flatMap { it.roles }
    val holders = roles.flatMap { it.holders }
    val summary = OrgChartSummary(
        areaCount = areas.size,
        roleCount = roles.size,
        vacantCount = roles.count { it.vacant },
        peopleWithRolesCount = holders.map { it.id }.distinct().size,
    )
    val person = matchPerson(roles, personQuery)
    val visible = if (vacantOnly) {
        areas.map { area -> area.copy(roles = area.roles.filter { it.vacant }) }
    } else {
        areas
    }
    return OrgChartProjection(
        summary = summary,
        visibleAreas = visible,
        highlightedRoleIds = person?.roleIds.orEmpty(),
        personMatch = person?.let { OrgChartPersonMatch(it.name, it.roleNames) },
    )
}

private data class PersonMatch(val roleIds: Set<String>, val name: String, val roleNames: List<String>)

private fun matchPerson(roles: List<OrgRole>, query: String): PersonMatch? {
    val needle = query.trim()
    if (needle.isEmpty()) return null
    val matches = linkedMapOf<String, OrgRoleHolder>()
    val rolesByHolder = linkedMapOf<String, MutableList<OrgRole>>()
    for (role in roles) {
        for (holder in role.holders) {
            if (!holder.matches(needle)) continue
            if (holder.id !in matches) matches[holder.id] = holder
            rolesByHolder.getOrPut(holder.id) { mutableListOf() }.add(role)
        }
    }
    val person = matches.values.firstOrNull() ?: return null
    val held = rolesByHolder.getValue(person.id)
    return PersonMatch(
        roleIds = held.map { it.id }.toSet(),
        name = person.name,
        roleNames = held.map { it.name },
    )
}

private fun OrgRoleHolder.matches(needle: String): Boolean {
    val fullName = listOfNotNull(name, lastNames).joinToString(" ")
    return listOfNotNull(name, lastNames, nickname, fullName).any { it.contains(needle, ignoreCase = true) }
}
