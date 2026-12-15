package com.bitdesal.tabala.files

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.database.openDatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.testEnvConfig
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.runBlocking
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FileStorageServiceTest {

    private val fixedClock = Clock.fixed(Instant.parse("2026-08-15T18:00:00Z"), ZoneOffset.UTC)

    @Test
    fun `replacing an avatar removes previous main and thumb blobs from FILES_DIR and bumps user version`() = runBlocking {
        val tempDir = Files.createTempDirectory("file-storage-replace-")
        val dbPath = tempDir.resolve("tabala.db").toString()
        val filesDir = tempDir.resolve("files")
        val config = testEnvConfig(dbPath = dbPath, filesDir = filesDir.toString())
        val dbAccess = openDatabaseAccess(dbPath)
        try {
            val userId = "user-avatar-1"
            seedUser(dbAccess, userId)
            val service = FileStorageService(config, dbAccess, ImagePipeline(), fixedClock)

            val firstRef = service.storeUserAvatar(
                userId = userId,
                channel = ByteReadChannel(encodeSolidPng(600, 300)),
                originalFilename = "../../evil/portrait.png",
            )
            assertTrue(firstRef.url.startsWith("http://localhost:8080/api/v1/files/${firstRef.id}/"))
            assertNotNull(firstRef.thumbUrl)
            assertTrue(firstRef.thumbUrl!!.startsWith("http://localhost:8080/api/v1/files/${firstRef.id}/thumb/"))
            assertEquals("image/png", firstRef.contentType)

            val firstRow = assertNotNull(service.findStoredFile(firstRef.id))
            assertEquals("portrait.png", firstRow.original_name)
            assertFalse(firstRow.storage_key.contains("portrait"))
            val firstMain = assertNotNull(service.resolveBlobPath(firstRow.storage_key))
            val firstThumb = assertNotNull(service.resolveBlobPath(firstRow.thumb_storage_key!!))
            assertTrue(Files.exists(firstMain))
            assertTrue(Files.exists(firstThumb))

            // Replace avatar
            val secondRef = service.storeUserAvatar(
                userId = userId,
                channel = ByteReadChannel(encodeSolidPng(500, 500)),
                originalFilename = "new_pic.png",
            )
            assertNotEquals(firstRef.id, secondRef.id)

            // Old DB row and disk blobs must be gone
            assertNull(service.findStoredFile(firstRef.id))
            assertFalse(Files.exists(firstMain), "Previous main blob should be deleted from FILES_DIR")
            assertFalse(Files.exists(firstThumb), "Previous thumb blob should be deleted from FILES_DIR")

            // New blobs exist and user version bumped twice (1 -> 2 -> 3)
            val secondRow = assertNotNull(service.findStoredFile(secondRef.id))
            assertTrue(Files.exists(assertNotNull(service.resolveBlobPath(secondRow.storage_key))))
            assertTrue(Files.exists(assertNotNull(service.resolveBlobPath(secondRow.thumb_storage_key!!))))
            val userRow = dbAccess.read { TabalaDatabase(it).authQueries.findUserById(userId).executeAsOne() }
            assertEquals(secondRef.id, userRow.avatar_file_id)
            assertEquals(3L, userRow.version)

            // Delete avatar removes remaining blobs
            service.deleteUserAvatar(userId)
            assertNull(service.findStoredFile(secondRef.id))
            assertNull(service.resolveBlobPath(secondRow.storage_key))
            assertNull(service.resolveBlobPath(secondRow.thumb_storage_key!!))
            assertEquals(0, listFilesExcludingTmp(filesDir).size)
            assertEquals(0, listTmpFiles(filesDir).size)
        } finally {
            dbAccess.close()
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `oversized upload aborts early with 413 file_too_large and leaves zero temp files`() = runBlocking {
        val tempDir = Files.createTempDirectory("file-storage-oversize-")
        val dbPath = tempDir.resolve("tabala.db").toString()
        val filesDir = tempDir.resolve("files")
        val config = testEnvConfig(dbPath = dbPath, filesDir = filesDir.toString())
        val dbAccess = openDatabaseAccess(dbPath)
        try {
            val service = FileStorageService(config, dbAccess, ImagePipeline(), fixedClock)
            val oversized = ByteArray(1024) { 0x42 }

            val ex = assertFailsWith<AppException> {
                service.storeImage(
                    ownerType = FileOwnerTypes.EVENT,
                    ownerId = "ev-1",
                    field = FileFields.IMAGE,
                    maxBytes = 512L,
                    channel = ByteReadChannel(oversized),
                    originalFilename = "big.jpg",
                )
            }
            assertEquals(HttpStatusCode.PayloadTooLarge, ex.httpStatus)
            assertEquals(ErrorCodes.FILE_TOO_LARGE, ex.errorCode)
            assertEquals(0, listTmpFiles(filesDir).size, "Zero temp files should remain after oversized upload")
            assertEquals(0, listFilesExcludingTmp(filesDir).size, "Zero committed blobs should exist")
        } finally {
            dbAccess.close()
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `rolls back committed disk blobs when database transaction fails`() = runBlocking {
        val tempDir = Files.createTempDirectory("file-storage-rollback-")
        val dbPath = tempDir.resolve("tabala.db").toString()
        val filesDir = tempDir.resolve("files")
        val config = testEnvConfig(dbPath = dbPath, filesDir = filesDir.toString())
        val dbAccess = openDatabaseAccess(dbPath)
        try {
            val service = FileStorageService(config, dbAccess, ImagePipeline(), fixedClock)
            // Missing user causes 404 inside attachInTransaction -> DB rollback must clean disk blobs
            val ex = assertFailsWith<AppException> {
                service.storeUserAvatar(
                    userId = "does-not-exist",
                    channel = ByteReadChannel(encodeSolidPng(200, 200)),
                    originalFilename = "avatar.png",
                )
            }
            assertEquals(HttpStatusCode.NotFound, ex.httpStatus)
            assertEquals(0, listFilesExcludingTmp(filesDir).size, "Disk blobs must be cleaned on DB rollback")
            assertEquals(0, listTmpFiles(filesDir).size, "Temp files must be cleaned on DB rollback")
        } finally {
            dbAccess.close()
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `stores PDF document without thumbnail and returns null thumbUrl`() = runBlocking {
        val tempDir = Files.createTempDirectory("file-storage-doc-")
        val dbPath = tempDir.resolve("tabala.db").toString()
        val filesDir = tempDir.resolve("files")
        val config = testEnvConfig(dbPath = dbPath, filesDir = filesDir.toString())
        val dbAccess = openDatabaseAccess(dbPath)
        try {
            val service = FileStorageService(config, dbAccess, ImagePipeline(), fixedClock)
            val pdfBytes = "%PDF-1.7\n1 0 obj\n<<>>\nendobj\n%%EOF\n".toByteArray(Charsets.US_ASCII)

            val ref = service.storeDocument(
                ownerId = "doc-1",
                channel = ByteReadChannel(pdfBytes),
                originalFilename = "Acta Junta \"2026\";.pdf",
            )
            assertEquals("application/pdf", ref.contentType)
            assertEquals(pdfBytes.size.toLong(), ref.size)
            assertNull(ref.thumbUrl)
            val row = assertNotNull(service.findStoredFile(ref.id))
            assertNull(row.thumb_storage_key)
            assertEquals(1L, row.protected_)
            assertFalse('"' in row.original_name)
            assertFalse(';' in row.original_name)
            assertNotNull(service.resolveBlobPath(row.storage_key))

            assertTrue(service.deleteStoredFile(ref.id))
            assertNull(service.resolveBlobPath(row.storage_key))
        } finally {
            dbAccess.close()
            tempDir.toFile().deleteRecursively()
        }
    }

    private suspend fun seedUser(dbAccess: com.bitdesal.tabala.database.DatabaseAccess, userId: String) {
        val now = fixedClock.instant().toString()
        dbAccess.writeTransaction { driver ->
            val db = TabalaDatabase(driver)
            db.authQueries.insertMinimalUser(
                id = userId,
                name = "Laia",
                email = "laia@example.org",
                groupId = null,
                createdAt = now,
                updatedAt = now,
            )
        }
    }

    private fun encodeSolidPng(width: Int, height: Int): ByteArray {
        val img = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        try {
            g.color = Color(0x14, 0x00, 0x5E)
            g.fillRect(0, 0, width, height)
        } finally {
            g.dispose()
        }
        val out = ByteArrayOutputStream()
        ImageIO.write(img, "png", out)
        img.flush()
        return out.toByteArray()
    }

    private fun listTmpFiles(filesDir: Path): List<Path> {
        val tmp = filesDir.resolve(".tmp")
        if (!Files.exists(tmp)) return emptyList()
        return Files.list(tmp).use { it.toList() }
    }

    private fun listFilesExcludingTmp(filesDir: Path): List<Path> {
        if (!Files.exists(filesDir)) return emptyList()
        return Files.list(filesDir).use { stream ->
            stream.filter { it.fileName.toString() != ".tmp" }.toList()
        }
    }
}
