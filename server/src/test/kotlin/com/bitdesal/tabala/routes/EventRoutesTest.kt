package com.bitdesal.tabala.routes

import com.bitdesal.tabala.api.AuthClientType
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.auth.JwtService
import com.bitdesal.tabala.auth.SessionService
import com.bitdesal.tabala.database.openDatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.module
import com.bitdesal.tabala.testEnvConfig
import io.ktor.client.request.*
import io.ktor.client.request.forms.*
import io.ktor.client.statement.bodyAsText
import io.ktor.http.*
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.*
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import javax.imageio.ImageIO
import kotlin.test.*

private const val EVENTS = "/api/v1/events"
private const val PUBLIC = "/api/v1/public/events"

class EventRoutesTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `permission matrix field visibility cache and dst boundaries`() = testApplication {
        val config = testEnvConfig(dbPath = temp.root.resolve("ev.db").path, filesDir = temp.root.path)
        val db = openDatabaseAccess(config.dbPath)
        val clock = Clock.fixed(Instant.parse("2026-04-01T12:00:00Z"), ZoneOffset.UTC)
        val sessions = SessionService(db, clock)
        val jwt = JwtService(config, clock)
        val now = "2026-04-01T12:00:00Z"
        val tokens = AccountRole.entries.associateWith { role ->
            val id = role.name.lowercase()
            db.writeTransaction { driver ->
                val q = TabalaDatabase(driver).authQueries
                q.insertMinimalUser(id, id, "$id@example.org", null, now, now)
                q.insertUserAccount(id, id, "$id@example.org", "active", now, now)
                driver.execute(null, "UPDATE users SET consent_data_processing = 1 WHERE id = '$id'", 0)
            }
            jwt.issue(id, role, sessions.createSession(id, AuthClientType.WEB, "Test").sessionId).token
        }
        application { module(config, db, clock) }

        suspend fun requestAs(role: AccountRole?, verb: String, path: String, json: String? = null, expected: Int): JsonElement {
            val url = if (path.startsWith("/api")) path else EVENTS + path
            val result = client.request(url) {
                method = HttpMethod.parse(verb)
                role?.let { bearerAuth(tokens.getValue(it)) }
                if (json != null) {
                    contentType(ContentType.Application.Json)
                    setBody(json)
                }
            }
            assertEquals(expected, result.status.value, "$role $verb $path")
            if (expected == 204) return JsonNull
            val text = result.bodyAsText()
            if (text.isBlank()) return JsonNull
            return TabalaJson.parseToJsonElement(text)
        }

        val tech = AccountRole.TECHNICAL
        val member = AccountRole.MEMBER
        val writes = listOf("POST" to "", "PATCH" to "/x", "DELETE" to "/x", "PUT" to "/x/image", "DELETE" to "/x/image", "POST" to "/x/gallery")
        for ((verb, path) in writes) {
            requestAs(null, verb, path, expected = 401)
            requestAs(member, verb, path, expected = 403)
        }
        requestAs(member, "GET", "", expected = 200)
        requestAs(tech, "GET", "", expected = 200)
        requestAs(tech, "GET", "?published=true", expected = 200)
        requestAs(tech, "GET", "?published=invalid", expected = 422)
        client.get("/api/v1/events/export").also { assertEquals(401, it.status.value) }

        val created = requestAs(
            tech,
            "POST",
            "",
            """{"name":"Staff notes","category":"assaig","date":"2026-06-01T18:00:00Z","published":true,"notes":"secret"}""",
            201,
        ).jsonObject
        val id = created.getValue("id").jsonPrimitive.content
        assertEquals("assaig", created.getValue("type").jsonPrimitive.content)
        val memberView = requestAs(member, "GET", "/$id", expected = 200).jsonObject
        assertTrue("published" !in memberView.keys)
        assertTrue("notes" !in memberView.keys)
        assertTrue("contractId" !in memberView.keys)
        val staffView = requestAs(tech, "GET", "/$id", expected = 200).jsonObject
        assertEquals(true, staffView.getValue("published").jsonPrimitive.boolean)
        assertEquals("secret", staffView.getValue("notes").jsonPrimitive.content)
        assertTrue("contractId" !in staffView.keys)

        val reunio = requestAs(
            tech,
            "POST",
            "",
            """{"name":"Junta","category":"reunio","date":"2026-06-02T18:00:00Z","published":true}""",
            201,
        ).jsonObject
        assertEquals(false, reunio.getValue("published").jsonPrimitive.boolean)
        val reunioId = reunio.getValue("id").jsonPrimitive.content
        assertEquals(404, client.get("$PUBLIC/$reunioId").status.value)

        assertEquals("public, max-age=300", client.get(PUBLIC).headers[HttpHeaders.CacheControl])

        db.writeTransaction { driver ->
            driver.execute(
                null,
                """
                INSERT INTO events (id, name, date, type, category, status, published, version, created_at, updated_at)
                VALUES ('dst-mar', 'Spring forward', '2026-03-29T12:00:00Z', 'assaig', 'assaig', 'planned', 0, 1, '$now', '$now')
                """.trimIndent(),
                0,
            )
            driver.execute(
                null,
                """
                INSERT INTO events (id, name, date, type, category, status, published, version, created_at, updated_at)
                VALUES ('dst-oct', 'Fall back', '2026-10-25T12:00:00Z', 'assaig', 'assaig', 'planned', 0, 1, '$now', '$now')
                """.trimIndent(),
                0,
            )
        }
        val marchIds = requestAs(member, "GET", "?from=2026-03-29&to=2026-03-29", expected = 200).jsonArray.map {
            it.jsonObject.getValue("id").jsonPrimitive.content
        }
        assertTrue("dst-mar" in marchIds)
        val octIds = requestAs(member, "GET", "?from=2026-10-25&to=2026-10-25", expected = 200).jsonArray.map {
            it.jsonObject.getValue("id").jsonPrimitive.content
        }
        assertTrue("dst-oct" in octIds)

        db.writeTransaction { driver ->
            repeat(50) { i ->
                val fileId = "file-$i"
                driver.execute(
                    null,
                    """
                    INSERT INTO stored_files (id, owner_type, owner_id, field, original_name, storage_key, content_type, size, protected, created_at)
                    VALUES ('$fileId', 'event', '$id', 'gallery', 'g$i.png', '$fileId', 'image/png', 1, 1, '$now')
                    """.trimIndent(),
                    0,
                )
                driver.execute(null, "INSERT INTO event_gallery (event_id, sort_order, file_id) VALUES ('$id', $i, '$fileId')", 0)
            }
        }
        val png = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(20, 20, BufferedImage.TYPE_INT_RGB), "png", it) }
        val overflow = client.post("$EVENTS/$id/gallery") {
            bearerAuth(tokens.getValue(tech))
            setBody(
                MultiPartFormDataContent(
                    formData {
                        append("file", png.toByteArray(), Headers.build {
                            append(HttpHeaders.ContentDisposition, "filename=\"g51.png\"")
                            append(HttpHeaders.ContentType, "image/png")
                        })
                    },
                ),
            )
        }
        assertEquals(422, overflow.status.value)
    }
}