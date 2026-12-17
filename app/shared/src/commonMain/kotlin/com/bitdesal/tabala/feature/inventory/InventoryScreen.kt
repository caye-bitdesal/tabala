package com.bitdesal.tabala.feature.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitdesal.tabala.api.MeResponse
import com.bitdesal.tabala.feature.members.MemberChoice
import com.bitdesal.tabala.i18n.LocalLanguage
import com.bitdesal.tabala.i18n.label
import com.bitdesal.tabala.model.InventoryItem
import com.bitdesal.tabala.model.InventoryVariant
import com.bitdesal.tabala.model.enums.InventoryCategory
import com.bitdesal.tabala.ui.components.KpiCardItem
import com.bitdesal.tabala.ui.components.KpiFilterStrip
import com.bitdesal.tabala.ui.components.SectionHeader
import com.bitdesal.tabala.ui.theme.TabalaColors
import com.bitdesal.tabala.ui.theme.TabalaIcons
import com.bitdesal.tabala.util.MoneyFormat
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import tabala.app.shared.generated.resources.Res
import tabala.app.shared.generated.resources.inventory_all_categories
import tabala.app.shared.generated.resources.inventory_all_statuses
import tabala.app.shared.generated.resources.inventory_articles
import tabala.app.shared.generated.resources.inventory_edit
import tabala.app.shared.generated.resources.inventory_empty
import tabala.app.shared.generated.resources.inventory_error_conflict
import tabala.app.shared.generated.resources.inventory_error_failed
import tabala.app.shared.generated.resources.inventory_error_invalid
import tabala.app.shared.generated.resources.inventory_low_stock
import tabala.app.shared.generated.resources.inventory_mark_counted
import tabala.app.shared.generated.resources.inventory_merch_units
import tabala.app.shared.generated.resources.inventory_new
import tabala.app.shared.generated.resources.inventory_not_for_sale
import tabala.app.shared.generated.resources.inventory_order_info
import tabala.app.shared.generated.resources.inventory_register_sale
import tabala.app.shared.generated.resources.inventory_revenue
import tabala.app.shared.generated.resources.inventory_sale_price
import tabala.app.shared.generated.resources.inventory_sale_value
import tabala.app.shared.generated.resources.inventory_search
import tabala.app.shared.generated.resources.inventory_status_ok
import tabala.app.shared.generated.resources.inventory_stock_summary
import tabala.app.shared.generated.resources.inventory_subtitle
import tabala.app.shared.generated.resources.inventory_uncounted
import tabala.app.shared.generated.resources.inventory_units_sold
import tabala.app.shared.generated.resources.nav_inventory

