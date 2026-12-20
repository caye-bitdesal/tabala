package com.bitdesal.tabala.inventory

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.MoneyCents
import com.bitdesal.tabala.api.PagedResponse
import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.files.FileFields
import com.bitdesal.tabala.files.FileOwnerTypes
import com.bitdesal.tabala.files.FileStorageService
import com.bitdesal.tabala.files.MAX_IMAGE_BYTES
import com.bitdesal.tabala.mapping.InventoryMapper
import com.bitdesal.tabala.mapping.InventoryNotFoundException
import com.bitdesal.tabala.mapping.toDbValue
import com.bitdesal.tabala.model.FileRef
import com.bitdesal.tabala.model.InventoryAdjustRequest
import com.bitdesal.tabala.model.InventoryItem
import com.bitdesal.tabala.model.InventoryItemCreate
import com.bitdesal.tabala.model.InventoryItemPatch
import com.bitdesal.tabala.model.InventorySellRequest
import com.bitdesal.tabala.model.InventorySummary
import com.bitdesal.tabala.model.InventoryVariant
import com.bitdesal.tabala.model.enums.InventoryCategory
import com.bitdesal.tabala.model.enums.ItemCondition
import com.bitdesal.tabala.users.invalid
import com.bitdesal.tabala.users.missing
import com.bitdesal.tabala.users.mutate
import com.bitdesal.tabala.validation.InventoryValidator
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.encodeToJsonElement
import java.time.Clock
import java.util.UUID

private val INVENTORY_SORT_KEYS = setOf("name", "updatedAt", "salePrice")

data class InventoryListFilter(
    val page: Int = 1,
    val perPage: Int = 50,
    val category: String = "",
    val lowStock: Boolean? = null,
    val forSale: Boolean? = null,
    val archived: Boolean = false,
    val q: String = "",
    val sort: String = "name",
) {
    init {
        val sortKey = sort.removePrefix("-")
        if (page < 1 || perPage !in 1..200) invalid()
        if (sortKey !in INVENTORY_SORT_KEYS) invalid(mapOf("sort" to "invalid"))
        if (category.isNotBlank() &&
            InventoryCategory.entries.none { it.name.equals(category.trim(), ignoreCase = true) }
        ) {
            invalid(mapOf("category" to "invalid"))
        }
    }
}

