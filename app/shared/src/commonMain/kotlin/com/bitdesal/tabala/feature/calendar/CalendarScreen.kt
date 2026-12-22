package com.bitdesal.tabala.feature.calendar

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitdesal.tabala.api.MeResponse
import com.bitdesal.tabala.feature.figures.LineupPanel
import com.bitdesal.tabala.feature.members.MemberChoice
import com.bitdesal.tabala.i18n.LocalLanguage
import com.bitdesal.tabala.i18n.label
import com.bitdesal.tabala.model.enums.EventCategory
import com.bitdesal.tabala.model.enums.EventStatus
import com.bitdesal.tabala.model.enums.PreferredLocale
import com.bitdesal.tabala.platform.copyTextToClipboard
import com.bitdesal.tabala.ui.components.KpiCardItem
import com.bitdesal.tabala.ui.components.KpiFilterStrip
import com.bitdesal.tabala.ui.components.RightSideSheet
import com.bitdesal.tabala.ui.components.SectionHeader
import com.bitdesal.tabala.ui.theme.TabalaColors
import com.bitdesal.tabala.ui.theme.TabalaIcons
import com.bitdesal.tabala.util.DateTimeFormat
import kotlinx.datetime.LocalDate
import kotlinx.datetime.DayOfWeek
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import tabala.app.shared.generated.resources.*
import kotlin.time.Clock

