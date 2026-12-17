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
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.get
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val ITEMS = "/api/v1/inventory-items"

class InventoryRoutesTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `permission matrix concurrent adjust sell archive and protected image`() = testApplication {
        val config = testEnvConfig(dbPath = temp.root.resolve("inv.db").path, filesDir = temp.newFolder("files").path)
        val db = openDatabaseAccess(config.dbPath)
        val clock = Clock.fixed(Instant.parse("2026-04-01T12:00:00Z"), ZoneOffset.UTC)
        val sessions = SessionService(db, clock)
        val jwt = JwtService(config, clock)
        val now = "2026-04-01T12:00:00Z"
        val tokens = AccountRole.entries.associateWith { role ->
            val id = role.name.lowercase()
            db.writeTransaction { driver ->
                val queries = TabalaDatabase(driver).authQueries
                queries.insertMinimalUser(id, id, "$id@example.org", null, now, now)
                queries.insertUserAccount(id, id, "$id@example.org", "active", now, now)
                driver.execute(null, "UPDATE users SET consent_data_processing = 1 WHERE id = '$id'", 0)
            }
            jwt.issue(id, role, sessions.createSession(id, AuthClientType.WEB, "Test").sessionId).token
        }
        application { module(config, db, clock) }

        suspend fun requestAs(
            role: AccountRole?,
            verb: String,
            path: String,
            json: String? = null,
            expected: Int,
        ): JsonElement {
            val result = client.request(ITEMS + path) {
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

        val denied = listOf(
            "GET" to "",
            "GET" to "/summary",
            "GET" to "/missing",
            "POST" to "",
            "PATCH" to "/missing",
            "DELETE" to "/missing",
            "POST" to "/missing/adjust",
            "POST" to "/missing/sell",
            "PUT" to "/missing/image",
            "DELETE" to "/missing/image",
        )
        for ((verb, path) in denied) {
            requestAs(null, verb, path, expected = 401)
            requestAs(AccountRole.MEMBER, verb, path, expected = 403)
            requestAs(AccountRole.TECHNICAL, verb, path, expected = 403)
        }
        requestAs(AccountRole.BOARD, "GET", "/missing", expected = 404)
        requestAs(AccountRole.ADMIN, "DELETE", "/missing?hard=true", expected = 404)
        requestAs(AccountRole.BOARD, "DELETE", "/missing?hard=true", expected = 403)

        val createBody = """
            {"name":"Shirt","category":"merch","forSale":true,"salePrice":10.00,
             "variants":[{"label":"M","quantity":5,"minStock":1}]}
        """.trimIndent()
        val created = requestAs(AccountRole.BOARD, "POST", "", createBody, 201).jsonObject
        val id = created.getValue("id").jsonPrimitive.content

        val located = client.request(ITEMS) {
            method = HttpMethod.Post
            bearerAuth(tokens.getValue(AccountRole.ADMIN))
            contentType(ContentType.Application.Json)
            setBody("""{"name":"Poster","category":"merch","variants":[{"label":"única","quantity":1}]}""")
        }
        assertEquals(201, located.status.value)
        assertTrue(located.headers[HttpHeaders.Location]!!.endsWith(TabalaJson.parseToJsonElement(located.bodyAsText()).jsonObject.getValue("id").jsonPrimitive.content))
        val posterId = TabalaJson.parseToJsonElement(located.bodyAsText()).jsonObject.getValue("id").jsonPrimitive.content

        val statuses = coroutineScope {
            List(8) {
                async(Dispatchers.Default) {
                    client.request("$ITEMS/$id/adjust") {
                        method = HttpMethod.Post
                        bearerAuth(tokens.getValue(AccountRole.BOARD))
                        contentType(ContentType.Application.Json)
                        setBody("""{"variant":"M","delta":-1}""")
                    }.status.value
                }
            }.awaitAll()
        }
        assertEquals(5, statuses.count { it == 200 })
        assertEquals(3, statuses.count { it == 422 })
        val afterAdjust = requestAs(AccountRole.ADMIN, "GET", "/$id", expected = 200).jsonObject
        assertEquals(0, afterAdjust.getValue("variants").jsonArray.single().jsonObject.getValue("quantity").jsonPrimitive.int)

        val rejectedSale = requestAs(
            AccountRole.BOARD,
            "POST",
            "/$id/sell",
            """{"variant":"M","quantity":1}""",
            422,
        ).jsonObject
        assertEquals("insufficient_stock", rejectedSale.getValue("error").jsonObject.getValue("fields").jsonObject.getValue("quantity").jsonPrimitive.content)

        val stocked = requestAs(
            AccountRole.BOARD,
            "POST",
            "",
            """{"name":"Cap","category":"merch","forSale":true,"salePrice":10.00,"variants":[{"label":"S","quantity":2,"minStock":0}]}""",
            201,
        ).jsonObject
        val capId = stocked.getValue("id").jsonPrimitive.content
        val sold = requestAs(AccountRole.BOARD, "POST", "/$capId/sell", """{"variant":"S"}""", 200).jsonObject
        assertEquals(1, sold.getValue("unitsSold").jsonPrimitive.int)
        assertEquals(10.0, sold.getValue("revenue").jsonPrimitive.double)
        assertEquals(1, sold.getValue("variants").jsonArray.single().jsonObject.getValue("quantity").jsonPrimitive.int)

        requestAs(AccountRole.BOARD, "DELETE", "/$capId", expected = 204)
        val archived = requestAs(AccountRole.BOARD, "GET", "/$capId", expected = 200).jsonObject
        assertEquals(true, archived.getValue("archived").jsonPrimitive.boolean)
        val visible = requestAs(AccountRole.BOARD, "GET", "", expected = 200).jsonObject
        assertTrue(visible.getValue("items").jsonArray.none { it.jsonObject.getValue("id").jsonPrimitive.content == capId })

        requestAs(AccountRole.BOARD, "DELETE", "/$posterId?hard=true", expected = 403)
        requestAs(AccountRole.ADMIN, "DELETE", "/$posterId?hard=true", expected = 204)
        requestAs(AccountRole.ADMIN, "GET", "/$posterId", expected = 404)

        val png = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()
        val uploaded = client.request("$ITEMS/$id/image") {
            method = HttpMethod.Put
            bearerAuth(tokens.getValue(AccountRole.BOARD))
            setBody(
                MultiPartFormDataContent(
                    formData {
                        append("file", png, Headers.build {
                            append(HttpHeaders.ContentDisposition, "filename=\"shirt.png\"")
                            append(HttpHeaders.ContentType, "image/png")
                        })
                    },
                ),
            )
        }
        assertEquals(200, uploaded.status.value)
        val fileUrl = TabalaJson.parseToJsonElement(uploaded.bodyAsText()).jsonObject.getValue("url").jsonPrimitive.content
        val filePath = fileUrl.removePrefix("http://localhost:8080")
        assertEquals(404, client.get(filePath).status.value)
        assertEquals(404, client.get(filePath) { bearerAuth(tokens.getValue(AccountRole.MEMBER)) }.status.value)
        assertEquals(404, client.get(filePath) { bearerAuth(tokens.getValue(AccountRole.TECHNICAL)) }.status.value)
        assertEquals(200, client.get(filePath) { bearerAuth(tokens.getValue(AccountRole.BOARD)) }.status.value)
        assertEquals(200, client.get(filePath) { bearerAuth(tokens.getValue(AccountRole.ADMIN)) }.status.value)
        requestAs(AccountRole.BOARD, "DELETE", "/$id/image", expected = 204)
        assertEquals(404, client.get(filePath) { bearerAuth(tokens.getValue(AccountRole.BOARD)) }.status.value)

        val summary = requestAs(AccountRole.BOARD, "GET", "/summary", expected = 200).jsonObject
        assertTrue(summary.getValue("itemCount").jsonPrimitive.int >= 1)
    }
}
