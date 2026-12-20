package com.bitdesal.tabala.feature.inventory

import com.bitdesal.tabala.api.MoneyCents
import com.bitdesal.tabala.api.Permission
import com.bitdesal.tabala.model.FileRef
import com.bitdesal.tabala.model.InventoryItem
import com.bitdesal.tabala.model.InventoryItemCreate
import com.bitdesal.tabala.model.InventorySellRequest
import com.bitdesal.tabala.model.InventorySummary
import com.bitdesal.tabala.model.InventoryVariant
import com.bitdesal.tabala.model.enums.InventoryCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class InventoryViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val now = Instant.parse("2026-01-01T00:00:00Z")

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `adjust updates variant count and summary`() = runTest(dispatcher) {
        val repo = FakeInventoryRepository(item(quantity = 5))
        val vm = InventoryViewModel(repo, setOf(Permission.INVENTORY_WRITE), today = { LocalDate.parse("2026-04-01") })
        advanceUntilIdle()
        assertEquals(5, vm.state.value.items.single().variants.single().quantity)
        assertEquals(5, vm.state.value.summary.merchUnits)

        vm.adjust("shirt", "M", -1)
        advanceUntilIdle()

        val updated = vm.state.value.items.single()
        assertEquals(4, updated.variants.single().quantity)
        assertEquals(4, updated.totalQuantity)
        assertEquals(4, vm.state.value.summary.merchUnits)
        assertEquals(MoneyCents(4_000), vm.state.value.summary.merchSaleValue)
    }

    @Test
    fun `kpi and search filters narrow the visible list`() {
        val merch = item(quantity = 2).copy(id = "merch", lowStock = false, lastCountedAt = LocalDate.parse("2026-01-01"))
        val low = item(quantity = 0).copy(id = "low", lowStock = true, lastCountedAt = LocalDate.parse("2026-01-01"))
        val pending = item(quantity = 3).copy(id = "pending", name = "Cordes", category = InventoryCategory.TECHNICAL)
        val filters = InventoryFilters(kpi = InventoryKpi.LOW_STOCK, search = "shirt")
        assertEquals(listOf("low"), listOf(merch, low, pending).filter(filters::matches).map { it.id })
        assertEquals(listOf("pending"), listOf(merch, low, pending).filter(InventoryFilters(search = "cord")::matches).map { it.id })
    }

    private fun item(quantity: Int) = InventoryItem(
        id = "shirt",
        name = "Shirt",
        category = InventoryCategory.MERCH,
        variants = listOf(InventoryVariant("M", quantity, minStock = 1)),
        totalQuantity = quantity,
        lowStock = quantity <= 1,
        forSale = true,
        salePrice = MoneyCents(1_000),
        version = 1,
        createdAt = now,
        updatedAt = now,
    )

    private class FakeInventoryRepository(initial: InventoryItem) : InventoryRepository {
        private var current = initial

        override suspend fun items(): List<InventoryItem> = listOf(current)

        override suspend fun summary(): InventorySummary = InventorySummary(
            itemCount = 1,
            merchUnits = current.totalQuantity,
            merchSaleValue = MoneyCents(current.totalQuantity * 1_000L),
            lowStockCount = if (current.lowStock) 1 else 0,
            uncountedCount = if (current.lastCountedAt == null) 1 else 0,
        )

        override suspend fun adjust(id: String, variant: String, delta: Int): InventoryItem {
            val variants = current.variants.map { row ->
                if (row.label == variant) row.copy(quantity = row.quantity + delta) else row
            }
            current = current.copy(
                variants = variants,
                totalQuantity = variants.sumOf { it.quantity },
                lowStock = variants.any { it.quantity <= it.minStock },
                version = current.version + 1,
            )
            return current
        }

        override suspend fun save(original: InventoryItem?, input: InventoryItemCreate): InventoryItem = current
        override suspend fun sell(id: String, request: InventorySellRequest): InventoryItem = current
        override suspend fun markCounted(item: InventoryItem, day: LocalDate): InventoryItem = current
        override suspend fun changeImage(id: String, image: InventoryImage?) = Unit
        override suspend fun image(file: FileRef): ByteArray = byteArrayOf()
        override suspend fun archive(id: String) = Unit
    }
}
