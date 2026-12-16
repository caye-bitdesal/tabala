package com.bitdesal.tabala.api.client

import com.bitdesal.tabala.model.Event
import com.bitdesal.tabala.model.EventCreate
import com.bitdesal.tabala.model.EventMember
import com.bitdesal.tabala.model.EventPatch
import com.bitdesal.tabala.model.FileRef
import com.bitdesal.tabala.model.enums.EventCategory
import com.bitdesal.tabala.model.enums.EventStatus
import io.ktor.client.call.body
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import kotlinx.datetime.LocalDate

private const val EVENTS = "/api/v1/events"
private fun event(id: String) = "$EVENTS/${id.encodeURLPathPart()}"

data class EventsQuery(
    val from: LocalDate? = null,
    val to: LocalDate? = null,
    val categories: List<EventCategory> = emptyList(),
    val status: EventStatus? = null,
    val published: Boolean? = null,
    val ownerId: String? = null,
    val sort: String = "date",
)

data class EventUploadFile(
    val bytes: ByteArray,
    val filename: String,
    val contentType: String,
)

private fun HttpRequestBuilder.applyEventsQuery(query: EventsQuery) {
    query.from?.let { parameter("from", it.toString()) }
    query.to?.let { parameter("to", it.toString()) }
    if (query.categories.isNotEmpty()) {
        parameter("category", query.categories.joinToString(",") { it.name.lowercase() })
    }
    query.status?.let { parameter("status", it.name.lowercase()) }
    query.published?.let { parameter("published", it) }
    query.ownerId?.takeIf { it.isNotBlank() }?.let { parameter("ownerId", it) }
    parameter("sort", query.sort)
}

private suspend inline fun <reified T> MuixerangaApi.sendEvent(path: String, verb: HttpMethod, input: T) =
    httpClient.request(endpointUrl(path)) {
        method = verb
        applyBearerAuth()
        contentType(ContentType.Application.Json)
        setBody(input)
    }

suspend fun MuixerangaApi.listEventsStaff(query: EventsQuery): List<Event> =
    decodeOrThrow(httpClient.get(endpointUrl(EVENTS)) {
        applyBearerAuth()
        applyEventsQuery(query)
    })

suspend fun MuixerangaApi.listEventsMember(query: EventsQuery): List<EventMember> =
    decodeOrThrow(httpClient.get(endpointUrl(EVENTS)) {
        applyBearerAuth()
        applyEventsQuery(query)
    })

suspend fun MuixerangaApi.getEventStaff(id: String): Event =
    decodeOrThrow(httpClient.get(endpointUrl(event(id))) { applyBearerAuth() })

suspend fun MuixerangaApi.getEventMember(id: String): EventMember =
    decodeOrThrow(httpClient.get(endpointUrl(event(id))) { applyBearerAuth() })

suspend fun MuixerangaApi.createEvent(input: EventCreate): Event =
    decodeOrThrow(sendEvent(EVENTS, HttpMethod.Post, input))

suspend fun MuixerangaApi.patchEvent(id: String, patch: EventPatch): Event =
    decodeOrThrow(sendEvent(event(id), HttpMethod.Patch, patch))

suspend fun MuixerangaApi.deleteEvent(id: String) =
    ensureSuccess(httpClient.delete(endpointUrl(event(id))) { applyBearerAuth() })

suspend fun MuixerangaApi.uploadEventImage(id: String, bytes: ByteArray, filename: String, type: String): FileRef =
    uploadAvatar("${event(id)}/image", bytes, filename, type)

suspend fun MuixerangaApi.deleteEventImage(id: String) =
    ensureSuccess(httpClient.delete(endpointUrl("${event(id)}/image")) { applyBearerAuth() })

suspend fun MuixerangaApi.uploadEventGallery(id: String, files: List<EventUploadFile>): List<FileRef> {
    val response = httpClient.post(endpointUrl("${event(id)}/gallery")) {
        applyBearerAuth()
        setBody(
            MultiPartFormDataContent(
                formData {
                    files.forEach { file ->
                        val safeFilename = file.filename
                            .replace("\"", "_")
                            .replace("\r", "")
                            .replace("\n", "")
                            .ifBlank { "image.bin" }
                        append(
                            key = "file",
                            value = file.bytes,
                            headers = Headers.build {
                                append(HttpHeaders.ContentType, file.contentType)
                                append(HttpHeaders.ContentDisposition, "filename=\"$safeFilename\"")
                            },
                        )
                    }
                },
            ),
        )
    }
    return decodeOrThrow(response)
}

suspend fun MuixerangaApi.deleteEventGalleryImage(eventId: String, fileId: String) =
    ensureSuccess(httpClient.delete(endpointUrl("${event(eventId)}/gallery/${fileId.encodeURLPathPart()}")) {
        applyBearerAuth()
    })

suspend fun MuixerangaApi.exportEvents(query: EventsQuery, format: String): ByteArray {
    val response = httpClient.get(endpointUrl("$EVENTS/export")) {
        applyBearerAuth()
        applyEventsQuery(query)
        parameter("format", format)
    }
    ensureSuccess(response)
    return response.body()
}