package com.bitdesal.tabala.routes

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.auth.AUTH_JWT_PROVIDER
import com.bitdesal.tabala.auth.requireRole
import com.bitdesal.tabala.contracts.ContractListFilter
import com.bitdesal.tabala.contracts.ContractService
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.model.AdvanceContractRequest
import com.bitdesal.tabala.model.ContractCreate
import com.bitdesal.tabala.model.ContractPatch
import com.bitdesal.tabala.model.CreateEventFromContractRequest
import com.bitdesal.tabala.model.enums.AccountRole.ADMIN
import com.bitdesal.tabala.model.enums.AccountRole.BOARD
import com.bitdesal.tabala.users.forbidden
import com.bitdesal.tabala.users.invalid
import com.bitdesal.tabala.users.missing
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.serialization.SerializationException

private val ApplicationCall.contractId get() = parameters["id"] ?: missing()

private inline fun <reified T> decodeJson(text: String): T = try {
    TabalaJson.decodeFromString(text)
} catch (_: SerializationException) {
    invalid()
}

private fun Parameters.number(key: String, default: Int): Int =
    get(key)?.let { raw -> raw.toIntOrNull() ?: badParameter(key) } ?: default

private fun Parameters.flag(key: String): Boolean? =
    get(key)?.let { raw -> raw.toBooleanStrictOrNull() ?: badParameter(key) }

private fun Parameters.year(): Int? =
    get("year")?.let { raw -> raw.toIntOrNull() ?: badParameter("year") }

private fun Parameters.statuses(): List<String> =
    get("status").orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }

private fun ApplicationCall.contractFilter() = ContractListFilter(
    page = request.queryParameters.number("page", 1),
    perPage = request.queryParameters.number("perPage", 50),
    type = request.queryParameters["type"].orEmpty(),
    statuses = request.queryParameters.statuses(),
    ownerId = request.queryParameters["ownerId"].orEmpty(),
    overdue = request.queryParameters.flag("overdue"),
    archived = request.queryParameters.flag("archived") ?: false,
    year = request.queryParameters.year(),
    q = request.queryParameters["q"].orEmpty(),
    sort = request.queryParameters["sort"] ?: "-updatedAt",
)

private fun ApplicationCall.hardDelete(): Boolean {
    val raw = request.queryParameters["hard"] ?: return false
    return raw.toBooleanStrictOrNull() ?: badParameter("hard")
}

private suspend fun ApplicationCall.createEventRequest(): CreateEventFromContractRequest {
    val text = receiveText()
    if (text.isBlank()) return CreateEventFromContractRequest()
    return decodeJson(text)
}

private fun badParameter(field: String): Nothing = throw AppException(
    HttpStatusCode.BadRequest,
    ErrorCodes.INVALID_PARAMETER,
    "Invalid parameter.",
    mapOf(field to "invalid"),
)

fun Route.registerContractRoutes(contracts: ContractService) {
    authenticate(AUTH_JWT_PROVIDER) {
        route("/contracts") {
            get {
                call.requireRole(BOARD, ADMIN)
                call.respond(contracts.list(call.contractFilter()))
            }
            get("/summary") {
                call.requireRole(BOARD, ADMIN)
                call.respond(contracts.summary(call.request.queryParameters.year()))
            }
            post {
                call.requireRole(BOARD, ADMIN)
                val created = contracts.create(decodeJson<ContractCreate>(call.receiveText()))
                call.response.header(HttpHeaders.Location, "/api/v1/contracts/${created.id}")
                call.respond(HttpStatusCode.Created, created)
            }
            get("/{id}") {
                call.requireRole(BOARD, ADMIN)
                call.respond(contracts.get(call.contractId))
            }
            patch("/{id}") {
                call.requireRole(BOARD, ADMIN)
                call.respond(contracts.patch(call.contractId, decodeJson<ContractPatch>(call.receiveText())))
            }
            delete("/{id}") {
                val role = call.requireRole(BOARD, ADMIN).role
                val hard = call.hardDelete()
                if (hard && role != ADMIN) forbidden()
                if (hard) contracts.hardDelete(call.contractId) else contracts.archive(call.contractId)
                call.respond(HttpStatusCode.NoContent)
            }
            post("/{id}/advance") {
                call.requireRole(BOARD, ADMIN)
                val body = decodeJson<AdvanceContractRequest>(call.receiveText())
                call.respond(contracts.advance(call.contractId, body.version))
            }
            post("/{id}/create-event") {
                call.requireRole(BOARD, ADMIN)
                call.respond(contracts.createEvent(call.contractId, call.createEventRequest()))
            }
        }
    }
}