@Composable
fun InventoryScreen(me: MeResponse) {
    val vm = koinViewModel<InventoryViewModel>(key = "inventory:${me.user.id}:${me.permissions}") {
        parametersOf(me.permissions)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var saleId by remember { mutableStateOf<String?>(null) }
    var orderId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(state.closeRequested) {
        if (state.closeRequested) {
            creating = false
            editingId = null
            saleId = null
            vm.consumeClose()
        }
    }
    val editing = state.items.find { it.id == editingId }
    val selling = state.items.find { it.id == saleId }
    val ordering = state.items.find { it.id == orderId }
    val locale = LocalLanguage.current
    val filters = state.filters
    val modalOpen = creating || editing != null || selling != null || ordering != null
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxWidth < 900.dp
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    SectionHeader(
                        title = stringResource(Res.string.nav_inventory),
                        subtitle = stringResource(Res.string.inventory_subtitle),
                        primaryActionLabel = if (state.canEdit) stringResource(Res.string.inventory_new) else null,
                        onPrimaryAction = if (state.canEdit) {
                            {
                                editingId = null
                                saleId = null
                                orderId = null
                                creating = true
                            }
                        } else {
                            null
                        },
                    )
                    KpiFilterStrip(
                        items = listOf(
                            KpiCardItem(
                                InventoryKpi.ARTICLES.name,
                                state.summary.itemCount.toString(),
                                stringResource(Res.string.inventory_articles),
                                isSelected = filters.kpi == InventoryKpi.ARTICLES,
                            ),
                            KpiCardItem(
                                InventoryKpi.MERCH_UNITS.name,
                                state.summary.merchUnits.toString(),
                                stringResource(Res.string.inventory_merch_units),
                                isSelected = filters.kpi == InventoryKpi.MERCH_UNITS,
                            ),
                            KpiCardItem(
                                InventoryKpi.MERCH_VALUE.name,
                                MoneyFormat.format(state.summary.merchSaleValue, locale),
                                stringResource(Res.string.inventory_sale_value),
                                isSelected = filters.kpi == InventoryKpi.MERCH_VALUE,
                            ),
                            KpiCardItem(
                                InventoryKpi.LOW_STOCK.name,
                                state.summary.lowStockCount.toString(),
                                stringResource(Res.string.inventory_low_stock),
                                isSelected = filters.kpi == InventoryKpi.LOW_STOCK,
                                isAlert = true,
                            ),
                            KpiCardItem(
                                InventoryKpi.UNCOUNTED.name,
                                state.summary.uncountedCount.toString(),
                                stringResource(Res.string.inventory_uncounted),
                                isSelected = filters.kpi == InventoryKpi.UNCOUNTED,
                            ),
                        ),
                        onSelect = { id ->
                            val selected = InventoryKpi.valueOf(id)
                            val next = if (selected == filters.kpi && selected != InventoryKpi.ARTICLES) {
                                InventoryKpi.ARTICLES
                            } else {
                                selected
                            }
                            vm.filter(filters.copy(kpi = next))
                        },
                        isCompact = compact,
                    )
                    Filters(state, compact, vm::filter)
                    if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (!modalOpen) InventoryErrorBanner(state.error, vm::clearError)
                    if (state.visibleItems.isEmpty() && !state.busy) {
                        Text(stringResource(Res.string.inventory_empty), color = TabalaColors.InkSecondary)
                    }
                }
            }
            items(state.visibleItems, key = { it.id }) { item ->
                InventoryRow(
                    item = item,
                    canEdit = state.canEdit,
                    busy = state.busy,
                    compact = compact,
                    vm = vm,
                    onOrder = {
                        creating = false
                        editingId = null
                        saleId = null
                        orderId = item.id
                    },
                    onEdit = {
                        creating = false
                        saleId = null
                        orderId = null
                        editingId = item.id
                    },
                    onSale = {
                        creating = false
                        editingId = null
                        orderId = null
                        saleId = item.id
                    },
                )
            }
        }
    }
    if (creating || editing != null) {
        ItemFormModal(
            original = editing,
            busy = state.busy,
            onDismiss = { creating = false; editingId = null },
            onInvalid = vm::invalid,
            onSave = { body -> vm.save(editing, body) },
            onImage = { image ->
                val id = editing?.id ?: return@ItemFormModal
                if (image == null) vm.invalid() else vm.changeImage(id, InventoryImage(image.bytes, image.name, image.type))
            },
            error = { InventoryErrorBanner(state.error, vm::clearError) },
        )
    }
    selling?.let { item ->
        SaleModal(
            item = item,
            busy = state.busy,
            onDismiss = { saleId = null },
            onSell = { request -> vm.sell(item.id, request) },
            error = { InventoryErrorBanner(state.error, vm::clearError) },
        )
    }
    ordering?.let { item -> OrderModal(item, onDismiss = { orderId = null }) }
}

@Composable
private fun Filters(state: InventoryUiState, compact: Boolean, onFilter: (InventoryFilters) -> Unit) {
    val filters = state.filters
    if (!compact) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SearchField(filters, Modifier.weight(1f), onFilter)
            CategoryFilter(filters, Modifier.width(220.dp), onFilter)
            StatusFilter(filters, Modifier.width(200.dp), onFilter)
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SearchField(filters, Modifier.fillMaxWidth(), onFilter)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CategoryFilter(filters, Modifier.weight(1f), onFilter)
                StatusFilter(filters, Modifier.weight(1f), onFilter)
            }
        }
    }
}

