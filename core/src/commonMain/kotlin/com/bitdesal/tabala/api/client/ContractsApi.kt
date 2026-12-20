package com.bitdesal.tabala.api.client

import com.bitdesal.tabala.api.PagedResponse
import com.bitdesal.tabala.model.AdvanceContractRequest
import com.bitdesal.tabala.model.Contract
import com.bitdesal.tabala.model.ContractCreate
import com.bitdesal.tabala.model.ContractPatch
import com.bitdesal.tabala.model.ContractSummary
import com.bitdesal.tabala.model.CreateEventFromContractRequest
import com.bitdesal.tabala.model.CreateEventFromContractResponse
import com.bitdesal.tabala.model.enums.ContractStatus
import com.bitdesal.tabala.model.enums.ContractType
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart

private const val CONTRACTS = "/api/v1/contracts"
private fun contractPath(id: String) = "$CONTRACTS/${id.encodeURLPathPart()}"

data class ContractQuery(
    val page: Int = 1,
    val perPage: Int = 50,
    val type: ContractType? = null,
    val statuses: List<ContractStatus> = emptyList(),
    val ownerId: String? = null,
    val overdue: Boolean? = null,
    val archived: Boolean? = null,
    val year: Int? = null,
    val q: String? = null,
    val sort: String = "-updatedAt",
)

suspend fun MuixerangaApi.listContracts(query: ContractQuery = ContractQuery()): PagedResponse<Contract> =
    decodeOrThrow(httpClient.get(endpointUrl(CONTRACTS)) {
        applyBearerAuth()
        parameter("page", query.page)
        parameter("perPage", query.perPage)
        query.type?.let { parameter("type", it.name.lowercase()) }
        query.statuses.takeIf { it.isNotEmpty() }?.let { statuses ->
            parameter("status", statuses.joinToString(",") { it.name.lowercase() })
        }
        query.ownerId?.takeIf { it.isNotBlank() }?.let { parameter("ownerId", it) }
        query.overdue?.let { parameter("overdue", it) }
        query.archived?.let { parameter("archived", it) }
        query.year?.let { parameter("year", it) }
        query.q?.trim()?.takeIf { it.isNotEmpty() }?.let { parameter("q", it) }
        parameter("sort", query.sort)
    })

suspend fun MuixerangaApi.contractsSummary(year: Int? = null): ContractSummary =
    decodeOrThrow(httpClient.get(endpointUrl("$CONTRACTS/summary")) {
        applyBearerAuth()
        year?.let { parameter("year", it) }
    })

suspend fun MuixerangaApi.getContract(id: String): Contract =
    decodeOrThrow(httpClient.get(endpointUrl(contractPath(id))) { applyBearerAuth() })

suspend fun MuixerangaApi.createContract(input: ContractCreate): Contract =
    sendContract(CONTRACTS, HttpMethod.Post, input)

suspend fun MuixerangaApi.patchContract(id: String, patch: ContractPatch): Contract =
    sendContract(contractPath(id), HttpMethod.Patch, patch)

suspend fun MuixerangaApi.deleteContract(id: String, hard: Boolean = false) {
    val response = httpClient.delete(endpointUrl(contractPath(id))) {
        applyBearerAuth()
        if (hard) parameter("hard", true)
    }
    ensureSuccess(response)
}

suspend fun MuixerangaApi.advanceContract(id: String, version: Int): Contract =
    sendContract("${contractPath(id)}/advance", HttpMethod.Post, AdvanceContractRequest(version))

suspend fun MuixerangaApi.createEventFromContract(
    id: String,
    request: CreateEventFromContractRequest = CreateEventFromContractRequest(),
): CreateEventFromContractResponse = decodeOrThrow(httpClient.request(endpointUrl("${contractPath(id)}/create-event")) {
    method = HttpMethod.Post
    applyBearerAuth()
    contentType(ContentType.Application.Json)
    setBody(request)
})

private suspend inline fun <reified T> MuixerangaApi.sendContract(path: String, verb: HttpMethod, input: T): Contract =
    decodeOrThrow(httpClient.request(endpointUrl(path)) {
        method = verb
        applyBearerAuth()
        contentType(ContentType.Application.Json)
        setBody(input)
    })