@Composable
fun CalendarScreen(me: MeResponse, eventId: String?, navigate: (String?) -> Unit) {
    val vm = koinViewModel<CalendarViewModel>(key = "calendar:${me.user.id}:${me.permissions}") {
        parametersOf(me.permissions)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val locale = LocalLanguage.current
    val now = remember { Clock.System.now() }
    val today = remember { DateTimeFormat.toMadridLocalDateTime(now).date }

    LaunchedEffect(vm, eventId) { vm.open(eventId) }
    LaunchedEffect(state.closeRequested) { if (state.closeRequested) navigate(null) }

    val filtered = remember(state.events, state.filters) { state.events.filter(state.filters::matches) }
    val listGroups = remember(filtered, state.viewMode) {
        if (state.viewMode != CalendarViewMode.LIST) emptyList()
        else filtered.groupBy { it.date.madridDate() }.toList().sortedBy { it.first }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxWidth < 900.dp
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 80.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    SectionHeader(
                        title = stringResource(Res.string.nav_calendar),
                        subtitle = stringResource(Res.string.calendar_subtitle),
                        primaryActionLabel = if (state.canWrite && !compact) {
                            stringResource(Res.string.calendar_new).uppercase()
                        } else {
                            null
                        },
                        onPrimaryAction = if (state.canWrite && !compact) ({ vm.showCreate(true) }) else null,
                    )
                    CalendarKpiRow(state, filtered, now, locale, compact)
                    CalendarViewToggles(state, vm::setViewMode)
                    CalendarFiltersRow(state, vm::filter, compact, locale)
                    CalendarExportRow(state, vm, compact)
                    if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    CalendarErrorBanner(state.error)
                    if (state.exportDone) {
                        Text(
                            stringResource(Res.string.calendar_export_done),
                            color = TabalaColors.SuccessGreen,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            when (state.viewMode) {
                CalendarViewMode.MONTH -> {
                    item {
                        if (compact) {
                            MonthGrid(filtered, state.month, today, locale, shiftMonth = vm::shiftMonth) { navigate(it) }
                            UpcomingSidebarCard(filtered, now, locale, vm::upcoming)
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                MonthGrid(
                                    filtered,
                                    state.month,
                                    today,
                                    locale,
                                    Modifier.weight(1.6f),
                                    vm::shiftMonth,
                                ) { navigate(it) }
                                UpcomingSidebarCard(
                                    filtered,
                                    now,
                                    locale,
                                    vm::upcoming,
                                    Modifier.weight(1f).widthIn(min = 220.dp, max = 300.dp),
                                )
                            }
                        }
                    }
                    if (!compact) item { LegendRow(locale) }
                }
                CalendarViewMode.LIST -> {
                    if (listGroups.isEmpty() && !state.busy) {
                        item { Text(stringResource(Res.string.calendar_empty), Modifier.padding(20.dp)) }
                    }
                    listGroups.forEach { (date, rows) ->
                        item {
                            Text(
                                DateTimeFormat.formatFullDate(date, locale),
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.titleSmall,
                                color = TabalaColors.Navy,
                            )
                        }
                        items(rows, key = { it.id }) { event ->
                            EventListRow(event, locale) { navigate(event.id) }
                            HorizontalDivider(color = TabalaColors.BorderLight)
                        }
                    }
                }
            }
        }
        if (compact && state.canWrite) {
            FloatingActionButton(
                onClick = { vm.showCreate(true) },
                containerColor = TabalaColors.Red,
                contentColor = TabalaColors.White,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
            ) {
                Icon(TabalaIcons.Add, stringResource(Res.string.calendar_new))
            }
        }
    }

    if (state.creating) NewEventModal(state, vm)
    state.detail?.takeIf { it.event.id == eventId }?.let { detail ->
        EventDetailSheet(detail, state, vm, locale, me) { navigate(null) }
    }
    UpcomingDrawer(
        open = state.upcomingOpen,
        loading = state.upcomingLoading,
        events = state.upcomingEvents,
        filters = state.filters,
        onFilters = vm::filter,
        onDismiss = { vm.upcoming(false) },
        onSelect = { id ->
            vm.upcoming(false)
            navigate(id)
        },
    )
}

@Composable
private fun CalendarKpiRow(
    state: CalendarUiState,
    events: List<CalendarEvent>,
    now: kotlin.time.Instant,
    locale: PreferredLocale,
    compact: Boolean,
) {
    val monthCount = CalendarKpis.thisMonth(events, state.month)
    val nextShow = CalendarKpis.nextPerformance(events, now)?.name ?: stringResource(Res.string.calendar_kpi_none)
    val nextRehearsal = CalendarKpis.nextRehearsal(events, now)?.name ?: stringResource(Res.string.calendar_kpi_none)
    val published = if (state.canSeeStaff) CalendarKpis.publishedOnWeb(events).toString() else "—"
    KpiFilterStrip(
        items = listOf(
            KpiCardItem("m", monthCount.toString(), stringResource(Res.string.calendar_kpi_month), isSelected = false),
            KpiCardItem("s", nextShow, stringResource(Res.string.calendar_kpi_next_show), isSelected = false),
            KpiCardItem("r", nextRehearsal, stringResource(Res.string.calendar_kpi_next_rehearsal), isSelected = false),
            KpiCardItem("p", published, stringResource(Res.string.calendar_kpi_published), isSelected = false),
        ),
        onSelect = {},
        isCompact = compact,
    )
}

@Composable
private fun CalendarViewToggles(state: CalendarUiState, onMode: (CalendarViewMode) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CalendarViewMode.entries.forEach { mode ->
            val selected = state.viewMode == mode
            val label = when (mode) {
                CalendarViewMode.MONTH -> Res.string.calendar_view_month
                CalendarViewMode.LIST -> Res.string.calendar_view_list
            }
            FilterChip(
                selected = selected,
                onClick = { onMode(mode) },
                label = { Text(stringResource(label)) },
            )
        }
    }
}

@Composable
private fun CalendarFiltersRow(
    state: CalendarUiState,
    onFilter: (CalendarFilters) -> Unit,
    compact: Boolean,
    locale: PreferredLocale,
) {
    val categories = listOf(null) + EventCategory.entries
    val statuses = listOf(null) + EventStatus.entries
    val catLabel = state.filters.category?.label(locale) ?: stringResource(Res.string.calendar_all_categories)
    val statusLabel = state.filters.status?.label(locale) ?: stringResource(Res.string.calendar_all_statuses)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = state.filters.search,
            onValueChange = { onFilter(state.filters.copy(search = it)) },
            modifier = Modifier.weight(1f),
            singleLine = true,
            placeholder = { Text(stringResource(Res.string.calendar_search)) },
        )
        if (!compact) {
            MemberChoice(catLabel, categories.map { it?.label(locale) ?: stringResource(Res.string.calendar_all_categories) }, Modifier.widthIn(max = 200.dp)) {
                onFilter(state.filters.copy(category = categories[it]))
            }
            MemberChoice(statusLabel, statuses.map { it?.label(locale) ?: stringResource(Res.string.calendar_all_statuses) }, Modifier.widthIn(max = 180.dp)) {
                onFilter(state.filters.copy(status = statuses[it]))
            }
        }
    }
}

