package com.bitdesal.tabala.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.flywaydb.core.Flyway
import org.sqlite.SQLiteConfig
import org.sqlite.SQLiteDataSource
import java.io.Closeable
import java.io.File

private const val BUSY_TIMEOUT_MS = 5_000
private const val READER_POOL_SIZE = 8

/**
 * Opens the SQLite database at [path], runs Flyway migrations generated from
 * `server/src/main/sqldelight/migrations/` (`V1__initial_schema.sqm` + `V2__seed.sqm`),
 * and returns a [DatabaseAccess] backed by a dedicated writer and a WAL reader pool
 * with `foreign_keys = ON` and `busy_timeout = 5000`.
 *
 * Pre-production note: schema v0.2 replaces the pre-production v0.1 baseline in place.
 * Developers with an old local v0.1 SQLite file should delete `DB_PATH` (and any
 * `-wal`/`-shm` sidecar files) before starting the server.
 */
fun openDatabaseAccess(path: String): DatabaseAccess {
    File(path).absoluteFile.parentFile?.mkdirs()
    val url = "jdbc:sqlite:$path"
    val sqliteConfig = newSqliteConfig()
    val properties = sqliteConfig.toProperties()

    Flyway.configure()
        .dataSource(SQLiteDataSource(sqliteConfig).apply { setUrl(url) })
        .load()
        .migrate()

    val writerDriver = JdbcSqliteDriver(url, properties)
    return DatabaseAccess(
        path = path,
        url = url,
        properties = properties,
        writerDriver = writerDriver,
    )
}

@Deprecated("Use openDatabaseAccess for NFR-03 single-writer / reader pool")
fun openDatabase(path: String): SqlDriver = openDatabaseAccess(path).writerDriverForTests()

class DatabaseAccess internal constructor(
    private val path: String,
    private val url: String,
    private val properties: java.util.Properties,
    private val writerDriver: JdbcSqliteDriver,
) : Closeable {
    private val writeMutex = Mutex()
    private val readerPermits = Semaphore(READER_POOL_SIZE)
    private val allReaders: List<SqlDriver> =
        List(READER_POOL_SIZE) { JdbcSqliteDriver(url, properties) }
    private val availableReaders = ArrayDeque(allReaders)
    private val readerPoolLock = Any()
    @Volatile
    private var closed = false

    internal fun writerDriverForTests(): SqlDriver = writerDriver

    suspend fun <T> read(block: suspend (SqlDriver) -> T): T = withContext(Dispatchers.IO) {
        checkOpen()
        readerPermits.withPermit {
            val reader = borrowReader()
            try {
                block(reader)
            } finally {
                returnReader(reader)
            }
        }
    }

    suspend fun <T> writeTransaction(block: suspend (SqlDriver) -> T): T = withContext(Dispatchers.IO) {
        checkOpen()
        writeMutex.withLock {
            block(writerDriver)
        }
    }

    suspend fun ping(): Boolean {
        if (closed) return false
        return try {
            read { it.queryScalarLong("SELECT 1") == 1L }
        } catch (_: Exception) {
            false
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        synchronized(readerPoolLock) {
            availableReaders.clear()
            allReaders.forEach { reader ->
                runCatching { reader.close() }
            }
        }
        writerDriver.close()
    }

    private fun checkOpen() {
        check(!closed) { "DatabaseAccess is closed" }
    }

    private fun borrowReader(): SqlDriver =
        synchronized(readerPoolLock) {
            check(availableReaders.isNotEmpty()) { "No reader connections available" }
            availableReaders.removeFirst()
        }

    private fun returnReader(reader: SqlDriver) {
        synchronized(readerPoolLock) {
            if (closed) {
                runCatching { reader.close() }
            } else {
                availableReaders.addLast(reader)
            }
        }
    }
}

internal fun SqlDriver.queryScalarLong(sql: String): Long? =
    executeQuery(null, sql, { cursor -> QueryResult.Value(cursor.takeIf { it.next().value }?.getLong(0)) }, 0).value

private fun newSqliteConfig(): SQLiteConfig =
    SQLiteConfig().apply {
        enforceForeignKeys(true)
        setJournalMode(SQLiteConfig.JournalMode.WAL)
        setBusyTimeout(BUSY_TIMEOUT_MS)
    }

fun SqlDriver.queryPragmaLong(sql: String): Long? =
    executeQuery(null, sql, { cursor -> QueryResult.Value(cursor.takeIf { it.next().value }?.getLong(0)) }, 0).value

fun SqlDriver.queryPragmaString(sql: String): String? =
    executeQuery(null, sql, { cursor -> QueryResult.Value(cursor.takeIf { it.next().value }?.getString(0)) }, 0).value