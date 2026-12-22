package com.bitdesal.tabala.routes

import com.bitdesal.tabala.auth.AUTH_JWT_PROVIDER
import com.bitdesal.tabala.auth.requireRole
import com.bitdesal.tabala.figures.FigureFilter
import com.bitdesal.tabala.figures.FigureService
import com.bitdesal.tabala.figures.FigureTemplateService
import com.bitdesal.tabala.figures.LineupService
import com.bitdesal.tabala.figures.PositionTypeService
import com.bitdesal.tabala.figures.TemplateFilter
import com.bitdesal.tabala.http.RateLimitScope
import com.bitdesal.tabala.http.TokenBucketStore
import com.bitdesal.tabala.http.withRateLimit
import com.bitdesal.tabala.model.FigureCreate
import com.bitdesal.tabala.model.FigurePatch
import com.bitdesal.tabala.model.FigureTemplateCreate
import com.bitdesal.tabala.model.FigureTemplatePatch
import com.bitdesal.tabala.model.LineupCreate
import com.bitdesal.tabala.model.PositionTypeCreate
import com.bitdesal.tabala.model.PositionTypePatch
import com.bitdesal.tabala.model.PutLineupAssignmentsRequest
import com.bitdesal.tabala.model.PutTemplateSlotsRequest
import com.bitdesal.tabala.model.enums.AccountRole.ADMIN
import com.bitdesal.tabala.model.enums.AccountRole.BOARD
import com.bitdesal.tabala.model.enums.AccountRole.MEMBER
import com.bitdesal.tabala.model.enums.AccountRole.TECHNICAL
import com.bitdesal.tabala.users.invalid
import com.bitdesal.tabala.users.missing
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.plugins.ContentTransformationException
import io.ktor.server.request.receive
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route

private val FIGURE_READERS = arrayOf(MEMBER, TECHNICAL, BOARD, ADMIN)
private val FIGURE_WRITERS = arrayOf(TECHNICAL, BOARD, ADMIN)
private val TYPE_WRITERS = arrayOf(TECHNICAL, ADMIN)

private val ApplicationCall.resourceId get() = parameters["id"] ?: missing()

private suspend inline fun <reified T> ApplicationCall.decode(): T = try {
    receive<T>()
} catch (_: ContentTransformationException) {
    invalid()
} catch (_: kotlinx.serialization.SerializationException) {
    invalid()
}

private fun ApplicationCall.figureFilter() = with(request.queryParameters) {
    fun number(key: String, default: Int) = get(key)?.let { it.toIntOrNull() ?: invalid() } ?: default
    FigureFilter(get("status").orEmpty(), get("q").orEmpty(), number("page", 1), number("perPage", 50))
}

private fun ApplicationCall.templateFilter() = with(request.queryParameters) {
    fun number(key: String, default: Int) = get(key)?.let { it.toIntOrNull() ?: invalid() } ?: default
    TemplateFilter(get("q").orEmpty(), number("page", 1), number("perPage", 50))
}

private suspend inline fun <reified T : Any> ApplicationCall.publicFigureResponse(value: T) {
    response.header(HttpHeaders.CacheControl, "public, max-age=300")
    respond(value)
}

fun Route.registerPublicFigures(figures: FigureService, types: PositionTypeService) {
    get("/figures") { call.publicFigureResponse(figures.listPublic(call.figureFilter())) }
    get("/figures/{id}") { call.publicFigureResponse(figures.getPublic(call.resourceId)) }
    get("/position-types") { call.publicFigureResponse(types.listPublic()) }
}

