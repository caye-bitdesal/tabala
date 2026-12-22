package com.bitdesal.tabala.routes

import com.bitdesal.tabala.auth.AUTH_JWT_PROVIDER
import com.bitdesal.tabala.auth.requireRole
import com.bitdesal.tabala.events.EventAudience
import com.bitdesal.tabala.events.EventListFilter
import com.bitdesal.tabala.events.EventService
import com.bitdesal.tabala.http.RateLimitScope
import com.bitdesal.tabala.http.TokenBucketStore
import com.bitdesal.tabala.http.withRateLimit
import com.bitdesal.tabala.model.EventCreate
import com.bitdesal.tabala.model.EventPatch
import com.bitdesal.tabala.model.enums.AccountRole.*
import com.bitdesal.tabala.model.enums.EventCategory
import com.bitdesal.tabala.model.enums.EventStatus
import com.bitdesal.tabala.model.enums.EventType
import com.bitdesal.tabala.users.invalid
import com.bitdesal.tabala.users.missing
import io.ktor.http.*
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.datetime.LocalDate
import kotlinx.serialization.SerializationException

private val ApplicationCall.eventId get() = parameters["id"] ?: missing()
private val ApplicationCall.galleryFileId get() = parameters["fileId"] ?: missing()

private suspend inline fun <reified T> ApplicationCall.body(): T = try {
    receive<T>()
} catch (_: SerializationException) {
    invalid()
}

private fun Parameters.optionalDate(key: String): LocalDate? =
    get(key)?.let { LocalDate.parse(it) }

private fun Parameters.categories(): List<EventCategory> =
    get("category")?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.map {
        EventCategory.entries.find { e -> e.name.lowercase() == it.lowercase() } ?: invalid(mapOf("category" to "invalid"))
    } ?: emptyList()

private fun Parameters.eventStatus(): EventStatus? =
    get("status")?.let {
        EventStatus.entries.find { s -> s.name.lowercase() == it.lowercase() } ?: invalid(mapOf("status" to "invalid"))
    }

private fun Parameters.eventType(): EventType? =
    get("type")?.let {
        EventType.entries.find { t -> t.name.lowercase() == it.lowercase() } ?: invalid(mapOf("type" to "invalid"))
    }

private fun Parameters.sort(default: String = "date"): String = get("sort") ?: default

private fun Parameters.publishedFlag(allowed: Boolean): Boolean? {
    if (!allowed) return null
    val raw = get("published") ?: return null
    return raw.toBooleanStrictOrNull() ?: invalid(mapOf("published" to "invalid"))
}

private fun ApplicationCall.eventFilter(publishedFilterAllowed: Boolean, publishedOnly: Boolean = false) =
    EventListFilter(
        from = request.queryParameters.optionalDate("from"),
        to = request.queryParameters.optionalDate("to"),
        categories = request.queryParameters.categories(),
        status = request.queryParameters.eventStatus(),
        published = request.queryParameters.publishedFlag(publishedFilterAllowed),
        type = request.queryParameters.eventType(),
        ownerId = request.queryParameters["ownerId"],
        sort = request.queryParameters.sort(),
        publishedOnly = publishedOnly,
    )

private fun audienceFor(role: com.bitdesal.tabala.model.enums.AccountRole): EventAudience = when (role) {
    MEMBER -> EventAudience.MEMBER
    TECHNICAL -> EventAudience.STAFF
    BOARD, ADMIN -> EventAudience.BOARD
}

fun Route.registerPublicEvents(events: EventService) {
    get("/events") {
        call.response.header(HttpHeaders.CacheControl, "public, max-age=300")
        call.respond(events.list(call.eventFilter(publishedFilterAllowed = false, publishedOnly = true), EventAudience.PUBLIC))
    }
    get("/events/{id}") {
        call.response.header(HttpHeaders.CacheControl, "public, max-age=300")
        call.respond(events.get(call.parameters["id"] ?: missing(), EventAudience.PUBLIC, requirePublished = true))
    }
    get("/events.ics") {
        call.response.header(HttpHeaders.CacheControl, "public, max-age=300")
        call.response.header(HttpHeaders.ContentType, "text/calendar; charset=utf-8")
        call.respondBytes(events.publicFeedIcs())
    }
}

