package com.bitdesal.tabala.feature.calendar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.bitdesal.tabala.i18n.LocalLanguage
import com.bitdesal.tabala.i18n.label
import com.bitdesal.tabala.model.EventCreate
import com.bitdesal.tabala.model.FileRef
import com.bitdesal.tabala.model.enums.DressCode
import com.bitdesal.tabala.model.enums.EventCategory
import com.bitdesal.tabala.model.enums.EventStatus
import com.bitdesal.tabala.model.enums.PreferredLocale
import com.bitdesal.tabala.platform.memberImagePicker
import com.bitdesal.tabala.ui.components.CenteredFormModal
import com.bitdesal.tabala.ui.components.FormDateField
import com.bitdesal.tabala.ui.components.FormOption
import com.bitdesal.tabala.ui.components.FormSection
import com.bitdesal.tabala.ui.components.FormSwitchRow
import com.bitdesal.tabala.ui.components.FormTextField
import com.bitdesal.tabala.ui.components.RemoteFileImage
import com.bitdesal.tabala.ui.theme.TabalaColors
import com.bitdesal.tabala.ui.theme.TabalaIcons
import com.bitdesal.tabala.util.DateTimeFormat
import com.bitdesal.tabala.validation.EventValidator
import com.bitdesal.tabala.validation.FieldValidators
import kotlinx.datetime.LocalTime
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.stringResource
import tabala.app.shared.generated.resources.Res
import tabala.app.shared.generated.resources.action_create
import tabala.app.shared.generated.resources.calendar_add_cover
import tabala.app.shared.generated.resources.calendar_add_gallery
import tabala.app.shared.generated.resources.calendar_address
import tabala.app.shared.generated.resources.calendar_all_day
import tabala.app.shared.generated.resources.calendar_attendance_open
import tabala.app.shared.generated.resources.calendar_category
import tabala.app.shared.generated.resources.calendar_change_cover
import tabala.app.shared.generated.resources.calendar_description
import tabala.app.shared.generated.resources.calendar_dress_code
import tabala.app.shared.generated.resources.calendar_end_date
import tabala.app.shared.generated.resources.calendar_end_time
import tabala.app.shared.generated.resources.calendar_link
import tabala.app.shared.generated.resources.calendar_location_name
import tabala.app.shared.generated.resources.calendar_location_name_hint
import tabala.app.shared.generated.resources.calendar_meeting_point
import tabala.app.shared.generated.resources.calendar_meeting_time
import tabala.app.shared.generated.resources.calendar_name
import tabala.app.shared.generated.resources.calendar_new
import tabala.app.shared.generated.resources.calendar_new_subtitle
import tabala.app.shared.generated.resources.calendar_notes
import tabala.app.shared.generated.resources.calendar_owner
import tabala.app.shared.generated.resources.calendar_public_badge
import tabala.app.shared.generated.resources.calendar_publish_warning
import tabala.app.shared.generated.resources.calendar_remove_cover
import tabala.app.shared.generated.resources.calendar_section_basic
import tabala.app.shared.generated.resources.calendar_section_datetime
import tabala.app.shared.generated.resources.calendar_section_location
import tabala.app.shared.generated.resources.calendar_section_logistics
import tabala.app.shared.generated.resources.calendar_section_media
import tabala.app.shared.generated.resources.calendar_start_date
import tabala.app.shared.generated.resources.calendar_start_time
import tabala.app.shared.generated.resources.calendar_status
import tabala.app.shared.generated.resources.cd_close
import tabala.app.shared.generated.resources.profile_option_none

private const val TIME_FORMAT_PLACEHOLDER = "HH:mm"
private const val DEFAULT_START_TIME = "19:00"
internal val NON_PUBLISHABLE_CATEGORIES = setOf(EventCategory.REUNIO, EventCategory.TERMINI)
private val DRESS_CODE_CHOICES: List<DressCode?> = listOf(
    null,
    DressCode.FULL,
    DressCode.SHIRT,
    DressCode.CASUAL,
)

