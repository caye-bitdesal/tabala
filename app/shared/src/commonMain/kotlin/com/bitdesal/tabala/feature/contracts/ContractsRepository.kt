package com.bitdesal.tabala.feature.contracts

import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.api.client.ContractQuery
import com.bitdesal.tabala.api.client.MuixerangaApi
import com.bitdesal.tabala.api.client.advanceContract
import com.bitdesal.tabala.api.client.contractsSummary
import com.bitdesal.tabala.api.client.createContract
import com.bitdesal.tabala.api.client.createEventFromContract
import com.bitdesal.tabala.api.client.deleteContract
import com.bitdesal.tabala.api.client.getContract
import com.bitdesal.tabala.api.client.listContracts
import com.bitdesal.tabala.api.client.patchContract
import com.bitdesal.tabala.model.Contract
import com.bitdesal.tabala.model.ContractCreate
import com.bitdesal.tabala.model.ContractPatch
import com.bitdesal.tabala.model.ContractSummary
import com.bitdesal.tabala.model.CreateEventFromContractRequest
import com.bitdesal.tabala.model.CreateEventFromContractResponse

private const val PAGE_SIZE = 200

interface ContractsRepository {
    suspend fun list(query: ContractQuery): List<Contract>
    suspend fun summary(year: Int): ContractSummary
    suspend fun get(id: String): Contract
    suspend fun save(original: Contract?, input: ContractCreate): Contract
    suspend fun advance(contract: Contract): Contract
    suspend fun createEvent(id: String, request: CreateEventFromContractRequest): CreateEventFromContractResponse
    suspend fun archive(id: String)
    suspend fun hardDelete(id: String)
}

class DefaultContractsRepository(
    private val api: MuixerangaApi,
) : ContractsRepository {
    override suspend fun list(query: ContractQuery): List<Contract> = buildList {
        var page = 1
        do {
            val result = api.listContracts(query.copy(page = page, perPage = PAGE_SIZE))
            addAll(result.items)
            if (result.items.isEmpty() || page >= result.totalPages) break
            page++
        } while (true)
    }

    override suspend fun summary(year: Int): ContractSummary = api.contractsSummary(year)

    override suspend fun get(id: String): Contract = api.getContract(id)

    override suspend fun save(original: Contract?, input: ContractCreate): Contract =
        if (original == null) {
            api.createContract(input)
        } else {
            api.patchContract(original.id, input.toPatch(original.version))
        }

    override suspend fun advance(contract: Contract): Contract = api.advanceContract(contract.id, contract.version)

    override suspend fun createEvent(id: String, request: CreateEventFromContractRequest): CreateEventFromContractResponse =
        api.createEventFromContract(id, request)

    override suspend fun archive(id: String) = api.deleteContract(id)

    override suspend fun hardDelete(id: String) = api.deleteContract(id, hard = true)
}

private fun <T> T?.asPatch(): PatchField<T> = if (this == null) PatchField.Null else PatchField.Value(this)

private fun ContractCreate.toPatch(version: Int) = ContractPatch(
    version = version,
    title = PatchField.Value(title),
    type = PatchField.Value(type),
    status = PatchField.Value(status),
    client = client.asPatch(),
    contact = contact.asPatch(),
    amount = amount.asPatch(),
    vatIncluded = PatchField.Value(vatIncluded),
    performanceDate = performanceDate.asPatch(),
    nextAction = nextAction.asPatch(),
    nextActionAt = nextActionAt.asPatch(),
    ownerId = ownerId.asPatch(),
    grant = grant.asPatch(),
    billing = billing.asPatch(),
    discardReason = discardReason.asPatch(),
    notes = notes.asPatch(),
)
