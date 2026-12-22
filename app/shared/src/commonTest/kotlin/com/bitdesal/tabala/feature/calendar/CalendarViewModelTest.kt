package com.bitdesal.tabala.feature.calendar

import com.bitdesal.tabala.api.Permission
import com.bitdesal.tabala.di.ApiConfig
import com.bitdesal.tabala.model.Event
import com.bitdesal.tabala.model.EventCreate
import com.bitdesal.tabala.model.FileRef
import com.bitdesal.tabala.model.enums.EventCategory
import com.bitdesal.tabala.model.enums.EventStatus
import com.bitdesal.tabala.model.enums.EventType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val august2026 = LocalDate(2026, Month.AUGUST, 1)

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `month grid covers monday through sunday padding for August 2026`() {
        val (start, end) = monthGridBounds(august2026)
        assertEquals(LocalDate(2026, Month.JULY, 27), start)
        assertEquals(LocalDate(2026, Month.SEPTEMBER, 6), end)
        assertEquals(42, monthGridDays(august2026).size)
    }

    @Test
    fun `filters match category status and search`() {
        val event = CalendarEvent(
            "1", "Assaig general", Instant.parse("2026-08-10T18:00:00Z"), null, false,
            EventType.ASSAIG, EventCategory.ASSAIG, EventStatus.PLANNED, version = 1,
        )
        val filters = CalendarFilters(category = EventCategory.ASSAIG, status = EventStatus.PLANNED, search = "general")
        assertTrue(filters.matches(event))
        assertTrue(!CalendarFilters(category = EventCategory.ACTUACIO).matches(event))
    }

    @Test
    fun `export downloads bytes for the active grid range`() = runTest(dispatcher) {
        val exported = mutableListOf<String>()
        val repo = FakeCalendarRepository(onExport = { from, to, format ->
            exported += "$from|$to|$format"
            byteArrayOf(1, 2)
        })
        val vm = CalendarViewModel(
            repository = repo,
            apiConfig = ApiConfig("http://localhost:8080/api/v1"),
            permissions = setOf(Permission.EVENTS_READ, Permission.EVENTS_WRITE),
            today = { august2026 },
            download = { _, _, _ -> },
        )
        vm.setMonth(august2026)
        advanceUntilIdle()
        vm.export("json")
        advanceUntilIdle()
        val (from, to) = monthGridBounds(august2026)
        assertEquals(listOf("$from|$to|json"), exported)
        assertTrue(vm.state.value.exportDone)
    }

    @Test
    fun `EventDraft parses start and end date and time including same-day end time`() {
        val locale = com.bitdesal.tabala.model.enums.PreferredLocale.CA
        val initial = EventCreate(
            name = "Assaig",
            date = Instant.parse("2026-06-15T17:00:00Z"),
            category = EventCategory.ASSAIG,
        )
        val draft = EventDraft(initial, locale)
        draft.startDate = "15-06-2026"
        draft.startTime = "19:00"
        draft.endDate = ""
        draft.endTime = "21:00"

        val sameDay = draft.toCreate(locale)
        assertEquals(Instant.parse("2026-06-15T17:00:00Z"), sameDay?.date)
        assertEquals(Instant.parse("2026-06-15T19:00:00Z"), sameDay?.endDate)

        draft.endDate = "16-06-2026"
        draft.endTime = "1:00"
        val multiDay = draft.toCreate(locale)
        assertEquals(Instant.parse("2026-06-15T23:00:00Z"), multiDay?.endDate)
    }

    @Test
    fun `googleCalendarUrl builds valid URLs for timed and all-day events`() {
        val timed = googleCalendarUrl(
            name = "Assaig general",
            date = Instant.parse("2026-06-15T17:00:00Z"),
            endDate = Instant.parse("2026-06-15T19:00:00Z"),
            allDay = false,
            description = "Porteu faixa",
            location = "Plaça del Raval, Elx",
        )
        assertTrue(timed.startsWith("https://calendar.google.com/calendar/render?action=TEMPLATE"))
        assertTrue(timed.contains("dates=20260615T170000Z/20260615T190000Z"))
        assertTrue(timed.contains("text=Assaig%20general") || timed.contains("text=Assaig+general"))
        assertTrue(timed.contains("details="))
        assertTrue(timed.contains("location="))

        val timedDefaultEnd = googleCalendarUrl(
            name = "Reunió",
            date = Instant.parse("2026-06-15T17:00:00Z"),
            endDate = null,
            allDay = false,
        )
        assertTrue(timedDefaultEnd.contains("dates=20260615T170000Z/20260615T180000Z"))

        val allDay = googleCalendarUrl(
            name = "Diada",
            date = Instant.parse("2026-06-14T22:00:00Z"),
            endDate = null,
            allDay = true,
        )
        assertTrue(allDay.contains("dates=20260615/20260616"))
    }

    @Test
    fun `EventDraft maps all operational fields and preserves GeoPoint figureIds and groupIds on edit`() {
        val locale = com.bitdesal.tabala.model.enums.PreferredLocale.ES
        val geo = com.bitdesal.tabala.model.GeoPoint(latitude = 38.265, longitude = -0.698)
        val initial = EventCreate(
            name = "Actuació Festes",
            date = Instant.parse("2026-08-15T18:00:00Z"),
            category = EventCategory.ACTUACIO,
            status = EventStatus.CONFIRMED,
            published = true,
            description = "Actuació principal",
            link = "https://muixerangadelx.com",
            location = geo,
            locationName = "Plaça de Baix",
            address = "Plaça de Baix, 1, Elx",
            figureIds = listOf("fig-1"),
            groupIds = listOf("grp-1"),
            meetingTime = Instant.parse("2026-08-15T17:00:00Z"),
            meetingPoint = "Local social",
            dressCode = com.bitdesal.tabala.model.enums.DressCode.FULL,
            ownerId = "user-1",
            attendanceOpen = true,
            notes = "Portar aigua",
        )

        val draft = EventDraft(initial, locale)
        draft.locationName = "  Plaça del Raval  "
        draft.meetingTime = "18:30"

        val updated = draft.toCreate(locale)
        assertEquals("Plaça del Raval", updated?.locationName)
        assertEquals("Plaça de Baix, 1, Elx", updated?.address)
        assertEquals("Actuació principal", updated?.description)
        assertEquals("https://muixerangadelx.com", updated?.link)
        assertEquals(geo, updated?.location)
        assertEquals(listOf("fig-1"), updated?.figureIds)
        assertEquals(listOf("grp-1"), updated?.groupIds)
        assertEquals(Instant.parse("2026-08-15T16:30:00Z"), updated?.meetingTime)
        assertEquals("Local social", updated?.meetingPoint)
        assertEquals(com.bitdesal.tabala.model.enums.DressCode.FULL, updated?.dressCode)
        assertEquals("user-1", updated?.ownerId)
        assertEquals(true, updated?.attendanceOpen)
        assertEquals("Portar aigua", updated?.notes)

        // Switching to REUNIO forces published = false
        draft.category = EventCategory.REUNIO
        assertEquals(false, draft.toCreate(locale)?.published)
    }

    @Test
    fun `save uploads pending cover and gallery images right after creating new event`() = runTest(dispatcher) {
        val repo = FakeCalendarRepository()
        val vm = CalendarViewModel(
            repository = repo,
            apiConfig = ApiConfig("http://localhost:8080/api/v1"),
            permissions = setOf(Permission.EVENTS_READ, Permission.EVENTS_WRITE),
            today = { august2026 },
            download = { _, _, _ -> },
        )
        vm.showCreate(true)
        vm.save(
            input = EventCreate(
                name = "Diada d'Elx",
                date = Instant.parse("2026-08-15T18:00:00Z"),
                category = EventCategory.DIADA,
            ),
            pendingCover = CalendarImage(byteArrayOf(1), "cover.png", "image/png"),
            pendingGallery = listOf(CalendarImage(byteArrayOf(2), "g1.png", "image/png")),
        )
        advanceUntilIdle()

        assertEquals(listOf("new:cover.png"), repo.uploadedCovers)
        assertEquals(listOf("new:1"), repo.uploadedGalleries)
    }

    @Test
    fun `defaultNewEventStart rounds forward to the next whole hour and setAttendanceOpen updates detail`() = runTest(dispatcher) {
        val sampleNow = Instant.parse("2026-12-22T16:18:55Z")
        val nextHour = defaultNewEventStart(sampleNow)
        assertEquals(Instant.parse("2026-12-22T17:00:00Z"), nextHour)
        assertTrue(nextHour > sampleNow)

        val repo = FakeCalendarRepository()
        val vm = CalendarViewModel(
            repository = repo,
            apiConfig = ApiConfig("http://localhost:8080/api/v1"),
            permissions = setOf(Permission.EVENTS_READ, Permission.EVENTS_WRITE),
            today = { august2026 },
            download = { _, _, _ -> },
        )
        vm.open("ev-1")
        advanceUntilIdle()
        assertEquals(false, vm.state.value.detail?.attendanceOpen)

        vm.setAttendanceOpen(true)
        advanceUntilIdle()
        assertEquals(true, repo.lastSavedAttendanceOpen)
    }

    private class FakeCalendarRepository(
        private val onExport: suspend (LocalDate, LocalDate, String) -> ByteArray = { _, _, _ -> byteArrayOf() },
    ) : CalendarRepository {
        val uploadedCovers = mutableListOf<String>()
        val uploadedGalleries = mutableListOf<String>()
        var lastSavedAttendanceOpen: Boolean? = null
        override val staffView: Boolean = true
        override suspend fun list(from: LocalDate, to: LocalDate, filters: CalendarFilters): List<CalendarEvent> = emptyList()
        override suspend fun get(id: String): CalendarEventDetail {
            val now = Instant.parse("2026-01-01T00:00:00Z")
            val event = Event(
                id, "Test", now, null, false, EventType.ALTRE, EventCategory.ALTRE, EventStatus.PLANNED,
                version = 1, createdAt = now, updatedAt = now,
            )
            return CalendarEventDetail.Staff(event, event.row())
        }
        override suspend fun save(original: Event?, input: EventCreate): Event {
            lastSavedAttendanceOpen = input.attendanceOpen
            val now = Instant.parse("2026-01-01T00:00:00Z")
            return Event(
                original?.id ?: "new", input.name, input.date, input.endDate, input.allDay, EventType.ALTRE, input.category,
                input.status, input.published, attendanceOpen = input.attendanceOpen, version = 1, createdAt = now, updatedAt = now,
            )
        }
        override suspend fun delete(id: String) = Unit
        override suspend fun uploadImage(id: String, file: CalendarImage) {
            uploadedCovers += "$id:${file.name}"
        }
        override suspend fun deleteImage(id: String) = Unit
        override suspend fun uploadGallery(id: String, files: List<CalendarImage>): List<FileRef> {
            uploadedGalleries += "$id:${files.size}"
            return emptyList()
        }
        override suspend fun deleteGalleryImage(eventId: String, fileId: String) = Unit
        override suspend fun export(from: LocalDate, to: LocalDate, format: String): ByteArray = onExport(from, to, format)
    }
}