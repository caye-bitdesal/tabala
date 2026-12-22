package com.bitdesal.tabala.feature.attendance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.Permission
import com.bitdesal.tabala.api.client.ApiClientException
import com.bitdesal.tabala.model.Attendance
import com.bitdesal.tabala.model.AttendanceSummary
import com.bitdesal.tabala.model.AttendanceUpsertRequest
import com.bitdesal.tabala.model.OrgRoleHolder
import com.bitdesal.tabala.model.enums.AttendanceStatus
import com.bitdesal.tabala.util.DateTimeFormat
import com.bitdesal.tabala.validation.ATTENDANCE_COMMENT_MAX_LENGTH
import com.bitdesal.tabala.validation.FieldValidators
import com.bitdesal.tabala.validation.OrgAndRepertoireValidator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Instant

private val SELF_RSVP_STATUSES = setOf(
    AttendanceStatus.YES,
    AttendanceStatus.NO,
    AttendanceStatus.MAYBE,
)

private fun OrgRoleHolder.displayName(): String =
    listOfNotNull(name, lastNames).joinToString(" ").trim().ifEmpty { id }

private fun Throwable.toAttendanceError(): AttendanceError {
    val detail = (this as? ApiClientException)?.errorResponse
    val fields = detail?.fields.orEmpty()
    return when {
        fields["attendanceOpen"] == "closed" -> AttendanceError.CLOSED
        fields["date"] == "event_started" -> AttendanceError.STARTED
        detail?.code == ErrorCodes.VALIDATION_FAILED -> AttendanceError.INVALID
        else -> AttendanceError.FAILED
    }
}

enum class AttendanceError { CLOSED, STARTED, INVALID, FAILED }

enum class RsvpAvailability { OPEN, CLOSED, STARTED }

fun rsvpAvailability(
    attendanceOpen: Boolean,
    eventDate: Instant,
    allDay: Boolean,
    now: Instant = Clock.System.now(),
): RsvpAvailability = when {
    !attendanceOpen -> RsvpAvailability.CLOSED
    allDay -> {
        val eventDay = DateTimeFormat.toMadridLocalDateTime(eventDate).date
        val todayMadrid = DateTimeFormat.toMadridLocalDateTime(now).date
        if (todayMadrid <= eventDay) RsvpAvailability.OPEN else RsvpAvailability.STARTED
    }
    now < eventDate -> RsvpAvailability.OPEN
    else -> RsvpAvailability.STARTED
}

data class AttendanceVmParams(
    val permissions: Collection<String>,
    val eventId: String,
    val currentUserId: String,
    val currentUserName: String? = null,
)

data class AttendanceRollCallRow(
    val userId: String,
    val displayName: String,
    val nickname: String?,
    val status: AttendanceStatus?,
    val comment: String?,
)

data class AttendanceUiState(
    val canWrite: Boolean,
    val currentUserId: String = "",
    val currentUserName: String? = null,
    val records: List<Attendance> = emptyList(),
    val activeMembers: List<AttendanceMember> = emptyList(),
    val myRecord: Attendance? = null,
    val commentDraft: String = "",
    val searchQuery: String = "",
    val busy: Boolean = false,
    val savingUserId: String? = null,
    val error: AttendanceError? = null,
    val savedFeedback: Boolean = false,
) {
    val commentTooLong: Boolean
        get() = commentDraft.trim().length > ATTENDANCE_COMMENT_MAX_LENGTH

    val commentDirty: Boolean
        get() = FieldValidators.trimToNull(commentDraft) != myRecord?.comment

    val derivedSummary: AttendanceSummary?
        get() {
            if (!canWrite) return null
            var yes = 0
            var no = 0
            var maybe = 0
            var attended = 0
            var absent = 0
            records.forEach { row ->
                when (row.status) {
                    AttendanceStatus.YES -> yes++
                    AttendanceStatus.NO -> no++
                    AttendanceStatus.MAYBE -> maybe++
                    AttendanceStatus.ATTENDED -> attended++
                    AttendanceStatus.ABSENT -> absent++
                }
            }
            val total = yes + no + maybe + attended + absent
            return if (total > 0) AttendanceSummary(yes, no, maybe, attended, absent) else null
        }

    val rollCallRows: List<AttendanceRollCallRow>
        get() {
            if (!canWrite) return emptyList()
            val byUser = records.associateBy { it.userId }
            val memberById = activeMembers.associateBy { it.id }
            val merged = linkedMapOf<String, AttendanceRollCallRow>()
            records.forEach { record ->
                val directoryEntry = memberById[record.userId]
                val selfFallback = currentUserName?.takeIf { it.isNotBlank() && record.userId == currentUserId }
                val resolvedName = record.user?.displayName()
                    ?: directoryEntry?.fullName
                    ?: selfFallback
                    ?: record.userId
                val resolvedNickname = record.user?.nickname ?: directoryEntry?.nickname
                merged[record.userId] = AttendanceRollCallRow(
                    userId = record.userId,
                    displayName = resolvedName,
                    nickname = resolvedNickname,
                    status = record.status,
                    comment = record.comment,
                )
            }
            activeMembers.forEach { member ->
                val existing = byUser[member.id]
                if (existing == null) {
                    merged[member.id] = AttendanceRollCallRow(
                        userId = member.id,
                        displayName = member.fullName,
                        nickname = member.nickname,
                        status = null,
                        comment = null,
                    )
                }
            }
            val query = searchQuery.trim()
            return merged.values
                .filter { row ->
                    if (query.isEmpty()) {
                        true
                    } else {
                        row.displayName.contains(query, ignoreCase = true) ||
                            row.nickname?.contains(query, ignoreCase = true) == true
                    }
                }
                .sortedWith(
                    compareBy<AttendanceRollCallRow>(
                        { it.status == null },
                        { it.displayName.lowercase() },
                        { it.userId },
                    ),
                )
        }
}

