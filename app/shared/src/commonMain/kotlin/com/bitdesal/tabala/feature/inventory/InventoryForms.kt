package com.bitdesal.tabala.feature.inventory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bitdesal.tabala.api.MoneyCents
import com.bitdesal.tabala.feature.members.MemberChoice
import com.bitdesal.tabala.feature.members.MemberImage
import com.bitdesal.tabala.i18n.LocalLanguage
import com.bitdesal.tabala.i18n.label
import com.bitdesal.tabala.model.InventoryItem
import com.bitdesal.tabala.model.InventoryItemCreate
import com.bitdesal.tabala.model.InventorySellRequest
import com.bitdesal.tabala.model.InventoryVariant
import com.bitdesal.tabala.model.enums.InventoryCategory
import com.bitdesal.tabala.platform.memberImagePicker
import com.bitdesal.tabala.ui.components.CenteredFormModal
import com.bitdesal.tabala.ui.theme.TabalaColors
import com.bitdesal.tabala.util.MoneyFormat
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource
import tabala.app.shared.generated.resources.Res
import tabala.app.shared.generated.resources.action_cancel
import tabala.app.shared.generated.resources.action_save
import tabala.app.shared.generated.resources.inventory_add_variant
import tabala.app.shared.generated.resources.inventory_category
import tabala.app.shared.generated.resources.inventory_change_photo
import tabala.app.shared.generated.resources.inventory_close
import tabala.app.shared.generated.resources.inventory_create_confirm
import tabala.app.shared.generated.resources.inventory_create_kicker
import tabala.app.shared.generated.resources.inventory_edit_title
import tabala.app.shared.generated.resources.inventory_for_sale
import tabala.app.shared.generated.resources.inventory_last_order
import tabala.app.shared.generated.resources.inventory_lead_time
import tabala.app.shared.generated.resources.inventory_min_order
import tabala.app.shared.generated.resources.inventory_min_stock
import tabala.app.shared.generated.resources.inventory_name
import tabala.app.shared.generated.resources.inventory_new
import tabala.app.shared.generated.resources.inventory_order_title
import tabala.app.shared.generated.resources.inventory_quantity
import tabala.app.shared.generated.resources.inventory_quantities
import tabala.app.shared.generated.resources.inventory_reference
import tabala.app.shared.generated.resources.inventory_register_confirm
import tabala.app.shared.generated.resources.inventory_sale_price
import tabala.app.shared.generated.resources.inventory_sale_title
import tabala.app.shared.generated.resources.inventory_stock_after
import tabala.app.shared.generated.resources.inventory_supplier
import tabala.app.shared.generated.resources.inventory_supplier_contact
import tabala.app.shared.generated.resources.inventory_unit_cost
import tabala.app.shared.generated.resources.inventory_variant
import tabala.app.shared.generated.resources.inventory_variant_label

private const val DEFAULT_VARIANT = "única"

internal data class VariantDraft(val label: String, val quantity: String, val minStock: String)

internal data class ItemDraft(
    val name: String = "",
    val category: InventoryCategory = InventoryCategory.MERCH,
    val forSale: Boolean = false,
    val salePrice: String = "",
    val unitCost: String = "",
    val supplier: String = "",
    val supplierContact: String = "",
    val supplierReference: String = "",
    val minOrderQty: String = "",
    val leadTime: String = "",
    val lastOrderedAt: String = "",
    val variants: List<VariantDraft> = listOf(VariantDraft(DEFAULT_VARIANT, "0", "0")),
)

internal fun InventoryItem.toDraft() = ItemDraft(
    name = name,
    category = category,
    forSale = forSale,
    salePrice = salePrice?.formatEuros().orEmpty(),
    unitCost = unitCost?.formatEuros().orEmpty(),
    supplier = supplier.orEmpty(),
    supplierContact = supplierContact.orEmpty(),
    supplierReference = supplierReference.orEmpty(),
    minOrderQty = minOrderQty?.toString().orEmpty(),
    leadTime = leadTime.orEmpty(),
    lastOrderedAt = lastOrderedAt?.toString().orEmpty(),
    variants = variants.map { VariantDraft(it.label, it.quantity.toString(), it.minStock.toString()) },
)

