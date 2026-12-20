package com.bitdesal.tabala.api.client

import com.bitdesal.tabala.api.PagedResponse
import com.bitdesal.tabala.model.Achievement
import com.bitdesal.tabala.model.AchievementCreate
import com.bitdesal.tabala.model.AchievementPatch
import com.bitdesal.tabala.model.AchievementPublic
import com.bitdesal.tabala.model.FileRef
import com.bitdesal.tabala.model.Group
import com.bitdesal.tabala.model.GroupCreate
import com.bitdesal.tabala.model.GroupPatch
import com.bitdesal.tabala.model.GroupPublic
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart

private const val GROUPS = "/api/v1/groups"
private const val ACHIEVEMENTS = "/api/v1/achievements"
private const val PUBLIC_GROUPS = "/api/v1/public/groups"
private const val PUBLIC_ACHIEVEMENTS = "/api/v1/public/achievements"

private fun groupPath(id: String) = "$GROUPS/${id.encodeURLPathPart()}"
private fun achievementPath(id: String) = "$ACHIEVEMENTS/${id.encodeURLPathPart()}"
private fun publicGroupPath(id: String) = "$PUBLIC_GROUPS/${id.encodeURLPathPart()}"

data class GroupQuery(
    val page: Int = 1,
    val perPage: Int = 50,
)

data class AchievementQuery(
    val page: Int = 1,
    val perPage: Int = 50,
    val groupId: String? = null,
    val year: Int? = null,
    val sort: String = "-year",
)

suspend fun MuixerangaApi.listGroups(query: GroupQuery = GroupQuery()): PagedResponse<Group> =
    decodeOrThrow(httpClient.get(endpointUrl(GROUPS)) {
        applyBearerAuth()
        parameter("page", query.page)
        parameter("perPage", query.perPage)
    })

suspend fun MuixerangaApi.getGroup(id: String): Group =
    decodeOrThrow(httpClient.get(endpointUrl(groupPath(id))) { applyBearerAuth() })

suspend fun MuixerangaApi.createGroup(input: GroupCreate): Group =
    sendGroup(GROUPS, HttpMethod.Post, input)

suspend fun MuixerangaApi.patchGroup(id: String, patch: GroupPatch): Group =
    sendGroup(groupPath(id), HttpMethod.Patch, patch)

suspend fun MuixerangaApi.deleteGroup(id: String) {
    ensureSuccess(httpClient.delete(endpointUrl(groupPath(id))) { applyBearerAuth() })
}

suspend fun MuixerangaApi.uploadGroupLogo(id: String, bytes: ByteArray, filename: String, type: String): FileRef =
    uploadAvatar("${groupPath(id)}/logo", bytes, filename, type)

suspend fun MuixerangaApi.deleteGroupLogo(id: String) {
    ensureSuccess(httpClient.delete(endpointUrl("${groupPath(id)}/logo")) { applyBearerAuth() })
}

suspend fun MuixerangaApi.uploadGroupImage(id: String, bytes: ByteArray, filename: String, type: String): FileRef =
    uploadAvatar("${groupPath(id)}/image", bytes, filename, type)

suspend fun MuixerangaApi.deleteGroupImage(id: String) {
    ensureSuccess(httpClient.delete(endpointUrl("${groupPath(id)}/image")) { applyBearerAuth() })
}

suspend fun MuixerangaApi.listAchievements(query: AchievementQuery = AchievementQuery()): PagedResponse<Achievement> =
    decodeOrThrow(httpClient.get(endpointUrl(ACHIEVEMENTS)) {
        applyBearerAuth()
        applyAchievementQuery(query)
    })

suspend fun MuixerangaApi.getAchievement(id: String): Achievement =
    decodeOrThrow(httpClient.get(endpointUrl(achievementPath(id))) { applyBearerAuth() })

suspend fun MuixerangaApi.createAchievement(input: AchievementCreate): Achievement =
    sendAchievement(ACHIEVEMENTS, HttpMethod.Post, input)

suspend fun MuixerangaApi.patchAchievement(id: String, patch: AchievementPatch): Achievement =
    sendAchievement(achievementPath(id), HttpMethod.Patch, patch)

suspend fun MuixerangaApi.deleteAchievement(id: String) {
    ensureSuccess(httpClient.delete(endpointUrl(achievementPath(id))) { applyBearerAuth() })
}

suspend fun MuixerangaApi.uploadAchievementLogo(
    id: String,
    bytes: ByteArray,
    filename: String,
    type: String,
): FileRef = uploadAvatar("${achievementPath(id)}/logo", bytes, filename, type)

suspend fun MuixerangaApi.deleteAchievementLogo(id: String) {
    ensureSuccess(httpClient.delete(endpointUrl("${achievementPath(id)}/logo")) { applyBearerAuth() })
}

suspend fun MuixerangaApi.listPublicGroups(query: GroupQuery = GroupQuery()): PagedResponse<GroupPublic> =
    decodeOrThrow(httpClient.get(endpointUrl(PUBLIC_GROUPS)) {
        parameter("page", query.page)
        parameter("perPage", query.perPage)
    })

suspend fun MuixerangaApi.getPublicGroup(id: String): GroupPublic =
    decodeOrThrow(httpClient.get(endpointUrl(publicGroupPath(id))))

suspend fun MuixerangaApi.listPublicAchievements(
    query: AchievementQuery = AchievementQuery(),
): PagedResponse<AchievementPublic> =
    decodeOrThrow(httpClient.get(endpointUrl(PUBLIC_ACHIEVEMENTS)) {
        applyAchievementQuery(query)
    })

private fun HttpRequestBuilder.applyAchievementQuery(query: AchievementQuery) {
    parameter("page", query.page)
    parameter("perPage", query.perPage)
    query.groupId?.trim()?.takeIf { it.isNotEmpty() }?.let { parameter("groupId", it) }
    query.year?.let { parameter("year", it) }
    parameter("sort", query.sort)
}

private suspend inline fun <reified T> MuixerangaApi.sendGroup(path: String, verb: HttpMethod, input: T): Group =
    decodeOrThrow(httpClient.request(endpointUrl(path)) {
        method = verb
        applyBearerAuth()
        contentType(ContentType.Application.Json)
        setBody(input)
    })

private suspend inline fun <reified T> MuixerangaApi.sendAchievement(
    path: String,
    verb: HttpMethod,
    input: T,
): Achievement = decodeOrThrow(httpClient.request(endpointUrl(path)) {
    method = verb
    applyBearerAuth()
    contentType(ContentType.Application.Json)
    setBody(input)
})
