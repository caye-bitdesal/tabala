package com.bitdesal.tabala.api.client

import com.bitdesal.tabala.api.PagedResponse
import com.bitdesal.tabala.model.*
import com.bitdesal.tabala.model.enums.FigureStatus
import io.ktor.client.request.*
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart

private const val FIGURES = "/api/v1/figures"
private const val TYPES = "/api/v1/position-types"
private fun figurePath(id: String) = "$FIGURES/${id.encodeURLPathPart()}"
private fun typePath(id: String) = "$TYPES/${id.encodeURLPathPart()}"

suspend fun MuixerangaApi.listFigures(
    page: Int = 1,
    perPage: Int = 50,
    status: FigureStatus? = null,
    q: String? = null,
): PagedResponse<Figure> = decodeOrThrow(httpClient.get(endpointUrl(FIGURES)) {
    applyBearerAuth()
    parameter("page", page)
    parameter("perPage", perPage)
    status?.let { parameter("status", it.name.lowercase()) }
    q?.trim()?.takeIf { it.isNotEmpty() }?.let { parameter("q", it) }
})

private suspend inline fun <reified I, reified O> MuixerangaApi.sendFigureRequest(
    path: String, verb: HttpMethod, input: I,
): O = decodeOrThrow(httpClient.request(endpointUrl(path)) {
    method = verb
    applyBearerAuth()
    contentType(ContentType.Application.Json)
    setBody(input)
})

private suspend fun MuixerangaApi.removeFigureResource(path: String) {
    ensureSuccess(httpClient.delete(endpointUrl(path)) { applyBearerAuth() })
}

suspend fun MuixerangaApi.getFigure(id: String): Figure =
    decodeOrThrow(httpClient.get(endpointUrl(figurePath(id))) { applyBearerAuth() })

suspend fun MuixerangaApi.createFigure(input: FigureCreate): Figure =
    sendFigureRequest(FIGURES, HttpMethod.Post, input)

suspend fun MuixerangaApi.patchFigure(id: String, input: FigurePatch): Figure =
    sendFigureRequest(figurePath(id), HttpMethod.Patch, input)

suspend fun MuixerangaApi.deleteFigure(id: String) = removeFigureResource(figurePath(id))

suspend fun MuixerangaApi.uploadFigureImage(id: String, bytes: ByteArray, filename: String, type: String): FileRef =
    uploadAvatar("${figurePath(id)}/image", bytes, filename, type)

suspend fun MuixerangaApi.deleteFigureImage(id: String) = removeFigureResource("${figurePath(id)}/image")

suspend fun MuixerangaApi.getFigurePositions(id: String): List<Position> =
    decodeOrThrow(httpClient.get(endpointUrl("${figurePath(id)}/positions")) { applyBearerAuth() })

suspend fun MuixerangaApi.putFigurePositions(id: String, input: PutFigurePositionsRequest): Figure =
    sendFigureRequest("${figurePath(id)}/positions", HttpMethod.Put, input)

suspend fun MuixerangaApi.listPositionTypes(): List<PositionType> =
    decodeOrThrow(httpClient.get(endpointUrl(TYPES)) { applyBearerAuth() })

suspend fun MuixerangaApi.createPositionType(input: PositionTypeCreate): PositionType =
    sendFigureRequest(TYPES, HttpMethod.Post, input)

suspend fun MuixerangaApi.patchPositionType(id: String, input: PositionTypePatch): PositionType =
    sendFigureRequest(typePath(id), HttpMethod.Patch, input)

suspend fun MuixerangaApi.deletePositionType(id: String) = removeFigureResource(typePath(id))
