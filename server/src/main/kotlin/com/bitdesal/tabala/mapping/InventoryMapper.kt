package com.bitdesal.tabala.mapping

import com.bitdesal.tabala.api.MoneyCents
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.files.buildFileRef
import com.bitdesal.tabala.model.InventoryItem
import com.bitdesal.tabala.model.InventoryVariant
import com.bitdesal.tabala.model.enums.InventoryCategory
import com.bitdesal.tabala.model.enums.ItemCondition
import kotlinx.datetime.LocalDate
import migrations.Inventory_items
import kotlin.time.Instant

internal fun InventoryCategory.toDbValue(): String = name.lowercase()
internal fun ItemCondition.toDbValue(): String = name.lowercase()

private fun String.toInventoryCategory(): InventoryCategory =
    InventoryCategory.entries.first { it.name.lowercase() == lowercase() }

private fun String?.toItemCondition(): ItemCondition? =
    this?.let { raw -> ItemCondition.entries.first { it.name.lowercase() == raw.lowercase() } }

class InventoryNotFoundException : RuntimeException()

class InventoryMapper(private val publicBaseUrl: String) {
    fun load(db: TabalaDatabase, id: String): InventoryItem {
        val row = db.inventoryQueries.findById(id).executeAsOneOrNull() ?: throw InventoryNotFoundException()
        return toItem(db, row)
    }

    fun toItem(db: TabalaDatabase, row: Inventory_items): InventoryItem {
        val variants = db.inventoryQueries.variantsForItem(row.id).executeAsList().map { variant ->
            InventoryVariant(
                label = variant.label,
                quantity = variant.quantity.toInt(),
                minStock = variant.min_stock.toInt(),
            )
        }
        val image = row.image_file_id?.let { fileId ->
            db.authQueries.findStoredFileById(fileId).executeAsOneOrNull()?.let { buildFileRef(publicBaseUrl, it) }
        }
        return InventoryItem(
            id = row.id,
            name = row.name,
            category = row.category.toInventoryCategory(),
            description = row.description,
            image = image,
            variants = variants,
            totalQuantity = variants.sumOf { it.quantity },
            lowStock = variants.any { it.quantity <= it.minStock },
            forSale = row.for_sale != 0L,
            salePrice = row.sale_price_cents?.let(::MoneyCents),
            memberPrice = row.member_price_cents?.let(::MoneyCents),
            unitCost = row.unit_cost_cents?.let(::MoneyCents),
            supplier = row.supplier,
            supplierContact = row.supplier_contact,
            supplierReference = row.supplier_reference,
            minOrderQty = row.min_order_qty?.toInt(),
            leadTime = row.lead_time,
            lastOrderedAt = row.last_ordered_at?.let(LocalDate::parse),
            unitsSold = row.units_sold.toInt(),
            revenue = MoneyCents(row.revenue_cents),
            condition = row.condition.toItemCondition(),
            storageLocation = row.storage_location,
            ownerId = row.owner_id,
            lastCountedAt = row.last_counted_at?.let(LocalDate::parse),
            notes = row.notes,
            archived = row.archived != 0L,
            version = row.version.toInt(),
            createdAt = Instant.parse(row.created_at),
            updatedAt = Instant.parse(row.updated_at),
        )
    }
}
