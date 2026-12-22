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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitdesal.tabala.api.MeResponse
import com.bitdesal.tabala.feature.attendance.EventAttendanceSection
import com.bitdesal.tabala.feature.figures.LineupPanel
import com.bitdesal.tabala.feature.members.MemberChoice
import com.bitdesal.tabala.i18n.LocalLanguage
import com.bitdesal.tabala.i18n.label
import com.bitdesal.tabala.model.FileRef
import com.bitdesal.tabala.model.enums.EventCategory
import com.bitdesal.tabala.model.enums.EventStatus
import com.bitdesal.tabala.model.enums.PreferredLocale
import com.bitdesal.tabala.ui.components.CenteredFormModal
import com.bitdesal.tabala.ui.components.FormTabBar
import com.bitdesal.tabala.ui.components.FormTabCard
import com.bitdesal.tabala.ui.components.KpiCardItem
import com.bitdesal.tabala.ui.components.KpiFilterStrip
import com.bitdesal.tabala.ui.components.RemoteFileImage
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
                    if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    CalendarErrorBanner(state.error)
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

private enum class EventModalTab { BASIC, LOGISTICS, ATTENDANCE, LINEUPS }

private val EventModalTab.titleRes
    get() = when (this) {
        EventModalTab.BASIC -> Res.string.calendar_section_basic
        EventModalTab.LOGISTICS -> Res.string.calendar_section_logistics
        EventModalTab.ATTENDANCE -> Res.string.calendar_detail_attendance
        EventModalTab.LINEUPS -> Res.string.fig_lineups
    }

