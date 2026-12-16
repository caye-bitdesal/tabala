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

    private class FakeCalendarRepository(
        private val onExport: suspend (LocalDate, LocalDate, String) -> ByteArray = { _, _, _ -> byteArrayOf() },
    ) : CalendarRepository {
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
            val now = Instant.parse("2026-01-01T00:00:00Z")
            return Event(
                "new", input.name, input.date, input.endDate, input.allDay, EventType.ALTRE, input.category,
                input.status, input.published, version = 1, createdAt = now, updatedAt = now,
            )
        }
        override suspend fun delete(id: String) = Unit
        override suspend fun uploadImage(id: String, file: CalendarImage) = Unit
        override suspend fun deleteImage(id: String) = Unit
        override suspend fun uploadGallery(id: String, files: List<CalendarImage>): List<FileRef> = emptyList()
        override suspend fun deleteGalleryImage(eventId: String, fileId: String) = Unit
        override suspend fun export(from: LocalDate, to: LocalDate, format: String): ByteArray = onExport(from, to, format)
    }
}