internal fun parseInputTime(raw: String): LocalTime? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    runCatching { LocalTime.parse(trimmed) }.getOrNull()?.let { return it }
    val parts = trimmed.split(":")
    if (parts.size != 2) return null
    val hour = parts[0].toIntOrNull() ?: return null
    val minute = parts[1].toIntOrNull() ?: return null
    return if (hour in 0..23 && minute in 0..59) LocalTime(hour, minute) else null
}

internal class EventDraft(
    private val initial: EventCreate,
    locale: PreferredLocale,
) {
    var name by mutableStateOf(initial.name)
    var category by mutableStateOf(initial.category)
    var status by mutableStateOf(initial.status)
    var allDay by mutableStateOf(initial.allDay)
    var published by mutableStateOf(initial.published)
    var startDate by mutableStateOf(DateTimeFormat.formatInputDate(initial.date.madridDate(), locale))
    var endDate by mutableStateOf(
        initial.endDate?.let { DateTimeFormat.formatInputDate(it.madridDate(), locale) }.orEmpty(),
    )
    var startTime by mutableStateOf(if (initial.allDay) "" else DateTimeFormat.formatTime(initial.date, locale))
    var endTime by mutableStateOf(
        initial.endDate?.takeUnless { initial.allDay }?.let { DateTimeFormat.formatTime(it, locale) }.orEmpty(),
    )
    var description by mutableStateOf(initial.description.orEmpty())
    var link by mutableStateOf(initial.link.orEmpty())
    var locationName by mutableStateOf(initial.locationName.orEmpty())
    var address by mutableStateOf(initial.address.orEmpty())
    var meetingPoint by mutableStateOf(initial.meetingPoint.orEmpty())
    var meetingTime by mutableStateOf(
        initial.meetingTime?.let { DateTimeFormat.formatTime(it, locale) }.orEmpty(),
    )
    var dressCode by mutableStateOf(initial.dressCode)
    var ownerId by mutableStateOf(initial.ownerId)
    var attendanceOpen by mutableStateOf(initial.attendanceOpen)
    var notes by mutableStateOf(initial.notes.orEmpty())
    var pendingCover by mutableStateOf<CalendarImage?>(null)
    val pendingGallery = mutableStateListOf<CalendarImage>()

    fun dirty(locale: PreferredLocale): Boolean {
        val current = toCreate(locale) ?: return true
        return current != initial.copy(
            published = if (initial.category in NON_PUBLISHABLE_CATEGORIES) false else initial.published,
        )
    }

    fun toCreate(locale: PreferredLocale): EventCreate? = try {
        val start = DateTimeFormat.parseInputDate(startDate, locale)
        val startInstant = if (allDay) {
            madridToInstant(start, LocalTime(0, 0))
        } else {
            val parsedStart = parseInputTime(startTime) ?: return null
            madridToInstant(start, parsedStart)
        }
        val endDateText = endDate.trim()
        val endTimeText = endTime.trim()
        val endInstant = if (endDateText.isNotEmpty() || (!allDay && endTimeText.isNotEmpty())) {
            val endDay = if (endDateText.isNotEmpty()) DateTimeFormat.parseInputDate(endDateText, locale) else start
            if (allDay) {
                madridToInstant(endDay, LocalTime(0, 0))
            } else {
                val parsedEnd = parseInputTime(endTimeText.ifEmpty { startTime }) ?: return null
                madridToInstant(endDay, parsedEnd)
            }
        } else {
            null
        }
        val meetingTimeText = meetingTime.trim()
        val meetingInstant = if (meetingTimeText.isNotEmpty()) {
            val parsedMeeting = parseInputTime(meetingTimeText) ?: return null
            val meetingDay = initial.meetingTime?.madridDate()?.takeIf {
                initial.date.madridDate() == start
            } ?: start
            madridToInstant(meetingDay, parsedMeeting)
        } else {
            null
        }
        val effectivePublished = if (category in NON_PUBLISHABLE_CATEGORIES) false else published
        val candidate = EventCreate(
            name = name.trim(),
            date = startInstant,
            endDate = endInstant,
            allDay = allDay,
            category = category,
            status = status,
            published = effectivePublished,
            description = FieldValidators.trimToNull(description),
            link = FieldValidators.trimToNull(link),
            location = initial.location,
            locationName = FieldValidators.trimToNull(locationName),
            address = FieldValidators.trimToNull(address),
            figureIds = initial.figureIds,
            groupIds = initial.groupIds,
            meetingTime = meetingInstant,
            meetingPoint = FieldValidators.trimToNull(meetingPoint),
            dressCode = dressCode,
            ownerId = FieldValidators.trimToNull(ownerId),
            attendanceOpen = attendanceOpen,
            notes = FieldValidators.trimToNull(notes),
        )
        candidate.takeIf { EventValidator.validateCreate(it).isValid }
    } catch (_: Exception) {
        null
    }
}

