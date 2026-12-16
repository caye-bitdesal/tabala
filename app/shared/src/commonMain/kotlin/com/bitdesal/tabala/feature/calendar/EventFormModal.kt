package com.bitdesal.tabala.feature.calendar

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bitdesal.tabala.i18n.LocalLanguage
import com.bitdesal.tabala.i18n.label
import com.bitdesal.tabala.model.Event
import com.bitdesal.tabala.model.EventCreate
import com.bitdesal.tabala.model.enums.EventCategory
import com.bitdesal.tabala.model.enums.EventStatus
import com.bitdesal.tabala.model.enums.PreferredLocale
import com.bitdesal.tabala.ui.components.CenteredFormModal
import com.bitdesal.tabala.util.DateTimeFormat
import kotlinx.datetime.LocalTime
import kotlin.time.Clock
import org.jetbrains.compose.resources.stringResource
import tabala.app.shared.generated.resources.*
import com.bitdesal.tabala.feature.members.MemberChoice
import com.bitdesal.tabala.platform.memberImagePicker

internal class EventDraft(initial: EventCreate, locale: PreferredLocale) {
    var name by mutableStateOf(initial.name)
    var category by mutableStateOf(initial.category)
    var status by mutableStateOf(initial.status)
    var allDay by mutableStateOf(initial.allDay)
    var published by mutableStateOf(initial.published)
    var startDate by mutableStateOf(DateTimeFormat.formatInputDate(initial.date.madridDate(), locale))
    var endDate by mutableStateOf(initial.endDate?.let { DateTimeFormat.formatInputDate(it.madridDate(), locale) }.orEmpty())
    var startTime by mutableStateOf(if (initial.allDay) "" else DateTimeFormat.formatTime(initial.date, locale))
    var endTime by mutableStateOf(
        initial.endDate?.takeUnless { initial.allDay }?.let { DateTimeFormat.formatTime(it, locale) }.orEmpty(),
    )

    fun toCreate(locale: PreferredLocale): EventCreate? = try {
        val start = DateTimeFormat.parseInputDate(startDate, locale)
        val startInstant = if (allDay) madridToInstant(start, LocalTime(0, 0)) else {
            val t = runCatching { LocalTime.parse(startTime.trim()) }.getOrElse { return null }
            madridToInstant(start, t)
        }
        val endInstant = endDate.trim().takeIf { it.isNotEmpty() }?.let { text ->
            val d = DateTimeFormat.parseInputDate(text, locale)
            if (allDay) madridToInstant(d, LocalTime(0, 0)) else {
                val t = runCatching { LocalTime.parse(endTime.trim().ifEmpty { startTime }) }.getOrElse { return null }
                madridToInstant(d, t)
            }
        }
        EventCreate(
            name = name.trim(),
            date = startInstant,
            endDate = endInstant,
            allDay = allDay,
            category = category,
            status = status,
            published = published,
        )
    } catch (_: Exception) {
        null
    }

}

@Composable
internal fun NewEventModal(state: CalendarUiState, vm: CalendarViewModel) {
    val locale = LocalLanguage.current
    val draft = remember {
        EventDraft(EventCreate(name = "", date = Clock.System.now(), category = EventCategory.ASSAIG), locale)
    }
    EventFormModal(
        title = stringResource(Res.string.calendar_new),
        state = state,
        vm = vm,
        draft = draft,
        onDismiss = { if (!state.busy) vm.showCreate(false) },
        onConfirm = {
            val body = draft.toCreate(locale) ?: return@EventFormModal vm.invalid()
            vm.save(body)
        },
        confirmLabel = stringResource(Res.string.calendar_create),
    )
}