class InventoryService(
    private val access: DatabaseAccess,
    private val mapper: InventoryMapper,
    private val files: FileStorageService,
    private val clock: Clock = Clock.systemUTC(),
) {
    suspend fun list(filter: InventoryListFilter): PagedResponse<InventoryItem> = access.read { driver ->
        val db = TabalaDatabase(driver)
        val ids = db.inventoryQueries.listIds(
            category = filter.category.trim().lowercase(),
            forSale = filter.forSale.sqlFlag(),
            archived = if (filter.archived) 1L else 0L,
            lowStock = filter.lowStock.sqlFlag(),
            search = filter.q.trim(),
            ordering = filter.sort,
        ).executeAsList()
        val offset = ((filter.page - 1L) * filter.perPage).coerceAtMost(ids.size.toLong()).toInt()
        val items = ids.subList(offset, minOf(offset + filter.perPage, ids.size)).map { mapper.load(db, it) }
        val totalPages = if (ids.isEmpty()) 0 else (ids.size + filter.perPage - 1) / filter.perPage
        PagedResponse(items, filter.page, filter.perPage, ids.size, totalPages)
    }

    suspend fun get(id: String): InventoryItem = access.read { driver ->
        loadOrMissing(TabalaDatabase(driver), id)
    }

    suspend fun summary(): InventorySummary = access.read { driver ->
        val queries = TabalaDatabase(driver).inventoryQueries
        InventorySummary(
            itemCount = queries.countActiveItems().executeAsOne().toCount(),
            merchUnits = queries.sumMerchUnits().executeAsOne().toCount(),
            merchSaleValue = MoneyCents(queries.sumMerchSaleValueCents().executeAsOne()),
            lowStockCount = queries.countLowStock().executeAsOne().toCount(),
            uncountedCount = queries.countUncounted().executeAsOne().toCount(),
        )
    }

    suspend fun create(input: InventoryItemCreate): InventoryItem = access.mutate {
        val errors = InventoryValidator.validateCreate(input).errors
        if (errors.isNotEmpty()) invalid(errors)
        val item = input.toWrite()
        requireOwner(item.ownerId)
        val id = UUID.randomUUID().toString()
        val now = clock.instant().toString()
        insertItem(id, item, version = 1L, now = now)
        insertVariants(id, item.variants)
        mapper.load(this, id)
    }

    suspend fun patch(id: String, patch: InventoryItemPatch): InventoryItem = access.mutate {
        val current = loadOrMissing(this, id)
        if (patch.version != current.version) versionConflict(current)
        val item = merge(current, patch)
        requireOwner(item.ownerId)
        replaceItem(id, item, current.version.toLong(), clock.instant().toString())
        mapper.load(this, id)
    }

    suspend fun archive(id: String) {
        access.mutate {
            val row = inventoryQueries.findById(id).executeAsOneOrNull() ?: missing()
            if (row.archived == 0L) {
                inventoryQueries.archiveItem(updatedAt = clock.instant().toString(), id = id)
            }
        }
    }

    suspend fun hardDelete(id: String) {
        val fileId = access.mutate {
            val row = inventoryQueries.findById(id).executeAsOneOrNull() ?: missing()
            val image = row.image_file_id
            inventoryQueries.deleteItem(id)
            image
        }
        if (fileId != null) files.deleteStoredFile(fileId)
    }

    suspend fun adjust(id: String, request: InventoryAdjustRequest): InventoryItem = access.mutate {
        val row = inventoryQueries.findById(id).executeAsOneOrNull() ?: missing()
        if (row.archived != 0L) invalid(mapOf("item" to "archived"))
        val label = variantLabel(id, request.variant)
        val currentQty = inventoryQueries.variantsForItem(id).executeAsList().first { it.label == label }.quantity
        val next = currentQty + request.delta.toLong()
        if (next > Int.MAX_VALUE) invalid(mapOf("delta" to "overflow"))
        inventoryQueries.adjustVariantQuantity(
            delta = request.delta.toLong(),
            itemId = id,
            label = label,
        ).executeAsOneOrNull() ?: invalid(mapOf("delta" to "negative_stock"))
        inventoryQueries.touchItem(updatedAt = clock.instant().toString(), id = id)
        mapper.load(this, id)
    }

    suspend fun sell(id: String, request: InventorySellRequest): InventoryItem = access.mutate {
        val errors = InventoryValidator.validateSell(request).errors
        if (errors.isNotEmpty()) invalid(errors)
        val row = inventoryQueries.findById(id).executeAsOneOrNull() ?: missing()
        if (row.archived != 0L) invalid(mapOf("item" to "archived"))
        if (row.for_sale == 0L) invalid(mapOf("forSale" to "not_for_sale"))
        val price = request.unitPrice ?: row.sale_price_cents?.let(::MoneyCents) ?: invalid(mapOf("unitPrice" to "required"))
        val qty = request.quantity
        val addedRevenue = try {
            Math.multiplyExact(qty.toLong(), price.cents)
        } catch (_: ArithmeticException) {
            invalid(mapOf("unitPrice" to "overflow"))
        }
        if (row.units_sold > Int.MAX_VALUE - qty) invalid(mapOf("quantity" to "overflow"))
        if (row.revenue_cents > Long.MAX_VALUE - addedRevenue) invalid(mapOf("revenue" to "overflow"))
        val label = variantLabel(id, request.variant)
        inventoryQueries.decrementVariantForSale(qty = qty.toLong(), itemId = id, label = label).executeAsOneOrNull()
            ?: invalid(mapOf("quantity" to "insufficient_stock"))
        inventoryQueries.applySaleCounters(
            qty = qty.toLong(),
            revenueCents = addedRevenue,
            updatedAt = clock.instant().toString(),
            id = id,
        )
        mapper.load(this, id)
    }

    suspend fun uploadImage(itemId: String, part: PartData.FileItem): FileRef {
        access.read { driver ->
            if (TabalaDatabase(driver).inventoryQueries.findById(itemId).executeAsOneOrNull() == null) missing()
        }
        return files.storeImage(
            ownerType = FileOwnerTypes.INVENTORY_ITEM,
            ownerId = itemId,
            field = FileFields.IMAGE,
            maxBytes = MAX_IMAGE_BYTES,
            part = part,
            attachInTransaction = { db, file ->
                val previous = db.inventoryQueries.findById(itemId).executeAsOne().image_file_id
                db.inventoryQueries.updateImageFileId(
                    imageFileId = file.id,
                    updatedAt = clock.instant().toString(),
                    id = itemId,
                )
                previous
            },
        )
    }

    suspend fun deleteImage(itemId: String) {
        val removed = access.mutate {
            val row = inventoryQueries.findById(itemId).executeAsOneOrNull() ?: missing()
            val previous = row.image_file_id ?: return@mutate null
            inventoryQueries.updateImageFileId(imageFileId = null, updatedAt = clock.instant().toString(), id = itemId)
            previous
        }
        removed?.let { files.deleteStoredFile(it) }
    }

    private fun loadOrMissing(db: TabalaDatabase, id: String): InventoryItem = try {
        mapper.load(db, id)
    } catch (_: InventoryNotFoundException) {
        missing()
    }

    private fun merge(current: InventoryItem, patch: InventoryItemPatch): ItemWrite {
        val errors = InventoryValidator.validatePatch(patch).errors
        if (errors.isNotEmpty()) invalid(errors)
        return ItemWrite(
            name = patch.name.resolveRequiredText(current.name, "name"),
            category = patch.category.resolveRequired(current.category, "category"),
            description = patch.description.resolveOptional(current.description),
            variants = when (val field = patch.variants) {
                PatchField.Absent -> current.variants
                PatchField.Null -> invalid(mapOf("variants" to "min_one_required"))
                is PatchField.Value -> field.value.normalized()
            },
            forSale = patch.forSale.resolveRequired(current.forSale, "forSale"),
            salePrice = patch.salePrice.resolveNullable(current.salePrice),
            memberPrice = patch.memberPrice.resolveNullable(current.memberPrice),
            unitCost = patch.unitCost.resolveNullable(current.unitCost),
            supplier = patch.supplier.resolveOptional(current.supplier),
            supplierContact = patch.supplierContact.resolveOptional(current.supplierContact),
            supplierReference = patch.supplierReference.resolveOptional(current.supplierReference),
            minOrderQty = patch.minOrderQty.resolveNullable(current.minOrderQty),
            leadTime = patch.leadTime.resolveOptional(current.leadTime),
            lastOrderedAt = patch.lastOrderedAt.resolveNullable(current.lastOrderedAt),
            condition = patch.condition.resolveNullable(current.condition),
            storageLocation = patch.storageLocation.resolveOptional(current.storageLocation),
            ownerId = patch.ownerId.resolveOptional(current.ownerId),
            lastCountedAt = patch.lastCountedAt.resolveNullable(current.lastCountedAt),
            notes = patch.notes.resolveOptional(current.notes),
            archived = patch.archived.resolveRequired(current.archived, "archived"),
        )
    }

    private fun versionConflict(current: InventoryItem): Nothing =
        throw AppException(
            HttpStatusCode.Conflict,
            ErrorCodes.VERSION_CONFLICT,
            "Inventory item changed.",
            current = TabalaJson.encodeToJsonElement(InventoryItem.serializer(), current),
        )

    private fun TabalaDatabase.requireOwner(ownerId: String?) {
        if (ownerId != null && authQueries.findUserById(ownerId).executeAsOneOrNull() == null) {
            invalid(mapOf("ownerId" to "unknown"))
        }
    }

    private fun TabalaDatabase.variantLabel(itemId: String, raw: String): String {
        val wanted = raw.trim()
        if (wanted.isEmpty()) invalid(mapOf("variant" to "required"))
        return inventoryQueries.variantsForItem(itemId).executeAsList()
            .firstOrNull { it.label.equals(wanted, ignoreCase = true) }
            ?.label
            ?: invalid(mapOf("variant" to "unknown"))
    }

    private fun TabalaDatabase.insertItem(id: String, item: ItemWrite, version: Long, now: String) {
        inventoryQueries.insertItem(
            id = id,
            name = item.name,
            category = item.category.toDbValue(),
            description = item.description,
            forSale = item.forSale.bit(),
            salePriceCents = item.salePrice?.cents,
            memberPriceCents = item.memberPrice?.cents,
            unitCostCents = item.unitCost?.cents,
            supplier = item.supplier,
            supplierContact = item.supplierContact,
            supplierReference = item.supplierReference,
            minOrderQty = item.minOrderQty?.toLong(),
            leadTime = item.leadTime,
            lastOrderedAt = item.lastOrderedAt?.toString(),
            condition = item.condition?.toDbValue(),
            storageLocation = item.storageLocation,
            ownerId = item.ownerId,
            lastCountedAt = item.lastCountedAt?.toString(),
            notes = item.notes,
            version = version,
            createdAt = now,
            updatedAt = now,
        )
    }

    private fun TabalaDatabase.replaceItem(id: String, item: ItemWrite, expectedVersion: Long, now: String) {
        val written = inventoryQueries.updateItem(
            name = item.name,
            category = item.category.toDbValue(),
            description = item.description,
            forSale = item.forSale.bit(),
            salePriceCents = item.salePrice?.cents,
            memberPriceCents = item.memberPrice?.cents,
            unitCostCents = item.unitCost?.cents,
            supplier = item.supplier,
            supplierContact = item.supplierContact,
            supplierReference = item.supplierReference,
            minOrderQty = item.minOrderQty?.toLong(),
            leadTime = item.leadTime,
            lastOrderedAt = item.lastOrderedAt?.toString(),
            condition = item.condition?.toDbValue(),
            storageLocation = item.storageLocation,
            ownerId = item.ownerId,
            lastCountedAt = item.lastCountedAt?.toString(),
            notes = item.notes,
            archived = item.archived.bit(),
            newVersion = expectedVersion + 1,
            updatedAt = now,
            id = id,
            expectedVersion = expectedVersion,
        ).executeAsOneOrNull()
        if (written == null) versionConflict(mapper.load(this, id))
        inventoryQueries.deleteVariants(id)
        insertVariants(id, item.variants)
    }

    private fun TabalaDatabase.insertVariants(itemId: String, variants: List<InventoryVariant>) {
        variants.forEach { variant ->
            inventoryQueries.insertVariant(
                itemId = itemId,
                label = variant.label,
                quantity = variant.quantity.toLong(),
                minStock = variant.minStock.toLong(),
            )
        }
    }
}

