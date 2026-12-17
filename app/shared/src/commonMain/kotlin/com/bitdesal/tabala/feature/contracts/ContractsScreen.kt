package com.bitdesal.tabala.feature.contracts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitdesal.tabala.api.MeResponse
import com.bitdesal.tabala.api.MoneyCents
import com.bitdesal.tabala.feature.members.MemberChoice
import com.bitdesal.tabala.i18n.LocalLanguage
import com.bitdesal.tabala.i18n.label
import com.bitdesal.tabala.model.Contract
import com.bitdesal.tabala.model.enums.ContractType
import com.bitdesal.tabala.model.enums.PreferredLocale
import com.bitdesal.tabala.ui.components.KpiCardItem
import com.bitdesal.tabala.ui.components.KpiFilterStrip
import com.bitdesal.tabala.ui.components.SectionHeader
import com.bitdesal.tabala.ui.theme.TabalaColors
import com.bitdesal.tabala.ui.theme.TabalaIcons
import com.bitdesal.tabala.util.DateTimeFormat
import com.bitdesal.tabala.util.MoneyFormat
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import tabala.app.shared.generated.resources.Res
import tabala.app.shared.generated.resources.cd_close
import tabala.app.shared.generated.resources.contracts_advance
import tabala.app.shared.generated.resources.contracts_all_types
import tabala.app.shared.generated.resources.contracts_archived
import tabala.app.shared.generated.resources.contracts_board
import tabala.app.shared.generated.resources.contracts_col_amount
import tabala.app.shared.generated.resources.contracts_col_client
import tabala.app.shared.generated.resources.contracts_col_next_action
import tabala.app.shared.generated.resources.contracts_col_performance
import tabala.app.shared.generated.resources.contracts_col_status
import tabala.app.shared.generated.resources.contracts_col_title
import tabala.app.shared.generated.resources.contracts_col_type
import tabala.app.shared.generated.resources.contracts_create_event
import tabala.app.shared.generated.resources.contracts_dash
import tabala.app.shared.generated.resources.contracts_dipu_percent
import tabala.app.shared.generated.resources.contracts_empty
import tabala.app.shared.generated.resources.contracts_error_conflict
import tabala.app.shared.generated.resources.contracts_error_failed
import tabala.app.shared.generated.resources.contracts_error_invalid
import tabala.app.shared.generated.resources.contracts_error_linked
import tabala.app.shared.generated.resources.contracts_kpi_confirmed
import tabala.app.shared.generated.resources.contracts_kpi_dipu
import tabala.app.shared.generated.resources.contracts_kpi_open
import tabala.app.shared.generated.resources.contracts_kpi_overdue
import tabala.app.shared.generated.resources.contracts_kpi_overdue_hint
import tabala.app.shared.generated.resources.contracts_kpi_pending
import tabala.app.shared.generated.resources.contracts_linked_event
import tabala.app.shared.generated.resources.contracts_new
import tabala.app.shared.generated.resources.contracts_open_event
import tabala.app.shared.generated.resources.contracts_open_value
import tabala.app.shared.generated.resources.contracts_search
import tabala.app.shared.generated.resources.contracts_sort_down
import tabala.app.shared.generated.resources.contracts_sort_up
import tabala.app.shared.generated.resources.contracts_subtitle
import tabala.app.shared.generated.resources.contracts_table
import tabala.app.shared.generated.resources.contracts_year
import tabala.app.shared.generated.resources.nav_contracts

private val COLUMN_WIDTH = 280.dp
private val SEARCH_DEBOUNCE_MS = 300L