internal fun ItemDraft.toCreate(original: InventoryItem?): InventoryItemCreate? {
    val parsedVariants = variants.map { draft ->
        val quantity = draft.quantity.toIntOrNull() ?: return null
        val minStock = draft.minStock.toIntOrNull() ?: return null
        if (draft.label.isBlank() || quantity < 0 || minStock < 0) return null
        InventoryVariant(draft.label.trim(), quantity, minStock)
    }
    if (name.isBlank() || parsedVariants.isEmpty()) return null
    val price = optionalMoney(salePrice) ?: return null
    val cost = optionalMoney(unitCost) ?: return null
    val minimum = optionalCount(minOrderQty) ?: return null
    val orderedAt = optionalDate(lastOrderedAt) ?: return null
    return InventoryItemCreate(
        name = name.trim(),
        category = category,
        description = original?.description,
        variants = parsedVariants,
        forSale = forSale,
        salePrice = price.value,
        memberPrice = original?.memberPrice,
        unitCost = cost.value,
        supplier = supplier.blankToNull(),
        supplierContact = supplierContact.blankToNull(),
        supplierReference = supplierReference.blankToNull(),
        minOrderQty = minimum.value,
        leadTime = leadTime.blankToNull(),
        lastOrderedAt = orderedAt.value,
        condition = original?.condition,
        storageLocation = original?.storageLocation,
        ownerId = original?.ownerId,
        lastCountedAt = original?.lastCountedAt,
        notes = original?.notes,
    )
}

@Composable
internal fun ItemFormModal(
    original: InventoryItem?,
    busy: Boolean,
    onDismiss: () -> Unit,
    onInvalid: () -> Unit,
    onSave: (InventoryItemCreate) -> Unit,
    onImage: (MemberImage?) -> Unit,
    error: @Composable () -> Unit,
) {
    val locale = LocalLanguage.current
    var draft by remember(original?.id) { mutableStateOf(original?.toDraft() ?: ItemDraft()) }
    val creating = original == null
    CenteredFormModal(
        title = stringResource(if (creating) Res.string.inventory_new else Res.string.inventory_edit_title),
        subtitle = if (creating) stringResource(Res.string.inventory_create_kicker) else original.name,
        onDismiss = { if (!busy) onDismiss() },
        onConfirm = {
            val body = draft.toCreate(original)
            if (body == null) onInvalid() else onSave(body)
        },
        confirmLabel = stringResource(if (creating) Res.string.inventory_create_confirm else Res.string.action_save),
        cancelLabel = stringResource(Res.string.action_cancel),
        confirmEnabled = draft.name.isNotBlank(),
        isSubmitting = busy,
    ) {
        error()
        if (original != null) {
            memberImagePicker?.let { picker ->
                TextButton(onClick = { picker.open(onImage) }, enabled = !busy) {
                    Text(stringResource(Res.string.inventory_change_photo))
                }
            }
        }
        DraftField(draft.name, stringResource(Res.string.inventory_name)) { draft = draft.copy(name = it) }
        Text(stringResource(Res.string.inventory_category), style = MaterialTheme.typography.labelMedium)
        MemberChoice(
            label = draft.category.label(locale),
            options = InventoryCategory.entries.map { it.label(locale) },
            modifier = Modifier.fillMaxWidth(),
        ) { index -> draft = draft.copy(category = InventoryCategory.entries[index]) }
        DraftField(draft.salePrice, stringResource(Res.string.inventory_sale_price)) { draft = draft.copy(salePrice = it) }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(Res.string.inventory_for_sale))
            Switch(checked = draft.forSale, onCheckedChange = { draft = draft.copy(forSale = it) }, enabled = !busy)
        }
        Text(stringResource(Res.string.inventory_quantities), style = MaterialTheme.typography.labelMedium)
        draft.variants.forEachIndexed { index, variant ->
            VariantFields(
                variant = variant,
                removable = draft.variants.size > 1,
                busy = busy,
                onChange = { next ->
                    draft = draft.copy(variants = draft.variants.mapIndexed { i, row -> if (i == index) next else row })
                },
                onRemove = { draft = draft.copy(variants = draft.variants.filterIndexed { i, _ -> i != index }) },
            )
        }
        TextButton(
            onClick = { draft = draft.copy(variants = draft.variants + VariantDraft("", "0", "0")) },
            enabled = !busy,
        ) { Text(stringResource(Res.string.inventory_add_variant)) }
        DraftField(draft.supplier, stringResource(Res.string.inventory_supplier)) { draft = draft.copy(supplier = it) }
        DraftField(draft.supplierContact, stringResource(Res.string.inventory_supplier_contact)) {
            draft = draft.copy(supplierContact = it)
        }
        DraftField(draft.supplierReference, stringResource(Res.string.inventory_reference)) {
            draft = draft.copy(supplierReference = it)
        }
        DraftField(draft.minOrderQty, stringResource(Res.string.inventory_min_order)) { draft = draft.copy(minOrderQty = it) }
        DraftField(draft.leadTime, stringResource(Res.string.inventory_lead_time)) { draft = draft.copy(leadTime = it) }
        DraftField(draft.lastOrderedAt, stringResource(Res.string.inventory_last_order)) { draft = draft.copy(lastOrderedAt = it) }
        DraftField(draft.unitCost, stringResource(Res.string.inventory_unit_cost)) { draft = draft.copy(unitCost = it) }
    }
}

