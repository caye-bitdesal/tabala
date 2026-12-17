package com.bitdesal.tabala.feature.contracts

import com.bitdesal.tabala.model.Contract
import com.bitdesal.tabala.model.enums.ContractStatus
import com.bitdesal.tabala.model.enums.ContractType

enum class ContractsViewMode { BOARD, TABLE }

enum class ContractKpi { CONFIRMED_INCOME, OPEN, PENDING_PAYMENT, DIPU, OVERDUE }

enum class ContractSort { UPDATED_AT, PERFORMANCE_DATE, NEXT_ACTION_AT, AMOUNT, TITLE }

internal val CONTRACT_PIPELINE = listOf(
    ContractStatus.TO_CONTACT,
    ContractStatus.CONTACTED,
    ContractStatus.PROPOSAL_SENT,
    ContractStatus.NEGOTIATING,
    ContractStatus.CONFIRMED,
    ContractStatus.DONE,
    ContractStatus.INVOICED,
    ContractStatus.PAID,
)

internal val CONFIRMED_OR_LATER = setOf(
    ContractStatus.CONFIRMED,
    ContractStatus.DONE,
    ContractStatus.INVOICED,
    ContractStatus.PAID,
)

private val OPEN_STATUSES = setOf(
    ContractStatus.TO_CONTACT,
    ContractStatus.CONTACTED,
    ContractStatus.PROPOSAL_SENT,
    ContractStatus.NEGOTIATING,
)

data class ContractsFilters(
    val kpi: ContractKpi? = null,
    val type: ContractType? = null,
    val ownerId: String? = null,
    val year: Int,
    val overdueOnly: Boolean = false,
    val archived: Boolean = false,
    val query: String = "",
    val sort: ContractSort = ContractSort.UPDATED_AT,
    val sortDescending: Boolean = true,
)

fun nextContractStatus(status: ContractStatus): ContractStatus? {
    val index = CONTRACT_PIPELINE.indexOf(status)
    if (index < 0 || index == CONTRACT_PIPELINE.lastIndex) return null
    return CONTRACT_PIPELINE[index + 1]
}

fun needsDipuConfirmation(
    confirmed: Int,
    limit: Int,
    type: ContractType,
    nextStatus: ContractStatus,
    previousStatus: ContractStatus?,
): Boolean {
    if (type != ContractType.DIPU_CATALOG) return false
    if (nextStatus !in CONFIRMED_OR_LATER) return false
    if (previousStatus != null && previousStatus in CONFIRMED_OR_LATER) return false
    return confirmed >= limit
}

fun Contract.matches(filters: ContractsFilters): Boolean {
    val kpiMatches = when (filters.kpi) {
        null -> true
        ContractKpi.CONFIRMED_INCOME -> status in CONFIRMED_OR_LATER
        ContractKpi.OPEN -> status in OPEN_STATUSES
        ContractKpi.PENDING_PAYMENT -> status == ContractStatus.DONE || status == ContractStatus.INVOICED
        ContractKpi.DIPU -> type == ContractType.DIPU_CATALOG
        ContractKpi.OVERDUE -> overdue
    }
    if (!kpiMatches) return false
    if (filters.type != null && type != filters.type) return false
    if (filters.overdueOnly && !overdue) return false
    val text = filters.query.trim()
    if (text.isEmpty()) return true
    return listOfNotNull(title, client?.name, client?.municipality).any { it.contains(text, ignoreCase = true) }
}

fun List<Contract>.sortedFor(filters: ContractsFilters): List<Contract> = sortedWith { left, right ->
    val primary = when (filters.sort) {
        ContractSort.UPDATED_AT -> compareValues(left.updatedAt, right.updatedAt)
        ContractSort.PERFORMANCE_DATE -> compareValues(left.performanceDate, right.performanceDate)
        ContractSort.NEXT_ACTION_AT -> compareValues(left.nextActionAt, right.nextActionAt)
        ContractSort.AMOUNT -> compareValues(left.amount?.cents, right.amount?.cents)
        ContractSort.TITLE -> left.title.compareTo(right.title, ignoreCase = true)
    }
    if (filters.sortDescending) -primary else primary
}

fun ContractSort.apiValue(descending: Boolean): String {
    val key = when (this) {
        ContractSort.UPDATED_AT -> "updatedAt"
        ContractSort.PERFORMANCE_DATE -> "performanceDate"
        ContractSort.NEXT_ACTION_AT -> "nextActionAt"
        ContractSort.AMOUNT -> "amount"
        ContractSort.TITLE -> "title"
    }
    return if (descending) "-$key" else key
}