@Composable
internal fun NewEventModal(state: CalendarUiState, vm: CalendarViewModel) {
    val locale = LocalLanguage.current
    val draft = remember {
        EventDraft(
            EventCreate(
                name = "",
                date = defaultNewEventStart(),
                category = EventCategory.ASSAIG,
                attendanceOpen = true,
            ),
            locale,
        )
    }
    CenteredFormModal(
        title = stringResource(Res.string.calendar_new),
        subtitle = stringResource(Res.string.calendar_new_subtitle),
        onDismiss = { if (!state.busy) vm.showCreate(false) },
        onConfirm = {
            val body = draft.toCreate(locale)
            if (body == null) {
                vm.invalid()
            } else {
                vm.save(
                    input = body,
                    pendingCover = draft.pendingCover,
                    pendingGallery = draft.pendingGallery.toList(),
                )
            }
        },
        confirmLabel = stringResource(Res.string.action_create),
        confirmEnabled = draft.name.isNotBlank() && draft.startDate.isNotBlank(),
        isSubmitting = state.busy,
    ) {
        CalendarErrorBanner(state.error)
        EventBasicAndDateFields(draft = draft, state = state, locale = locale)
        HorizontalDivider(color = TabalaColors.BorderLight)
        EventLocationFields(draft = draft, busy = state.busy)
        HorizontalDivider(color = TabalaColors.BorderLight)
        EventLogisticsFields(draft = draft, state = state, locale = locale)
        if (state.canWrite) {
            HorizontalDivider(color = TabalaColors.BorderLight)
            EventMediaEditorSection(
                eventId = null,
                existingCover = null,
                existingGallery = emptyList(),
                draft = draft,
                busy = state.busy,
                vm = vm,
            )
        }
    }
}