@Composable
internal fun EditEventModal(
    event: Event,
    state: CalendarUiState,
    vm: CalendarViewModel,
    onDismiss: () -> Unit,
) {
    val locale = LocalLanguage.current
    val draft = remember(event.id, locale) { EventDraft(event.editable(), locale) }
    EventFormModal(
        title = stringResource(Res.string.calendar_edit),
        state = state,
        vm = vm,
        draft = draft,
        eventId = event.id,
        coverUrl = event.image?.thumbUrl ?: event.image?.url,
        galleryCount = event.gallery.size,
        onDismiss = onDismiss,
        onConfirm = {
            val body = draft.toCreate(locale) ?: return@EventFormModal vm.invalid()
            vm.save(body)
        },
    )
}

@Composable
private fun EventFormModal(
    title: String,
    state: CalendarUiState,
    vm: CalendarViewModel,
    draft: EventDraft,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    confirmLabel: String? = null,
    eventId: String? = null,
    coverUrl: String? = null,
    galleryCount: Int = 0,
) {
    val locale = LocalLanguage.current
    val categories = EventCategory.entries
    val statuses = EventStatus.entries
    CenteredFormModal(
        title = title,
        onDismiss = onDismiss,
        onConfirm = onConfirm,
        confirmLabel = confirmLabel,
        confirmEnabled = draft.name.isNotBlank(),
        isSubmitting = state.busy,
        maxWidth = 640.dp,
        maxHeight = 720.dp,
    ) {
        CalendarErrorBanner(state.error)
        Text(stringResource(Res.string.calendar_section_basic), style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(
            value = draft.name,
            onValueChange = { draft.name = it },
            label = { Text(stringResource(Res.string.calendar_name)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        MemberChoice(
            draft.category.label(locale),
            categories.map { it.label(locale) },
            Modifier.fillMaxWidth(),
        ) { draft.category = categories[it] }
        MemberChoice(
            draft.status.label(locale),
            statuses.map { it.label(locale) },
            Modifier.fillMaxWidth(),
        ) { draft.status = statuses[it] }
        if (eventId != null && state.canWrite) {
            Text(stringResource(Res.string.calendar_section_media), style = MaterialTheme.typography.titleSmall)
            if (coverUrl != null) {
                Text(
                    stringResource(Res.string.calendar_cover_set),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            memberImagePicker?.let { picker ->
                TextButton(
                    enabled = !state.busy,
                    onClick = {
                        picker.open { image ->
                            if (image != null) {
                                vm.uploadCover(image.bytes, image.name, image.type)
                            }
                        }
                    },
                ) {
                    Text(
                        stringResource(
                            if (coverUrl == null) Res.string.calendar_add_cover else Res.string.calendar_change_cover,
                        ),
                    )
                }
                TextButton(
                    enabled = !state.busy && coverUrl != null,
                    onClick = { vm.removeCover() },
                ) { Text(stringResource(Res.string.calendar_remove_cover)) }
                TextButton(
                    enabled = !state.busy,
                    onClick = {
                        picker.open { image ->
                            if (image != null) {
                                vm.addGallery(listOf(CalendarImage(image.bytes, image.name, image.type)))
                            }
                        }
                    },
                ) {
                    Text(stringResource(Res.string.calendar_add_gallery))
                }
            }
            if (galleryCount > 0) {
                Text(
                    stringResource(Res.string.calendar_gallery_count, galleryCount),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        if (state.canSeeStaff) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.calendar_public_badge))
                Switch(draft.published, { draft.published = it })
            }
            Text(
                stringResource(Res.string.calendar_publish_warning),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(stringResource(Res.string.calendar_section_datetime), style = MaterialTheme.typography.titleSmall)
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(stringResource(Res.string.calendar_all_day))
            Switch(draft.allDay, { draft.allDay = it })
        }
        OutlinedTextField(
            value = draft.startDate,
            onValueChange = { draft.startDate = it },
            label = { Text(stringResource(Res.string.calendar_section_datetime)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        if (!draft.allDay) {
            OutlinedTextField(
                value = draft.startTime,
                onValueChange = { draft.startTime = it },
                label = { Text("HH:mm") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
        }
        OutlinedTextField(
            value = draft.endDate,
            onValueChange = { draft.endDate = it },
            label = { Text(stringResource(Res.string.calendar_section_datetime)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
    }
}