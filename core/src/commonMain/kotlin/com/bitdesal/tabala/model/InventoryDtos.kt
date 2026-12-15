package com.bitdesal.tabala.model

import com.bitdesal.tabala.api.MoneyCents
import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.model.enums.InventoryCategory
import com.bitdesal.tabala.model.enums.ItemCondition
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
data class InventoryItem(
    val id: String,
    val name: String,
    val category: InventoryCategory,
    val description: String? = null,
    val image: FileRef? = null,
    val variants: List<InventoryVariant>,
    val totalQuantity: Int = 0,
    val lowStock: Boolean = false,
    val forSale: Boolean = false,
    val salePrice: MoneyCents? = null,
    val memberPrice: MoneyCents? = null,
    val unitCost: MoneyCents? = null,
    val supplier: String? = null,
    val supplierContact: String? = null,
    val supplierReference: String? = null,
    val minOrderQty: Int? = null,
    val leadTime: String? = null,
    val lastOrderedAt: LocalDate? = null,
    val unitsSold: Int = 0,
    val revenue: MoneyCents = MoneyCents.ZERO,
    val condition: ItemCondition? = null,
    val storageLocation: String? = null,
    val ownerId: String? = null,
    val lastCountedAt: LocalDate? = null,
    val notes: String? = null,
    val archived: Boolean = false,
    val version: Int,
    val createdAt: Instant,
    val updatedAt: Instant,
)

@Serializable
data class InventoryItemCreate(
    val name: String,
    val category: InventoryCategory,
    val description: String? = null,
    val variants: List<InventoryVariant>,
    val forSale: Boolean = false,
    val salePrice: MoneyCents? = null,
    val memberPrice: MoneyCents? = null,
    val unitCost: MoneyCents? = null,
    val supplier: String? = null,
    val supplierContact: String? = null,
    val supplierReference: String? = null,
    val minOrderQty: Int? = null,
    val leadTime: String? = null,
    val lastOrderedAt: LocalDate? = null,
    val condition: ItemCondition? = null,
    val storageLocation: String? = null,
    val ownerId: String? = null,
    val lastCountedAt: LocalDate? = null,
    val notes: String? = null,
)

@Serializable
data class InventoryItemPatch(
    val version: Int,
    val name: PatchField<String> = PatchField.Absent,
    val category: PatchField<InventoryCategory> = PatchField.Absent,
    val description: PatchField<String> = PatchField.Absent,
    val variants: PatchField<List<InventoryVariant>> = PatchField.Absent,
    val forSale: PatchField<Boolean> = PatchField.Absent,
    val salePrice: PatchField<MoneyCents> = PatchField.Absent,
    val memberPrice: PatchField<MoneyCents> = PatchField.Absent,
    val unitCost: PatchField<MoneyCents> = PatchField.Absent,
    val supplier: PatchField<String> = PatchField.Absent,
    val supplierContact: PatchField<String> = PatchField.Absent,
    val supplierReference: PatchField<String> = PatchField.Absent,
    val minOrderQty: PatchField<Int> = PatchField.Absent,
    val leadTime: PatchField<String> = PatchField.Absent,
    val lastOrderedAt: PatchField<LocalDate> = PatchField.Absent,
    val condition: PatchField<ItemCondition> = PatchField.Absent,
    val storageLocation: PatchField<String> = PatchField.Absent,
    val ownerId: PatchField<String> = PatchField.Absent,
    val lastCountedAt: PatchField<LocalDate> = PatchField.Absent,
    val notes: PatchField<String> = PatchField.Absent,
    val archived: PatchField<Boolean> = PatchField.Absent,
)

@Serializable
data class InventoryAdjustRequest(
    val variant: String,
    val delta: Int,
)

@Serializable
data class InventorySellRequest(
    val variant: String,
    val quantity: Int = 1,
    val unitPrice: MoneyCents? = null,
)

@Serializable
data class InventorySummary(
    val itemCount: Int,
    val merchUnits: Int,
    val merchSaleValue: MoneyCents,
    val lowStockCount: Int,
    val uncountedCount: Int,
)
