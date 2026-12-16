package com.bitdesal.tabala.routes

import com.bitdesal.tabala.api.ApiErrorResponse
import com.bitdesal.tabala.api.AuthClientType
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.auth.JwtService
import com.bitdesal.tabala.auth.SessionService
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.database.openDatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.files.FileFields
import com.bitdesal.tabala.files.FileOwnerTypes
import com.bitdesal.tabala.files.FileStorageService
import com.bitdesal.tabala.files.ImagePipeline
import com.bitdesal.tabala.files.MAX_IMAGE_BYTES
import com.bitdesal.tabala.model.FileRef
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.module
import com.bitdesal.tabala.testEnvConfig
import io.ktor.client.request.delete
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import io.ktor.utils.io.ByteReadChannel
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FileRoutesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val fixedClock = Clock.fixed(Instant.parse("2026-08-15T18:00:00Z"), ZoneOffset.UTC)
    private val ts = "2026-08-15T18:00:00.000Z"

    @Test
    fun `me avatar upload, validation, resize, replacement cleanup, and deletion work end to end`() = testApplication {
        val dbPath = tempFolder.root.resolve("avatar.db").path
        val filesDir = tempFolder.root.resolve("files").toPath()
        val config = testEnvConfig(dbPath = dbPath, filesDir = filesDir.toString())
        val dbAccess = openDatabaseAccess(dbPath)
        val jwtService = JwtService(config, fixedClock)
        val sessionService = SessionService(dbAccess, fixedClock)

        seedUserAccount(dbAccess, "u-adult", "adult@example.org", AccountRole.MEMBER, birthDate = "1995-03-10", consentData = 1, consentPublic = 1)
        seedUserAccount(dbAccess, "u-noconsent", "noconsent@example.org", AccountRole.MEMBER, birthDate = "1995-03-10", consentData = 0, consentPublic = 0)
        val adultToken = issueToken(sessionService, jwtService, "u-adult", AccountRole.MEMBER)
        val noConsentToken = issueToken(sessionService, jwtService, "u-noconsent", AccountRole.MEMBER)

        application {
            module(config = config, databaseAccess = dbAccess, clock = fixedClock)
        }

        // Anonymous PUT /me/avatar -> 401
        val anonResp = client.put("/api/v1/me/avatar") {
            setBody(avatarMultipart(encodePng(200, 200), "pic.png", "image/png"))
        }
        assertEquals(HttpStatusCode.Unauthorized, anonResp.status)

        // Missing dataProcessing consent -> 403 consent_required
        val noConsentResp = client.put("/api/v1/me/avatar") {
            header(HttpHeaders.Authorization, "Bearer $noConsentToken")
            setBody(avatarMultipart(encodePng(200, 200), "pic.png", "image/png"))
        }
        assertEquals(HttpStatusCode.Forbidden, noConsentResp.status)
        assertEquals(ErrorCodes.CONSENT_REQUIRED, TabalaJson.decodeFromString<ApiErrorResponse>(noConsentResp.bodyAsText()).code)

        // Disguised text file renamed to .jpg -> 415 unsupported_media_type
        val fakeJpgResp = client.put("/api/v1/me/avatar") {
            header(HttpHeaders.Authorization, "Bearer $adultToken")
            setBody(avatarMultipart("hello not a jpeg".toByteArray(), "evil.jpg", "image/jpeg"))
        }
        assertEquals(HttpStatusCode.UnsupportedMediaType, fakeJpgResp.status)
        assertEquals(ErrorCodes.UNSUPPORTED_MEDIA_TYPE, TabalaJson.decodeFromString<ApiErrorResponse>(fakeJpgResp.bodyAsText()).code)

        // Upload > 5 MB -> 413 file_too_large and zero temp files left
        val tooBig = ByteArray(5 * 1024 * 1024 + 1024) { 0x11 }
        val bigResp = client.put("/api/v1/me/avatar") {
            header(HttpHeaders.Authorization, "Bearer $adultToken")
            setBody(avatarMultipart(tooBig, "huge.png", "image/png"))
        }
        assertEquals(HttpStatusCode.PayloadTooLarge, bigResp.status)
        assertEquals(ErrorCodes.FILE_TOO_LARGE, TabalaJson.decodeFromString<ApiErrorResponse>(bigResp.bodyAsText()).code)
        assertEquals(0, countTmpFiles(filesDir))

        // Valid 3000x1500 PNG upload -> resized 2000x1000 main + 400x200 thumb
        val uploadResp = client.put("/api/v1/me/avatar") {
            header(HttpHeaders.Authorization, "Bearer $adultToken")
            setBody(avatarMultipart(encodePng(3_000, 1_500), "portrait.png", "image/png"))
        }
        assertEquals(HttpStatusCode.OK, uploadResp.status)
        val firstRef = TabalaJson.decodeFromString<FileRef>(uploadResp.bodyAsText())
        assertTrue(firstRef.url.startsWith("http://localhost:8080/api/v1/files/${firstRef.id}/"))
        assertNotNull(firstRef.thumbUrl)

        // Fetch public main + thumb anonymously
        val mainDownload = client.get(firstRef.url.removePrefix("http://localhost:8080"))
        assertEquals(HttpStatusCode.OK, mainDownload.status)
        assertEquals("nosniff", mainDownload.headers["X-Content-Type-Options"])
        assertEquals("public, max-age=31536000, immutable", mainDownload.headers[HttpHeaders.CacheControl])
        val mainImage = ImageIO.read(ByteArrayInputStream(mainDownload.bodyAsBytes()))
        assertEquals(2_000, mainImage.width)
        assertEquals(1_000, mainImage.height)

        val thumbDownload = client.get(firstRef.thumbUrl!!.removePrefix("http://localhost:8080"))
        assertEquals(HttpStatusCode.OK, thumbDownload.status)
        assertEquals("nosniff", thumbDownload.headers["X-Content-Type-Options"])
        val thumbImage = ImageIO.read(ByteArrayInputStream(thumbDownload.bodyAsBytes()))
        assertEquals(400, thumbImage.width)
        assertEquals(200, thumbImage.height)

        assertEquals(2, countCommittedFiles(filesDir)) // main + thumb

        // Replace avatar -> old blobs removed, count stays 2
        val replaceResp = client.put("/api/v1/me/avatar") {
            header(HttpHeaders.Authorization, "Bearer $adultToken")
            setBody(avatarMultipart(encodePng(500, 500), "portrait2.png", "image/png"))
        }
        assertEquals(HttpStatusCode.OK, replaceResp.status)
        val secondRef = TabalaJson.decodeFromString<FileRef>(replaceResp.bodyAsText())
        assertEquals(2, countCommittedFiles(filesDir))
        assertEquals(HttpStatusCode.NotFound, client.get(firstRef.url.removePrefix("http://localhost:8080")).status)

        // Delete avatar -> 204, blobs deleted, GET -> 404
        val deleteResp = client.delete("/api/v1/me/avatar") {
            header(HttpHeaders.Authorization, "Bearer $adultToken")
        }
        assertEquals(HttpStatusCode.NoContent, deleteResp.status)
        assertEquals(0, countCommittedFiles(filesDir))
        assertEquals(HttpStatusCode.NotFound, client.get(secondRef.url.removePrefix("http://localhost:8080")).status)
    }

    @Test
    fun `owner visibility matrix enforces dynamic transitions, minor avatar protection, and document attachment`() = testApplication {
        val dbPath = tempFolder.root.resolve("visibility.db").path
        val filesDir = tempFolder.root.resolve("files").toPath()
        val config = testEnvConfig(dbPath = dbPath, filesDir = filesDir.toString())
        val dbAccess = openDatabaseAccess(dbPath)
        val jwtService = JwtService(config, fixedClock)
        val sessionService = SessionService(dbAccess, fixedClock)
        val storage = FileStorageService(config, dbAccess, ImagePipeline(), fixedClock)

        seedUserAccount(dbAccess, "u-member", "member@example.org", AccountRole.MEMBER, birthDate = "1990-01-01", consentData = 1, consentPublic = 0)
        seedUserAccount(dbAccess, "u-other", "other@example.org", AccountRole.MEMBER, birthDate = "1992-01-01", consentData = 1, consentPublic = 1)
        seedUserAccount(dbAccess, "u-minor", "minor@example.org", AccountRole.MEMBER, birthDate = "2012-05-10", consentData = 1, consentPublic = 1)
        seedUserAccount(dbAccess, "u-tech", "tech@example.org", AccountRole.TECHNICAL, birthDate = "1988-01-01", consentData = 1, consentPublic = 0)
        seedUserAccount(dbAccess, "u-board", "board@example.org", AccountRole.BOARD, birthDate = "1985-01-01", consentData = 1, consentPublic = 0)
        seedUserAccount(dbAccess, "u-admin", "admin@example.org", AccountRole.ADMIN, birthDate = "1980-01-01", consentData = 1, consentPublic = 0)

        val memberToken = issueToken(sessionService, jwtService, "u-member", AccountRole.MEMBER)
        val otherToken = issueToken(sessionService, jwtService, "u-other", AccountRole.MEMBER)
        val minorToken = issueToken(sessionService, jwtService, "u-minor", AccountRole.MEMBER)
        val techToken = issueToken(sessionService, jwtService, "u-tech", AccountRole.TECHNICAL)
        val boardToken = issueToken(sessionService, jwtService, "u-board", AccountRole.BOARD)
        val adminToken = issueToken(sessionService, jwtService, "u-admin", AccountRole.ADMIN)

        // 1. Minor avatar (active + consentPublic=1, still MUST NEVER be public!)
        val minorAvatar = storage.storeUserAvatar("u-minor", ByteReadChannel(encodePng(120, 120)), "minor.png")

        // 2. Private adult avatar (consentPublic=0)
        val privateAvatar = storage.storeUserAvatar("u-member", ByteReadChannel(encodePng(120, 120)), "member.png")

        // 3. Published event image + gallery
        dbAccess.writeTransaction { driver ->
            driver.execute(
                null,
                """
                INSERT INTO events (id, name, date, type, category, status, published, version, created_at, updated_at)
                VALUES ('ev-1', 'Diada', '2026-09-01T18:00:00.000Z', 'actuacio', 'diada', 'confirmed', 1, 1, '$ts', '$ts')
                """.trimIndent(),
                0,
            )
        }
        val eventImg = storage.storeImage(
            ownerType = FileOwnerTypes.EVENT,
            ownerId = "ev-1",
            field = FileFields.IMAGE,
            maxBytes = MAX_IMAGE_BYTES,
            channel = ByteReadChannel(encodePng(300, 200)),
            originalFilename = "cartell.png",
            attachInTransaction = { _, file ->
                dbAccess.writerDriverForTests().execute(
                    null,
                    "UPDATE events SET image_file_id = '${file.id}' WHERE id = 'ev-1'",
                    0,
                )
                null
            },
        )
        val eventGalleryImg = storage.storeImage(
            ownerType = FileOwnerTypes.EVENT,
            ownerId = "ev-1",
            field = FileFields.GALLERY,
            maxBytes = MAX_IMAGE_BYTES,
            channel = ByteReadChannel(encodePng(250, 250)),
            originalFilename = "foto1.png",
            attachInTransaction = { _, file ->
                dbAccess.writerDriverForTests().execute(
                    null,
                    "INSERT INTO event_gallery (event_id, sort_order, file_id) VALUES ('ev-1', 0, '${file.id}')",
                    0,
                )
                null
            },
        )

        // 4. Figure image (consolidated -> retired)
        dbAccess.writeTransaction { driver ->
            driver.execute(
                null,
                """
                INSERT INTO figures (id, name, status, version, created_at, updated_at)
                VALUES ('fig-1', 'Torreta', 'consolidated', 1, '$ts', '$ts')
                """.trimIndent(),
                0,
            )
        }
        val figImg = storage.storeImage(
            ownerType = FileOwnerTypes.FIGURE,
            ownerId = "fig-1",
            field = FileFields.IMAGE,
            maxBytes = MAX_IMAGE_BYTES,
            channel = ByteReadChannel(encodePng(200, 200)),
            originalFilename = "torreta.png",
            attachInTransaction = { _, file ->
                dbAccess.writerDriverForTests().execute(
                    null,
                    "UPDATE figures SET image_file_id = '${file.id}' WHERE id = 'fig-1'",
                    0,
                )
                null
            },
        )

        // 5. Group logo + achievement logo (public)
        val groupId = dbAccess.read { TabalaDatabase(it).authQueries.findOwnGroupId().executeAsOne() }
        val groupLogo = storage.storeImage(
            ownerType = FileOwnerTypes.GROUP,
            ownerId = groupId,
            field = FileFields.LOGO,
            maxBytes = MAX_IMAGE_BYTES,
            channel = ByteReadChannel(encodePng(100, 100)),
            originalFilename = "escut.png",
            attachInTransaction = { _, file ->
                dbAccess.writerDriverForTests().execute(
                    null,
                    "UPDATE groups SET logo_file_id = '${file.id}' WHERE id = '$groupId'",
                    0,
                )
                null
            },
        )
        dbAccess.writeTransaction { driver ->
            driver.execute(
                null,
                """
                INSERT INTO achievements (id, title, year, group_id, version, created_at, updated_at)
                VALUES ('ach-1', 'Primera Torreta', 2025, '$groupId', 1, '$ts', '$ts')
                """.trimIndent(),
                0,
            )
        }
        val achLogo = storage.storeImage(
            ownerType = FileOwnerTypes.ACHIEVEMENT,
            ownerId = "ach-1",
            field = FileFields.LOGO,
            maxBytes = MAX_IMAGE_BYTES,
            channel = ByteReadChannel(encodePng(100, 100)),
            originalFilename = "fita.png",
            attachInTransaction = { _, file ->
                dbAccess.writerDriverForTests().execute(
                    null,
                    "UPDATE achievements SET logo_file_id = '${file.id}' WHERE id = 'ach-1'",
                    0,
                )
                null
            },
        )

        // 6. Inventory item image (board/admin only)
        dbAccess.writeTransaction { driver ->
            driver.execute(
                null,
                """
                INSERT INTO inventory_items (id, name, category, version, created_at, updated_at)
                VALUES ('inv-1', 'Faixa roja', 'clothing', 1, '$ts', '$ts')
                """.trimIndent(),
                0,
            )
        }
        val invImg = storage.storeImage(
            ownerType = FileOwnerTypes.INVENTORY_ITEM,
            ownerId = "inv-1",
            field = FileFields.IMAGE,
            maxBytes = MAX_IMAGE_BYTES,
            channel = ByteReadChannel(encodePng(100, 100)),
            originalFilename = "faixa.png",
            attachInTransaction = { _, file ->
                dbAccess.writerDriverForTests().execute(
                    null,
                    "UPDATE inventory_items SET image_file_id = '${file.id}' WHERE id = 'inv-1'",
                    0,
                )
                null
            },
        )

        // 7. Protected PDF document (board/admin only + Content-Disposition: attachment)
        val pdfBytes = "%PDF-1.7\n1 0 obj\n<<>>\nendobj\n%%EOF\n".toByteArray(Charsets.US_ASCII)
        val docRef = storage.storeDocument(
            ownerId = "doc-1",
            channel = ByteReadChannel(pdfBytes),
            originalFilename = "Acta Junta 2026.pdf",
            attachInTransaction = { _, file ->
                dbAccess.writerDriverForTests().execute(
                    null,
                    """
                    INSERT INTO documents (id, title, kind, file_id, version, created_at, updated_at)
                    VALUES ('doc-1', 'Acta Junta 2026', 'minutes', '${file.id}', 1, '$ts', '$ts')
                    """.trimIndent(),
                    0,
                )
                null
            },
        )
        assertNull(docRef.thumbUrl)

        application {
            module(config = config, databaseAccess = dbAccess, clock = fixedClock)
        }

        // --- Minor avatar: NEVER accessible anonymously ---
        val minorPath = minorAvatar.url.removePrefix("http://localhost:8080")
        val minorThumbPath = minorAvatar.thumbUrl!!.removePrefix("http://localhost:8080")
        assertEquals(HttpStatusCode.NotFound, client.get(minorPath).status)
        assertEquals(HttpStatusCode.NotFound, client.get(minorThumbPath).status)
        // Other plain member cannot see minor's avatar (no org role)
        assertEquals(HttpStatusCode.NotFound, client.get(minorPath) { header(HttpHeaders.Authorization, "Bearer $otherToken") }.status)
        // Self, technical, board, admin CAN see minor's avatar (private, no-store)
        for (token in listOf(minorToken, techToken, boardToken, adminToken)) {
            val r = client.get(minorPath) { header(HttpHeaders.Authorization, "Bearer $token") }
            assertEquals(HttpStatusCode.OK, r.status)
            assertEquals("private, no-store", r.headers[HttpHeaders.CacheControl])
        }

        // --- Private adult avatar: denied to other member until user holds an org_role ---
        val privAvatarPath = privateAvatar.url.removePrefix("http://localhost:8080")
        assertEquals(HttpStatusCode.NotFound, client.get(privAvatarPath).status)
        assertEquals(HttpStatusCode.NotFound, client.get(privAvatarPath) { header(HttpHeaders.Authorization, "Bearer $otherToken") }.status)
        assertEquals(HttpStatusCode.OK, client.get(privAvatarPath) { header(HttpHeaders.Authorization, "Bearer $memberToken") }.status)

        // Assign an org_role to u-member -> now authenticated member (u-other) CAN see avatar for /org-chart
        dbAccess.writeTransaction { driver ->
            driver.execute(
                null,
                "INSERT INTO org_role_holders (org_role_id, user_id) SELECT id, 'u-member' FROM org_roles LIMIT 1",
                0,
            )
        }
        assertEquals(HttpStatusCode.OK, client.get(privAvatarPath) { header(HttpHeaders.Authorization, "Bearer $otherToken") }.status)
        // Still denied anonymously!
        assertEquals(HttpStatusCode.NotFound, client.get(privAvatarPath).status)

        // --- Event image & gallery: public when published=1, immediately 404 anonymously when unpublished ---
        val eventPath = eventImg.url.removePrefix("http://localhost:8080")
        val galleryPath = eventGalleryImg.url.removePrefix("http://localhost:8080")
        val pubEventResp = client.get(eventPath)
        assertEquals(HttpStatusCode.OK, pubEventResp.status)
        assertEquals("public, max-age=31536000, immutable", pubEventResp.headers[HttpHeaders.CacheControl])
        assertEquals(HttpStatusCode.OK, client.get(galleryPath).status)

        dbAccess.writeTransaction { driver ->
            driver.execute(null, "UPDATE events SET published = 0 WHERE id = 'ev-1'", 0)
        }
        assertEquals(HttpStatusCode.NotFound, client.get(eventPath).status)
        assertEquals(HttpStatusCode.NotFound, client.get(galleryPath).status)
        val privEventResp = client.get(eventPath) { header(HttpHeaders.Authorization, "Bearer $memberToken") }
        assertEquals(HttpStatusCode.OK, privEventResp.status)
        assertEquals("private, no-store", privEventResp.headers[HttpHeaders.CacheControl])
        assertEquals(HttpStatusCode.OK, client.get(galleryPath) { header(HttpHeaders.Authorization, "Bearer $memberToken") }.status)

        // --- Figure image: public when consolidated, private when retired ---
        val figPath = figImg.url.removePrefix("http://localhost:8080")
        assertEquals(HttpStatusCode.OK, client.get(figPath).status)
        dbAccess.writeTransaction { driver ->
            driver.execute(null, "UPDATE figures SET status = 'retired' WHERE id = 'fig-1'", 0)
        }
        assertEquals(HttpStatusCode.NotFound, client.get(figPath).status)
        assertEquals(HttpStatusCode.OK, client.get(figPath) { header(HttpHeaders.Authorization, "Bearer $memberToken") }.status)

        // --- Group & achievement logos: always public ---
        assertEquals(HttpStatusCode.OK, client.get(groupLogo.url.removePrefix("http://localhost:8080")).status)
        assertEquals(HttpStatusCode.OK, client.get(achLogo.url.removePrefix("http://localhost:8080")).status)

        // --- Inventory item image: board/admin only ---
        val invPath = invImg.url.removePrefix("http://localhost:8080")
        assertEquals(HttpStatusCode.NotFound, client.get(invPath).status)
        assertEquals(HttpStatusCode.NotFound, client.get(invPath) { header(HttpHeaders.Authorization, "Bearer $memberToken") }.status)
        assertEquals(HttpStatusCode.NotFound, client.get(invPath) { header(HttpHeaders.Authorization, "Bearer $techToken") }.status)
        assertEquals(HttpStatusCode.OK, client.get(invPath) { header(HttpHeaders.Authorization, "Bearer $boardToken") }.status)
        assertEquals(HttpStatusCode.OK, client.get(invPath) { header(HttpHeaders.Authorization, "Bearer $adminToken") }.status)

        // --- Document file: board/admin only + Content-Disposition: attachment + nosniff + no thumb ---
        val docPath = docRef.url.removePrefix("http://localhost:8080")
        val docThumbPath = "/api/v1/files/${docRef.id}/thumb/Acta.pdf"
        assertEquals(HttpStatusCode.NotFound, client.get(docPath).status)
        assertEquals(HttpStatusCode.NotFound, client.get(docPath) { header(HttpHeaders.Authorization, "Bearer invalid-token") }.status)
        assertEquals(HttpStatusCode.NotFound, client.get(docPath) { header(HttpHeaders.Authorization, "Bearer $memberToken") }.status)
        assertEquals(HttpStatusCode.NotFound, client.get(docPath) { header(HttpHeaders.Authorization, "Bearer $techToken") }.status)

        for (token in listOf(boardToken, adminToken)) {
            val docResp = client.get(docPath) { header(HttpHeaders.Authorization, "Bearer $token") }
            assertEquals(HttpStatusCode.OK, docResp.status)
            assertEquals("nosniff", docResp.headers["X-Content-Type-Options"])
            assertEquals("private, no-store", docResp.headers[HttpHeaders.CacheControl])
            val disposition = assertNotNull(docResp.headers[HttpHeaders.ContentDisposition])
            assertTrue(disposition.startsWith("attachment;"), "Expected attachment disposition, got: $disposition")
            assertTrue(disposition.contains("Acta Junta 2026.pdf"))
            assertEquals(pdfBytes.toList(), docResp.bodyAsBytes().toList())
        }
        // Thumbnail on non-image document -> 404 even for admin
        assertEquals(
            HttpStatusCode.NotFound,
            client.get(docThumbPath) { header(HttpHeaders.Authorization, "Bearer $adminToken") }.status,
        )
    }

    private suspend fun seedUserAccount(
        dbAccess: DatabaseAccess,
        userId: String,
        email: String,
        role: AccountRole,
        birthDate: String,
        consentData: Int,
        consentPublic: Int,
    ) {
        val roleDb = when (role) {
            AccountRole.MEMBER -> "member"
            AccountRole.TECHNICAL -> "technical"
            AccountRole.BOARD -> "board"
            AccountRole.ADMIN -> "admin"
        }
        dbAccess.writeTransaction { driver ->
            driver.execute(
                null,
                """
                INSERT INTO users (
                    id, name, birth_date, email, status,
                    consent_data_processing, consent_public_profile,
                    version, created_at, updated_at
                ) VALUES (
                    '$userId', 'User $userId', '$birthDate', '$email', 'active',
                    $consentData, $consentPublic,
                    1, '$ts', '$ts'
                )
                """.trimIndent(),
                0,
            )
            driver.execute(
                null,
                """
                INSERT INTO user_accounts (user_id, role, login_email, status, invited_at, last_login_at)
                VALUES ('$userId', '$roleDb', '$email', 'active', '$ts', '$ts')
                """.trimIndent(),
                0,
            )
        }
    }

    private suspend fun issueToken(
        sessionService: SessionService,
        jwtService: JwtService,
        userId: String,
        role: AccountRole,
    ): String {
        val session = sessionService.createSession(userId, AuthClientType.WEB, "JUnit")
        return jwtService.issue(userId, role, session.sessionId).token
    }

    private fun avatarMultipart(
        bytes: ByteArray,
        filename: String,
        contentType: String,
    ): MultiPartFormDataContent = MultiPartFormDataContent(
        formData {
            append(
                key = "file",
                value = bytes,
                headers = Headers.build {
                    append(HttpHeaders.ContentType, contentType)
                    append(HttpHeaders.ContentDisposition, "filename=\"$filename\"")
                },
            )
        },
    )

    private fun encodePng(width: Int, height: Int): ByteArray {
        val img = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        try {
            g.color = Color(0xBB, 0x20, 0x29)
            g.fillRect(0, 0, width, height)
        } finally {
            g.dispose()
        }
        val out = ByteArrayOutputStream()
        ImageIO.write(img, "png", out)
        img.flush()
        return out.toByteArray()
    }

    private fun countTmpFiles(filesDir: Path): Int {
        val tmp = filesDir.resolve(".tmp")
        if (!Files.exists(tmp)) return 0
        return Files.list(tmp).use { it.count().toInt() }
    }

    private fun countCommittedFiles(filesDir: Path): Int {
        if (!Files.exists(filesDir)) return 0
        return Files.list(filesDir).use { stream ->
            stream.filter { it.fileName.toString() != ".tmp" }.count().toInt()
        }
    }
}