private data class ItemWrite(
    val name: String,
    val category: InventoryCategory,
    val description: String?,
    val variants: List<InventoryVariant>,
    val forSale: Boolean,
    val salePrice: MoneyCents?,
    val memberPrice: MoneyCents?,
    val unitCost: MoneyCents?,
    val supplier: String?,
    val supplierContact: String?,
    val supplierReference: String?,
    val minOrderQty: Int?,
    val leadTime: String?,
    val lastOrderedAt: LocalDate?,
    val condition: ItemCondition?,
    val storageLocation: String?,
    val ownerId: String?,
    val lastCountedAt: LocalDate?,
    val notes: String?,
    val archived: Boolean,
)

private fun InventoryItemCreate.toWrite() = ItemWrite(
    name = name.trim(),
    category = category,
    description = description.blankToNull(),
    variants = variants.normalized(),
    forSale = forSale,
    salePrice = salePrice,
    memberPrice = memberPrice,
    unitCost = unitCost,
    supplier = supplier.blankToNull(),
    supplierContact = supplierContact.blankToNull(),
    supplierReference = supplierReference.blankToNull(),
    minOrderQty = minOrderQty,
    leadTime = leadTime.blankToNull(),
    lastOrderedAt = lastOrderedAt,
    condition = condition,
    storageLocation = storageLocation.blankToNull(),
    ownerId = ownerId.blankToNull(),
    lastCountedAt = lastCountedAt,
    notes = notes.blankToNull(),
    archived = false,
)

