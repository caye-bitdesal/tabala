package com.bitdesal.tabala.feature.attendance

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitdesal.tabala.api.MeResponse
import com.bitdesal.tabala.feature.calendar.CalendarEventDetail
import com.bitdesal.tabala.i18n.LocalLanguage
import com.bitdesal.tabala.i18n.label
import com.bitdesal.tabala.model.AttendanceSummary
import com.bitdesal.tabala.model.enums.AttendanceStatus
import com.bitdesal.tabala.model.enums.PreferredLocale
import com.bitdesal.tabala.ui.components.FormTextField
import com.bitdesal.tabala.ui.theme.TabalaColors
import com.bitdesal.tabala.ui.theme.TabalaTheme
import com.bitdesal.tabala.validation.ATTENDANCE_COMMENT_MAX_LENGTH
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.tooling.preview.Preview
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import tabala.app.shared.generated.resources.Res
import tabala.app.shared.generated.resources.attendance_closed_notice
import tabala.app.shared.generated.resources.attendance_comment_counter
import tabala.app.shared.generated.resources.attendance_comment_hint
import tabala.app.shared.generated.resources.attendance_comment_label
import tabala.app.shared.generated.resources.attendance_error_closed
import tabala.app.shared.generated.resources.attendance_error_failed
import tabala.app.shared.generated.resources.attendance_error_invalid
import tabala.app.shared.generated.resources.attendance_error_started
import tabala.app.shared.generated.resources.attendance_my_response
import tabala.app.shared.generated.resources.attendance_no_response
import tabala.app.shared.generated.resources.attendance_open_action
import tabala.app.shared.generated.resources.attendance_roll_call_empty
import tabala.app.shared.generated.resources.attendance_roll_call_search
import tabala.app.shared.generated.resources.attendance_roll_call_title
import tabala.app.shared.generated.resources.attendance_save_comment
import tabala.app.shared.generated.resources.attendance_saved
import tabala.app.shared.generated.resources.attendance_started_notice
import kotlin.time.Clock

private val MEMBER_RSVP_OPTIONS = listOf(
    AttendanceStatus.YES,
    AttendanceStatus.MAYBE,
    AttendanceStatus.NO,
)

private val STAFF_ROLL_CALL_OPTIONS = listOf(
    AttendanceStatus.ATTENDED,
    AttendanceStatus.ABSENT,
)

