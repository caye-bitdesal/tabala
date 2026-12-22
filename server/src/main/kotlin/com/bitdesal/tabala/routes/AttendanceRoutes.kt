package com.bitdesal.tabala.routes

import com.bitdesal.tabala.attendance.AttendanceService
import com.bitdesal.tabala.auth.AUTH_JWT_PROVIDER
import com.bitdesal.tabala.auth.requireRole
import com.bitdesal.tabala.model.AttendanceUpsertRequest
import com.bitdesal.tabala.model.enums.AccountRole.ADMIN
import com.bitdesal.tabala.model.enums.AccountRole.BOARD
import com.bitdesal.tabala.model.enums.AccountRole.MEMBER
import com.bitdesal.tabala.model.enums.AccountRole.TECHNICAL
import com.bitdesal.tabala.users.invalid
import com.bitdesal.tabala.users.missing
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import kotlinx.serialization.SerializationException

private val ApplicationCall.eventId: String get() = parameters["id"] ?: missing()
private val ApplicationCall.targetUserId: String get() = parameters["userId"] ?: missing()

private suspend inline fun <reified T> ApplicationCall.body(): T = try {
    receive<T>()
} catch (_: SerializationException) {
    invalid()
}

fun Route.registerAttendanceRoutes(attendance: AttendanceService) {
    authenticate(AUTH_JWT_PROVIDER) {
        route("/events/{id}/attendance") {
            get {
                val principal = call.requireRole(MEMBER, TECHNICAL, BOARD, ADMIN)
                call.respond(attendance.listForEvent(call.eventId, principal.userId, principal.role))
            }
            put("/me") {
                val principal = call.requireRole(MEMBER, TECHNICAL, BOARD, ADMIN)
                call.respond(
                    attendance.upsertSelf(
                        eventId = call.eventId,
                        callerUserId = principal.userId,
                        input = call.body<AttendanceUpsertRequest>(),
                    ),
                )
            }
            put("/{userId}") {
                call.requireRole(TECHNICAL, BOARD, ADMIN)
                call.respond(
                    attendance.upsertStaff(
                        eventId = call.eventId,
                        targetUserId = call.targetUserId,
                        input = call.body<AttendanceUpsertRequest>(),
                    ),
                )
            }
        }
    }
}
