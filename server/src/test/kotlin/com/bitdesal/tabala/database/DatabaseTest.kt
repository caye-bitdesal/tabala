package com.bitdesal.tabala.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.flywaydb.core.Flyway
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.sqlite.SQLiteConfig
import org.sqlite.SQLiteDataSource
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val TIMESTAMP = "2026-08-15T18:00:00.000Z"

class DatabaseTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun databasePath() = tempFolder.root.resolve("nested/test.db").path

    @Test
    fun `should apply V1 and V2 migrations and seed v0_2 catalog data when database is new`() {
        openDatabaseAccess(databasePath()).use { access ->
            val driver = access.writerDriverForTests()

            assertEquals(
                listOf("1", "2", "3", "4"),
                driver.queryStrings("SELECT version FROM flyway_schema_history WHERE success = 1 ORDER BY installed_rank"),
            )
            assertEquals(8L, driver.queryLong("SELECT count(*) FROM areas"))
            assertEquals(1L, driver.queryLong("SELECT count(*) FROM areas WHERE kind = 'board'"))
            assertEquals("junta", driver.queryString("SELECT slug FROM areas WHERE kind = 'board'"))
            assertEquals(7L, driver.queryLong("SELECT count(*) FROM areas WHERE kind = 'area'"))
            assertEquals(40L, driver.queryLong("SELECT count(*) FROM org_roles"))
            assertEquals(
                setOf("Presidència", "Responsable de tècnica", "Responsable de xicalla"),
                driver.queryStrings("SELECT name FROM org_roles WHERE is_lead = 1").toSet(),
            )
            assertNotNull(driver.queryString("SELECT description FROM org_roles WHERE name = 'Legal extern'"))
            assertNotNull(driver.queryString("SELECT description FROM org_roles WHERE name = 'Legal intern'"))
            assertEquals(10L, driver.queryLong("SELECT count(*) FROM position_types"))
            assertEquals(1L, driver.queryLong("SELECT count(*) FROM groups WHERE is_own = 1"))
            assertEquals("Muixeranga d'Elx", driver.queryString("SELECT name FROM groups WHERE is_own = 1"))
            assertEquals("Fem pinya com una tabala", driver.queryString("SELECT subtitle FROM groups WHERE is_own = 1"))
            assertEquals(2022L, driver.queryLong("SELECT foundation FROM groups WHERE is_own = 1"))
            assertEquals(0L, driver.queryLong("SELECT count(*) FROM users"))
            assertEquals(0L, driver.queryLong("SELECT count(*) FROM org_role_holders"))
        }
    }

    @Test
    fun `should not reapply migrations when database is reopened`() {
        val path = databasePath()
        openDatabaseAccess(path).close()

        openDatabaseAccess(path).use { access ->
            val driver = access.writerDriverForTests()
            assertEquals(4L, driver.queryLong("SELECT count(*) FROM flyway_schema_history WHERE success = 1"))
            assertEquals(8L, driver.queryLong("SELECT count(*) FROM areas"))
            assertEquals(40L, driver.queryLong("SELECT count(*) FROM org_roles"))
            assertEquals(10L, driver.queryLong("SELECT count(*) FROM position_types"))
            assertEquals(1L, driver.queryLong("SELECT count(*) FROM groups WHERE is_own = 1"))
        }
    }

    @Test
    fun `should include v0_2 auth and file tables and omit removed v0_1 schema objects`() {
        openDatabaseAccess(databasePath()).use { access ->
            val driver = access.writerDriverForTests()
            val tables = driver.queryStrings("SELECT name FROM sqlite_master WHERE type = 'table'").toSet()

            assertTrue("stored_files" in tables)
            assertTrue("google_identities" in tables)
            assertTrue("sessions" in tables)
            assertTrue("refresh_tokens" in tables)
            assertTrue("org_roles" in tables)
            assertTrue("org_role_holders" in tables)
            assertTrue("figure_templates" in tables)
            assertTrue("template_slots" in tables)
            assertTrue("lineups" in tables)
            assertTrue("lineup_positions" in tables)
            assertFalse("positions" in tables)
            assertFalse("area_members" in tables)
            assertTrue("default_template_id" in driver.tableColumns("figures"))
            assertFalse("levels" in driver.tableColumns("figures"))

            val userColumns = driver.tableColumns("users")
            assertFalse("board_role" in userColumns)
            assertFalse("board_role_since" in userColumns)
            assertTrue("avatar_file_id" in userColumns)
            assertTrue("preferred_locale" in userColumns)
            assertTrue("version" in userColumns)

            val accountColumns = driver.tableColumns("user_accounts")
            assertFalse("auth_provider" in accountColumns)
            assertFalse("auth_uid" in accountColumns)

            val areaColumns = driver.tableColumns("areas")
            assertFalse("goals" in areaColumns)
            assertTrue("kind" in areaColumns)
            assertTrue("meeting_frequency" in areaColumns)
            assertTrue("version" in areaColumns)
        }
    }

    @Test
    fun `should enable WAL foreign keys and busy timeout on writer and reader connections`() {
        openDatabaseAccess(databasePath()).use { access ->
            val writer = access.writerDriverForTests()
            assertEquals("wal", writer.queryPragmaString("PRAGMA journal_mode"))
            assertEquals(1L, writer.queryPragmaLong("PRAGMA foreign_keys"))
            assertEquals(5_000L, writer.queryPragmaLong("PRAGMA busy_timeout"))

            runBlocking {
                access.read { reader ->
                    assertEquals("wal", reader.queryPragmaString("PRAGMA journal_mode"))
                    assertEquals(1L, reader.queryPragmaLong("PRAGMA foreign_keys"))
                    assertEquals(5_000L, reader.queryPragmaLong("PRAGMA busy_timeout"))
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
                                "UPDATE position_types SET name = name WHERE id = 'mestre'",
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
    fun `should enforce single board area and org_roles restrictions`() {
        openDatabaseAccess(databasePath()).use { access ->
            val driver = access.writerDriverForTests()

            assertFailsWith<Exception> {
                driver.executeSql(
                    """
                    INSERT INTO areas (id, name, slug, kind, status, created_at, updated_at)
                    VALUES ('a-board-2', 'Segona junta', 'junta-2', 'board', 'active', '$TIMESTAMP', '$TIMESTAMP')
                    """.trimIndent(),
                )
            }

            assertFailsWith<Exception> {
                driver.executeSql("DELETE FROM areas WHERE slug = 'junta'")
            }

            assertFailsWith<Exception> {
                driver.executeSql(
                    """
                    INSERT INTO org_roles (id, area_id, name, created_at, updated_at)
                    VALUES ('r-dup', '00000000-0000-7000-8100-000000000001', 'Presidència', '$TIMESTAMP', '$TIMESTAMP')
                    """.trimIndent(),
                )
            }
        }
    }

    @Test
    fun `should enforce template slot and lineup position uniqueness and coordinate bounds`() {
        openDatabaseAccess(databasePath()).use { access ->
            val driver = access.writerDriverForTests()

            driver.executeSql(
                """
                INSERT INTO figures (id, name, created_at, updated_at)
                VALUES ('fig-1', 'Alta clàssica', '$TIMESTAMP', '$TIMESTAMP')
                """.trimIndent(),
            )
            assertFailsWith<Exception> {
                driver.executeSql(
                    """
                    INSERT INTO figures (id, name, created_at, updated_at)
                    VALUES ('fig-2', 'Alta clàssica', '$TIMESTAMP', '$TIMESTAMP')
                    """.trimIndent(),
                )
            }

            driver.executeSql(
                """
                INSERT INTO figure_templates (id, name, created_at, updated_at)
                VALUES ('tpl-1', 'Pilar de 3', '$TIMESTAMP', '$TIMESTAMP')
                """.trimIndent(),
            )
            assertFailsWith<Exception> {
                driver.executeSql(
                    """
                    INSERT INTO template_slots (id, template_id, position_type_id, x, y, z, created_at, updated_at)
                    VALUES ('s-missing', 'missing', 'segon', 0, 0, 0, '$TIMESTAMP', '$TIMESTAMP')
                    """.trimIndent(),
                )
            }
            driver.executeSql(
                """
                INSERT INTO template_slots (id, template_id, position_type_id, x, y, z, created_at, updated_at)
                VALUES ('s-min', 'tpl-1', 'bases', -20, 20, 0, '$TIMESTAMP', '$TIMESTAMP')
                """.trimIndent(),
            )
            driver.executeSql(
                """
                INSERT INTO template_slots (id, template_id, position_type_id, x, y, z, created_at, updated_at)
                VALUES ('s-max', 'tpl-1', 'xicalla', 20, -20, 8, '$TIMESTAMP', '$TIMESTAMP')
                """.trimIndent(),
            )
            assertFailsWith<Exception> {
                driver.executeSql(
                    """
                    INSERT INTO template_slots (id, template_id, position_type_id, x, y, z, created_at, updated_at)
                    VALUES ('s-dup-xyz', 'tpl-1', 'segon', -20, 20, 0, '$TIMESTAMP', '$TIMESTAMP')
                    """.trimIndent(),
                )
            }
            listOf(
                Triple(-21, 0, 0),
                Triple(21, 0, 0),
                Triple(0, -21, 0),
                Triple(0, 21, 0),
                Triple(0, 0, -1),
                Triple(0, 0, 9),
            ).forEachIndexed { idx, (x, y, z) ->
                assertFailsWith<Exception> {
                    driver.executeSql(
                        """
                        INSERT INTO template_slots (id, template_id, position_type_id, x, y, z, created_at, updated_at)
                        VALUES ('s-oob-$idx', 'tpl-1', 'segon', $x, $y, $z, '$TIMESTAMP', '$TIMESTAMP')
                        """.trimIndent(),
                    )
                }
            }

            driver.executeSql(
                """
                INSERT INTO events (id, name, date, type, category, created_at, updated_at)
                VALUES ('ev-1', 'Assaig', '$TIMESTAMP', 'assaig', 'assaig', '$TIMESTAMP', '$TIMESTAMP')
                """.trimIndent(),
            )
            driver.executeSql(
                """
                INSERT INTO lineups (id, event_id, figure_id, template_id, created_at, updated_at)
                VALUES ('lu-1', 'ev-1', 'fig-1', 'tpl-1', '$TIMESTAMP', '$TIMESTAMP')
                """.trimIndent(),
            )
            driver.executeSql(
                """
                INSERT INTO lineup_positions (id, lineup_id, template_slot_id, position_type_id, x, y, z, created_at, updated_at)
                VALUES ('lp-1', 'lu-1', 's-min', 'bases', -20, 20, 0, '$TIMESTAMP', '$TIMESTAMP')
                """.trimIndent(),
            )
            assertFailsWith<Exception> {
                driver.executeSql(
                    """
                    INSERT INTO lineup_positions (id, lineup_id, position_type_id, x, y, z, created_at, updated_at)
                    VALUES ('lp-dup', 'lu-1', 'segon', -20, 20, 0, '$TIMESTAMP', '$TIMESTAMP')
                    """.trimIndent(),
                )
            }
        }
    }

    @Test
    fun `should migrate legacy figure positions into templates and drop positions`() {
        val path = databasePath()
        File(path).absoluteFile.parentFile?.mkdirs()
        val sqlite = SQLiteConfig().apply { enforceForeignKeys(true) }
        val dataSource = SQLiteDataSource(sqlite).apply { setUrl("jdbc:sqlite:$path") }
        Flyway.configure().dataSource(dataSource).target("3").load().migrate()

        dataSource.connection.use { connection ->
            connection.createStatement().use { statement ->
                statement.execute(
                    """
                    INSERT INTO figures (id, name, description, levels, people_required, difficulty, created_at, updated_at)
                    VALUES ('fig-legacy', 'Pilar de 3', 'estructura', 3, 7, 2, '$TIMESTAMP', '$TIMESTAMP')
                    """.trimIndent(),
                )
                statement.execute(
                    """
                    INSERT INTO figures (id, name, created_at, updated_at)
                    VALUES ('fig-empty', 'Sense posicions', '$TIMESTAMP', '$TIMESTAMP')
                    """.trimIndent(),
                )
                statement.execute(
                    """
                    INSERT INTO positions (id, figure_id, position_type_id, x, y, z, created_at, updated_at)
                    VALUES
                        ('p-base', 'fig-legacy', 'bases', 0, 0, 0, '$TIMESTAMP', '$TIMESTAMP'),
                        ('p-top', 'fig-legacy', 'xicalla', 0, 0, 2, '$TIMESTAMP', '$TIMESTAMP')
                    """.trimIndent(),
                )
            }
        }

        Flyway.configure().dataSource(dataSource).load().migrate()

        openDatabaseAccess(path).use { access ->
            val driver = access.writerDriverForTests()
            assertEquals(
                listOf("1", "2", "3", "4"),
                driver.queryStrings("SELECT version FROM flyway_schema_history WHERE success = 1 ORDER BY installed_rank"),
            )
            val tables = driver.queryStrings("SELECT name FROM sqlite_master WHERE type = 'table'").toSet()
            assertFalse("positions" in tables)
            assertEquals(1L, driver.queryLong("SELECT count(*) FROM figure_templates"))
            assertEquals(2L, driver.queryLong("SELECT count(*) FROM template_slots WHERE template_id = 'fig-legacy-tpl'"))
            assertEquals("fig-legacy-tpl", driver.queryString("SELECT default_template_id FROM figures WHERE id = 'fig-legacy'"))
            assertNull(driver.queryString("SELECT default_template_id FROM figures WHERE id = 'fig-empty'"))
            assertEquals("Pilar de 3", driver.queryString("SELECT name FROM figure_templates WHERE id = 'fig-legacy-tpl'"))
            assertEquals(3L, driver.queryLong("SELECT levels FROM figure_templates WHERE id = 'fig-legacy-tpl'"))
            assertEquals(0L, driver.queryLong("SELECT count(*) FROM lineups"))
        }
    }

    @Test
    fun `should enforce users status height preferred_locale and version constraints`() {
        openDatabaseAccess(databasePath()).use { access ->
            val driver = access.writerDriverForTests()

            driver.executeSql(
                """
                INSERT INTO users (id, name, status, height_cm, created_at, updated_at)
                VALUES ('u-del', 'Persona baixa', 'deleted', 175, '$TIMESTAMP', '$TIMESTAMP')
                """.trimIndent(),
            )
            assertEquals("ca", driver.queryString("SELECT preferred_locale FROM users WHERE id = 'u-del'"))
            assertEquals(1L, driver.queryLong("SELECT version FROM users WHERE id = 'u-del'"))

            driver.executeSql(
                """
                INSERT INTO users (id, name, status, height_cm, preferred_locale, created_at, updated_at)
                VALUES ('u-es', 'Persona ES', 'active', 50, 'es', '$TIMESTAMP', '$TIMESTAMP')
                """.trimIndent(),
            )
            driver.executeSql(
                """
                INSERT INTO users (id, name, status, height_cm, preferred_locale, created_at, updated_at)
                VALUES ('u-en', 'Persona EN', 'active', 250, 'en', '$TIMESTAMP', '$TIMESTAMP')
                """.trimIndent(),
            )

            assertFailsWith<Exception> {
                driver.executeSql(
                    """
                    INSERT INTO users (id, name, status, created_at, updated_at)
                    VALUES ('u-former', 'Legacy', 'former', '$TIMESTAMP', '$TIMESTAMP')
                    """.trimIndent(),
                )
            }
            assertFailsWith<Exception> {
                driver.executeSql(
                    """
                    INSERT INTO users (id, name, status, height_cm, created_at, updated_at)
                    VALUES ('u-short', 'Short', 'active', 49, '$TIMESTAMP', '$TIMESTAMP')
                    """.trimIndent(),
                )
            }
            assertFailsWith<Exception> {
                driver.executeSql(
                    """
                    INSERT INTO users (id, name, status, height_cm, created_at, updated_at)
                    VALUES ('u-tall', 'Tall', 'active', 251, '$TIMESTAMP', '$TIMESTAMP')
                    """.trimIndent(),
                )
            }
            assertFailsWith<Exception> {
                driver.executeSql(
                    """
                    INSERT INTO users (id, name, status, preferred_locale, created_at, updated_at)
                    VALUES ('u-bad-loc', 'Bad locale', 'active', 'fr', '$TIMESTAMP', '$TIMESTAMP')
                    """.trimIndent(),
                )
            }
            assertFailsWith<Exception> {
                driver.executeSql(
                    """
                    INSERT INTO users (id, name, status, version, created_at, updated_at)
                    VALUES ('u-bad-ver', 'Bad version', 'active', 0, '$TIMESTAMP', '$TIMESTAMP')
                    """.trimIndent(),
                )
            }
        }
    }

    @Test
    fun `should support inventory reorder and sales columns and enforce non-negative checks`() {
        openDatabaseAccess(databasePath()).use { access ->
            val driver = access.writerDriverForTests()

            driver.executeSql(
                """
                INSERT INTO inventory_items (
                    id, name, category, for_sale, sale_price_cents,
                    supplier, supplier_contact, supplier_reference, min_order_qty,
                    lead_time, last_ordered_at, units_sold, revenue_cents,
                    created_at, updated_at
                ) VALUES (
                    'inv-1', 'Samarreta colla', 'merch', 1, 1500,
                    'Tèxtil Elx', 'comandes@textil.example', 'REF-001', 25,
                    '2 setmanes', '2026-05-01', 12, 18000,
                    '$TIMESTAMP', '$TIMESTAMP'
                )
                """.trimIndent(),
            )
            assertEquals(12L, driver.queryLong("SELECT units_sold FROM inventory_items WHERE id = 'inv-1'"))
            assertEquals(18_000L, driver.queryLong("SELECT revenue_cents FROM inventory_items WHERE id = 'inv-1'"))
            assertEquals(25L, driver.queryLong("SELECT min_order_qty FROM inventory_items WHERE id = 'inv-1'"))

            assertFailsWith<Exception> {
                driver.executeSql(
                    """
                    INSERT INTO inventory_items (id, name, category, units_sold, created_at, updated_at)
                    VALUES ('inv-neg-sold', 'Bad', 'merch', -1, '$TIMESTAMP', '$TIMESTAMP')
                    """.trimIndent(),
                )
            }
            assertFailsWith<Exception> {
                driver.executeSql(
                    """
                    INSERT INTO inventory_items (id, name, category, revenue_cents, created_at, updated_at)
                    VALUES ('inv-neg-rev', 'Bad', 'merch', -100, '$TIMESTAMP', '$TIMESTAMP')
                    """.trimIndent(),
                )
            }
            assertFailsWith<Exception> {
                driver.executeSql(
                    """
                    INSERT INTO inventory_items (id, name, category, min_order_qty, created_at, updated_at)
                    VALUES ('inv-neg-moq', 'Bad', 'merch', -5, '$TIMESTAMP', '$TIMESTAMP')
                    """.trimIndent(),
                )
            }
        }
    }

    @Test
    fun `should enforce stored_files foreign key delete actions`() {
        openDatabaseAccess(databasePath()).use { access ->
            val driver = access.writerDriverForTests()

            driver.executeSql(
                """
                INSERT INTO stored_files (id, owner_type, owner_id, field, original_name, storage_key, content_type, size, created_at)
                VALUES ('f-avatar', 'user', 'u-1', 'avatar', 'avatar.webp', 'rand-avatar.webp', 'image/webp', 1024, '$TIMESTAMP')
                """.trimIndent(),
            )
            driver.executeSql(
                """
                INSERT INTO users (id, name, avatar_file_id, created_at, updated_at)
                VALUES ('u-1', 'Laia', 'f-avatar', '$TIMESTAMP', '$TIMESTAMP')
                """.trimIndent(),
            )
            driver.executeSql("DELETE FROM stored_files WHERE id = 'f-avatar'")
            assertNull(driver.queryString("SELECT avatar_file_id FROM users WHERE id = 'u-1'"))

            driver.executeSql(
                """
                INSERT INTO stored_files (id, owner_type, owner_id, field, original_name, storage_key, content_type, size, created_at)
                VALUES ('f-doc', 'document', 'doc-1', 'file', 'acta.pdf', 'rand-acta.pdf', 'application/pdf', 2048, '$TIMESTAMP')
                """.trimIndent(),
            )
            driver.executeSql(
                """
                INSERT INTO documents (id, title, kind, file_id, created_at, updated_at)
                VALUES ('doc-1', 'Acta junta', 'minutes', 'f-doc', '$TIMESTAMP', '$TIMESTAMP')
                """.trimIndent(),
            )
            assertFailsWith<Exception> {
                driver.executeSql("DELETE FROM stored_files WHERE id = 'f-doc'")
            }
        }
    }

    private fun SqlDriver.executeSql(sql: String) {
        execute(null, sql, 0)
    }

    private fun SqlDriver.queryLong(sql: String): Long? =
        executeQuery(null, sql, { cursor -> QueryResult.Value(cursor.takeIf { it.next().value }?.getLong(0)) }, 0).value

    private fun SqlDriver.queryString(sql: String): String? =
        executeQuery(null, sql, { cursor -> QueryResult.Value(cursor.takeIf { it.next().value }?.getString(0)) }, 0).value

    private fun SqlDriver.queryStrings(sql: String): List<String> =
        executeQuery(
            null,
            sql,
            { cursor ->
                val result = mutableListOf<String>()
                while (cursor.next().value) {
                    cursor.getString(0)?.let(result::add)
                }
                QueryResult.Value(result)
            },
            0,
        ).value

    private fun SqlDriver.tableColumns(table: String): Set<String> =
        executeQuery(
            null,
            "PRAGMA table_info($table)",
            { cursor ->
                val result = mutableSetOf<String>()
                while (cursor.next().value) {
                    cursor.getString(1)?.let(result::add)
                }
                QueryResult.Value(result)
            },
            0,
        ).value
}
