package com.bitdesal.tabala.events

import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.files.FileStorageService
import com.bitdesal.tabala.files.ImagePipeline
import com.bitdesal.tabala.mapping.EventMapper
import com.bitdesal.tabala.model.EventCreate
import com.bitdesal.tabala.model.enums.EventCategory
import com.bitdesal.tabala.model.enums.EventType
import com.bitdesal.tabala.database.openDatabaseAccess
import com.bitdesal.tabala.testEnvConfig
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.time.Instant as KInstant

class EventServiceTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `reunio and termini always persist unpublished`() = runBlocking {
        val service = service()
        val reunio = service.create(
            EventCreate(name = "Junta", category = EventCategory.REUNIO, date = ts(), published = true),
        )
        assertFalse(reunio.published)
        val termini = service.create(
            EventCreate(name = "Deadline", category = EventCategory.TERMINI, date = ts(), published = true),
        )
        assertFalse(termini.published)
    }

    @Test
    fun `deriveType maps categories`() {
        val service = service()
        assertEquals(EventType.ASSAIG, service.deriveType(EventCategory.ASSAIG))
        assertEquals(EventType.ACTUACIO, service.deriveType(EventCategory.TALLER))
        assertEquals(EventType.ALTRE, service.deriveType(EventCategory.REUNIO))
    }

    @Test
    fun `endDate before date returns 422`() = runBlocking {
        val service = service()
        val ex = assertFailsWith<AppException> {
            service.create(
                EventCreate(
                    name = "Bad",
                    category = EventCategory.ASSAIG,
                    date = KInstant.parse("2026-06-10T18:00:00Z"),
                    endDate = KInstant.parse("2026-06-09T18:00:00Z"),
                ),
            )
        }
        assertEquals(HttpStatusCode.UnprocessableEntity, ex.httpStatus)
    }

    private fun service(): EventService {
        val config = testEnvConfig(dbPath = temp.root.resolve("events.db").path, filesDir = temp.newFolder("f").path)
        val db = openDatabaseAccess(config.dbPath)
        val clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC)
        return EventService(
            db,
            EventMapper(config.publicBaseUrl),
            FileStorageService(config, db, ImagePipeline(), clock),
            clock,
        )
    }

    private fun ts() = KInstant.parse("2026-06-01T18:00:00Z")
}