@Composable
fun ContractsScreen(
    me: MeResponse,
    contractId: String?,
    onOpenContract: (String?) -> Unit,
    onOpenEvent: (String) -> Unit,
) {
    val vm = koinViewModel<ContractsViewModel>(key = "contracts:${me.user.id}:${me.permissions}") {
        parametersOf(me.permissions)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    LaunchedEffect(contractId) { vm.select(contractId) }
    LaunchedEffect(state.closeRequested) {
        if (state.closeRequested) {
            creating = false
            onOpenContract(null)
            vm.consumeClose()
        }
    }
    val overlayOpen = creating || state.selected != null || state.prompt != null
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxWidth < 900.dp
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    SectionHeader(
                        title = stringResource(Res.string.nav_contracts),
                        subtitle = stringResource(Res.string.contracts_subtitle),
                        primaryActionLabel = if (state.canEdit) stringResource(Res.string.contracts_new) else null,
                        onPrimaryAction = if (state.canEdit) {
                            {
                                vm.clearError()
                                onOpenContract(null)
                                creating = true
                            }
                        } else {
                            null
                        },
                    )
                    ContractKpis(state) { vm.selectKpi(it) }
                    if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    state.linkedEventId?.let { eventId ->
                        LinkedEventBanner(onOpen = { onOpenEvent(eventId) })
                    }
                    if (!overlayOpen) ContractErrorBanner(state.error, vm::clearError)
                    ContractFilters(state, compact, vm)
                    if (state.visible.isEmpty() && !state.busy) {
                        Text(stringResource(Res.string.contracts_empty), color = TabalaColors.InkSecondary)
                    }
                }
            }
            item {
                if (state.mode == ContractsViewMode.BOARD) {
                    ContractBoard(state, onOpenContract, onOpenEvent, vm::advance, vm::createEvent)
                } else {
                    ContractTable(state, onOpenContract) { field -> vm.updateFilters(state.filters.toggled(field)) }
                }
            }
        }
    }
    if (creating) {
        NewContractModal(
            busy = state.busy,
            error = { ContractErrorBanner(state.error, vm::clearError) },
            onDismiss = { creating = false },
            onSave = { vm.save(null, it) },
        )
    }
    if (!creating) {
        state.selected?.let { contract ->
            ContractEditDrawer(
                contract = contract,
                busy = state.busy,
                canEdit = state.canEdit,
                canHardDelete = state.canHardDelete,
                error = { ContractErrorBanner(state.error, vm::clearError) },
                onDismiss = { onOpenContract(null) },
                onSave = { vm.save(contract, it) },
                onCreateEvent = { vm.createEvent(contract) },
                onOpenEvent = onOpenEvent,
                onArchive = {
                    vm.archive(contract.id)
                    onOpenContract(null)
                },
                onHardDelete = {
                    vm.hardDelete(contract.id)
                    onOpenContract(null)
                },
            )
        }
    }
    when (val prompt = state.prompt) {
        is ContractPrompt.DipuConfirm -> DipuConfirmDialog(
            confirmed = state.summary.dipuCatalog.confirmed,
            limit = state.summary.dipuCatalog.limit,
            onConfirm = vm::confirmDipu,
            onDismiss = vm::dismissPrompt,
        )
        is ContractPrompt.EventDate -> EventDateDialog(
            busy = state.busy,
            onDismiss = vm::dismissPrompt,
            onSubmit = { date, end, allDay -> vm.submitEventDate(prompt.contractId, date, end, allDay) },
        )
        null -> Unit
    }
}

@Composable
private fun ContractKpis(state: ContractsUiState, onSelect: (ContractKpi) -> Unit) {
    val locale = LocalLanguage.current
    val summary = state.summary
    val dipu = summary.dipuCatalog
    val percent = if (dipu.limit == 0) 0 else (dipu.confirmed * 100) / dipu.limit
    val progress = if (dipu.limit == 0) 0f else dipu.confirmed.toFloat() / dipu.limit.toFloat()
    val filters = state.filters
    KpiFilterStrip(
        items = listOf(
            KpiCardItem(
                id = ContractKpi.CONFIRMED_INCOME.name,
                value = MoneyFormat.format(summary.confirmedIncome, locale),
                label = stringResource(Res.string.contracts_kpi_confirmed),
                sublabel = filters.year.toString(),
                isSelected = filters.kpi == ContractKpi.CONFIRMED_INCOME,
            ),
            KpiCardItem(
                id = ContractKpi.OPEN.name,
                value = stringResource(
                    Res.string.contracts_open_value,
                    summary.openCount,
                    MoneyFormat.format(summary.openAmount, locale),
                ),
                label = stringResource(Res.string.contracts_kpi_open),
                isSelected = filters.kpi == ContractKpi.OPEN,
            ),
            KpiCardItem(
                id = ContractKpi.PENDING_PAYMENT.name,
                value = MoneyFormat.format(summary.pendingPaymentAmount, locale),
                label = stringResource(Res.string.contracts_kpi_pending),
                isSelected = filters.kpi == ContractKpi.PENDING_PAYMENT,
            ),
            KpiCardItem(
                id = ContractKpi.OVERDUE.name,
                value = summary.overdueCount.toString(),
                label = stringResource(Res.string.contracts_kpi_overdue),
                sublabel = if (summary.overdueCount > 0) {
                    stringResource(Res.string.contracts_kpi_overdue_hint)
                } else {
                    null
                },
                isSelected = filters.kpi == ContractKpi.OVERDUE,
                isAlert = summary.overdueCount > 0,
            ),
            KpiCardItem(
                id = ContractKpi.DIPU.name,
                value = "${dipu.confirmed} / ${dipu.limit}",
                label = stringResource(Res.string.contracts_kpi_dipu),
                sublabel = stringResource(Res.string.contracts_dipu_percent, percent),
                isSelected = filters.kpi == ContractKpi.DIPU,
                progress = progress,
            ),
        ),
        onSelect = { id -> onSelect(ContractKpi.valueOf(id)) },
        isCompact = true,
    )
}

