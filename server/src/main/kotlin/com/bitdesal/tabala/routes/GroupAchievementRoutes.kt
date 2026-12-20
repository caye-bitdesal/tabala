package com.bitdesal.tabala.routes

import com.bitdesal.tabala.auth.AUTH_JWT_PROVIDER
import com.bitdesal.tabala.auth.requireRole
import com.bitdesal.tabala.groups.AchievementListFilter
import com.bitdesal.tabala.groups.AchievementService
import com.bitdesal.tabala.groups.GroupListFilter
import com.bitdesal.tabala.groups.GroupService
import com.bitdesal.tabala.http.RateLimitScope
import com.bitdesal.tabala.http.TokenBucketStore
import com.bitdesal.tabala.http.withRateLimit
import com.bitdesal.tabala.model.AchievementCreate
import com.bitdesal.tabala.model.AchievementPatch
import com.bitdesal.tabala.model.FileRef
import com.bitdesal.tabala.model.GroupCreate
import com.bitdesal.tabala.model.GroupPatch
import com.bitdesal.tabala.model.enums.AccountRole.ADMIN
import com.bitdesal.tabala.model.enums.AccountRole.BOARD
import com.bitdesal.tabala.model.enums.AccountRole.MEMBER
import com.bitdesal.tabala.model.enums.AccountRole.TECHNICAL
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

private val READERS = arrayOf(MEMBER, TECHNICAL, BOARD, ADMIN)
private val GROUP_WRITERS = arrayOf(BOARD, ADMIN)
private val ACHIEVEMENT_WRITERS = arrayOf(TECHNICAL, BOARD, ADMIN)

private const val PUBLIC_CACHE = "public, max-age=300"

private val ApplicationCall.resourceId get() = parameters["id"] ?: missing()

private suspend inline fun <reified T> ApplicationCall.decode(): T = try {
    receive<T>()
} catch (_: SerializationException) {
    invalid()
}

private fun Parameters.number(key: String, default: Int): Int =
    get(key)?.let { it.toIntOrNull() ?: invalid(mapOf(key to "invalid")) } ?: default

private fun Parameters.optionalYear(): Int? {
    val raw = get("year") ?: return null
    return raw.toIntOrNull() ?: invalid(mapOf("year" to "invalid"))
}

private fun ApplicationCall.groupFilter() = GroupListFilter(
    page = request.queryParameters.number("page", 1),
    perPage = request.queryParameters.number("perPage", 50),
)

private fun ApplicationCall.achievementFilter() = AchievementListFilter(
    page = request.queryParameters.number("page", 1),
    perPage = request.queryParameters.number("perPage", 50),
    groupId = request.queryParameters["groupId"].orEmpty(),
    year = request.queryParameters.optionalYear(),
    sort = request.queryParameters["sort"] ?: "-year",
)

internal suspend fun ApplicationCall.receiveImage(store: suspend (PartData.FileItem) -> FileRef): FileRef {
    if (!request.contentType().match(ContentType.MultiPart.FormData)) invalid()
    var ref: FileRef? = null
    receiveMultipart().forEachPart { part ->
        try {
            if (ref == null && part is PartData.FileItem && part.name == "file") {
                ref = store(part)
            }
        } finally {
            part.release()
        }
    }
    return ref ?: invalid()
}

fun Route.registerPublicGroups(groups: GroupService, achievements: AchievementService) {
    get("/groups") {
        call.response.header(HttpHeaders.CacheControl, PUBLIC_CACHE)
        call.respond(groups.listPublic(call.groupFilter()))
    }
    get("/groups/{id}") {
        call.response.header(HttpHeaders.CacheControl, PUBLIC_CACHE)
        call.respond(groups.getPublic(call.resourceId))
    }
    get("/achievements") {
        call.response.header(HttpHeaders.CacheControl, PUBLIC_CACHE)
        call.respond(achievements.listPublic(call.achievementFilter()))
    }
}

fun Route.registerGroupAchievementRoutes(
    groups: GroupService,
    achievements: AchievementService,
    limits: TokenBucketStore,
    enabled: Boolean,
) {
    authenticate(AUTH_JWT_PROVIDER) {
        route("/groups") {
            get {
                call.requireRole(*READERS)
                call.respond(groups.list(call.groupFilter()))
            }
            post {
                call.requireRole(*GROUP_WRITERS)
                val created = groups.create(call.decode<GroupCreate>())
                call.response.header(HttpHeaders.Location, "/api/v1/groups/${created.id}")
                call.respond(HttpStatusCode.Created, created)
            }
            get("/{id}") {
                call.requireRole(*READERS)
                call.respond(groups.get(call.resourceId))
            }
            patch("/{id}") {
                call.requireRole(*GROUP_WRITERS)
                call.respond(groups.patch(call.resourceId, call.decode<GroupPatch>()))
            }
            delete("/{id}") {
                call.requireRole(*GROUP_WRITERS)
                groups.delete(call.resourceId)
                call.respond(HttpStatusCode.NoContent)
            }
            route("/{id}/logo") {
                withRateLimit(RateLimitScope.UPLOAD, limits, enabled) {
                    put {
                        call.requireRole(*GROUP_WRITERS)
                        call.respond(call.receiveImage { groups.uploadLogo(call.resourceId, it) })
                    }
                }
                delete {
                    call.requireRole(*GROUP_WRITERS)
                    groups.deleteLogo(call.resourceId)
                    call.respond(HttpStatusCode.NoContent)
                }
            }
            route("/{id}/image") {
                withRateLimit(RateLimitScope.UPLOAD, limits, enabled) {
                    put {
                        call.requireRole(*GROUP_WRITERS)
                        call.respond(call.receiveImage { groups.uploadImage(call.resourceId, it) })
                    }
                }
                delete {
                    call.requireRole(*GROUP_WRITERS)
                    groups.deleteImage(call.resourceId)
                    call.respond(HttpStatusCode.NoContent)
                }
            }
        }
        route("/achievements") {
            get {
                call.requireRole(*READERS)
                call.respond(achievements.list(call.achievementFilter()))
            }
            post {
                call.requireRole(*ACHIEVEMENT_WRITERS)
                val created = achievements.create(call.decode<AchievementCreate>())
                call.response.header(HttpHeaders.Location, "/api/v1/achievements/${created.id}")
                call.respond(HttpStatusCode.Created, created)
            }
            get("/{id}") {
                call.requireRole(*READERS)
                call.respond(achievements.get(call.resourceId))
            }
            patch("/{id}") {
                call.requireRole(*ACHIEVEMENT_WRITERS)
                call.respond(achievements.patch(call.resourceId, call.decode<AchievementPatch>()))
            }
            delete("/{id}") {
                call.requireRole(*ACHIEVEMENT_WRITERS)
                achievements.delete(call.resourceId)
                call.respond(HttpStatusCode.NoContent)
            }
            route("/{id}/logo") {
                withRateLimit(RateLimitScope.UPLOAD, limits, enabled) {
                    put {
                        call.requireRole(*ACHIEVEMENT_WRITERS)
                        call.respond(call.receiveImage { achievements.uploadLogo(call.resourceId, it) })
                    }
                }
                delete {
                    call.requireRole(*ACHIEVEMENT_WRITERS)
                    achievements.deleteLogo(call.resourceId)
                    call.respond(HttpStatusCode.NoContent)
                }
            }
        }
    }
}