@Composable
private fun CalendarExportRow(state: CalendarUiState, vm: CalendarViewModel, compact: Boolean) {
    if (compact) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CalendarExportRowContent(state, vm)
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            CalendarExportRowContent(state, vm)
        }
    }
}

@Composable
private fun CalendarExportRowContent(state: CalendarUiState, vm: CalendarViewModel) {
    val url = vm.publicIcsFeedUrl()
    OutlinedButton(onClick = {
        copyTextToClipboard(url)
        vm.markIcsCopied()
    }) {
        Text(stringResource(Res.string.calendar_ics_copy))
    }
    if (state.icsCopied) {
        Text(stringResource(Res.string.calendar_ics_copied), style = MaterialTheme.typography.bodySmall)
    }
    Text(url, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
    OutlinedButton(
        onClick = { vm.export("json") },
        enabled = !state.exporting,
    ) {
        Text(
            if (state.exporting) stringResource(Res.string.calendar_export_busy)
            else stringResource(Res.string.calendar_export_json),
        )
    }
    OutlinedButton(onClick = { vm.export("ics") }, enabled = !state.exporting) {
        Text(stringResource(Res.string.calendar_export_ics))
    }
}

@Composable
private fun MonthGrid(
    events: List<CalendarEvent>,
    month: LocalDate,
    today: LocalDate,
    locale: PreferredLocale,
    modifier: Modifier = Modifier,
    shiftMonth: (Int) -> Unit = {},
    onEvent: (String) -> Unit,
) {
    val days = remember(month) { monthGridDays(month.atMonthStart()) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = { shiftMonth(-1) }) {
                Icon(
                    TabalaIcons.ChevronLeft,
                    contentDescription = stringResource(Res.string.calendar_prev_month),
                )
            }
            Text(
                "${DateTimeFormat.formatMonth(month.month, locale)} ${month.year}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            IconButton(onClick = { shiftMonth(1) }) {
                Icon(
                    TabalaIcons.ChevronRight,
                    contentDescription = stringResource(Res.string.calendar_next_month),
                )
            }
        }
        Row(Modifier.fillMaxWidth()) {
            DayOfWeek.entries.forEach { dow ->
                Text(
                    DateTimeFormat.formatWeekday(dow, locale),
                    Modifier.weight(1f).padding(4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        days.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                week.forEach { day ->
                    val inMonth = day.month == month.month
                    val dayEvents = events.filter { it.onDate(day) }.take(3)
                    Column(
                        Modifier
                            .weight(1f)
                            .border(1.dp, TabalaColors.BorderLight, RoundedCornerShape(4.dp))
                            .padding(4.dp)
                            .heightIn(min = 72.dp),
                    ) {
                        val todayMark = day == today
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(if (todayMark) TabalaColors.Navy else Color.Transparent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                day.day.toString(),
                                color = if (todayMark) TabalaColors.White else if (inMonth) TabalaColors.InkPrimary else TabalaColors.InkSecondary,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        dayEvents.forEach { event ->
                            Text(
                                event.name,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(event.category.calendarColor().copy(alpha = 0.2f))
                                    .clickable { onEvent(event.id) }
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendRow(locale: PreferredLocale) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 12.dp)) {
        Text(stringResource(Res.string.calendar_legend), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            EventCategory.entries.forEach { cat ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        Modifier
                            .size(12.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(cat.calendarColor()),
                    )
                    Text(cat.label(locale), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun UpcomingSidebarCard(
    events: List<CalendarEvent>,
    now: kotlin.time.Instant,
    locale: PreferredLocale,
    openDrawer: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val upcoming = remember(events, now) { events.filter { it.date >= now }.sortedBy { it.date }.take(5) }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, TabalaColors.BorderLight),
        color = TabalaColors.White,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.calendar_upcoming_title), style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = { openDrawer(true) }) {
                    Text(stringResource(Res.string.calendar_upcoming_see_all))
                }
            }
            upcoming.forEach { event ->
                EventListRow(event, locale) { }
            }
        }
    }
}

@Composable
internal fun EventListRow(event: CalendarEvent, locale: PreferredLocale, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(event.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            val where = event.locationName ?: event.address
            if (where != null) {
                Text(where, style = MaterialTheme.typography.bodySmall, color = TabalaColors.InkSecondary)
            }
        }
        Text(
            if (event.allDay) stringResource(Res.string.calendar_all_day) else DateTimeFormat.formatTime(event.date, locale),
            style = MaterialTheme.typography.bodySmall,
        )
        Surface(color = event.category.calendarColor().copy(alpha = 0.25f), shape = RoundedCornerShape(4.dp)) {
            Text(
                event.category.label(locale),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelSmall,
            )
        }
        if (event.published == true) {
            Text(stringResource(Res.string.calendar_public_badge), color = TabalaColors.Red, style = MaterialTheme.typography.labelSmall)
        }
        Text("›", style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
internal fun EventDetailSheet(
    detail: CalendarEventDetail,
    state: CalendarUiState,
    vm: CalendarViewModel,
    locale: PreferredLocale,
    me: MeResponse,
    onClose: () -> Unit,
) {
    val event = detail.event
    val staff = detail as? CalendarEventDetail.Staff
    var editing by remember(event.id) { mutableStateOf(false) }
    var confirmDelete by remember(event.id) { mutableStateOf(false) }
    if (editing && staff != null) {
        EditEventModal(staff.full, state, vm) { editing = false }
    }
    RightSideSheet(
        title = event.name,
        subtitle = DateTimeFormat.formatDateTime(event.date, locale),
        onDismiss = { if (!state.busy) onClose() },
        onSave = onClose,
        saveLabel = null,
        cancelLabel = stringResource(Res.string.action_close),
    ) {
        CalendarErrorBanner(state.error)
        Text(event.category.label(locale), style = MaterialTheme.typography.labelLarge)
        val where = event.locationName ?: event.address
        if (where != null) Text(where, style = MaterialTheme.typography.bodyMedium)
        if (event.published == true) {
            Text(stringResource(Res.string.calendar_public_badge), color = TabalaColors.Red)
        }
        Text(stringResource(Res.string.calendar_detail_attendance), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(Res.string.calendar_detail_attendance_slot), style = MaterialTheme.typography.bodySmall)
        LineupPanel(me, event.id)
        if (state.canSeeBoard && event.contractId != null) {
            TextButton(onClick = { /* contracts slice */ }) {
                Text("${stringResource(Res.string.calendar_detail_contract)}: ${event.contractId}")
            }
        }
        if (state.canWrite && staff != null) {
            Spacer(Modifier.height(8.dp))
            Button(onClick = { editing = true }, enabled = !state.busy) {
                Text(stringResource(Res.string.calendar_edit))
            }
            TextButton(onClick = { confirmDelete = true }, enabled = !state.busy) {
                Text(stringResource(Res.string.calendar_delete), color = TabalaColors.Red)
            }
        }
    }
    if (confirmDelete && staff != null) {
        AlertDialog(
            onDismissRequest = { if (!state.busy) confirmDelete = false },
            title = { Text(stringResource(Res.string.calendar_delete)) },
            text = { Text(stringResource(Res.string.calendar_delete_confirm, event.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        vm.delete()
                    },
                    enabled = !state.busy,
                ) {
                    Text(stringResource(Res.string.calendar_delete), color = TabalaColors.Red)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }, enabled = !state.busy) {
                    Text(stringResource(Res.string.action_cancel))
                }
            },
        )
    }
}

@Composable
internal fun CalendarErrorBanner(error: CalendarError?) {
    val message = when (error) {
        CalendarError.CONFLICT -> Res.string.calendar_error_conflict
        CalendarError.IN_USE -> Res.string.calendar_error_in_use
        CalendarError.INVALID, CalendarError.FAILED -> Res.string.calendar_error_failed
        null -> return
    }
    Text(
        stringResource(message),
        color = TabalaColors.Red,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(vertical = 4.dp),
    )
}