@Composable
private fun ContractFilters(state: ContractsUiState, compact: Boolean, vm: ContractsViewModel) {
    val filters = state.filters
    var query by remember { mutableStateOf(filters.query) }
    LaunchedEffect(query) {
        delay(SEARCH_DEBOUNCE_MS)
        val current = vm.state.value.filters
        if (query != current.query) vm.updateFilters(current.copy(query = query))
    }
    val locale = LocalLanguage.current
    val types = listOf<ContractType?>(null) + ContractType.entries
    val anchorYear = remember { filters.year }
    val years = (anchorYear - 1..anchorYear + 1).toList()
    if (compact) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SearchField(query) { query = it }
            ViewToggle(state.mode, vm::showBoard, vm::showTable)
            TypeAndYear(filters, types, years, locale) { vm.updateFilters(it) }
            ArchivedToggle(filters.archived) { vm.updateFilters(filters.copy(archived = !filters.archived)) }
        }
    } else {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SearchField(query, Modifier.weight(1f)) { query = it }
            ViewToggle(state.mode, vm::showBoard, vm::showTable)
            TypeAndYear(filters, types, years, locale, Modifier.width(360.dp)) { vm.updateFilters(it) }
            ArchivedToggle(filters.archived) { vm.updateFilters(filters.copy(archived = !filters.archived)) }
        }
    }
}

@Composable
private fun TypeAndYear(
    filters: ContractsFilters,
    types: List<ContractType?>,
    years: List<Int>,
    locale: PreferredLocale,
    modifier: Modifier = Modifier,
    onFilter: (ContractsFilters) -> Unit,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MemberChoice(
            label = filters.type?.label(locale) ?: stringResource(Res.string.contracts_all_types),
            options = types.map { it?.label(locale) ?: stringResource(Res.string.contracts_all_types) },
            modifier = Modifier.weight(1f),
        ) { index -> onFilter(filters.copy(type = types[index])) }
        MemberChoice(
            label = stringResource(Res.string.contracts_year) + " " + filters.year,
            options = years.map { it.toString() },
            modifier = Modifier.width(120.dp),
        ) { index -> onFilter(filters.copy(year = years[index])) }
    }
}

@Composable
private fun SearchField(query: String, modifier: Modifier = Modifier, onQuery: (String) -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        placeholder = {
            Text(stringResource(Res.string.contracts_search), maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
    )
}

@Composable
private fun ViewToggle(mode: ContractsViewMode, onBoard: () -> Unit, onTable: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ToggleButton(stringResource(Res.string.contracts_board), mode == ContractsViewMode.BOARD, onBoard)
        ToggleButton(stringResource(Res.string.contracts_table), mode == ContractsViewMode.TABLE, onTable)
    }
}

@Composable
private fun ToggleButton(label: String, selected: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, if (selected) TabalaColors.Black else TabalaColors.BorderLight),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (selected) TabalaColors.White else TabalaColors.SurfaceMuted,
            contentColor = TabalaColors.Black,
        ),
    ) { Text(label) }
}

