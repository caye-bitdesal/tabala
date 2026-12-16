package com.bitdesal.tabala.api.client

import com.bitdesal.tabala.api.PagedResponse
import com.bitdesal.tabala.model.*
import com.bitdesal.tabala.model.enums.MemberStatus
import com.bitdesal.tabala.model.enums.MembershipType
import io.ktor.client.request.*
import io.ktor.http.*
import kotlinx.serialization.json.JsonObject

private const val USERS = "/api/v1/users"
private fun member(id: String) = "$USERS/${id.encodeURLPathPart()}"

data class UsersQuery(
    val page: Int = 1, val perPage: Int = 50, val status: MemberStatus? = null,
    val membershipType: MembershipType? = null, val isMinor: Boolean? = null, val hasAccount: Boolean? = null,
    val orgRoleId: String? = null, val areaId: String? = null, val q: String? = null, val sort: String = "name",
)

private suspend inline fun <reified T> MuixerangaApi.directory(query: UsersQuery): PagedResponse<T> =
    decodeOrThrow(httpClient.get(endpointUrl(USERS)) {
        applyBearerAuth()
        parameter("page", query.page)
        parameter("perPage", query.perPage)
        parameter("status", query.status?.name?.lowercase())
        parameter("membershipType", query.membershipType?.name?.lowercase())
        parameter("isMinor", query.isMinor)
        parameter("hasAccount", query.hasAccount)
        parameter("orgRoleId", query.orgRoleId)
        parameter("areaId", query.areaId)
        parameter("q", query.q?.trim()?.takeIf { it.isNotEmpty() })
        parameter("sort", query.sort)
    })

suspend fun MuixerangaApi.staffUsers(query: UsersQuery) = directory<UserStaff>(query)
suspend fun MuixerangaApi.boardUsers(query: UsersQuery) = directory<UserBoard>(query)
suspend fun MuixerangaApi.staffUser(id: String): UserStaff =
    decodeOrThrow(httpClient.get(endpointUrl(member(id))) { applyBearerAuth() })
suspend fun MuixerangaApi.boardUser(id: String): UserBoard =
    decodeOrThrow(httpClient.get(endpointUrl(member(id))) { applyBearerAuth() })

private suspend inline fun <reified T> MuixerangaApi.send(path: String, verb: HttpMethod, input: T) =
    httpClient.request(endpointUrl(path)) {
        method = verb
        applyBearerAuth()
        contentType(ContentType.Application.Json)
        setBody(input)
    }

suspend fun MuixerangaApi.createUser(input: UserCreate): UserBoard = decodeOrThrow(send(USERS, HttpMethod.Post, input))
suspend fun MuixerangaApi.patchUser(id: String, patch: JsonObject): UserBoard =
    decodeOrThrow(send(member(id), HttpMethod.Patch, patch))
suspend fun MuixerangaApi.deleteUser(id: String, hard: Boolean = false) =
    ensureSuccess(httpClient.delete(endpointUrl(member(id))) {
        applyBearerAuth()
        if (hard) parameter("hard", true)
    })

suspend fun MuixerangaApi.inviteUser(id: String, input: AccountCreate): UserAccount =
    decodeOrThrow(send("${member(id)}/account", HttpMethod.Post, input))
suspend fun MuixerangaApi.patchAccount(id: String, input: AccountPatch): UserAccount =
    decodeOrThrow(send("${member(id)}/account", HttpMethod.Patch, input))
suspend fun MuixerangaApi.anonymizeUser(id: String) =
    ensureSuccess(send("${member(id)}/anonymize", HttpMethod.Post, AnonymizeRequest(true)))

private suspend fun MuixerangaApi.removePart(id: String, path: String) =
    ensureSuccess(httpClient.delete(endpointUrl("${member(id)}/$path")) { applyBearerAuth() })
suspend fun MuixerangaApi.unlinkGoogle(id: String) = removePart(id, "account/google")
suspend fun MuixerangaApi.deleteAccount(id: String) = removePart(id, "account")
suspend fun MuixerangaApi.deleteUserAvatar(id: String) = removePart(id, "avatar")
suspend fun MuixerangaApi.uploadUserAvatar(id: String, bytes: ByteArray, filename: String, type: String) =
    uploadAvatar("${member(id)}/avatar", bytes, filename, type)

suspend fun MuixerangaApi.avatarBytes(file: FileRef, thumbnail: Boolean): ByteArray {
    val url = if (thumbnail) file.thumbUrl ?: file.url else file.url
    // Build against the configured API origin, never attach credentials to an arbitrary file URL.
    val path = Url(url).encodedPath
    require(path.startsWith("/api/v1/files/${file.id.encodeURLPathPart()}/"))
    return decodeOrThrow(httpClient.get(endpointUrl(path)) { applyBearerAuth() })
}
