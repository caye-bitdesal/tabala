package com.bitdesal.tabala.routes

import com.bitdesal.tabala.auth.AUTH_JWT_PROVIDER
import com.bitdesal.tabala.auth.requireRole
import com.bitdesal.tabala.http.RateLimitScope
import com.bitdesal.tabala.http.TokenBucketStore
import com.bitdesal.tabala.http.withRateLimit
import com.bitdesal.tabala.inventory.InventoryListFilter
import com.bitdesal.tabala.inventory.InventoryService
import com.bitdesal.tabala.model.FileRef
import com.bitdesal.tabala.model.InventoryAdjustRequest
import com.bitdesal.tabala.model.InventoryItemCreate
import com.bitdesal.tabala.model.InventoryItemPatch
import com.bitdesal.tabala.model.InventorySellRequest
import com.bitdesal.tabala.model.enums.AccountRole.ADMIN
import com.bitdesal.tabala.model.enums.AccountRole.BOARD
import com.bitdesal.tabala.users.forbidden
import com.bitdesal.tabala.users.invalid
import com.bitdesal.tabala.users.missing
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.request.contentType
import io.ktor.server.request.receive
import io.ktor.server.request.receiveMultipart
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

private val ApplicationCall.itemId get() = parameters["id"] ?: missing()

private suspend inline fun <reified T> ApplicationCall.decode(): T = try {
    receive<T>()
} catch (_: SerializationException) {
    invalid()
}

private fun Parameters.number(key: String, default: Int): Int =
    get(key)?.let { it.toIntOrNull() ?: invalid(mapOf(key to "invalid")) } ?: default

private fun Parameters.flag(key: String): Boolean? =
    get(key)?.let { it.toBooleanStrictOrNull() ?: invalid(mapOf(key to "invalid")) }

private fun ApplicationCall.inventoryFilter() = InventoryListFilter(
    page = request.queryParameters.number("page", 1),
    perPage = request.queryParameters.number("perPage", 50),
    category = request.queryParameters["category"].orEmpty(),
    lowStock = request.queryParameters.flag("lowStock"),
    forSale = request.queryParameters.flag("forSale"),
    archived = request.queryParameters.flag("archived") ?: false,
    q = request.queryParameters["q"].orEmpty(),
    sort = request.queryParameters["sort"] ?: "name",
)

private fun ApplicationCall.hardDelete(): Boolean {
    val raw = request.queryParameters["hard"] ?: return false
    return raw.toBooleanStrictOrNull() ?: invalid(mapOf("hard" to "invalid"))
}

fun Route.registerInventoryRoutes(inventory: InventoryService, limits: TokenBucketStore, enabled: Boolean) {
    authenticate(AUTH_JWT_PROVIDER) {
        route("/inventory-items") {
            get {
                call.requireRole(BOARD, ADMIN)
                call.respond(inventory.list(call.inventoryFilter()))
            }
            get("/summary") {
                call.requireRole(BOARD, ADMIN)
                call.respond(inventory.summary())
            }
            post {
                call.requireRole(BOARD, ADMIN)
                val created = inventory.create(call.decode<InventoryItemCreate>())
                call.response.header(HttpHeaders.Location, "/api/v1/inventory-items/${created.id}")
                call.respond(HttpStatusCode.Created, created)
            }
            get("/{id}") {
                call.requireRole(BOARD, ADMIN)
                call.respond(inventory.get(call.itemId))
            }
            patch("/{id}") {
                call.requireRole(BOARD, ADMIN)
                call.respond(inventory.patch(call.itemId, call.decode<InventoryItemPatch>()))
            }
            delete("/{id}") {
                val role = call.requireRole(BOARD, ADMIN).role
                val hard = call.hardDelete()
                if (hard && role != ADMIN) forbidden()
                if (hard) inventory.hardDelete(call.itemId) else inventory.archive(call.itemId)
                call.respond(HttpStatusCode.NoContent)
            }
            post("/{id}/adjust") {
                call.requireRole(BOARD, ADMIN)
                call.respond(inventory.adjust(call.itemId, call.decode<InventoryAdjustRequest>()))
            }
            post("/{id}/sell") {
                call.requireRole(BOARD, ADMIN)
                call.respond(inventory.sell(call.itemId, call.decode<InventorySellRequest>()))
            }
            route("/{id}/image") {
                withRateLimit(RateLimitScope.UPLOAD, limits, enabled) {
                    put {
                        call.requireRole(BOARD, ADMIN)
                        if (!call.request.contentType().match(ContentType.MultiPart.FormData)) invalid()
                        var uploaded = false
                        var ref: FileRef? = null
                        call.receiveMultipart().forEachPart { part ->
                            try {
                                if (!uploaded && part is PartData.FileItem && part.name == "file") {
                                    ref = inventory.uploadImage(call.itemId, part)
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
                    call.requireRole(BOARD, ADMIN)
                    inventory.deleteImage(call.itemId)
                    call.respond(HttpStatusCode.NoContent)
                }
            }
        }
    }
}