@OptIn(ExperimentalLayoutApi::class)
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
    val staffEvent = (detail as? CalendarEventDetail.Staff)?.full
    val editable = state.canWrite && staffEvent != null
    val draft = remember(staffEvent, locale) {
        staffEvent?.let { EventDraft(it.editable(), locale) }
    }
    val tabs = remember(editable) {
        if (editable) {
            EventModalTab.entries
        } else {
            listOf(EventModalTab.BASIC, EventModalTab.ATTENDANCE, EventModalTab.LINEUPS)
        }
    }
    var selectedTab by remember(event.id) { mutableStateOf(EventModalTab.BASIC) }
    val uriHandler = LocalUriHandler.current
    var confirmDelete by remember(event.id) { mutableStateOf(false) }
    var zoomedImage by remember(event.id) { mutableStateOf<FileRef?>(null) }

    zoomedImage?.let { file ->
        EventImageLightboxDialog(
            file = file,
            title = event.name,
            vm = vm,
            onDismiss = { zoomedImage = null },
        )
    }

    val subtitle = if (event.allDay) {
        val startText = DateTimeFormat.formatShortDate(event.date.madridDate(), locale)
        val endDay = event.endDate?.madridDate()
        val range = if (endDay != null && endDay != event.date.madridDate()) {
            "$startText – ${DateTimeFormat.formatShortDate(endDay, locale)}"
        } else {
            startText
        }
        "$range · ${stringResource(Res.string.calendar_all_day)}"
    } else {
        val startText = DateTimeFormat.formatDateTime(event.date, locale)
        val endInstant = event.endDate
        if (endInstant != null) {
            val sameDay = endInstant.madridDate() == event.date.madridDate()
            val endText = if (sameDay) {
                DateTimeFormat.formatTime(endInstant, locale)
            } else {
                DateTimeFormat.formatDateTime(endInstant, locale)
            }
            "$startText – $endText"
        } else {
            startText
        }
    }

    val showSaveFooter = draft != null && (selectedTab == EventModalTab.BASIC || selectedTab == EventModalTab.LOGISTICS)

    CenteredFormModal(
        title = if (editable) stringResource(Res.string.calendar_edit) else event.name,
        subtitle = if (editable) "${event.name} · $subtitle" else subtitle,
        onDismiss = { if (!state.busy) onClose() },
        onConfirm = {
            if (draft != null && showSaveFooter) {
                val body = draft.toCreate(locale)
                if (body == null) {
                    vm.invalid()
                } else {
                    vm.save(input = body)
                }
            } else {
                onClose()
            }
        },
        confirmLabel = if (showSaveFooter) stringResource(Res.string.action_save) else null,
        cancelLabel = stringResource(if (showSaveFooter) Res.string.action_cancel else Res.string.action_close),
        confirmEnabled = draft?.dirty(locale) == true && draft.name.isNotBlank() && draft.startDate.isNotBlank(),
        isSubmitting = state.busy,
        maxWidth = 720.dp,
        maxHeight = 720.dp,
    ) {
        CalendarErrorBanner(state.error)

        // Cover image header (when present)
        detail.image?.let { cover ->
            RemoteFileImage(
                file = cover,
                loadBytes = vm::imageBytes,
                thumbnail = false,
                contentDescription = event.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { zoomedImage = cover },
            )
        }

        // Category, status, public badges & Add to Google Calendar action
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                Surface(color = event.category.calendarColor().copy(alpha = 0.2f), shape = RoundedCornerShape(6.dp)) {
                    Text(
                        text = event.category.label(locale),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                Surface(color = TabalaColors.SurfaceMuted, shape = RoundedCornerShape(6.dp)) {
                    Text(
                        text = event.status.label(locale),
                        style = MaterialTheme.typography.labelMedium,
                        color = TabalaColors.InkSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                if (event.published == true) {
                    Surface(color = TabalaColors.RedSoft, shape = RoundedCornerShape(6.dp)) {
                        Text(
                            text = stringResource(Res.string.calendar_public_badge),
                            style = MaterialTheme.typography.labelMedium,
                            color = TabalaColors.Red,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            OutlinedButton(
                onClick = {
                    val location = listOfNotNull(event.locationName, event.address).joinToString(", ").ifBlank { null }
                    uriHandler.openUri(
                        googleCalendarUrl(
                            name = event.name,
                            date = event.date,
                            endDate = event.endDate,
                            allDay = event.allDay,
                            description = detail.description,
                            location = location,
                        ),
                    )
                },
            ) {
                Text(stringResource(Res.string.calendar_add_to_google_calendar))
            }
        }

        FormTabBar(
            tabs = tabs,
            selected = selectedTab,
            label = { stringResource(it.titleRes) },
            onSelect = { selectedTab = it },
            enabled = !state.busy,
        )

        FormTabCard(title = stringResource(selectedTab.titleRes)) {
            when (selectedTab) {
                EventModalTab.BASIC -> {
                    if (draft != null && staffEvent != null) {
                        EventBasicAndDateFields(draft = draft, state = state, locale = locale)
                        HorizontalDivider(color = TabalaColors.BorderLight)
                        EventLocationFields(draft = draft, busy = state.busy)
                        if (state.canSeeBoard && event.contractId != null) {
                            TextButton(onClick = { /* contracts slice */ }) {
                                Text("${stringResource(Res.string.calendar_detail_contract)}: ${event.contractId}")
                            }
                        }
                        TextButton(
                            onClick = { confirmDelete = true },
                            enabled = !state.busy,
                        ) {
                            Text(stringResource(Res.string.calendar_delete), color = TabalaColors.Red)
                        }
                    } else {
                        ReadOnlyEventDetailsContent(
                            detail = detail,
                            state = state,
                            locale = locale,
                            vm = vm,
                            onOpenLink = uriHandler::openUri,
                            onZoomImage = { zoomedImage = it },
                        )
                    }
                }
                EventModalTab.LOGISTICS -> {
                    if (draft != null && staffEvent != null) {
                        EventLogisticsFields(draft = draft, state = state, locale = locale)
                        HorizontalDivider(color = TabalaColors.BorderLight)
                        EventMediaEditorSection(
                            eventId = staffEvent.id,
                            existingCover = staffEvent.image,
                            existingGallery = staffEvent.gallery,
                            draft = draft,
                            busy = state.busy,
                            vm = vm,
                        )
                    }
                }
                EventModalTab.ATTENDANCE -> {
                    EventAttendanceSection(
                        me = me,
                        detail = detail,
                        onAttendanceChanged = vm::refreshDetail,
                        onOpenAttendance = if (editable) ({ vm.setAttendanceOpen(true) }) else null,
                    )
                }
                EventModalTab.LINEUPS -> {
                    LineupPanel(me, event.id)
                }
            }
        }
    }

    if (confirmDelete && staffEvent != null) {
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReadOnlyEventDetailsContent(
    detail: CalendarEventDetail,
    state: CalendarUiState,
    locale: PreferredLocale,
    vm: CalendarViewModel,
    onOpenLink: (String) -> Unit,
    onZoomImage: (FileRef) -> Unit,
) {
    val event = detail.event
    if (!detail.description.isNullOrBlank()) {
        Text(
            text = detail.description.orEmpty(),
            style = MaterialTheme.typography.bodyMedium,
            color = TabalaColors.InkPrimary,
        )
    }
    if (!event.locationName.isNullOrBlank() || !event.address.isNullOrBlank()) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(Res.string.calendar_section_location),
                style = MaterialTheme.typography.labelMedium,
                color = TabalaColors.InkSecondary,
            )
            if (!event.locationName.isNullOrBlank()) {
                Text(
                    text = event.locationName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
            }
            if (!event.address.isNullOrBlank()) {
                Text(
                    text = event.address,
                    style = MaterialTheme.typography.bodySmall,
                    color = TabalaColors.InkSecondary,
                )
            }
        }
    }
    val externalLink = detail.link
    if (!externalLink.isNullOrBlank()) {
        TextButton(onClick = { onOpenLink(externalLink) }) {
            Text("${stringResource(Res.string.calendar_open_link)}: $externalLink")
        }
    }
    val ownerName = detail.ownerId?.let { id ->
        state.owners.firstOrNull { it.id == id }?.fullName ?: id
    }
    val hasLogistics = detail.meetingTime != null ||
        !detail.meetingPoint.isNullOrBlank() ||
        detail.dressCode != null ||
        ownerName != null
    if (hasLogistics) {
        Surface(
            color = TabalaColors.SurfaceMuted,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, TabalaColors.BorderLight),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(Res.string.calendar_section_logistics),
                    style = MaterialTheme.typography.labelLarge,
                )
                detail.meetingTime?.let { mt ->
                    EventMetaLine(
                        label = stringResource(Res.string.calendar_meeting_time),
                        value = DateTimeFormat.formatTime(mt, locale),
                    )
                }
                if (!detail.meetingPoint.isNullOrBlank()) {
                    EventMetaLine(
                        label = stringResource(Res.string.calendar_meeting_point),
                        value = detail.meetingPoint.orEmpty(),
                    )
                }
                detail.dressCode?.let { dc ->
                    EventMetaLine(
                        label = stringResource(Res.string.calendar_dress_code),
                        value = dc.label(locale),
                    )
                }
                if (ownerName != null) {
                    EventMetaLine(
                        label = stringResource(Res.string.calendar_owner),
                        value = ownerName,
                    )
                }
            }
        }
    }
    if (detail.gallery.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(Res.string.calendar_section_media),
                style = MaterialTheme.typography.labelMedium,
                color = TabalaColors.InkSecondary,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                detail.gallery.forEach { photo ->
                    RemoteFileImage(
                        file = photo,
                        loadBytes = vm::imageBytes,
                        thumbnail = true,
                        contentDescription = event.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, TabalaColors.BorderLight, RoundedCornerShape(8.dp))
                            .clickable { onZoomImage(photo) },
                    )
                }
            }
        }
    }
}

@Composable
private fun EventMetaLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TabalaColors.InkSecondary,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = TabalaColors.InkPrimary,
        )
    }
}

@Composable
private fun EventImageLightboxDialog(
    file: FileRef,
    title: String,
    vm: CalendarViewModel,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = TabalaColors.White,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RemoteFileImage(
                    file = file,
                    loadBytes = vm::imageBytes,
                    thumbnail = false,
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 220.dp, max = 520.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(Res.string.action_close))
                    }
                }
            }
        }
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