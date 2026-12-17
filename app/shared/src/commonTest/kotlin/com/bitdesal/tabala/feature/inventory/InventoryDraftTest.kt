package com.bitdesal.tabala.feature.inventory

import com.bitdesal.tabala.api.MoneyCents
import com.bitdesal.tabala.model.InventoryItem
import com.bitdesal.tabala.model.InventoryVariant
import com.bitdesal.tabala.model.enums.InventoryCategory
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class InventoryDraftTest {
    @Test
    fun editKeepsFieldsTheFormDoesNotShow() {
        val counted = LocalDate.parse("2026-03-01")
        val item = item(lastCountedAt = counted, description = "kept", notes = "note", salePrice = MoneyCents(1_500))
        val created = item.toDraft().copy(name = "Samarreta nova").toCreate(item)

        assertEquals("Samarreta nova", created?.name)
        assertEquals("kept", created?.description)
        assertEquals("note", created?.notes)
        assertEquals(counted, created?.lastCountedAt)
        assertEquals(MoneyCents(1_500), created?.salePrice)
        assertEquals(listOf(InventoryVariant("M", 4, 1)), created?.variants)
    }

    @Test
    fun blankMoneyStaysEmptyAndInvalidInputIsRejected() {
        val created = ItemDraft(name = "Cap", unitCost = "12,50").toCreate(null)

        assertEquals("Cap", created?.name)
        assertNull(created?.salePrice)
        assertEquals(MoneyCents(1_250), created?.unitCost)
        assertNull(ItemDraft(name = "Cap", salePrice = "abc").toCreate(null))
        assertNull(ItemDraft(name = "Cap", lastOrderedAt = "32-13").toCreate(null))
        assertNull(ItemDraft(name = " ").toCreate(null))
    }

    private fun item(
        lastCountedAt: LocalDate?,
        description: String?,
        notes: String?,
        salePrice: MoneyCents?,
    ) = InventoryItem(
        id = "shirt",
        name = "Samarreta",
        category = InventoryCategory.MERCH,
        description = description,
        variants = listOf(InventoryVariant("M", 4, 1)),
        forSale = true,
        salePrice = salePrice,
        lastCountedAt = lastCountedAt,
        notes = notes,
        version = 2,
        createdAt = Instant.parse("2026-01-01T00:00:00Z"),
        updatedAt = Instant.parse("2026-01-01T00:00:00Z"),
    )
}
