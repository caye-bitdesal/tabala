package com.bitdesal.tabala.feature.contracts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.MoneyCents
import com.bitdesal.tabala.api.Permission
import com.bitdesal.tabala.api.client.ApiClientException
import com.bitdesal.tabala.api.client.ContractQuery
import com.bitdesal.tabala.model.Contract
import com.bitdesal.tabala.model.ContractCreate
import com.bitdesal.tabala.model.ContractStatusSummary
import com.bitdesal.tabala.model.ContractSummary
import com.bitdesal.tabala.model.CreateEventFromContractRequest
import com.bitdesal.tabala.model.DipuCatalogSummary
import com.bitdesal.tabala.model.enums.ContractStatus
import com.bitdesal.tabala.model.enums.ContractType
import com.bitdesal.tabala.util.DateTimeFormat
import com.bitdesal.tabala.validation.ContractValidator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlin.time.Clock
import kotlin.time.Instant

enum class ContractError { CONFLICT, ALREADY_LINKED, INVALID, FAILED }

sealed interface PendingContractChange {
    data class Save(val original: Contract?, val input: ContractCreate) : PendingContractChange
    data class Advance(val contract: Contract) : PendingContractChange
}

sealed interface ContractPrompt {
    data class DipuConfirm(val pending: PendingContractChange) : ContractPrompt
    data class EventDate(val contractId: String) : ContractPrompt
}

data class ContractColumn(val status: ContractStatus, val contracts: List<Contract>)

data class ContractsUiState(
    val canEdit: Boolean,
    val canHardDelete: Boolean,
    val contracts: List<Contract> = emptyList(),
    val summary: ContractSummary = emptyContractSummary(),
    val filters: ContractsFilters,
    val mode: ContractsViewMode = ContractsViewMode.BOARD,
    val selectedId: String? = null,
    val prompt: ContractPrompt? = null,
    val busy: Boolean = false,
    val error: ContractError? = null,
    val linkedEventId: String? = null,
    val closeRequested: Boolean = false,
) {
    val visible: List<Contract> get() = contracts.filter { it.matches(filters) }.sortedFor(filters)
    val columns: List<ContractColumn>
        get() = (CONTRACT_PIPELINE + ContractStatus.DISCARDED).map { status ->
            ContractColumn(status, visible.filter { it.status == status })
        }
    val selected: Contract? get() = contracts.firstOrNull { it.id == selectedId }
}

fun emptyContractSummary(limit: Int = 5) = ContractSummary(
    confirmedIncome = MoneyCents.ZERO,
    openCount = 0,
    openAmount = MoneyCents.ZERO,
    pendingPaymentAmount = MoneyCents.ZERO,
    overdueCount = 0,
    dipuCatalog = DipuCatalogSummary(confirmed = 0, limit = limit, total = 0),
    byStatus = ContractStatus.entries.associateWith { ContractStatusSummary(0, MoneyCents.ZERO) },
)