@Composable
internal fun SaleModal(
    item: InventoryItem,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSell: (InventorySellRequest) -> Unit,
    error: @Composable () -> Unit,
) {
    val locale = LocalLanguage.current
    var label by remember(item.id) { mutableStateOf(item.variants.firstOrNull()?.label.orEmpty()) }
    var quantity by remember(item.id) { mutableStateOf("1") }
    val selected = item.variants.firstOrNull { it.label == label } ?: item.variants.firstOrNull()
    val amount = quantity.toIntOrNull()
    val remaining = if (selected == null || amount == null) null else selected.quantity - amount
    CenteredFormModal(
        title = stringResource(Res.string.inventory_sale_title),
        subtitle = listOfNotNull(item.name, item.salePrice?.let { MoneyFormat.format(it, locale) }).joinToString(" · "),
        onDismiss = { if (!busy) onDismiss() },
        onConfirm = {
            val variant = selected
            val sold = amount
            if (variant != null && sold != null && sold >= 1 && remaining != null && remaining >= 0) {
                onSell(InventorySellRequest(variant = variant.label, quantity = sold))
            }
        },
        confirmLabel = stringResource(Res.string.inventory_register_confirm),
        cancelLabel = stringResource(Res.string.action_cancel),
        confirmEnabled = selected != null && amount != null && amount >= 1 && remaining != null && remaining >= 0,
        isSubmitting = busy,
    ) {
        error()
        if (selected != null) {
            Text(stringResource(Res.string.inventory_variant), style = MaterialTheme.typography.labelMedium)
            MemberChoice(
                label = "${selected.label} · ${selected.quantity}",
                options = item.variants.map { "${it.label} · ${it.quantity}" },
                modifier = Modifier.fillMaxWidth(),
            ) { index -> label = item.variants[index].label }
            DraftField(quantity, stringResource(Res.string.inventory_quantity)) { quantity = it }
            Surface(
                color = TabalaColors.CreamHighlight,
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(Res.string.inventory_stock_after), style = MaterialTheme.typography.labelMedium)
                    Text(
                        text = remaining?.toString() ?: "—",
                        color = if (remaining != null && remaining < 0) TabalaColors.Red else TabalaColors.Black,
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
            }
        }
    }
}

