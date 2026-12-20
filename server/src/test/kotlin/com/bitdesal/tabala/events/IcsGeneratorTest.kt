package com.bitdesal.tabala.events

import com.bitdesal.tabala.model.EventPublic
import com.bitdesal.tabala.model.enums.EventCategory
import com.bitdesal.tabala.model.enums.EventStatus
import com.bitdesal.tabala.model.enums.EventType
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

class IcsGeneratorTest {
    private fun sample(
        name: String = "Festa",
        description: String? = null,
        allDay: Boolean = false,
        date: Instant = Instant.parse("2026-09-01T18:00:00Z"),
        endDate: Instant? = null,
    ) = EventPublic(
        id = "ev-1",
        name = name,
        date = date,
        endDate = endDate,
        allDay = allDay,
        type = EventType.ACTUACIO,
        category = EventCategory.DIADA,
        status = EventStatus.CONFIRMED,
        description = description,
    )

    @Test
    fun `escapeText escapes RFC 5545 special characters`() {
        val input = "Line1\nPart, two; three\\four"
        assertEquals("Line1\\nPart\\, two\\; three\\\\four", IcsGenerator.escapeText(input))
    }

    @Test
    fun `allDay uses VALUE DATE with exclusive DTEND`() {
        val text = IcsGenerator.calendar(listOf(sample(allDay = true, date = Instant.parse("2026-03-29T23:00:00Z"))))
            .decodeToString()
        assertContains(text, "DTSTART;VALUE=DATE:20260330")
        assertContains(text, "DTEND;VALUE=DATE:20260331")
    }

    @Test
    fun `timed events use UTC timestamps`() {
        val text = IcsGenerator.calendar(
            listOf(sample(allDay = false, date = Instant.parse("2026-09-01T16:00:00Z"))),
        ).decodeToString()
        assertContains(text, "DTSTART:20260901T160000Z")
        assertContains(text, "DTEND:20260901T180000Z")
    }

    @Test
    fun `folds long lines`() {
        val longName = "A".repeat(80)
        val text = IcsGenerator.calendar(listOf(sample(name = longName))).decodeToString()
        val summaryLines = text.lineSequence().filter { it.startsWith("SUMMARY:") || it.startsWith(" ") }.take(2).toList()
        assertTrue(summaryLines.first().length <= 75)
        assertEquals(2, summaryLines.size)
    }
}