package com.bitdesal.tabala.feature.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.Permission
import com.bitdesal.tabala.api.client.ApiClientException
import com.bitdesal.tabala.di.ApiConfig
import com.bitdesal.tabala.model.Event
import com.bitdesal.tabala.model.EventCreate
import com.bitdesal.tabala.model.FileRef
import com.bitdesal.tabala.model.enums.EventCategory
import com.bitdesal.tabala.model.enums.EventType
import com.bitdesal.tabala.platform.downloadBytes
import com.bitdesal.tabala.util.DateTimeFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlin.time.Clock
import kotlin.time.Instant

enum class CalendarError { CONFLICT, IN_USE, INVALID, FAILED }

data class CalendarUiState(
    val canWrite: Boolean,
    val canSeeStaff: Boolean,
    val canSeeBoard: Boolean,
    val month: LocalDate = LocalDate(2026, 1, 1),
    val viewMode: CalendarViewMode = CalendarViewMode.MONTH,
    val filters: CalendarFilters = CalendarFilters(),
    val events: List<CalendarEvent> = emptyList(),
    val upcomingEvents: List<CalendarEvent> = emptyList(),
    val owners: List<CalendarOwner> = emptyList(),
    val detail: CalendarEventDetail? = null,
    val creating: Boolean = false,
    val upcomingOpen: Boolean = false,
    val upcomingLoading: Boolean = false,
    val busy: Boolean = false,
    val exporting: Boolean = false,
    val exportDone: Boolean = false,
    val icsCopied: Boolean = false,
    val error: CalendarError? = null,
    val closeRequested: Boolean = false,
) {
    val gridDays: List<LocalDate> get() = monthGridDays(month.atMonthStart())
    val gridRange: Pair<LocalDate, LocalDate> get() = monthGridBounds(month.atMonthStart())
}

