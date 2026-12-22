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
private const val TEMPLATES = "/api/v1/figure-templates"
private const val LINEUPS = "/api/v1/lineups"
private const val TYPES = "/api/v1/position-types"
private fun figurePath(id: String) = "$FIGURES/${id.encodeURLPathPart()}"
private fun templatePath(id: String) = "$TEMPLATES/${id.encodeURLPathPart()}"
private fun lineupPath(id: String) = "$LINEUPS/${id.encodeURLPathPart()}"
private fun typePath(id: String) = "$TYPES/${id.encodeURLPathPart()}"
private fun eventLineupsPath(eventId: String) = "/api/v1/events/${eventId.encodeURLPathPart()}/lineups"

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

suspend fun MuixerangaApi.listFigureTemplates(
    page: Int = 1,
    perPage: Int = 50,
    q: String? = null,
): PagedResponse<FigureTemplate> = decodeOrThrow(httpClient.get(endpointUrl(TEMPLATES)) {
    applyBearerAuth()
    parameter("page", page)
    parameter("perPage", perPage)
    q?.trim()?.takeIf { it.isNotEmpty() }?.let { parameter("q", it) }
})

suspend fun MuixerangaApi.getFigureTemplate(id: String): FigureTemplate =
    decodeOrThrow(httpClient.get(endpointUrl(templatePath(id))) { applyBearerAuth() })

suspend fun MuixerangaApi.createFigureTemplate(input: FigureTemplateCreate): FigureTemplate =
    sendFigureRequest(TEMPLATES, HttpMethod.Post, input)

suspend fun MuixerangaApi.patchFigureTemplate(id: String, input: FigureTemplatePatch): FigureTemplate =
    sendFigureRequest(templatePath(id), HttpMethod.Patch, input)

suspend fun MuixerangaApi.deleteFigureTemplate(id: String) = removeFigureResource(templatePath(id))

suspend fun MuixerangaApi.uploadFigureTemplateImage(
    id: String, bytes: ByteArray, filename: String, type: String,
): FileRef = uploadAvatar("${templatePath(id)}/image", bytes, filename, type)

suspend fun MuixerangaApi.deleteFigureTemplateImage(id: String) =
    removeFigureResource("${templatePath(id)}/image")

suspend fun MuixerangaApi.getTemplateSlots(id: String): List<TemplateSlot> =
    decodeOrThrow(httpClient.get(endpointUrl("${templatePath(id)}/slots")) { applyBearerAuth() })

suspend fun MuixerangaApi.putTemplateSlots(id: String, input: PutTemplateSlotsRequest): FigureTemplate =
    sendFigureRequest("${templatePath(id)}/slots", HttpMethod.Put, input)

suspend fun MuixerangaApi.listEventLineups(eventId: String): List<Lineup> =
    decodeOrThrow(httpClient.get(endpointUrl(eventLineupsPath(eventId))) { applyBearerAuth() })

suspend fun MuixerangaApi.createEventLineup(eventId: String, input: LineupCreate): Lineup =
    sendFigureRequest(eventLineupsPath(eventId), HttpMethod.Post, input)

suspend fun MuixerangaApi.getLineup(id: String): Lineup =
    decodeOrThrow(httpClient.get(endpointUrl(lineupPath(id))) { applyBearerAuth() })

suspend fun MuixerangaApi.deleteLineup(id: String) = removeFigureResource(lineupPath(id))

suspend fun MuixerangaApi.putLineupAssignments(id: String, input: PutLineupAssignmentsRequest): Lineup =
    sendFigureRequest("${lineupPath(id)}/positions", HttpMethod.Put, input)

suspend fun MuixerangaApi.listPositionTypes(): List<PositionType> =
    decodeOrThrow(httpClient.get(endpointUrl(TYPES)) { applyBearerAuth() })

suspend fun MuixerangaApi.createPositionType(input: PositionTypeCreate): PositionType =
    sendFigureRequest(TYPES, HttpMethod.Post, input)

suspend fun MuixerangaApi.patchPositionType(id: String, input: PositionTypePatch): PositionType =
    sendFigureRequest(typePath(id), HttpMethod.Patch, input)

suspend fun MuixerangaApi.deletePositionType(id: String) = removeFigureResource(typePath(id))