@Composable
internal fun OrderModal(item: InventoryItem, onDismiss: () -> Unit) {
    val locale = LocalLanguage.current
    CenteredFormModal(
        title = stringResource(Res.string.inventory_order_title),
        subtitle = item.name,
        onDismiss = onDismiss,
        onConfirm = onDismiss,
        confirmLabel = null,
        cancelLabel = stringResource(Res.string.inventory_close),
    ) {
        Fact(stringResource(Res.string.inventory_supplier), item.supplier)
        Fact(stringResource(Res.string.inventory_supplier_contact), item.supplierContact)
        Fact(stringResource(Res.string.inventory_reference), item.supplierReference)
        Fact(stringResource(Res.string.inventory_min_order), item.minOrderQty?.toString())
        Fact(stringResource(Res.string.inventory_lead_time), item.leadTime)
        Fact(stringResource(Res.string.inventory_last_order), item.lastOrderedAt?.toString())
        Fact(stringResource(Res.string.inventory_unit_cost), item.unitCost?.let { MoneyFormat.format(it, locale) })
        Fact(stringResource(Res.string.inventory_sale_price), item.salePrice?.let { MoneyFormat.format(it, locale) })
    }
}

@Composable
private fun VariantFields(
    variant: VariantDraft,
    removable: Boolean,
    busy: Boolean,
    onChange: (VariantDraft) -> Unit,
    onRemove: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        DraftField(variant.label, stringResource(Res.string.inventory_variant_label), Modifier.weight(1.2f), onChange = {
            onChange(variant.copy(label = it))
        })
        DraftField(variant.quantity, stringResource(Res.string.inventory_quantity), Modifier.weight(0.8f), onChange = {
            onChange(variant.copy(quantity = it))
        })
        DraftField(variant.minStock, stringResource(Res.string.inventory_min_stock), Modifier.weight(0.8f), onChange = {
            onChange(variant.copy(minStock = it))
        })
        if (removable) TextButton(onClick = onRemove, enabled = !busy) { Text("×") }
    }
}

@Composable
private fun DraftField(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        label = { Text(label) },
    )
}

@Composable
private fun Fact(label: String, value: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = TabalaColors.InkSecondary)
        Text(value?.takeIf { it.isNotBlank() } ?: "—")
    }
}

private class OptionalField<T>(val value: T?)

private fun optionalMoney(raw: String): OptionalField<MoneyCents>? {
    if (raw.isBlank()) return OptionalField(null)
    val parsed = parseMoney(raw) ?: return null
    return OptionalField(parsed)
}

private fun optionalCount(raw: String): OptionalField<Int>? {
    if (raw.isBlank()) return OptionalField(null)
    val value = raw.trim().toIntOrNull() ?: return null
    if (value < 0) return null
    return OptionalField(value)
}

private fun optionalDate(raw: String): OptionalField<LocalDate>? {
    if (raw.isBlank()) return OptionalField(null)
    return try {
        OptionalField(LocalDate.parse(raw.trim()))
    } catch (_: IllegalArgumentException) {
        null
    }
}

private fun parseMoney(raw: String): MoneyCents? {
    val text = raw.trim().removePrefix("€").removeSuffix("€").trim().replace(" ", "")
    val normalized = if (',' in text && '.' !in text) text.replace(',', '.') else text.replace(",", "")
    val match = Regex("""^(\d+)(?:\.(\d{1,2}))?$""").matchEntire(normalized) ?: return null
    val euros = match.groupValues[1].toLong()
    val cents = match.groupValues[2].padEnd(2, '0').ifEmpty { "0" }.toLong()
    return MoneyCents(euros * 100 + cents)
}

private fun String.blankToNull(): String? = trim().ifBlank { null }
