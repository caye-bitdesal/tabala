package com.bitdesal.tabala.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DatabaseTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun databasePath() = tempFolder.root.resolve("nested/test.db").path

    @Test
    fun `should apply migrations and seed position types when database is new`() {
        openDatabaseAccess(databasePath()).use { access ->
            val driver = access.writerDriverForTests()
            assertEquals(1L, driver.queryLong("SELECT count(*) FROM flyway_schema_history WHERE success = 1"))
            assertEquals(10L, driver.queryLong("SELECT count(*) FROM position_types"))
        }
    }

    @Test
    fun `should not reapply migrations when database is reopened`() {
        val path = databasePath()
        openDatabaseAccess(path).close()

        openDatabaseAccess(path).use { access ->
            val driver = access.writerDriverForTests()
            assertEquals(1L, driver.queryLong("SELECT count(*) FROM flyway_schema_history WHERE success = 1"))
            assertEquals(10L, driver.queryLong("SELECT count(*) FROM position_types"))
        }
    }

    @Test
    fun `should enable WAL and foreign keys on writer and reader connections`() {
        openDatabaseAccess(databasePath()).use { access ->
            val writer = access.writerDriverForTests()
            assertEquals("wal", writer.queryPragmaString("PRAGMA journal_mode"))
            assertEquals(1L, writer.queryPragmaLong("PRAGMA foreign_keys"))

            runBlocking {
                access.read { reader ->
                    assertEquals("wal", reader.queryPragmaString("PRAGMA journal_mode"))
                    assertEquals(1L, reader.queryPragmaLong("PRAGMA foreign_keys"))
                }
            }
        }
    }

    @Test
    fun `concurrent reads and writes complete without SQLITE_BUSY`() {
        runBlocking {
            openDatabaseAccess(databasePath()).use { access ->
            val writers = (1..5).map {
                async {
                    access.writeTransaction { driver ->
                        driver.execute(
                            null,
                            "UPDATE position_types SET name = name WHERE id = 'primer'",
                            0,
                        )
                    }
                }
            }
            val readers = (1..20).map {
                async {
                    access.read { driver ->
                        driver.queryLong("SELECT count(*) FROM position_types")
                    }
                }
            }
                (writers + readers).awaitAll()
            }
        }
    }

    @Test
    fun `ping returns true when database is open`() = runBlocking {
        openDatabaseAccess(databasePath()).use { access ->
            assertTrue(access.ping())
        }
    }

    @Test
    fun `should reject position referencing unknown figure`() {
        openDatabaseAccess(databasePath()).use { access ->
            val driver = access.writerDriverForTests()
            assertFailsWith<Exception> {
                driver.execute(
                    null,
                    """
                    INSERT INTO positions (id, figure_id, position_type_id, x, y, z, created_at, updated_at)
                    VALUES ('p1', 'missing', 'segon', 0, 0, 0, 't', 't')
                    """.trimIndent(),
                    0,
                )
            }
        }
    }

    private fun SqlDriver.queryLong(sql: String): Long? =
        executeQuery(null, sql, { cursor -> QueryResult.Value(cursor.takeIf { it.next().value }?.getLong(0)) }, 0).value
}