class AttendanceViewModel(
    private val repository: AttendanceRepository,
    permissions: Collection<String>,
    private val eventId: String,
    private val currentUserId: String,
    currentUserName: String? = null,
) : ViewModel() {
    private val canWrite = Permission.ATTENDANCE_WRITE in permissions
    private val canReadUsers = Permission.USERS_READ in permissions
    private val boardDirectory = Permission.USERS_WRITE in permissions
    private val mutable = MutableStateFlow(
        AttendanceUiState(
            canWrite = canWrite,
            currentUserId = currentUserId,
            currentUserName = currentUserName,
        ),
    )
    val state: StateFlow<AttendanceUiState> = mutable.asStateFlow()

    fun reload() {
        viewModelScope.launch {
            mutable.update { it.copy(busy = true, error = null) }
            try {
                val records = repository.list(eventId)
                val members = if (canWrite && canReadUsers) {
                    runCatching { repository.activeMembers(boardDirectory) }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                val own = records.firstOrNull { it.userId == currentUserId }
                mutable.update { current ->
                    current.copy(
                        records = records,
                        activeMembers = members,
                        myRecord = own,
                        commentDraft = own?.comment.orEmpty(),
                        busy = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                mutable.update { it.copy(busy = false, error = e.toAttendanceError()) }
            }
        }
    }

    fun onCommentChange(value: String) {
        mutable.update { it.copy(commentDraft = value, savedFeedback = false, error = null) }
    }

    fun onSearchChange(value: String) {
        mutable.update { it.copy(searchQuery = value) }
    }

    fun submitMyRsvp(status: AttendanceStatus, onChanged: () -> Unit = {}) {
        val current = mutable.value
        if (!current.busy && status in SELF_RSVP_STATUSES) {
            val request = AttendanceUpsertRequest(
                status = status,
                comment = FieldValidators.trimToNull(current.commentDraft),
            )
            if (!OrgAndRepertoireValidator.validateAttendance(request).isValid) {
                mutable.update { it.copy(error = AttendanceError.INVALID) }
            } else {
                viewModelScope.launch {
                    mutable.update { it.copy(busy = true, error = null, savedFeedback = false) }
                    try {
                        val saved = repository.upsertMine(eventId, request)
                        mutable.update { state ->
                            val updatedRecords = state.records.upsertRow(saved)
                            state.copy(
                                records = updatedRecords,
                                myRecord = saved,
                                commentDraft = saved.comment.orEmpty(),
                                busy = false,
                                savedFeedback = true,
                            )
                        }
                        onChanged()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (e: Exception) {
                        mutable.update { it.copy(busy = false, error = e.toAttendanceError()) }
                    }
                }
            }
        }
    }

    fun saveComment(onChanged: () -> Unit = {}) {
        val currentStatus = mutable.value.myRecord?.status
        if (currentStatus != null && currentStatus in SELF_RSVP_STATUSES) {
            submitMyRsvp(currentStatus, onChanged)
        }
    }

    fun setMemberAttendance(
        userId: String,
        status: AttendanceStatus,
        onChanged: () -> Unit = {},
    ) {
        val current = mutable.value
        if (current.canWrite && current.savingUserId == null) {
            val existingComment = current.records.firstOrNull { it.userId == userId }?.comment
            val request = AttendanceUpsertRequest(status = status, comment = existingComment)
            viewModelScope.launch {
                mutable.update { it.copy(savingUserId = userId, error = null) }
                try {
                    val saved = repository.upsertForUser(eventId, userId, request)
                    mutable.update { state ->
                        val updatedRecords = state.records.upsertRow(saved)
                        val updatedOwn = if (saved.userId == currentUserId) saved else state.myRecord
                        state.copy(
                            records = updatedRecords,
                            myRecord = updatedOwn,
                            savingUserId = null,
                        )
                    }
                    onChanged()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    mutable.update { it.copy(savingUserId = null, error = e.toAttendanceError()) }
                }
            }
        }
    }

    private fun List<Attendance>.upsertRow(saved: Attendance): List<Attendance> {
        val index = indexOfFirst { it.userId == saved.userId }
        return if (index >= 0) {
            toMutableList().apply { this[index] = saved }
        } else {
            this + saved
        }
    }
}