class CalendarViewModel(
    private val repository: CalendarRepository,
    apiConfig: ApiConfig,
    permissions: Collection<String>,
    private val today: () -> LocalDate = { DateTimeFormat.toMadridLocalDateTime(Clock.System.now()).date },
    private val download: (String, String, ByteArray) -> Unit = ::downloadBytes,
) : ViewModel() {
    private val origin = apiConfig.serverOrigin
    private val canReadUsers = Permission.USERS_READ in permissions
    private val boardUsers = Permission.USERS_WRITE in permissions
    private var ownersLoaded = false
    private val mutable = MutableStateFlow(
        CalendarUiState(
            canWrite = Permission.EVENTS_WRITE in permissions,
            canSeeStaff = Permission.EVENTS_WRITE in permissions,
            canSeeBoard = Permission.CONTRACTS_READ in permissions,
            month = today().atMonthStart(),
        ),
    )
    val state = mutable.asStateFlow()
    private var loading: Job? = null
    private var selectedId: String? = null

    fun publicIcsFeedUrl(): String = "${origin.trimEnd('/')}/api/v1/public/events.ics"

    fun open(eventId: String?) {
        loading?.cancel()
        selectedId = eventId
        mutable.update {
            it.copy(
                detail = null,
                error = null,
                creating = false,
                closeRequested = false,
                busy = false,
                exportDone = false,
                icsCopied = false,
            )
        }
        runOperation { refresh(eventId) }
    }

    fun setViewMode(mode: CalendarViewMode) = mutable.update { it.copy(viewMode = mode) }
    fun filter(filters: CalendarFilters) {
        mutable.update { it.copy(filters = filters) }
        reloadEvents()
        if (mutable.value.upcomingOpen) refreshUpcoming()
    }

    fun setMonth(month: LocalDate) {
        mutable.update { it.copy(month = month.atMonthStart()) }
        reloadEvents()
    }

    fun shiftMonth(delta: Int) {
        mutable.update {
            it.copy(month = it.month.plus(DatePeriod(months = delta)).atMonthStart())
        }
        reloadEvents()
    }

    fun showCreate(open: Boolean) = mutable.update {
        it.copy(creating = open && it.canWrite, error = null)
    }

    fun upcoming(open: Boolean) {
        mutable.update { it.copy(upcomingOpen = open, upcomingEvents = if (open) it.upcomingEvents else emptyList()) }
        if (open) refreshUpcoming()
    }

    private fun refreshUpcoming() {
        viewModelScope.launch {
            mutable.update { it.copy(upcomingLoading = true) }
            try {
                val start = today()
                val end = start.plus(DatePeriod(months = 12))
                val filters = mutable.value.filters
                val now = Clock.System.now()
                val items = repository.list(start, end, filters).filter { it.date >= now }
                if (mutable.value.upcomingOpen) {
                    mutable.update { it.copy(upcomingEvents = items, upcomingLoading = false) }
                } else {
                    mutable.update { it.copy(upcomingLoading = false) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutable.update { it.copy(upcomingLoading = false, error = CalendarError.FAILED) }
            }
        }
    }

    private fun reloadEvents() {
        loading?.cancel()
        val id = selectedId
        runOperation(replaceInFlight = true) { refresh(id) }
    }

    private suspend fun refresh(id: String?) {
        val current = mutable.value
        val (from, to) = current.gridRange
        val events = repository.list(from, to, current.filters)
        val detail = id?.let { repository.get(it) }
        val owners = if (!ownersLoaded && canReadUsers) {
            ownersLoaded = true
            runCatching { repository.owners(boardUsers) }.getOrDefault(emptyList())
        } else {
            current.owners
        }
        if (selectedId == id) mutable.update { it.copy(events = events, detail = detail, owners = owners) }
    }

    fun refreshDetail() {
        val id = selectedId
        if (id != null) {
            viewModelScope.launch {
                try {
                    val detail = repository.get(id)
                    if (selectedId == id) {
                        mutable.update { it.copy(detail = detail) }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Keep existing detail on transient background refresh error.
                }
            }
        }
    }

    private fun runOperation(replaceInFlight: Boolean = false, action: suspend () -> Unit) {
        if (mutable.value.busy && !replaceInFlight) return
        if (replaceInFlight) loading?.cancel()
        mutable.update { it.copy(busy = true, error = null) }
        loading = viewModelScope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                val error = when ((e as? ApiClientException)?.errorResponse?.code) {
                    ErrorCodes.VERSION_CONFLICT -> CalendarError.CONFLICT
                    ErrorCodes.IN_USE -> CalendarError.IN_USE
                    ErrorCodes.VALIDATION_FAILED -> CalendarError.INVALID
                    else -> CalendarError.FAILED
                }
                mutable.update { it.copy(error = error) }
            } finally {
                if (isActive) mutable.update { it.copy(busy = false) }
            }
        }
    }

    fun save(
        input: EventCreate,
        pendingCover: CalendarImage? = null,
        pendingGallery: List<CalendarImage> = emptyList(),
    ) {
        val creating = mutable.value.creating
        val staff = if (creating) null else (mutable.value.detail as? CalendarEventDetail.Staff)?.full
        if (!mutable.value.canWrite) return
        if (staff == null && !creating) return
        runOperation(replaceInFlight = true) {
            val saved = repository.save(staff, input)
            if (pendingCover != null) {
                repository.uploadImage(saved.id, pendingCover)
            }
            if (pendingGallery.isNotEmpty()) {
                repository.uploadGallery(saved.id, pendingGallery)
            }
            val closingEdit = staff != null
            if (!closingEdit) selectedId = null
            mutable.update { it.copy(creating = false, closeRequested = closingEdit) }
            refresh(if (closingEdit) saved.id else null)
        }
    }

    fun delete() {
        val id = (mutable.value.detail as? CalendarEventDetail.Staff)?.full?.id ?: return
        if (!mutable.value.canWrite) return
        runOperation(replaceInFlight = true) {
            repository.delete(id)
            mutable.update { it.copy(closeRequested = true) }
            refresh(null)
        }
    }

    fun export(format: String) {
        if (mutable.value.exporting) return
        val (from, to) = mutable.value.gridRange
        viewModelScope.launch {
            mutable.update { it.copy(exporting = true, exportDone = false, error = null) }
            try {
                val bytes = repository.export(from, to, format)
                val ext = if (format.equals("ics", ignoreCase = true)) "ics" else "json"
                val mime = if (ext == "ics") "text/calendar" else "application/json"
                val name = "events-${from}-${to}.$ext"
                download(name, mime, bytes)
                mutable.update { it.copy(exporting = false, exportDone = true) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutable.update { it.copy(exporting = false, error = CalendarError.FAILED) }
            }
        }
    }

    fun markIcsCopied() = mutable.update { it.copy(icsCopied = true) }

    fun invalid() = mutable.update { it.copy(error = CalendarError.INVALID) }

    fun uploadCover(bytes: ByteArray, name: String, type: String) {
        val id = currentEventId() ?: return
        if (!mutable.value.canWrite) return
        runOperation(replaceInFlight = true) {
            repository.uploadImage(id, CalendarImage(bytes, name, type))
            refresh(id)
        }
    }

    fun removeCover() {
        val id = currentEventId() ?: return
        if (!mutable.value.canWrite) return
        runOperation(replaceInFlight = true) {
            repository.deleteImage(id)
            refresh(id)
        }
    }

    fun addGallery(files: List<CalendarImage>) {
        val id = currentEventId() ?: return
        if (!mutable.value.canWrite || files.isEmpty()) return
        runOperation(replaceInFlight = true) {
            repository.uploadGallery(id, files)
            refresh(id)
        }
    }

    fun removeGalleryImage(fileId: String) {
        val id = currentEventId() ?: return
        if (!mutable.value.canWrite) return
        runOperation(replaceInFlight = true) {
            repository.deleteGalleryImage(id, fileId)
            refresh(id)
        }
    }

    fun setAttendanceOpen(open: Boolean) {
        val staff = (mutable.value.detail as? CalendarEventDetail.Staff)?.full ?: return
        if (!mutable.value.canWrite) return
        runOperation(replaceInFlight = true) {
            repository.save(staff, staff.editable().copy(attendanceOpen = open))
            refresh(staff.id)
        }
    }

    suspend fun imageBytes(file: FileRef, thumbnail: Boolean = false): ByteArray =
        repository.imageBytes(file, thumbnail)

    private fun currentEventId(): String? = (mutable.value.detail as? CalendarEventDetail.Staff)?.full?.id
}

object CalendarKpis {
    fun thisMonth(events: List<CalendarEvent>, month: LocalDate): Int =
        events.count {
            val d = it.date.madridDate()
            d.year == month.year && d.month == month.month
        }

    fun nextPerformance(events: List<CalendarEvent>, now: Instant): CalendarEvent? =
        events.filter { it.category == EventCategory.ACTUACIO || it.type == EventType.ACTUACIO }
            .filter { it.date > now }
            .minByOrNull { it.date }

    fun nextRehearsal(events: List<CalendarEvent>, now: Instant): CalendarEvent? =
        events.filter { it.category == EventCategory.ASSAIG || it.type == EventType.ASSAIG }
            .filter { it.date > now }
            .minByOrNull { it.date }

    fun publishedOnWeb(events: List<CalendarEvent>): Int = events.count { it.published == true }
}