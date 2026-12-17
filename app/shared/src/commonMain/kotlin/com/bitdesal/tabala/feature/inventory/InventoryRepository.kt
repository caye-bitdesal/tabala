package com.bitdesal.tabala.feature.inventory

import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.api.client.InventoryQuery
import com.bitdesal.tabala.api.client.MuixerangaApi
import com.bitdesal.tabala.api.client.adjustInventoryItem
import com.bitdesal.tabala.api.client.deleteInventoryImage
import com.bitdesal.tabala.api.client.deleteInventoryItem
import com.bitdesal.tabala.api.client.getInventoryItem
import com.bitdesal.tabala.api.client.inventorySummary
import com.bitdesal.tabala.api.client.listInventoryItems
import com.bitdesal.tabala.api.client.patchInventoryItem
import com.bitdesal.tabala.api.client.sellInventoryItem
import com.bitdesal.tabala.api.client.uploadInventoryImage
import com.bitdesal.tabala.api.client.createInventoryItem
import com.bitdesal.tabala.model.FileRef
import com.bitdesal.tabala.model.InventoryAdjustRequest
import com.bitdesal.tabala.model.InventoryItem
import com.bitdesal.tabala.model.InventoryItemCreate
import com.bitdesal.tabala.model.InventoryItemPatch
import com.bitdesal.tabala.model.InventorySellRequest
import com.bitdesal.tabala.model.InventorySummary
import com.bitdesal.tabala.session.SessionManager
import kotlinx.datetime.LocalDate

private const val PAGE_SIZE = 200

data class InventoryImage(val bytes: ByteArray, val name: String, val type: String)

interface InventoryRepository {
    suspend fun items(): List<InventoryItem>
    suspend fun summary(): InventorySummary
    suspend fun save(original: InventoryItem?, input: InventoryItemCreate): InventoryItem
    suspend fun adjust(id: String, variant: String, delta: Int): InventoryItem
    suspend fun sell(id: String, request: InventorySellRequest): InventoryItem
    suspend fun markCounted(item: InventoryItem, day: LocalDate): InventoryItem
    suspend fun changeImage(id: String, image: InventoryImage?)
    suspend fun image(file: FileRef): ByteArray
    suspend fun archive(id: String)
}

class DefaultInventoryRepository(
    private val api: MuixerangaApi,
    private val session: SessionManager,
) : InventoryRepository {
    override suspend fun items(): List<InventoryItem> = buildList {
        var page = 1
        do {
            val result = api.listInventoryItems(InventoryQuery(page = page, perPage = PAGE_SIZE, archived = false))
            addAll(result.items)
            page++
            if (page > result.totalPages) break
        } while (true)
    }

    override suspend fun summary(): InventorySummary = api.inventorySummary()

    override suspend fun save(original: InventoryItem?, input: InventoryItemCreate): InventoryItem =
        if (original == null) {
            api.createInventoryItem(input)
        } else {
            api.patchInventoryItem(original.id, input.toPatch(original.version))
        }

    override suspend fun adjust(id: String, variant: String, delta: Int): InventoryItem =
        api.adjustInventoryItem(id, InventoryAdjustRequest(variant, delta))

    override suspend fun sell(id: String, request: InventorySellRequest): InventoryItem =
        api.sellInventoryItem(id, request)

    override suspend fun markCounted(item: InventoryItem, day: LocalDate): InventoryItem =
        api.patchInventoryItem(
            item.id,
            InventoryItemPatch(version = item.version, lastCountedAt = PatchField.Value(day)),
        )

    override suspend fun changeImage(id: String, image: InventoryImage?) {
        if (image == null) {
            api.deleteInventoryImage(id)
        } else {
            api.uploadInventoryImage(id, image.bytes, image.name, image.type)
        }
    }

    override suspend fun image(file: FileRef): ByteArray =
        session.fetchAuthorizedBytes(file.thumbUrl ?: file.url)

    override suspend fun archive(id: String) = api.deleteInventoryItem(id)
}

private fun <T> T?.asPatch(): PatchField<T> = if (this == null) PatchField.Null else PatchField.Value(this)

private fun InventoryItemCreate.toPatch(version: Int) = InventoryItemPatch(
    version = version,
    name = PatchField.Value(name),
    category = PatchField.Value(category),
    description = description.asPatch(),
    variants = PatchField.Value(variants),
    forSale = PatchField.Value(forSale),
    salePrice = salePrice.asPatch(),
    memberPrice = memberPrice.asPatch(),
    unitCost = unitCost.asPatch(),
    supplier = supplier.asPatch(),
    supplierContact = supplierContact.asPatch(),
    supplierReference = supplierReference.asPatch(),
    minOrderQty = minOrderQty.asPatch(),
    leadTime = leadTime.asPatch(),
    lastOrderedAt = lastOrderedAt.asPatch(),
    condition = condition.asPatch(),
    storageLocation = storageLocation.asPatch(),
    ownerId = ownerId.asPatch(),
    lastCountedAt = lastCountedAt.asPatch(),
    notes = notes.asPatch(),
)