fun Route.registerEventRoutes(events: EventService, limits: TokenBucketStore, enabled: Boolean) {
    authenticate(AUTH_JWT_PROVIDER) {
        route("/events") {
            get {
                val role = call.requireRole(MEMBER, TECHNICAL, BOARD, ADMIN).role
                call.respond(events.list(call.eventFilter(publishedFilterAllowed = role != MEMBER), audienceFor(role)))
            }
            get("/export") {
                call.requireRole(MEMBER, TECHNICAL, BOARD, ADMIN)
                val format = call.request.queryParameters["format"] ?: "json"
                val bytes = events.export(call.eventFilter(publishedFilterAllowed = true), format)
                if (format.equals("ics", ignoreCase = true)) {
                    call.response.header(HttpHeaders.ContentType, "text/calendar; charset=utf-8")
                } else {
                    call.response.header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                }
                call.respondBytes(bytes)
            }
            get("/{id}") {
                val role = call.requireRole(MEMBER, TECHNICAL, BOARD, ADMIN).role
                call.respond(events.get(call.eventId, audienceFor(role)))
            }
            post {
                call.requireRole(TECHNICAL, BOARD, ADMIN)
                val created = events.create(call.body<EventCreate>())
                call.response.header(HttpHeaders.Location, "/api/v1/events/${created.id}")
                call.respond(HttpStatusCode.Created, created)
            }
            patch("/{id}") {
                call.requireRole(TECHNICAL, BOARD, ADMIN)
                call.respond(events.patch(call.eventId, call.body<EventPatch>()))
            }
            delete("/{id}") {
                call.requireRole(TECHNICAL, BOARD, ADMIN)
                events.delete(call.eventId)
                call.respond(HttpStatusCode.NoContent)
            }
            route("/{id}/image") {
                withRateLimit(RateLimitScope.UPLOAD, limits, enabled) {
                    put {
                        call.requireRole(TECHNICAL, BOARD, ADMIN)
                        if (!call.request.contentType().match(ContentType.MultiPart.FormData)) invalid()
                        var uploaded = false
                        var ref: com.bitdesal.tabala.model.FileRef? = null
                        call.receiveMultipart().forEachPart { part ->
                            try {
                                if (!uploaded && part is PartData.FileItem && part.name == "file") {
                                    ref = events.uploadImage(call.eventId, part)
                                    uploaded = true
                                }
                            } finally {
                                part.release()
                            }
                        }
                        call.respond(ref ?: invalid())
                    }
                }
                delete {
                    call.requireRole(TECHNICAL, BOARD, ADMIN)
                    events.deleteImage(call.eventId)
                    call.respond(HttpStatusCode.NoContent)
                }
            }
            route("/{id}/gallery") {
                withRateLimit(RateLimitScope.UPLOAD, limits, enabled) {
                    post {
                        call.requireRole(TECHNICAL, BOARD, ADMIN)
                        if (!call.request.contentType().match(ContentType.MultiPart.FormData)) invalid()
                        val parts = mutableListOf<PartData.FileItem>()
                        call.receiveMultipart().forEachPart { part ->
                            if (part is PartData.FileItem && part.name == "file") {
                                parts += part
                            } else {
                                part.release()
                            }
                        }
                        if (parts.isEmpty()) invalid()
                        try {
                            val refs = events.uploadGallery(call.eventId, parts)
                            call.respond(HttpStatusCode.Created, refs)
                        } finally {
                            parts.forEach { it.release() }
                        }
                    }
                }
                delete("/{fileId}") {
                    call.requireRole(TECHNICAL, BOARD, ADMIN)
                    events.deleteGalleryImage(call.eventId, call.galleryFileId)
                    call.respond(HttpStatusCode.NoContent)
                }
            }
        }
    }
}