class ContractsViewModel(
    private val repository: ContractsRepository,
    permissions: Collection<String>,
    private val today: () -> LocalDate = { DateTimeFormat.toMadridLocalDateTime(Clock.System.now()).date },
) : ViewModel() {
    private val mutable = MutableStateFlow(
        ContractsUiState(
            canEdit = Permission.CONTRACTS_WRITE in permissions,
            canHardDelete = Permission.ACCOUNTS_ADMIN in permissions,
            filters = ContractsFilters(year = today().year),
        ),
    )
    val state = mutable.asStateFlow()
    private var loading: Job? = null

    init {
        refresh()
    }

    fun refresh() = runOperation { reload() }

    fun showBoard() = mutable.update { it.copy(mode = ContractsViewMode.BOARD) }

    fun showTable() = mutable.update { it.copy(mode = ContractsViewMode.TABLE) }

    fun updateFilters(filters: ContractsFilters) {
        val previous = state.value.filters
        mutable.update { it.copy(filters = filters) }
        val reload = previous.year != filters.year ||
            previous.type != filters.type ||
            previous.ownerId != filters.ownerId ||
            previous.archived != filters.archived ||
            previous.overdueOnly != filters.overdueOnly ||
            previous.query != filters.query ||
            previous.sort != filters.sort ||
            previous.sortDescending != filters.sortDescending
        if (reload) refresh()
    }

    fun selectKpi(kpi: ContractKpi) {
        val next = if (state.value.filters.kpi == kpi) null else kpi
        mutable.update { it.copy(filters = it.filters.copy(kpi = next)) }
    }

    fun select(id: String?) {
        mutable.update { it.copy(selectedId = id, linkedEventId = null) }
        if (id == null || state.value.contracts.any { it.id == id }) return
        viewModelScope.launch {
            try {
                val contract = repository.get(id)
                mutable.update { current ->
                    if (current.selectedId != id || current.contracts.any { it.id == contract.id }) {
                        current
                    } else {
                        current.copy(contracts = listOf(contract) + current.contracts)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (state.value.selectedId == id) mutable.update { it.copy(error = ContractError.FAILED) }
            }
        }
    }

    fun clearError() = mutable.update { it.copy(error = null) }

    fun dismissPrompt() = mutable.update { it.copy(prompt = null) }

    fun consumeClose() = mutable.update { it.copy(closeRequested = false) }

    fun save(original: Contract?, input: ContractCreate, bypassDipu: Boolean = false) {
        if (!state.value.canEdit) return
        if (!ContractValidator.validateCreate(input).isValid) {
            mutable.update { it.copy(error = ContractError.INVALID) }
            return
        }
        val pending = PendingContractChange.Save(original, input)
        if (!bypassDipu && blocksOnDipu(pending, input.type, input.status, original?.status)) return
        runOperation {
            repository.save(original, input)
            reload()
            mutable.update { it.copy(closeRequested = true, prompt = null) }
        }
    }

    fun advance(contract: Contract, bypassDipu: Boolean = false) {
        if (!state.value.canEdit) return
        val next = nextContractStatus(contract.status) ?: run {
            mutable.update { it.copy(error = ContractError.INVALID) }
            return
        }
        val pending = PendingContractChange.Advance(contract)
        if (!bypassDipu && blocksOnDipu(pending, contract.type, next, contract.status)) return
        runOperation {
            repository.advance(contract)
            reload()
            mutable.update { it.copy(prompt = null) }
        }
    }

    fun confirmDipu() {
        val pending = (state.value.prompt as? ContractPrompt.DipuConfirm)?.pending ?: return
        mutable.update { it.copy(prompt = null) }
        when (pending) {
            is PendingContractChange.Save -> save(pending.original, pending.input, bypassDipu = true)
            is PendingContractChange.Advance -> advance(pending.contract, bypassDipu = true)
        }
    }

    fun createEvent(contract: Contract) {
        if (!state.value.canEdit) return
        if (contract.eventId != null) {
            mutable.update { it.copy(error = ContractError.ALREADY_LINKED) }
            return
        }
        if (contract.performanceDate == null) {
            mutable.update { it.copy(prompt = ContractPrompt.EventDate(contract.id)) }
            return
        }
        submitEvent(contract.id, CreateEventFromContractRequest())
    }

    fun submitEventDate(contractId: String, date: Instant, endDate: Instant?, allDay: Boolean) {
        if (!state.value.canEdit) return
        mutable.update { it.copy(prompt = null) }
        submitEvent(contractId, CreateEventFromContractRequest(date = date, endDate = endDate, allDay = allDay))
    }

    fun archive(id: String) {
        if (!state.value.canEdit) return
        runOperation {
            repository.archive(id)
            reload()
        }
    }

    fun hardDelete(id: String) {
        if (!state.value.canHardDelete) return
        runOperation {
            repository.hardDelete(id)
            mutable.update { it.copy(selectedId = null) }
            reload()
        }
    }

    private fun blocksOnDipu(
        pending: PendingContractChange,
        type: ContractType,
        nextStatus: ContractStatus,
        previousStatus: ContractStatus?,
    ): Boolean {
        val dipu = state.value.summary.dipuCatalog
        if (!needsDipuConfirmation(dipu.confirmed, dipu.limit, type, nextStatus, previousStatus)) return false
        mutable.update { it.copy(prompt = ContractPrompt.DipuConfirm(pending)) }
        return true
    }

    private fun submitEvent(contractId: String, request: CreateEventFromContractRequest) = runOperation {
        val created = repository.createEvent(contractId, request)
        reload()
        mutable.update { it.copy(linkedEventId = created.event.id, prompt = null) }
    }

    private suspend fun reload() {
        val filters = state.value.filters
        val contracts = repository.list(
            ContractQuery(
                type = filters.type,
                ownerId = filters.ownerId,
                overdue = if (filters.overdueOnly) true else null,
                archived = filters.archived,
                year = filters.year,
                q = filters.query,
                sort = filters.sort.apiValue(filters.sortDescending),
            ),
        )
        val summary = repository.summary(filters.year)
        mutable.update { current ->
            val selected = current.selectedId?.let { selectedId ->
                current.contracts.firstOrNull { it.id == selectedId }
            }
            val merged = if (selected != null && contracts.none { it.id == selected.id }) {
                listOf(selected) + contracts
            } else {
                contracts
            }
            current.copy(contracts = merged, summary = summary)
        }
    }

    private fun runOperation(action: suspend () -> Unit) {
        if (state.value.busy) return
        mutable.update { it.copy(busy = true, error = null) }
        loading = viewModelScope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val code = (error as? ApiClientException)?.errorResponse?.code
                if (code == ErrorCodes.VERSION_CONFLICT) {
                    try {
                        reload()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // Keep the conflict error when the refresh fails.
                    }
                }
                val mapped = when (code) {
                    ErrorCodes.VERSION_CONFLICT -> ContractError.CONFLICT
                    ErrorCodes.ALREADY_EXISTS -> ContractError.ALREADY_LINKED
                    ErrorCodes.VALIDATION_FAILED -> ContractError.INVALID
                    else -> ContractError.FAILED
                }
                mutable.update { it.copy(error = mapped) }
            } finally {
                if (isActive) mutable.update { it.copy(busy = false) }
            }
        }
    }
}