@Composable
internal fun EventBasicAndDateFields(
    draft: EventDraft,
    state: CalendarUiState,
    locale: PreferredLocale,
) {
    val canPublishCategory = draft.category !in NON_PUBLISHABLE_CATEGORIES

    FormSection(title = stringResource(Res.string.calendar_section_basic)) {
        FormTextField(
            label = stringResource(Res.string.calendar_name),
            value = draft.name,
            onValueChange = { draft.name = it },
            enabled = !state.busy,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FormOption(
                label = stringResource(Res.string.calendar_category),
                value = draft.category,
                options = EventCategory.entries,
                title = { it.label(locale) },
                enabled = !state.busy,
                modifier = Modifier.weight(1f),
            ) { chosen ->
                draft.category = chosen
                if (chosen in NON_PUBLISHABLE_CATEGORIES) {
                    draft.published = false
                }
            }
            FormOption(
                label = stringResource(Res.string.calendar_status),
                value = draft.status,
                options = EventStatus.entries,
                title = { it.label(locale) },
                enabled = !state.busy,
                modifier = Modifier.weight(1f),
            ) { chosen ->
                draft.status = chosen
            }
        }
        FormTextField(
            label = stringResource(Res.string.calendar_description),
            value = draft.description,
            onValueChange = { draft.description = it },
            enabled = !state.busy,
            singleLine = false,
            minLines = 2,
            maxLines = 4,
        )
        FormTextField(
            label = stringResource(Res.string.calendar_link),
            value = draft.link,
            onValueChange = { draft.link = it },
            enabled = !state.busy,
        )
        if (state.canSeeStaff) {
            FormSwitchRow(
                label = stringResource(Res.string.calendar_public_badge),
                checked = draft.published && canPublishCategory,
                enabled = !state.busy && canPublishCategory,
                hint = stringResource(Res.string.calendar_publish_warning),
                onCheckedChange = { draft.published = it },
            )
        }
    }

    HorizontalDivider(color = TabalaColors.BorderLight)

    FormSection(title = stringResource(Res.string.calendar_section_datetime)) {
        FormSwitchRow(
            label = stringResource(Res.string.calendar_all_day),
            checked = draft.allDay,
            enabled = !state.busy,
            onCheckedChange = { checked ->
                draft.allDay = checked
                if (!checked && draft.startTime.isBlank()) {
                    draft.startTime = DEFAULT_START_TIME
                }
            },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FormDateField(
                label = stringResource(Res.string.calendar_start_date),
                value = draft.startDate,
                onValue = { draft.startDate = it },
                enabled = !state.busy,
                modifier = Modifier.weight(1f),
            )
            if (!draft.allDay) {
                FormTextField(
                    label = stringResource(Res.string.calendar_start_time),
                    value = draft.startTime,
                    onValueChange = { draft.startTime = it },
                    placeholder = TIME_FORMAT_PLACEHOLDER,
                    enabled = !state.busy,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FormDateField(
                label = stringResource(Res.string.calendar_end_date),
                value = draft.endDate,
                onValue = { draft.endDate = it },
                enabled = !state.busy,
                modifier = Modifier.weight(1f),
            )
            if (!draft.allDay) {
                FormTextField(
                    label = stringResource(Res.string.calendar_end_time),
                    value = draft.endTime,
                    onValueChange = { draft.endTime = it },
                    placeholder = TIME_FORMAT_PLACEHOLDER,
                    enabled = !state.busy,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
internal fun EventLocationFields(
    draft: EventDraft,
    busy: Boolean,
) {
    FormSection(title = stringResource(Res.string.calendar_section_location)) {
        FormTextField(
            label = stringResource(Res.string.calendar_location_name),
            value = draft.locationName,
            onValueChange = { draft.locationName = it },
            placeholder = stringResource(Res.string.calendar_location_name_hint),
            enabled = !busy,
        )
        FormTextField(
            label = stringResource(Res.string.calendar_address),
            value = draft.address,
            onValueChange = { draft.address = it },
            enabled = !busy,
        )
    }
}

@Composable
internal fun EventLogisticsFields(
    draft: EventDraft,
    state: CalendarUiState,
    locale: PreferredLocale,
) {
    val noneLabel = stringResource(Res.string.profile_option_none)
    val ownerIds = listOf<String?>(null) + state.owners.map { it.id }

    FormSection(title = stringResource(Res.string.calendar_section_logistics)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FormTextField(
                label = stringResource(Res.string.calendar_meeting_point),
                value = draft.meetingPoint,
                onValueChange = { draft.meetingPoint = it },
                enabled = !state.busy,
                modifier = Modifier.weight(1f),
            )
            FormTextField(
                label = stringResource(Res.string.calendar_meeting_time),
                value = draft.meetingTime,
                onValueChange = { draft.meetingTime = it },
                placeholder = TIME_FORMAT_PLACEHOLDER,
                enabled = !state.busy,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FormOption(
                label = stringResource(Res.string.calendar_dress_code),
                value = draft.dressCode,
                options = DRESS_CODE_CHOICES,
                title = { it?.label(locale) ?: noneLabel },
                enabled = !state.busy,
                modifier = Modifier.weight(1f),
            ) { chosen ->
                draft.dressCode = chosen
            }
            if (state.owners.isNotEmpty()) {
                FormOption(
                    label = stringResource(Res.string.calendar_owner),
                    value = draft.ownerId,
                    options = ownerIds,
                    title = { id -> state.owners.firstOrNull { it.id == id }?.fullName ?: noneLabel },
                    enabled = !state.busy,
                    modifier = Modifier.weight(1f),
                ) { chosenId ->
                    draft.ownerId = chosenId
                }
            }
        }
        FormSwitchRow(
            label = stringResource(Res.string.calendar_attendance_open),
            checked = draft.attendanceOpen,
            enabled = !state.busy,
            onCheckedChange = { draft.attendanceOpen = it },
        )
        if (state.canSeeStaff) {
            FormTextField(
                label = stringResource(Res.string.calendar_notes),
                value = draft.notes,
                onValueChange = { draft.notes = it },
                enabled = !state.busy,
                singleLine = false,
                minLines = 2,
                maxLines = 4,
            )
        }
    }
}

@OptIn(ExperimentalResourceApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun EventMediaEditorSection(
    eventId: String?,
    existingCover: FileRef?,
    existingGallery: List<FileRef>,
    draft: EventDraft,
    busy: Boolean,
    vm: CalendarViewModel,
) {
    val localCover = draft.pendingCover
    val hasCover = existingCover != null || localCover != null

    FormSection(title = stringResource(Res.string.calendar_section_media)) {
        if (localCover != null) {
            val bitmap = remember(localCover) {
                runCatching { localCover.bytes.decodeToImageBitmap() }.getOrNull()
            }
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = draft.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
            }
        } else if (existingCover != null) {
            RemoteFileImage(
                file = existingCover,
                loadBytes = vm::imageBytes,
                thumbnail = false,
                contentDescription = draft.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .clip(RoundedCornerShape(8.dp)),
            )
        }

        memberImagePicker?.let { picker ->
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        picker.open { image ->
                            if (image != null) {
                                val selected = CalendarImage(image.bytes, image.name, image.type)
                                if (eventId != null) {
                                    vm.uploadCover(selected.bytes, selected.name, selected.type)
                                } else {
                                    draft.pendingCover = selected
                                }
                            }
                        }
                    },
                ) {
                    Text(
                        stringResource(
                            if (!hasCover) Res.string.calendar_add_cover else Res.string.calendar_change_cover,
                        ),
                    )
                }
                if (hasCover) {
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            if (eventId != null) {
                                vm.removeCover()
                            } else {
                                draft.pendingCover = null
                            }
                        },
                    ) {
                        Text(stringResource(Res.string.calendar_remove_cover), color = TabalaColors.Red)
                    }
                }
                TextButton(
                    enabled = !busy,
                    onClick = {
                        picker.open { image ->
                            if (image != null) {
                                val selected = CalendarImage(image.bytes, image.name, image.type)
                                if (eventId != null) {
                                    vm.addGallery(listOf(selected))
                                } else {
                                    draft.pendingGallery.add(selected)
                                }
                            }
                        }
                    },
                ) {
                    Text(stringResource(Res.string.calendar_add_gallery))
                }
            }
        }

        if (existingGallery.isNotEmpty() || draft.pendingGallery.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                existingGallery.forEach { file ->
                    RemovableThumbnailBox(
                        enabled = !busy,
                        onRemove = { vm.removeGalleryImage(file.id) },
                    ) {
                        RemoteFileImage(
                            file = file,
                            loadBytes = vm::imageBytes,
                            thumbnail = true,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                draft.pendingGallery.forEachIndexed { index, pending ->
                    val bitmap = remember(pending) {
                        runCatching { pending.bytes.decodeToImageBitmap() }.getOrNull()
                    }
                    RemovableThumbnailBox(
                        enabled = !busy,
                        onRemove = { draft.pendingGallery.removeAt(index) },
                    ) {
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap,
                                contentDescription = pending.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RemovableThumbnailBox(
    enabled: Boolean,
    onRemove: () -> Unit,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, TabalaColors.BorderLight),
        modifier = Modifier.size(72.dp),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            content()
            IconButton(
                onClick = onRemove,
                enabled = enabled,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(2.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(TabalaColors.Scrim),
            ) {
                Icon(
                    imageVector = TabalaIcons.Close,
                    contentDescription = stringResource(Res.string.cd_close),
                    tint = TabalaColors.White,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}
