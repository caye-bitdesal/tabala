package com.bitdesal.tabala

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.bitdesal.tabala.database.openDatabaseAccess
import com.bitdesal.tabala.http.resolvedClientIp
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.testing.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.slf4j.LoggerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@Serializable
private data class EchoBody(val name: String)

class ApplicationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var logAppender: ListAppender<ILoggingEvent>

    @Before
    fun attachLogCapture() {
        val logger = LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME) as Logger
        logAppender = ListAppender<ILoggingEvent>().also {
            it.start()
            logger.addAppender(it)
        }
    }

    @After
    fun detachLogCapture() {
        val logger = LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME) as Logger
        logger.detachAppender(logAppender)
    }

    private fun dbPath() = tempFolder.root.resolve("app.db").absolutePath

    private fun Application.testModule(extra: Application.() -> Unit = {}) {
        val config = testEnvConfig(dbPath())
        module(config, openDatabaseAccess(config.dbPath))
        extra()
    }

    @Test
    fun `health returns 200 when database is available`() = testApplication {
        application { testModule() }
        val response = client.get("/api/health")
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(
            """{"status":"ok","version":"1.0.0","db":"ok"}""",
            response.bodyAsText(),
        )
    }

    @Test
    fun `health returns 503 when database is closed`() = testApplication {
        val config = testEnvConfig(dbPath())
        val database = openDatabaseAccess(config.dbPath)
        application { module(config, database) }
        database.close()
        val response = client.get("/api/health")
        assertEquals(HttpStatusCode.ServiceUnavailable, response.status)
        assertEquals(
            """{"status":"error","version":"1.0.0","db":"error"}""",
            response.bodyAsText(),
        )
    }

    @Test
    fun `json body over 1 MB returns 413`() = testApplication {
        application { testModule() }
        val payload = "x".repeat((1_048_576 + 1))
        val response = client.post("/api/v1/dummy") {
            contentType(ContentType.Application.Json)
            setBody(payload)
        }
        assertEquals(HttpStatusCode.PayloadTooLarge, response.status)
    }

    @Test
    fun `json body over 1 MB returns 413 when body is read without Content-Length`() = testApplication {
        application {
            testModule {
                routing {
                    post("/api/v1/echo") {
                        call.receiveText()
                    }
                }
            }
        }
        val payload = "x".repeat((1_048_576 + 1))
        val response = client.post("/api/v1/echo") {
            contentType(ContentType.Application.Json)
            headers {
                remove(HttpHeaders.ContentLength)
            }
            setBody(payload)
        }
        assertEquals(HttpStatusCode.PayloadTooLarge, response.status)
    }

    @Test
    fun `malformed json returns 400 invalid_json envelope`() = testApplication {
        application {
            testModule {
                routing {
                    post("/api/v1/echo") {
                        call.receive<EchoBody>()
                        call.respondText("ok")
                    }
                }
            }
        }
        val response = client.post("/api/v1/echo") {
            contentType(ContentType.Application.Json)
            setBody("{not-json")
        }
        assertEquals(HttpStatusCode.BadRequest, response.status)
        val code = Json.parseToJsonElement(response.bodyAsText())
            .jsonObject["error"]!!
            .jsonObject["code"]!!
            .jsonPrimitive.content
        assertEquals("invalid_json", code)
    }

    @Test
    fun `unhandled exception returns 500 internal_error without stack trace`() = testApplication {
        application {
            testModule {
                routing {
                    get("/test-boom") {
                        error("boom")
                    }
                }
            }
        }
        val response = client.get("/test-boom")
        assertEquals(HttpStatusCode.InternalServerError, response.status)
        val body = response.bodyAsText()
        assertFalse(body.contains("boom"))
        assertFalse(body.contains("at com.bitdesal"))
        val code = Json.parseToJsonElement(body)
            .jsonObject["error"]!!
            .jsonObject["code"]!!
            .jsonPrimitive.content
        assertEquals("internal_error", code)
    }

    @Test
    fun `credentialed routes allow configured origin with non-default port`() = testApplication {
        application { testModule() }
        val response = client.options("/api/health") {
            header(HttpHeaders.Origin, "http://localhost:3000")
            header(HttpHeaders.AccessControlRequestMethod, "GET")
        }
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(
            "http://localhost:3000",
            response.headers[HttpHeaders.AccessControlAllowOrigin],
        )
    }

    @Test
    fun `public routes emit a single Access-Control-Allow-Origin header`() = testApplication {
        application { testModule() }
        val response = client.get("/api/v1/public") {
            header(HttpHeaders.Origin, "http://localhost:3000")
        }
        val allowOrigins = response.headers.getAll(HttpHeaders.AccessControlAllowOrigin)
            ?: listOfNotNull(response.headers[HttpHeaders.AccessControlAllowOrigin])
        assertEquals(1, allowOrigins.size)
        assertEquals("*", allowOrigins.single())
    }

    @Test
    fun `X-Forwarded-For is used when direct peer is loopback`() = testApplication {
        application {
            testModule {
                routing {
                    get("/client-ip") {
                        call.respondText(call.resolvedClientIp())
                    }
                }
            }
        }
        val response = client.get("/client-ip") {
            header("X-Forwarded-For", "203.0.113.50")
        }
        assertEquals("203.0.113.50", response.bodyAsText())
    }

    @Test
    fun `request logs omit tokens and PII`() = testApplication {
        application {
            testModule {
                routing {
                    get("/api/v1/me") {
                        call.respondText("ok")
                    }
                }
            }
        }
        client.get("/api/v1/me") {
            header(HttpHeaders.Authorization, "Bearer secret-access-token")
            header(HttpHeaders.Cookie, "mux_refresh=refresh-secret; email=user@example.com")
        }
        val combined = logAppender.list.joinToString("\n") { it.formattedMessage }
        assertFalse(combined.contains("secret-access-token"))
        assertFalse(combined.contains("user@example.com"))
        assertFalse(combined.contains("refresh-secret"))
        assertTrue(combined.contains("/api/v1/me"))
    }
}