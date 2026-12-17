package com.bitdesal.tabala.api.client

import com.bitdesal.tabala.api.PagedResponse
import com.bitdesal.tabala.model.FileRef
import com.bitdesal.tabala.model.InventoryAdjustRequest
import com.bitdesal.tabala.model.InventoryItem
import com.bitdesal.tabala.model.InventoryItemCreate
import com.bitdesal.tabala.model.InventoryItemPatch
import com.bitdesal.tabala.model.InventorySellRequest
import com.bitdesal.tabala.model.InventorySummary
import com.bitdesal.tabala.model.enums.InventoryCategory
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart

private const val ITEMS = "/api/v1/inventory-items"
private fun itemPath(id: String) = "$ITEMS/${id.encodeURLPathPart()}"

data class InventoryQuery(
    val page: Int = 1,
    val perPage: Int = 50,
    val category: InventoryCategory? = null,
    val lowStock: Boolean? = null,
    val forSale: Boolean? = null,
    val archived: Boolean? = null,
    val q: String? = null,
    val sort: String = "name",
)

suspend fun MuixerangaApi.listInventoryItems(query: InventoryQuery = InventoryQuery()): PagedResponse<InventoryItem> =
    decodeOrThrow(httpClient.get(endpointUrl(ITEMS)) {
        applyBearerAuth()
        parameter("page", query.page)
        parameter("perPage", query.perPage)
        query.category?.let { parameter("category", it.name.lowercase()) }
        query.lowStock?.let { parameter("lowStock", it) }
        query.forSale?.let { parameter("forSale", it) }
        query.archived?.let { parameter("archived", it) }
        query.q?.trim()?.takeIf { it.isNotEmpty() }?.let { parameter("q", it) }
        parameter("sort", query.sort)
    })

suspend fun MuixerangaApi.inventorySummary(): InventorySummary =
    decodeOrThrow(httpClient.get(endpointUrl("$ITEMS/summary")) { applyBearerAuth() })

suspend fun MuixerangaApi.getInventoryItem(id: String): InventoryItem =
    decodeOrThrow(httpClient.get(endpointUrl(itemPath(id))) { applyBearerAuth() })

suspend fun MuixerangaApi.createInventoryItem(input: InventoryItemCreate): InventoryItem =
    sendInventory(ITEMS, HttpMethod.Post, input)

suspend fun MuixerangaApi.patchInventoryItem(id: String, patch: InventoryItemPatch): InventoryItem =
    sendInventory(itemPath(id), HttpMethod.Patch, patch)

suspend fun MuixerangaApi.deleteInventoryItem(id: String, hard: Boolean = false) {
    val response = httpClient.delete(endpointUrl(itemPath(id))) {
        applyBearerAuth()
        if (hard) parameter("hard", true)
    }
    ensureSuccess(response)
}

suspend fun MuixerangaApi.adjustInventoryItem(id: String, request: InventoryAdjustRequest): InventoryItem =
    sendInventory("${itemPath(id)}/adjust", HttpMethod.Post, request)

suspend fun MuixerangaApi.sellInventoryItem(id: String, request: InventorySellRequest): InventoryItem =
    sendInventory("${itemPath(id)}/sell", HttpMethod.Post, request)

suspend fun MuixerangaApi.uploadInventoryImage(id: String, bytes: ByteArray, filename: String, type: String): FileRef =
    uploadAvatar("${itemPath(id)}/image", bytes, filename, type)

suspend fun MuixerangaApi.deleteInventoryImage(id: String) {
    ensureSuccess(httpClient.delete(endpointUrl("${itemPath(id)}/image")) { applyBearerAuth() })
}

private suspend inline fun <reified T> MuixerangaApi.sendInventory(path: String, verb: HttpMethod, input: T): InventoryItem =
    decodeOrThrow(httpClient.request(endpointUrl(path)) {
        method = verb
        applyBearerAuth()
        contentType(ContentType.Application.Json)
        setBody(input)
    })