private fun List<InventoryVariant>.normalized(): List<InventoryVariant> =
    map { it.copy(label = it.label.trim()) }

private fun String?.blankToNull(): String? = this?.trim()?.ifEmpty { null }

private fun Boolean.bit(): Long = if (this) 1L else 0L

private fun Boolean?.sqlFlag(): Long = when (this) {
    null -> -1L
    true -> 1L
    false -> 0L
}

private fun Long.toCount(): Int {
    if (this < 0 || this > Int.MAX_VALUE) invalid(mapOf("summary" to "overflow"))
    return toInt()
}

private fun <T> PatchField<T>.resolveRequired(current: T, field: String): T = when (this) {
    PatchField.Absent -> current
    PatchField.Null -> invalid(mapOf(field to "required"))
    is PatchField.Value -> value
}

private fun PatchField<String>.resolveRequiredText(current: String, field: String): String = when (this) {
    PatchField.Absent -> current
    PatchField.Null -> invalid(mapOf(field to "required"))
    is PatchField.Value -> value.trim()
}

private fun PatchField<String>.resolveOptional(current: String?): String? = when (this) {
    PatchField.Absent -> current
    PatchField.Null -> null
    is PatchField.Value -> value.blankToNull()
}

private fun <T> PatchField<T>.resolveNullable(current: T?): T? = when (this) {
    PatchField.Absent -> current
    PatchField.Null -> null
    is PatchField.Value -> value
}
