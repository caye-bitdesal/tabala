package com.bitdesal.tabala.api.client

import com.bitdesal.tabala.model.Area
import com.bitdesal.tabala.model.AreaCreate
import com.bitdesal.tabala.model.AreaPatch
import com.bitdesal.tabala.model.OrgChartResponse
import com.bitdesal.tabala.model.OrgRole
import com.bitdesal.tabala.model.OrgRoleCreate
import com.bitdesal.tabala.model.OrgRoleHoldersUpdate
import com.bitdesal.tabala.model.OrgRolePatch
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart

private const val ORG_CHART = "/api/v1/org-chart"
private const val AREAS = "/api/v1/areas"
private const val ORG_ROLES = "/api/v1/org-roles"

private fun areaPath(id: String) = "$AREAS/${id.encodeURLPathPart()}"
private fun rolePath(id: String) = "$ORG_ROLES/${id.encodeURLPathPart()}"

private suspend inline fun <reified T, reified B> MuixerangaApi.sendOrg(path: String, verb: HttpMethod, body: B): T =
    decodeOrThrow(
        httpClient.request(endpointUrl(path)) {
            method = verb
            applyBearerAuth()
            contentType(ContentType.Application.Json)
            setBody(body)
        },
    )

suspend fun MuixerangaApi.getOrgChart(): OrgChartResponse =
    decodeOrThrow(httpClient.get(endpointUrl(ORG_CHART)) { applyBearerAuth() })

suspend fun MuixerangaApi.listAreas(): List<Area> =
    decodeOrThrow(httpClient.get(endpointUrl(AREAS)) { applyBearerAuth() })

suspend fun MuixerangaApi.createArea(input: AreaCreate): Area =
    sendOrg(AREAS, HttpMethod.Post, input)

suspend fun MuixerangaApi.patchArea(id: String, patch: AreaPatch): Area =
    sendOrg(areaPath(id), HttpMethod.Patch, patch)

suspend fun MuixerangaApi.deleteArea(id: String) {
    ensureSuccess(httpClient.delete(endpointUrl(areaPath(id))) { applyBearerAuth() })
}

suspend fun MuixerangaApi.listOrgRoles(areaId: String? = null): List<OrgRole> =
    decodeOrThrow(
        httpClient.get(endpointUrl(ORG_ROLES)) {
            applyBearerAuth()
            areaId?.takeIf { it.isNotBlank() }?.let { parameter("areaId", it) }
        },
    )

suspend fun MuixerangaApi.createOrgRole(input: OrgRoleCreate): OrgRole =
    sendOrg(ORG_ROLES, HttpMethod.Post, input)

suspend fun MuixerangaApi.patchOrgRole(id: String, patch: OrgRolePatch): OrgRole =
    sendOrg(rolePath(id), HttpMethod.Patch, patch)

suspend fun MuixerangaApi.deleteOrgRole(id: String) {
    ensureSuccess(httpClient.delete(endpointUrl(rolePath(id))) { applyBearerAuth() })
}

suspend fun MuixerangaApi.replaceOrgRoleHolders(id: String, update: OrgRoleHoldersUpdate): OrgRole =
    sendOrg("${rolePath(id)}/holders", HttpMethod.Put, update)
