package com.bitdesal.tabala.feature.calendar

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bitdesal.tabala.i18n.LocalLanguage
import com.bitdesal.tabala.i18n.label
import com.bitdesal.tabala.model.enums.EventCategory
import com.bitdesal.tabala.ui.components.RightSideSheet
import org.jetbrains.compose.resources.stringResource
import tabala.app.shared.generated.resources.*
import kotlin.time.Clock

@Composable
internal fun UpcomingDrawer(
    open: Boolean,
    loading: Boolean,
    events: List<CalendarEvent>,
    filters: CalendarFilters,
    onFilters: (CalendarFilters) -> Unit,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    if (!open) return
    val locale = LocalLanguage.current
    val sorted = remember(events) { events.sortedBy { it.date } }
    val filtered = remember(sorted, filters) { sorted.filter(filters::matches) }
    RightSideSheet(
        title = stringResource(Res.string.calendar_upcoming_drawer_title),
        onDismiss = onDismiss,
        onSave = onDismiss,
        saveLabel = null,
        cancelLabel = stringResource(Res.string.action_close),
    ) {
        OutlinedTextField(
            value = filters.search,
            onValueChange = { onFilters(filters.copy(search = it)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text(stringResource(Res.string.calendar_search)) },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = filters.category == null,
                onClick = { onFilters(filters.copy(category = null)) },
                label = { Text(stringResource(Res.string.calendar_all_categories)) },
            )
            EventCategory.entries.take(6).forEach { category ->
                FilterChip(
                    selected = filters.category == category,
                    onClick = {
                        onFilters(filters.copy(category = if (filters.category == category) null else category))
                    },
                    label = { Text(category.label(locale)) },
                )
            }
        }
        if (loading) {
            CircularProgressIndicator(Modifier.padding(vertical = 16.dp))
        } else if (filtered.isEmpty()) {
            Text(stringResource(Res.string.calendar_empty))
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filtered, key = { it.id }) { event ->
                    EventListRow(event, locale, onClick = { onSelect(event.id) })
                }
            }
        }
    }
}