@Composable
internal fun EventAttendanceSection(
    me: MeResponse,
    detail: CalendarEventDetail,
    onAttendanceChanged: () -> Unit,
    onOpenAttendance: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val event = detail.event
    val selfDisplayName = listOfNotNull(me.user.name, me.user.lastNames).joinToString(" ").trim()
    val vm = koinViewModel<AttendanceViewModel>(key = "attendance:${me.user.id}:${event.id}:${me.permissions}") {
        parametersOf(
            AttendanceVmParams(
                permissions = me.permissions,
                eventId = event.id,
                currentUserId = me.user.id,
                currentUserName = selfDisplayName,
            ),
        )
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val locale = LocalLanguage.current
    val availability = rsvpAvailability(
        attendanceOpen = detail.attendanceOpen,
        eventDate = event.date,
        allDay = event.allDay,
        now = Clock.System.now(),
    )

    LaunchedEffect(vm, event.id) {
        vm.reload()
    }

    EventAttendanceContent(
        state = state,
        summary = state.derivedSummary ?: detail.attendanceSummary,
        availability = availability,
        locale = locale,
        onSelectMyStatus = { status -> vm.submitMyRsvp(status, onAttendanceChanged) },
        onCommentChange = vm::onCommentChange,
        onSaveComment = { vm.saveComment(onAttendanceChanged) },
        onSearchChange = vm::onSearchChange,
        onSetMemberStatus = { userId, status -> vm.setMemberAttendance(userId, status, onAttendanceChanged) },
        onOpenAttendance = onOpenAttendance,
        modifier = modifier,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EventAttendanceContent(
    state: AttendanceUiState,
    summary: AttendanceSummary?,
    availability: RsvpAvailability,
    locale: PreferredLocale,
    onSelectMyStatus: (AttendanceStatus) -> Unit,
    onCommentChange: (String) -> Unit,
    onSaveComment: () -> Unit,
    onSearchChange: (String) -> Unit,
    onSetMemberStatus: (String, AttendanceStatus) -> Unit,
    onOpenAttendance: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state.busy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        if (state.error != null) {
            AttendanceErrorBanner(state.error)
        }

        if (summary != null) {
            AttendanceSummaryStrip(summary = summary, locale = locale)
        }

        MemberRsvpCard(
            state = state,
            availability = availability,
            locale = locale,
            onSelectMyStatus = onSelectMyStatus,
            onCommentChange = onCommentChange,
            onSaveComment = onSaveComment,
            onOpenAttendance = onOpenAttendance,
        )

        if (state.canWrite) {
            HorizontalDivider(color = TabalaColors.BorderLight)
            StaffRollCallSection(
                state = state,
                locale = locale,
                onSearchChange = onSearchChange,
                onSetMemberStatus = onSetMemberStatus,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AttendanceSummaryStrip(
    summary: AttendanceSummary,
    locale: PreferredLocale,
) {
    val entries = listOf(
        AttendanceStatus.YES to summary.yes,
        AttendanceStatus.MAYBE to summary.maybe,
        AttendanceStatus.NO to summary.no,
        AttendanceStatus.ATTENDED to summary.attended,
        AttendanceStatus.ABSENT to summary.absent,
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        entries.forEach { (status, count) ->
            SummaryCountChip(status = status, count = count, locale = locale)
        }
    }
}

@Composable
private fun SummaryCountChip(
    status: AttendanceStatus,
    count: Int,
    locale: PreferredLocale,
) {
    val (bg, fg) = statusColors(status)
    Surface(
        color = bg,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, TabalaColors.BorderLight),
    ) {
        Text(
            text = "${status.label(locale)}: $count",
            color = fg,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemberRsvpCard(
    state: AttendanceUiState,
    availability: RsvpAvailability,
    locale: PreferredLocale,
    onSelectMyStatus: (AttendanceStatus) -> Unit,
    onCommentChange: (String) -> Unit,
    onSaveComment: () -> Unit,
    onOpenAttendance: (() -> Unit)?,
) {
    val canEditRsvp = availability == RsvpAvailability.OPEN && !state.busy
    val currentStatus = state.myRecord?.status

    Surface(
        color = TabalaColors.White,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, TabalaColors.BorderLight),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(Res.string.attendance_my_response),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = TabalaColors.InkPrimary,
            )

            if (availability == RsvpAvailability.CLOSED) {
                Text(
                    text = stringResource(Res.string.attendance_closed_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = TabalaColors.InkSecondary,
                )
                if (onOpenAttendance != null) {
                    OutlinedButton(onClick = onOpenAttendance, enabled = !state.busy) {
                        Text(stringResource(Res.string.attendance_open_action))
                    }
                }
            } else if (availability == RsvpAvailability.STARTED) {
                Text(
                    text = stringResource(Res.string.attendance_started_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = TabalaColors.InkSecondary,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MEMBER_RSVP_OPTIONS.forEach { option ->
                    val (selectedBg, selectedFg) = statusColors(option)
                    FilterChip(
                        selected = currentStatus == option,
                        onClick = { onSelectMyStatus(option) },
                        enabled = canEditRsvp && !state.commentTooLong,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = TabalaColors.White,
                            labelColor = TabalaColors.InkPrimary,
                            selectedContainerColor = selectedBg,
                            selectedLabelColor = selectedFg,
                        ),
                        label = {
                            Text(
                                text = option.label(locale),
                                fontWeight = if (currentStatus == option) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        },
                    )
                }
            }

            FormTextField(
                label = stringResource(Res.string.attendance_comment_label),
                value = state.commentDraft,
                onValueChange = onCommentChange,
                enabled = canEditRsvp,
                singleLine = false,
                minLines = 1,
                maxLines = 3,
                placeholder = stringResource(Res.string.attendance_comment_hint),
                supportingText = stringResource(
                    Res.string.attendance_comment_counter,
                    state.commentDraft.trim().length,
                    ATTENDANCE_COMMENT_MAX_LENGTH,
                ),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.savedFeedback) {
                    Text(
                        text = stringResource(Res.string.attendance_saved),
                        style = MaterialTheme.typography.labelMedium,
                        color = TabalaColors.SuccessGreen,
                    )
                } else if (currentStatus != null) {
                    Text(
                        text = currentStatus.label(locale),
                        style = MaterialTheme.typography.labelMedium,
                        color = TabalaColors.InkSecondary,
                    )
                } else {
                    Text(
                        text = stringResource(Res.string.attendance_no_response),
                        style = MaterialTheme.typography.labelMedium,
                        color = TabalaColors.InkSecondary,
                    )
                }

                if (canEditRsvp && currentStatus in MEMBER_RSVP_OPTIONS && state.commentDirty && !state.commentTooLong) {
                    OutlinedButton(onClick = onSaveComment) {
                        Text(stringResource(Res.string.attendance_save_comment))
                    }
                }
            }
        }
    }
}

@Composable
private fun StaffRollCallSection(
    state: AttendanceUiState,
    locale: PreferredLocale,
    onSearchChange: (String) -> Unit,
    onSetMemberStatus: (String, AttendanceStatus) -> Unit,
) {
    val rows = state.rollCallRows
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(Res.string.attendance_roll_call_title),
            style = MaterialTheme.typography.titleSmall,
        )

        FormTextField(
            label = stringResource(Res.string.attendance_roll_call_search),
            value = state.searchQuery,
            onValueChange = onSearchChange,
        )

        if (rows.isEmpty() && !state.busy) {
            Text(
                text = stringResource(Res.string.attendance_roll_call_empty),
                style = MaterialTheme.typography.bodySmall,
                color = TabalaColors.InkSecondary,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEach { row ->
                    StaffRollCallItem(
                        row = row,
                        locale = locale,
                        saving = state.savingUserId == row.userId,
                        disabled = state.savingUserId != null,
                        onSetStatus = { status -> onSetMemberStatus(row.userId, status) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StaffRollCallItem(
    row: AttendanceRollCallRow,
    locale: PreferredLocale,
    saving: Boolean,
    disabled: Boolean,
    onSetStatus: (AttendanceStatus) -> Unit,
) {
    Surface(
        color = TabalaColors.White,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, TabalaColors.BorderLight),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = row.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = TabalaColors.InkPrimary,
                    )
                    if (!row.nickname.isNullOrBlank()) {
                        Text(
                            text = row.nickname,
                            style = MaterialTheme.typography.bodySmall,
                            color = TabalaColors.InkSecondary,
                        )
                    }
                }
                val badgeStatus = row.status
                val (badgeBg, badgeFg) = if (badgeStatus != null) {
                    statusColors(badgeStatus)
                } else {
                    TabalaColors.SurfaceMuted to TabalaColors.InkSecondary
                }
                Surface(color = badgeBg, shape = RoundedCornerShape(6.dp)) {
                    Text(
                        text = badgeStatus?.label(locale) ?: stringResource(Res.string.attendance_no_response),
                        color = badgeFg,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }

            if (!row.comment.isNullOrBlank()) {
                Text(
                    text = row.comment,
                    style = MaterialTheme.typography.bodySmall,
                    color = TabalaColors.InkSecondary,
                )
            }

            if (saving) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                STAFF_ROLL_CALL_OPTIONS.forEach { action ->
                    val (selectedBg, selectedFg) = statusColors(action)
                    FilterChip(
                        selected = row.status == action,
                        onClick = { onSetStatus(action) },
                        enabled = !disabled,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = TabalaColors.White,
                            labelColor = TabalaColors.InkPrimary,
                            selectedContainerColor = selectedBg,
                            selectedLabelColor = selectedFg,
                        ),
                        label = {
                            Text(
                                text = action.label(locale),
                                fontWeight = if (row.status == action) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AttendanceErrorBanner(error: AttendanceError) {
    val message = when (error) {
        AttendanceError.CLOSED -> Res.string.attendance_error_closed
        AttendanceError.STARTED -> Res.string.attendance_error_started
        AttendanceError.INVALID -> Res.string.attendance_error_invalid
        AttendanceError.FAILED -> Res.string.attendance_error_failed
    }
    Text(
        text = stringResource(message),
        color = TabalaColors.Red,
        style = MaterialTheme.typography.bodySmall,
    )
}

private fun statusColors(status: AttendanceStatus): Pair<Color, Color> = when (status) {
    AttendanceStatus.YES, AttendanceStatus.ATTENDED -> TabalaColors.SuccessSoft to TabalaColors.SuccessGreen
    AttendanceStatus.MAYBE -> TabalaColors.CreamHighlight to TabalaColors.InkPrimary
    AttendanceStatus.NO, AttendanceStatus.ABSENT -> TabalaColors.RedSoft to TabalaColors.Red
}

@Preview
@Composable
private fun EventAttendanceContentPreview() {
    TabalaTheme {
        EventAttendanceContent(
            state = AttendanceUiState(
                canWrite = true,
                activeMembers = listOf(
                    AttendanceMember(id = "u1", fullName = "Anna Soler", nickname = "Anneta"),
                    AttendanceMember(id = "u2", fullName = "Joan Pérez"),
                ),
            ),
            summary = AttendanceSummary(yes = 12, maybe = 3, no = 2, attended = 10, absent = 1),
            availability = RsvpAvailability.OPEN,
            locale = PreferredLocale.CA,
            onSelectMyStatus = {},
            onCommentChange = {},
            onSaveComment = {},
            onSearchChange = {},
            onSetMemberStatus = { _, _ -> },
        )
    }
}