@Composable
private fun ArchivedToggle(selected: Boolean, onClick: () -> Unit) {
    ToggleButton(stringResource(Res.string.contracts_archived), selected, onClick)
}

@Composable
private fun ContractBoard(
    state: ContractsUiState,
    onOpen: (String) -> Unit,
    onOpenEvent: (String) -> Unit,
    onAdvance: (Contract) -> Unit,
    onCreateEvent: (Contract) -> Unit,
) {
    val locale = LocalLanguage.current
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        state.columns.forEach { column ->
            Column(
                Modifier.width(COLUMN_WIDTH).padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        column.status.label(locale),
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(columnMoney(column.contracts, locale), color = TabalaColors.InkSecondary)
                }
                Text(
                    column.contracts.size.toString(),
                    color = TabalaColors.InkSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
                column.contracts.forEach { contract ->
                    ContractCard(contract, state.canEdit, state.busy, onOpen, onOpenEvent, onAdvance, onCreateEvent)
                }
            }
        }
    }
}

@Composable
private fun ContractCard(
    contract: Contract,
    canEdit: Boolean,
    busy: Boolean,
    onOpen: (String) -> Unit,
    onOpenEvent: (String) -> Unit,
    onAdvance: (Contract) -> Unit,
    onCreateEvent: (Contract) -> Unit,
) {
    val locale = LocalLanguage.current
    val dash = stringResource(Res.string.contracts_dash)
    Surface(
        modifier = Modifier.fillMaxWidth().clickable { onOpen(contract.id) },
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, TabalaColors.BorderLight),
        color = TabalaColors.White,
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Surface(color = TabalaColors.CreamHighlight, shape = RoundedCornerShape(4.dp)) {
                    Text(
                        contract.type.label(locale),
                        Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        color = TabalaColors.Navy,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (canEdit && nextContractStatus(contract.status) != null) {
                    IconButton(onClick = { onAdvance(contract) }, enabled = !busy, modifier = Modifier.size(32.dp)) {
                        Icon(
                            TabalaIcons.ChevronRight,
                            stringResource(Res.string.contracts_advance),
                            tint = TabalaColors.Red,
                        )
                    }
                }
            }
            Text(contract.title, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            contract.client?.municipality?.let {
                Text(it, color = TabalaColors.InkSecondary, style = MaterialTheme.typography.bodySmall)
            }
            Text(contract.amount?.let { MoneyFormat.format(it, locale) } ?: dash, fontWeight = FontWeight.Bold)
            HorizontalDivider(color = TabalaColors.BorderLight)
            val actionColor = if (contract.overdue) TabalaColors.Red else TabalaColors.InkSecondary
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (contract.overdue) Icon(TabalaIcons.Warning, null, Modifier.size(16.dp), tint = TabalaColors.Red)
                Text(
                    contract.nextAction ?: dash,
                    Modifier.weight(1f),
                    color = actionColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                contract.nextActionAt?.let { Text(DateTimeFormat.formatShortDate(it, locale), color = actionColor) }
            }
            if (canEdit && contract.eventId == null) {
                TextButton(onClick = { onCreateEvent(contract) }, enabled = !busy) {
                    Text(stringResource(Res.string.contracts_create_event))
                }
            } else {
                contract.eventId?.let { eventId ->
                    TextButton(onClick = { onOpenEvent(eventId) }) {
                        Text(stringResource(Res.string.contracts_open_event))
                    }
                }
            }
        }
    }
}

