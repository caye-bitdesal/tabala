package com.bitdesal.tabala.figures

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.database.openDatabaseAccess
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.files.FileStorageService
import com.bitdesal.tabala.files.ImagePipeline
import com.bitdesal.tabala.mapping.FigureMapper
import com.bitdesal.tabala.model.FigureCreate
import com.bitdesal.tabala.model.FigurePatch
import com.bitdesal.tabala.model.FigureTemplateCreate
import com.bitdesal.tabala.model.LineupAssignment
import com.bitdesal.tabala.model.LineupCreate
import com.bitdesal.tabala.model.PutLineupAssignmentsRequest
import com.bitdesal.tabala.model.PutTemplateSlotsRequest
import com.bitdesal.tabala.model.TemplateSlotInput
import com.bitdesal.tabala.testEnvConfig
import com.bitdesal.tabala.users.mutate
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class FigureServiceTest {
    @get:Rule val temp = TemporaryFolder()

    private fun testFigures(
        block: suspend (FigureService, FigureTemplateService, LineupService, PositionTypeService) -> Unit,
    ) = runBlocking {
        val config = testEnvConfig(dbPath = temp.root.resolve("figures.db").path, filesDir = temp.newFolder().path)
        openDatabaseAccess(config.dbPath).use { db ->
            val now = "2026-01-01T12:00:00Z"
            db.mutate {
                authQueries.insertMinimalUser("person", "Test", "test@example.org", null, now, now)
                authQueries.insertMinimalUser("other", "Other", "other@example.org", null, now, now)
            }
            db.writeTransaction { driver ->
                driver.execute(
                    null,
                    """
                    INSERT INTO events (id, name, date, type, category, created_at, updated_at)
                    VALUES ('ev-1', 'Assaig', '$now', 'assaig', 'assaig', '$now', '$now')
                    """.trimIndent(),
                    0,
                )
            }
            val files = FileStorageService(config, db, ImagePipeline())
            val mapper = FigureMapper(files)
            block(
                FigureService(db, mapper, files),
                FigureTemplateService(db, mapper, files),
                LineupService(db, mapper),
                PositionTypeService(db),
            )
        }
    }

    @Test
    fun `failed slot replacements preserve every row and version, including failures after the first insert`() =
        testFigures { figures, templates, _, types ->
            val template = templates.create(FigureTemplateCreate("Tower"))
            val cell = TemplateSlotInput(positionTypeId = "bases", x = -20, y = 20, z = 8)
            val saved = templates.replaceSlots(template.id, PutTemplateSlotsRequest(1, listOf(cell)))
            val next = cell.copy(x = 20)
            for (bad in listOf(
                cell, next.copy(x = 21), next.copy(y = -21), next.copy(z = 9), next.copy(z = -1),
                next.copy(positionTypeId = "missing"),
            )) {
                val error = assertFailsWith<AppException> {
                    templates.replaceSlots(template.id, PutTemplateSlotsRequest(saved.version, listOf(cell, bad)))
                }
                assertEquals(ErrorCodes.VALIDATION_FAILED, error.errorCode)
                assertEquals(saved, templates.get(template.id))
            }
            val stale = assertFailsWith<AppException> {
                templates.replaceSlots(template.id, PutTemplateSlotsRequest(1, listOf()))
            }
            assertEquals(ErrorCodes.VERSION_CONFLICT, stale.errorCode)
            assertEquals(ErrorCodes.IN_USE, assertFailsWith<AppException> { types.delete("bases") }.errorCode)
            val original = saved.slots.single().id
            val moved = templates.replaceSlots(template.id, PutTemplateSlotsRequest(2, listOf(next.copy(id = original))))
            assertEquals(original, moved.slots.single().id)
            val other = templates.create(FigureTemplateCreate("Other"))
            val copied = templates.replaceSlots(other.id, PutTemplateSlotsRequest(1, listOf(cell.copy(id = original))))
            assertNotEquals(original, copied.slots.single().id)
            figures.create(FigureCreate("Linked", defaultTemplateId = template.id))
            assertEquals(ErrorCodes.IN_USE, assertFailsWith<AppException> { templates.delete(template.id) }.errorCode)
            templates.delete(other.id)
        }

    @Test
    fun `lineup snapshots template geometry and assignment put rejects unknown slots and duplicate users`() =
        testFigures { figures, templates, lineups, _ ->
            val template = templates.create(FigureTemplateCreate("Pilar"))
            val saved = templates.replaceSlots(
                template.id,
                PutTemplateSlotsRequest(
                    1,
                    listOf(
                        TemplateSlotInput(positionTypeId = "bases", x = 0, y = 0, z = 0),
                        TemplateSlotInput(positionTypeId = "xicalla", x = 0, y = 0, z = 2),
                    ),
                ),
            )
            val figure = figures.create(FigureCreate("Pilar", defaultTemplateId = template.id))
            val lineup = lineups.create("ev-1", LineupCreate(figure.id))
            assertEquals(saved.slots.map { Triple(it.x, it.y, it.z) }, lineup.positions.map { Triple(it.x, it.y, it.z) })
            assertEquals(saved.slots.map { it.id }, lineup.positions.map { it.templateSlotId })
            val first = lineup.positions.first().id
            val second = lineup.positions.last().id
            val unknown = assertFailsWith<AppException> {
                lineups.replaceAssignments(lineup.id, PutLineupAssignmentsRequest(1, listOf(LineupAssignment("missing"))))
            }
            assertEquals(ErrorCodes.VALIDATION_FAILED, unknown.errorCode)
            val duplicate = assertFailsWith<AppException> {
                lineups.replaceAssignments(
                    lineup.id,
                    PutLineupAssignmentsRequest(
                        1,
                        listOf(LineupAssignment(first, "person"), LineupAssignment(second, "person")),
                    ),
                )
            }
            assertEquals(ErrorCodes.VALIDATION_FAILED, duplicate.errorCode)
            val assigned = lineups.replaceAssignments(
                lineup.id,
                PutLineupAssignmentsRequest(1, listOf(LineupAssignment(first, "person"), LineupAssignment(second, "other"))),
            )
            assertEquals(listOf("person", "other"), assigned.positions.map { it.userId })
            val swapped = lineups.replaceAssignments(
                lineup.id,
                PutLineupAssignmentsRequest(
                    assigned.version,
                    listOf(LineupAssignment(first, "other"), LineupAssignment(second, "person")),
                ),
            )
            assertEquals(listOf("other", "person"), swapped.positions.map { it.userId })
            templates.replaceSlots(
                template.id,
                PutTemplateSlotsRequest(saved.version, listOf(TemplateSlotInput(positionTypeId = "mans", x = 1, y = 0, z = 0))),
            )
            val frozen = lineups.get(lineup.id)
            assertEquals(assigned.positions.map { Triple(it.x, it.y, it.z) }, frozen.positions.map { Triple(it.x, it.y, it.z) })
        }

    @Test
    fun `patch distinguishes null and missing and prevents duplicate names`() = testFigures { figures, _, _, _ ->
        val old = figures.create(FigureCreate("A", description = "note"))
        val edited = figures.patch(old.id, FigurePatch(1, description = PatchField.Null))
        assertNull(edited.description)
        assertEquals(2, edited.version)
        val duplicate = assertFailsWith<AppException> { figures.create(FigureCreate(" A ")) }
        assertEquals(ErrorCodes.DUPLICATE, duplicate.errorCode)
    }
}