@Composable
private fun CategoryFilter(filters: InventoryFilters, modifier: Modifier, onFilter: (InventoryFilters) -> Unit) {
    val locale = LocalLanguage.current
    val categories = listOf<InventoryCategory?>(null) + InventoryCategory.entries
    MemberChoice(
        label = filters.category?.label(locale) ?: stringResource(Res.string.inventory_all_categories),
        options = categories.map { it?.label(locale) ?: stringResource(Res.string.inventory_all_categories) },
        modifier = modifier,
    ) { index -> onFilter(filters.copy(category = categories[index])) }
}

@Composable
private fun StatusFilter(filters: InventoryFilters, modifier: Modifier, onFilter: (InventoryFilters) -> Unit) {
    val statuses = listOf<InventoryStockStatus?>(null) + InventoryStockStatus.entries
    MemberChoice(
        label = filters.status?.let { statusLabel(it) } ?: stringResource(Res.string.inventory_all_statuses),
        options = statuses.map { it?.let { status -> statusLabel(status) } ?: stringResource(Res.string.inventory_all_statuses) },
        modifier = modifier,
    ) { index -> onFilter(filters.copy(status = statuses[index])) }
}

@Composable
private fun SearchField(filters: InventoryFilters, modifier: Modifier, onFilter: (InventoryFilters) -> Unit) {
    OutlinedTextField(
        value = filters.search,
        onValueChange = { onFilter(filters.copy(search = it)) },
        modifier = modifier,
        singleLine = true,
        placeholder = { Text(stringResource(Res.string.inventory_search), maxLines = 1, overflow = TextOverflow.Ellipsis) },
    )
}

@Composable
private fun InventoryRow(
    item: InventoryItem,
    canEdit: Boolean,
    busy: Boolean,
    compact: Boolean,
    vm: InventoryViewModel,
    onOrder: () -> Unit,
    onEdit: () -> Unit,
    onSale: () -> Unit,
) {
    val locale = LocalLanguage.current
    val status = item.stockStatus()
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, TabalaColors.BorderLight),
        color = TabalaColors.White,
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ItemThumb(item, vm)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(color = TabalaColors.Navy, shape = RoundedCornerShape(12.dp)) {
                            Text(
                                item.category.label(locale),
                                Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                color = TabalaColors.White,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        StatusBadge(status)
                    }
                    Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        stringResource(Res.string.inventory_stock_summary, item.totalQuantity, statusLabel(status)),
                        style = MaterialTheme.typography.bodySmall,
                        color = TabalaColors.InkSecondary,
                    )
                }
                RowMenu(canEdit, onOrder, onEdit) { vm.markCounted(item) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item.variants.forEach { variant ->
                    VariantChip(item.id, variant, canEdit && !busy, vm::adjust)
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(Res.string.inventory_sale_price), style = MaterialTheme.typography.labelSmall, color = TabalaColors.InkSecondary)
                    Text(item.salePrice?.let { MoneyFormat.format(it, locale) } ?: "—")
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(Res.string.inventory_units_sold), style = MaterialTheme.typography.labelSmall, color = TabalaColors.InkSecondary)
                    Text(item.unitsSold.toString())
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(Res.string.inventory_revenue), style = MaterialTheme.typography.labelSmall, color = TabalaColors.InkSecondary)
                    Text(MoneyFormat.format(item.revenue, locale))
                }
                if (canEdit && !compact) SaleAction(item, onSale)
            }
            if (canEdit && compact) SaleAction(item, onSale)
        }
    }
}