@Composable
private fun ContractTable(state: ContractsUiState, onOpen: (String) -> Unit, onSort: (ContractSort) -> Unit) {
    val locale = LocalLanguage.current
    val dash = stringResource(Res.string.contracts_dash)
    Column(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        TableRow(header = true) {
            SortCell(
                stringResource(Res.string.contracts_col_title),
                ContractSort.TITLE,
                state,
                onSort,
                Modifier.weight(1.6f),
            )
            HeaderCell(stringResource(Res.string.contracts_col_type), Modifier.weight(1.1f))
            HeaderCell(stringResource(Res.string.contracts_col_status), Modifier.weight(1.1f))
            HeaderCell(stringResource(Res.string.contracts_col_client), Modifier.weight(1.2f))
            SortCell(
                stringResource(Res.string.contracts_col_amount),
                ContractSort.AMOUNT,
                state,
                onSort,
                Modifier.weight(0.9f),
            )
            SortCell(
                stringResource(Res.string.contracts_col_next_action),
                ContractSort.NEXT_ACTION_AT,
                state,
                onSort,
                Modifier.weight(1.2f),
            )
            SortCell(
                stringResource(Res.string.contracts_col_performance),
                ContractSort.PERFORMANCE_DATE,
                state,
                onSort,
                Modifier.weight(1f),
            )
        }
        state.visible.forEach { contract ->
            TableRow(onClick = { onOpen(contract.id) }) {
                BodyCell(contract.title, Modifier.weight(1.6f))
                BodyCell(contract.type.label(locale), Modifier.weight(1.1f))
                BodyCell(contract.status.label(locale), Modifier.weight(1.1f))
                BodyCell(contract.client?.name ?: dash, Modifier.weight(1.2f))
                BodyCell(contract.amount?.let { MoneyFormat.format(it, locale) } ?: dash, Modifier.weight(0.9f))
                BodyCell(
                    contract.nextActionAt?.let { DateTimeFormat.formatShortDate(it, locale) } ?: dash,
                    Modifier.weight(1.2f),
                )
                BodyCell(performanceLabel(contract, locale, dash), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun TableRow(
    header: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val clickable = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    Column(Modifier.fillMaxWidth().widthIn(min = 980.dp).then(clickable)) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
        if (!header) HorizontalDivider(color = TabalaColors.BorderLight)
    }
}

@Composable
private fun SortCell(
    label: String,
    field: ContractSort,
    state: ContractsUiState,
    onSort: (ContractSort) -> Unit,
    modifier: Modifier,
) {
    val mark = when {
        state.filters.sort != field -> ""
        state.filters.sortDescending -> " " + stringResource(Res.string.contracts_sort_down)
        else -> " " + stringResource(Res.string.contracts_sort_up)
    }
    TextButton(onClick = { onSort(field) }, modifier = modifier) {
        Text(label + mark, maxLines = 1, overflow = TextOverflow.Ellipsis, color = TabalaColors.Black)
    }
}

@Composable
private fun HeaderCell(label: String, modifier: Modifier) {
    Text(
        label,
        modifier.padding(horizontal = 12.dp),
        color = TabalaColors.InkSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun BodyCell(text: String, modifier: Modifier) {
    Text(text, modifier.padding(horizontal = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun LinkedEventBanner(onOpen: () -> Unit) {
    Surface(color = TabalaColors.CreamHighlight, shape = RoundedCornerShape(4.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.contracts_linked_event), Modifier.weight(1f))
            TextButton(onClick = onOpen) { Text(stringResource(Res.string.contracts_open_event)) }
        }
    }
}

@Composable
private fun ContractErrorBanner(error: ContractError?, onDismiss: () -> Unit) {
    if (error == null) return
    val text = when (error) {
        ContractError.CONFLICT -> stringResource(Res.string.contracts_error_conflict)
        ContractError.ALREADY_LINKED -> stringResource(Res.string.contracts_error_linked)
        ContractError.INVALID -> stringResource(Res.string.contracts_error_invalid)
        ContractError.FAILED -> stringResource(Res.string.contracts_error_failed)
    }
    Surface(color = TabalaColors.RedSoft, shape = RoundedCornerShape(4.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), color = TabalaColors.Red)
            IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = TabalaIcons.Close,
                    contentDescription = stringResource(Res.string.cd_close),
                    tint = TabalaColors.Red,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

private fun columnMoney(contracts: List<Contract>, locale: PreferredLocale): String {
    val cents = contracts.sumOf { it.amount?.cents ?: 0L }
    return MoneyFormat.format(MoneyCents(cents), locale)
}

private fun ContractsFilters.toggled(field: ContractSort): ContractsFilters = if (sort == field) {
    copy(sortDescending = !sortDescending)
} else {
    copy(sort = field, sortDescending = field != ContractSort.TITLE)
}

private fun performanceLabel(contract: Contract, locale: PreferredLocale, dash: String): String {
    val date = contract.performanceDate ?: return dash
    return DateTimeFormat.formatShortDate(DateTimeFormat.toMadridLocalDateTime(date).date, locale)
}