fun Route.registerFigureRoutes(
    figures: FigureService,
    templates: FigureTemplateService,
    lineups: LineupService,
    types: PositionTypeService,
    limits: TokenBucketStore,
    enabled: Boolean,
) {
    authenticate(AUTH_JWT_PROVIDER) {
        route("/figures") {
            get {
                call.requireRole(*FIGURE_READERS)
                call.respond(figures.list(call.figureFilter()))
            }
            post {
                call.requireRole(*FIGURE_WRITERS)
                val created = figures.create(call.decode<FigureCreate>())
                call.response.header(HttpHeaders.Location, "/api/v1/figures/${created.id}")
                call.respond(HttpStatusCode.Created, created)
            }
            get("/{id}") {
                call.requireRole(*FIGURE_READERS)
                call.respond(figures.get(call.resourceId))
            }
            patch("/{id}") {
                call.requireRole(*FIGURE_WRITERS)
                call.respond(figures.patch(call.resourceId, call.decode<FigurePatch>()))
            }
            delete("/{id}") {
                call.requireRole(*FIGURE_WRITERS)
                figures.delete(call.resourceId)
                call.respond(HttpStatusCode.NoContent)
            }
            route("/{id}/image") {
                withRateLimit(RateLimitScope.UPLOAD, limits, enabled) {
                    put {
                        call.requireRole(*FIGURE_WRITERS)
                        call.respond(call.receiveImage { figures.uploadImage(call.resourceId, it) })
                    }
                }
                delete {
                    call.requireRole(*FIGURE_WRITERS)
                    figures.deleteImage(call.resourceId)
                    call.respond(HttpStatusCode.NoContent)
                }
            }
        }
        route("/figure-templates") {
            get {
                call.requireRole(*FIGURE_READERS)
                call.respond(templates.list(call.templateFilter()))
            }
            post {
                call.requireRole(*FIGURE_WRITERS)
                val created = templates.create(call.decode<FigureTemplateCreate>())
                call.response.header(HttpHeaders.Location, "/api/v1/figure-templates/${created.id}")
                call.respond(HttpStatusCode.Created, created)
            }
            get("/{id}") {
                call.requireRole(*FIGURE_READERS)
                call.respond(templates.get(call.resourceId))
            }
            patch("/{id}") {
                call.requireRole(*FIGURE_WRITERS)
                call.respond(templates.patch(call.resourceId, call.decode<FigureTemplatePatch>()))
            }
            delete("/{id}") {
                call.requireRole(*FIGURE_WRITERS)
                templates.delete(call.resourceId)
                call.respond(HttpStatusCode.NoContent)
            }
            get("/{id}/slots") {
                call.requireRole(*FIGURE_READERS)
                call.respond(templates.slots(call.resourceId))
            }
            put("/{id}/slots") {
                call.requireRole(*FIGURE_WRITERS)
                call.respond(templates.replaceSlots(call.resourceId, call.decode<PutTemplateSlotsRequest>()))
            }
            route("/{id}/image") {
                withRateLimit(RateLimitScope.UPLOAD, limits, enabled) {
                    put {
                        call.requireRole(*FIGURE_WRITERS)
                        call.respond(call.receiveImage { templates.uploadImage(call.resourceId, it) })
                    }
                }
                delete {
                    call.requireRole(*FIGURE_WRITERS)
                    templates.deleteImage(call.resourceId)
                    call.respond(HttpStatusCode.NoContent)
                }
            }
        }
        route("/events/{id}/lineups") {
            get {
                call.requireRole(*FIGURE_READERS)
                call.respond(lineups.listForEvent(call.resourceId))
            }
            post {
                call.requireRole(*FIGURE_WRITERS)
                val created = lineups.create(call.resourceId, call.decode<LineupCreate>())
                call.response.header(HttpHeaders.Location, "/api/v1/lineups/${created.id}")
                call.respond(HttpStatusCode.Created, created)
            }
        }
        route("/lineups") {
            get("/{id}") {
                call.requireRole(*FIGURE_READERS)
                call.respond(lineups.get(call.resourceId))
            }
            delete("/{id}") {
                call.requireRole(*FIGURE_WRITERS)
                lineups.delete(call.resourceId)
                call.respond(HttpStatusCode.NoContent)
            }
            put("/{id}/positions") {
                call.requireRole(*FIGURE_WRITERS)
                call.respond(lineups.replaceAssignments(call.resourceId, call.decode<PutLineupAssignmentsRequest>()))
            }
        }
        route("/position-types") {
            get {
                call.requireRole(*FIGURE_READERS)
                call.respond(types.list())
            }
            post {
                call.requireRole(*TYPE_WRITERS)
                val created = types.create(call.decode<PositionTypeCreate>())
                call.response.header(HttpHeaders.Location, "/api/v1/position-types/${created.id}")
                call.respond(HttpStatusCode.Created, created)
            }
            patch("/{id}") {
                call.requireRole(*TYPE_WRITERS)
                call.respond(types.patch(call.resourceId, call.decode<PositionTypePatch>()))
            }
            delete("/{id}") {
                call.requireRole(*TYPE_WRITERS)
                types.delete(call.resourceId)
                call.respond(HttpStatusCode.NoContent)
            }
        }
    }
}
