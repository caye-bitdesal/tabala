package com.bitdesal.tabala.routes

import com.bitdesal.tabala.auth.AUTH_JWT_PROVIDER
import com.bitdesal.tabala.auth.requireRole
import com.bitdesal.tabala.model.AreaCreate
import com.bitdesal.tabala.model.AreaPatch
import com.bitdesal.tabala.model.OrgRoleCreate
import com.bitdesal.tabala.model.OrgRoleHoldersUpdate
import com.bitdesal.tabala.model.OrgRolePatch
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.model.enums.AccountRole.ADMIN
import com.bitdesal.tabala.model.enums.AccountRole.BOARD
import com.bitdesal.tabala.model.enums.AccountRole.MEMBER
import com.bitdesal.tabala.model.enums.AccountRole.TECHNICAL
import com.bitdesal.tabala.orgchart.OrgChartAudience
import com.bitdesal.tabala.orgchart.OrgChartService
import com.bitdesal.tabala.users.invalid
import com.bitdesal.tabala.users.missing
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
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
import kotlinx.serialization.SerializationException

private val ApplicationCall.resourceId get() = parameters["id"] ?: missing()

private suspend inline fun <reified T> ApplicationCall.body(): T = try {
    receive<T>()
} catch (_: SerializationException) {
    invalid()
}

private fun audienceFor(role: AccountRole): OrgChartAudience = when (role) {
    MEMBER, TECHNICAL -> OrgChartAudience.MEMBERS
    BOARD, ADMIN -> OrgChartAudience.BOARD
}

fun Route.registerPublicOrgChart(orgChart: OrgChartService) {
    get("/org-chart") {
        call.response.header(HttpHeaders.CacheControl, "public, max-age=300")
        call.respond(orgChart.publicOrgChart())
    }
}

fun Route.registerOrgChartRoutes(orgChart: OrgChartService) {
    authenticate(AUTH_JWT_PROVIDER) {
        get("/org-chart") {
            val role = call.requireRole(MEMBER, TECHNICAL, BOARD, ADMIN).role
            call.respond(orgChart.orgChart(audienceFor(role)))
        }
        route("/areas") {
            get {
                val role = call.requireRole(MEMBER, TECHNICAL, BOARD, ADMIN).role
                call.respond(orgChart.listAreas(audienceFor(role)))
            }
            post {
                call.requireRole(BOARD, ADMIN)
                val created = orgChart.createArea(call.body<AreaCreate>())
                call.response.header(HttpHeaders.Location, "/api/v1/areas/${created.id}")
                call.respond(HttpStatusCode.Created, created)
            }
            route("/{id}") {
                get {
                    val role = call.requireRole(MEMBER, TECHNICAL, BOARD, ADMIN).role
                    call.respond(orgChart.getArea(call.resourceId, audienceFor(role)))
                }
                patch {
                    call.requireRole(BOARD, ADMIN)
                    call.respond(orgChart.patchArea(call.resourceId, call.body<AreaPatch>()))
                }
                delete {
                    call.requireRole(BOARD, ADMIN)
                    orgChart.deleteArea(call.resourceId)
                    call.respond(HttpStatusCode.NoContent)
                }
            }
        }
        route("/org-roles") {
            get {
                call.requireRole(MEMBER, TECHNICAL, BOARD, ADMIN)
                call.respond(orgChart.listRoles(call.request.queryParameters["areaId"]))
            }
            post {
                call.requireRole(BOARD, ADMIN)
                val created = orgChart.createRole(call.body<OrgRoleCreate>())
                call.response.header(HttpHeaders.Location, "/api/v1/org-roles/${created.id}")
                call.respond(HttpStatusCode.Created, created)
            }
            route("/{id}") {
                get {
                    call.requireRole(MEMBER, TECHNICAL, BOARD, ADMIN)
                    call.respond(orgChart.getRole(call.resourceId))
                }
                patch {
                    call.requireRole(BOARD, ADMIN)
                    call.respond(orgChart.patchRole(call.resourceId, call.body<OrgRolePatch>()))
                }
                delete {
                    call.requireRole(BOARD, ADMIN)
                    orgChart.deleteRole(call.resourceId)
                    call.respond(HttpStatusCode.NoContent)
                }
                put("/holders") {
                    call.requireRole(BOARD, ADMIN)
                    call.respond(orgChart.replaceHolders(call.resourceId, call.body<OrgRoleHoldersUpdate>()))
                }
            }
        }
    }
}
