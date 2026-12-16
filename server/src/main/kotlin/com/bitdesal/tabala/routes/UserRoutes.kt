package com.bitdesal.tabala.routes

import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.auth.AUTH_JWT_PROVIDER
import com.bitdesal.tabala.auth.requireAuthPrincipal
import com.bitdesal.tabala.auth.requireRole
import com.bitdesal.tabala.http.RateLimitScope
import com.bitdesal.tabala.http.TokenBucketStore
import com.bitdesal.tabala.http.withRateLimit
import com.bitdesal.tabala.model.*
import com.bitdesal.tabala.model.enums.AccountRole.*
import com.bitdesal.tabala.users.*
import io.ktor.http.*
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.request.*
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.*
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

private val ApplicationCall.userId get() = parameters["id"] ?: missing()
private fun Parameters.flag(key: String) = get(key)?.let { it.toBooleanStrictOrNull() ?: invalid() }
private fun Parameters.number(key: String, default: Int) = get(key)?.let { it.toIntOrNull() ?: invalid() } ?: default
private fun Parameters.directory() = DirectoryFilter(
    page = number("page", 1), perPage = number("perPage", 50), status = get("status").orEmpty(),
    membershipType = get("membershipType").orEmpty(), isMinor = flag("isMinor"), hasAccount = flag("hasAccount"),
    orgRoleId = get("orgRoleId").orEmpty(), areaId = get("areaId").orEmpty(), q = get("q").orEmpty(),
    sort = get("sort") ?: "name",
)

private suspend inline fun <reified T> ApplicationCall.input(): T {
    val element = receive<JsonElement>()
    return try {
        TabalaJson.decodeFromJsonElement<T>(element)
    } catch (_: SerializationException) {
        invalid()
    }
}

fun Route.registerPublicMembers(users: UserService) {
    get("/members") {
        call.response.header(HttpHeaders.CacheControl, "public, max-age=300")
        call.respond(users.publicMembers())
    }
}

fun Route.registerUserRoutes(users: UserService, accounts: AccountAdminService, limits: TokenBucketStore, enabled: Boolean) {
    authenticate(AUTH_JWT_PROVIDER) {
        route("/users") {
            get {
                val role = call.requireRole(TECHNICAL, BOARD, ADMIN).role
                val filter = call.request.queryParameters.directory()
                if (role == TECHNICAL) call.respond(users.staffPage(filter)) else call.respond(users.boardPage(filter))
            }
            get("/{id}") {
                val principal = call.requireAuthPrincipal()
                when (principal.role) {
                    MEMBER -> if (call.userId != principal.userId) missing() else forbidden()
                    TECHNICAL -> call.respond(users.staff(call.userId))
                    BOARD, ADMIN -> call.respond(users.board(call.userId))
                }
            }
            post {
                call.requireRole(BOARD, ADMIN)
                val created = users.create(call.input<UserCreate>())
                call.response.header(HttpHeaders.Location, "/api/v1/users/${created.id}")
                call.respond(HttpStatusCode.Created, created)
            }
            patch("/{id}") {
                call.requireRole(BOARD, ADMIN)
                call.respond(users.patch(call.userId, call.input<JsonObject>()))
            }
            delete("/{id}") {
                val role = call.requireRole(BOARD, ADMIN).role
                users.delete(call.userId, call.request.queryParameters.flag("hard") ?: false, role)
                call.respond(HttpStatusCode.NoContent)
            }
            route("/{id}/avatar") {
                withRateLimit(RateLimitScope.UPLOAD, limits, enabled) {
                    put {
                        call.requireRole(BOARD, ADMIN)
                        if (!call.request.contentType().match(ContentType.MultiPart.FormData)) invalid()
                        var avatar: FileRef? = null
                        call.receiveMultipart().forEachPart { part ->
                            try {
                                if (avatar == null && part is PartData.FileItem && part.name == "file") {
                                    avatar = users.uploadAvatar(call.userId, part)
                                }
                            } finally {
                                part.release()
                            }
                        }
                        call.respond(avatar ?: invalid())
                    }
                }
                delete {
                    call.requireRole(BOARD, ADMIN)
                    users.deleteAvatar(call.userId)
                    call.respond(HttpStatusCode.NoContent)
                }
            }
            route("/{id}/account") {
                post {
                    call.requireRole(ADMIN)
                    call.respond(HttpStatusCode.Created, accounts.invite(call.userId, call.input<AccountCreate>()))
                }
                patch {
                    call.requireRole(ADMIN)
                    call.respond(accounts.patch(call.userId, call.input<AccountPatch>()))
                }
                delete("/google") {
                    call.requireRole(ADMIN)
                    accounts.unlink(call.userId)
                    call.respond(HttpStatusCode.NoContent)
                }
                delete {
                    call.requireRole(ADMIN)
                    accounts.remove(call.userId)
                    call.respond(HttpStatusCode.NoContent)
                }
            }
            post("/{id}/anonymize") {
                call.requireRole(ADMIN)
                accounts.anonymize(call.userId, call.input<AnonymizeRequest>().confirm)
                call.respond(HttpStatusCode.NoContent)
            }
        }
    }
}
