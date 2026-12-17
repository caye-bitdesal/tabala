package com.bitdesal.tabala.feature.inventory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.MoneyCents
import com.bitdesal.tabala.api.Permission
import com.bitdesal.tabala.api.client.ApiClientException
import com.bitdesal.tabala.model.InventoryItem
import com.bitdesal.tabala.model.InventoryItemCreate
import com.bitdesal.tabala.model.InventorySellRequest
import com.bitdesal.tabala.model.InventorySummary
import com.bitdesal.tabala.model.enums.InventoryCategory
import com.bitdesal.tabala.util.DateTimeFormat
import com.bitdesal.tabala.validation.InventoryValidator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlin.time.Clock

enum class InventoryKpi { ARTICLES, MERCH_UNITS, MERCH_VALUE, LOW_STOCK, UNCOUNTED }

enum class InventoryStockStatus { LOW, OK, UNCOUNTED }

enum class InventoryError { CONFLICT, INVALID, FAILED }

data class InventoryFilters(
    val kpi: InventoryKpi = InventoryKpi.ARTICLES,
    val search: String = "",
    val category: InventoryCategory? = null,
    val status: InventoryStockStatus? = null,
) {
    fun matches(item: InventoryItem): Boolean {
        val kpiMatches = when (kpi) {
            InventoryKpi.ARTICLES -> true
            InventoryKpi.MERCH_UNITS, InventoryKpi.MERCH_VALUE -> item.category == InventoryCategory.MERCH
            InventoryKpi.LOW_STOCK -> item.lowStock
            InventoryKpi.UNCOUNTED -> item.lastCountedAt == null
        }
        if (!kpiMatches || (category != null && item.category != category) || (status != null && item.stockStatus() != status)) {
            return false
        }
        val query = search.trim()
        if (query.isEmpty()) return true
        return listOfNotNull(item.name, item.description, item.supplier, item.storageLocation)
            .any { it.contains(query, ignoreCase = true) }
    }
}

fun InventoryItem.stockStatus(): InventoryStockStatus = when {
    lastCountedAt == null -> InventoryStockStatus.UNCOUNTED
    lowStock -> InventoryStockStatus.LOW
    else -> InventoryStockStatus.OK
}

data class InventoryUiState(
    val canEdit: Boolean,
    val items: List<InventoryItem> = emptyList(),
    val summary: InventorySummary = InventorySummary(0, 0, MoneyCents.ZERO, 0, 0),
    val filters: InventoryFilters = InventoryFilters(),
    val busy: Boolean = false,
    val error: InventoryError? = null,
    val closeRequested: Boolean = false,
) {
    val visibleItems: List<InventoryItem> get() = items.filter(filters::matches)
}

class InventoryViewModel(
    private val repository: InventoryRepository,
    permissions: Collection<String>,
    private val today: () -> LocalDate = { DateTimeFormat.toMadridLocalDateTime(Clock.System.now()).date },
) : ViewModel() {
    private val mutable = MutableStateFlow(InventoryUiState(canEdit = Permission.INVENTORY_WRITE in permissions))
    val state = mutable.asStateFlow()
    private var loading: Job? = null

    init {
        refresh()
    }

    fun refresh() = runOperation { reload() }

    fun filter(filters: InventoryFilters) = mutable.update { it.copy(filters = filters) }

    fun clearError() = mutable.update { it.copy(error = null) }

    fun invalid() = mutable.update { it.copy(error = InventoryError.INVALID) }

    fun consumeClose() = mutable.update { it.copy(closeRequested = false) }

    fun adjust(id: String, variant: String, delta: Int) {
        if (!state.value.canEdit || delta == 0) return
        runOperation {
            val updated = repository.adjust(id, variant, delta)
            publish(updated, repository.summary())
        }
    }

    fun sell(id: String, request: InventorySellRequest) {
        if (!state.value.canEdit) return
        val errors = InventoryValidator.validateSell(request)
        if (!errors.isValid) {
            mutable.update { it.copy(error = InventoryError.INVALID) }
            return
        }
        runOperation {
            val updated = repository.sell(id, request)
            publish(updated, repository.summary())
            mutable.update { it.copy(closeRequested = true) }
        }
    }

    fun markCounted(item: InventoryItem) {
        if (!state.value.canEdit) return
        runOperation {
            val updated = repository.markCounted(item, today())
            publish(updated, repository.summary())
        }
    }

    fun save(original: InventoryItem?, input: InventoryItemCreate) {
        if (!state.value.canEdit) return
        val errors = InventoryValidator.validateCreate(input)
        if (!errors.isValid) {
            mutable.update { it.copy(error = InventoryError.INVALID) }
            return
        }
        runOperation {
            repository.save(original, input)
            reload()
            mutable.update { it.copy(closeRequested = true) }
        }
    }

    fun changeImage(id: String, image: InventoryImage?) {
        if (!state.value.canEdit) return
        runOperation {
            repository.changeImage(id, image)
            reload()
        }
    }

    suspend fun image(file: com.bitdesal.tabala.model.FileRef): ByteArray = repository.image(file)

    private suspend fun reload() {
        val items = repository.items()
        val summary = repository.summary()
        mutable.update { it.copy(items = items, summary = summary) }
    }

    private fun publish(item: InventoryItem, summary: InventorySummary) {
        mutable.update { state ->
            state.copy(
                items = state.items.map { current -> if (current.id == item.id) item else current },
                summary = summary,
            )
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
                val mapped = when ((error as? ApiClientException)?.errorResponse?.code) {
                    ErrorCodes.VERSION_CONFLICT -> InventoryError.CONFLICT
                    ErrorCodes.VALIDATION_FAILED -> InventoryError.INVALID
                    else -> InventoryError.FAILED
                }
                mutable.update { it.copy(error = mapped) }
            } finally {
                if (isActive) mutable.update { it.copy(busy = false) }
            }
        }
    }
}
