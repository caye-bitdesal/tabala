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
import com.bitdesal.tabala.model.PositionInput
import com.bitdesal.tabala.model.PutFigurePositionsRequest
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

    private fun testFigures(block: suspend (FigureService, PositionTypeService) -> Unit) = runBlocking {
        val config = testEnvConfig(dbPath = temp.root.resolve("figures.db").path, filesDir = temp.newFolder().path)
        openDatabaseAccess(config.dbPath).use { db ->
            val now = "2026-01-01T12:00:00Z"
            db.mutate { authQueries.insertMinimalUser("person", "Test", "test@example.org", null, now, now) }
            val files = FileStorageService(config, db, ImagePipeline())
            block(FigureService(db, FigureMapper(files), files), PositionTypeService(db))
        }
    }

    @Test
    fun `failed replacements preserve every row and version, including failures after the first insert`() =
        testFigures { figures, types ->
            val id = figures.create(FigureCreate("Tower")).id
            val cell = PositionInput(positionTypeId = "bases", userId = "person", x = -20, y = 20, z = 8)
            val saved = figures.replacePositions(id, PutFigurePositionsRequest(1, listOf(cell)))
            val next = cell.copy(x = 20, userId = null)
            for (bad in listOf(
                cell.copy(userId = null), next.copy(userId = "person"), next.copy(x = 21), next.copy(y = -21),
                next.copy(z = 9), next.copy(z = -1), next.copy(positionTypeId = "missing"), next.copy(userId = "gone"),
            )) {
                val error = assertFailsWith<AppException> {
                    figures.replacePositions(id, PutFigurePositionsRequest(saved.version, listOf(cell, bad)))
                }
                assertEquals(ErrorCodes.VALIDATION_FAILED, error.errorCode)
                assertEquals(saved, figures.get(id))
            }
            val stale = assertFailsWith<AppException> { figures.replacePositions(id, PutFigurePositionsRequest(1, listOf())) }
            assertEquals(ErrorCodes.VERSION_CONFLICT, stale.errorCode)
            assertEquals(ErrorCodes.IN_USE, assertFailsWith<AppException> { types.delete("bases") }.errorCode)
            val original = saved.positions.single().id
            val moved = figures.replacePositions(id, PutFigurePositionsRequest(2, listOf(next.copy(id = original))))
            assertEquals(original, moved.positions.single().id)
            val other = figures.create(FigureCreate("Other"))
            val copied = figures.replacePositions(other.id, PutFigurePositionsRequest(1, listOf(cell.copy(id = original))))
            assertNotEquals(original, copied.positions.single().id)
            figures.delete(id)
            figures.delete(other.id)
            types.delete("bases")
        }

    @Test
    fun `patch distinguishes null and missing and prevents duplicate names`() = testFigures { figures, _ ->
        val old = figures.create(FigureCreate("A", description = "note", levels = 3))
        val edited = figures.patch(old.id, FigurePatch(1, description = PatchField.Null))
        assertNull(edited.description)
        assertEquals(3, edited.levels)
        assertEquals(2, edited.version)
        val duplicate = assertFailsWith<AppException> { figures.create(FigureCreate(" A ")) }
        assertEquals(ErrorCodes.DUPLICATE, duplicate.errorCode)
    }
}