@Composable
private fun SaleAction(item: InventoryItem, onSale: () -> Unit) {
    if (item.forSale) {
        Button(
            onClick = onSale,
            shape = RoundedCornerShape(4.dp),
            colors = ButtonDefaults.buttonColors(containerColor = TabalaColors.Red, contentColor = TabalaColors.White),
        ) { Text(stringResource(Res.string.inventory_register_sale)) }
    } else {
        OutlinedButton(onClick = {}, enabled = false, shape = RoundedCornerShape(4.dp)) {
            Text(stringResource(Res.string.inventory_not_for_sale))
        }
    }
}

@Composable
private fun VariantChip(itemId: String, variant: InventoryVariant, editable: Boolean, adjust: (String, String, Int) -> Unit) {
    val low = variant.quantity <= variant.minStock
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (low) TabalaColors.RedSoft else TabalaColors.White,
        border = BorderStroke(1.dp, if (low) TabalaColors.Red else TabalaColors.BorderLight),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
            if (editable) {
                TextButton(onClick = { adjust(itemId, variant.label, -1) }, enabled = variant.quantity > 0) { Text("−") }
            }
            Text("${variant.label} ${variant.quantity}", Modifier.padding(horizontal = 6.dp), style = MaterialTheme.typography.labelLarge)
            if (editable) {
                TextButton(onClick = { adjust(itemId, variant.label, 1) }) { Text("+") }
            }
        }
    }
}

@Composable
private fun StatusBadge(status: InventoryStockStatus) {
    val (background, foreground) = when (status) {
        InventoryStockStatus.LOW -> TabalaColors.RedSoft to TabalaColors.Red
        InventoryStockStatus.UNCOUNTED -> TabalaColors.CreamHighlight to TabalaColors.Navy
        InventoryStockStatus.OK -> Color(0xFFDEF4E5) to Color(0xFF1D7A3A)
    }
    Surface(color = background, shape = RoundedCornerShape(12.dp)) {
        Text(
            statusLabel(status),
            Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            color = foreground,
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

@Composable
private fun RowMenu(canEdit: Boolean, onOrder: () -> Unit, onEdit: () -> Unit, onCounted: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Text("…", style = MaterialTheme.typography.titleLarge) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.inventory_order_info)) },
                onClick = { open = false; onOrder() },
            )
            if (canEdit) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.inventory_edit)) },
                    onClick = { open = false; onEdit() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.inventory_mark_counted)) },
                    onClick = { open = false; onCounted() },
                )
            }
        }
    }
}

@OptIn(ExperimentalResourceApi::class)
@Composable
private fun ItemThumb(item: InventoryItem, vm: InventoryViewModel) {
    val file = item.image
    var bitmap by remember(file?.id) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(file?.id) {
        if (file != null) {
            try {
                bitmap = vm.image(file).decodeToImageBitmap()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                bitmap = null
            }
        }
    }
    Box(
        Modifier.size(48.dp).clip(RoundedCornerShape(4.dp)).background(TabalaColors.SurfaceMuted),
        contentAlignment = Alignment.Center,
    ) {
        val image = bitmap
        if (image != null) {
            Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Icon(TabalaIcons.Inventory, null, tint = TabalaColors.Navy)
        }
    }
}

@Composable
private fun InventoryErrorBanner(error: InventoryError?, onDismiss: () -> Unit) {
    if (error == null) return
    val text = when (error) {
        InventoryError.CONFLICT -> stringResource(Res.string.inventory_error_conflict)
        InventoryError.INVALID -> stringResource(Res.string.inventory_error_invalid)
        InventoryError.FAILED -> stringResource(Res.string.inventory_error_failed)
    }
    Surface(color = TabalaColors.RedSoft, shape = RoundedCornerShape(4.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), color = TabalaColors.Red)
            TextButton(onClick = onDismiss) { Text("×") }
        }
    }
}

@Composable
private fun statusLabel(status: InventoryStockStatus): String = when (status) {
    InventoryStockStatus.LOW -> stringResource(Res.string.inventory_low_stock)
    InventoryStockStatus.OK -> stringResource(Res.string.inventory_status_ok)
    InventoryStockStatus.UNCOUNTED -> stringResource(Res.string.inventory_uncounted)
}
