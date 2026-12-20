package com.bitdesal.tabala.feature.contracts

import com.bitdesal.tabala.api.Permission
import com.bitdesal.tabala.api.client.ContractQuery
import com.bitdesal.tabala.model.Contract
import com.bitdesal.tabala.model.ContractCreate
import com.bitdesal.tabala.model.ContractSummary
import com.bitdesal.tabala.model.CreateEventFromContractRequest
import com.bitdesal.tabala.model.CreateEventFromContractResponse
import com.bitdesal.tabala.model.DipuCatalogSummary
import com.bitdesal.tabala.model.Event
import com.bitdesal.tabala.model.enums.ContractStatus
import com.bitdesal.tabala.model.enums.ContractType
import com.bitdesal.tabala.model.enums.EventCategory
import com.bitdesal.tabala.model.enums.EventStatus
import com.bitdesal.tabala.model.enums.EventType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class ContractsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val now = Instant.parse("2026-06-15T10:00:00Z")

    @BeforeTest
    fun setup() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `dipu confirmation is requested when confirmed meets the limit`() = runTest(dispatcher) {
        val repo = FakeContractsRepository(dipuConfirmed = 5, dipuLimit = 5)
        val contract = contract(status = ContractStatus.NEGOTIATING, type = ContractType.DIPU_CATALOG)
        repo.contracts = listOf(contract)
        val vm = ContractsViewModel(repo, setOf(Permission.CONTRACTS_WRITE), today = { LocalDate.parse("2026-06-15") })
        advanceUntilIdle()

        vm.advance(contract)
        advanceUntilIdle()
        assertIs<ContractPrompt.DipuConfirm>(vm.state.value.prompt)
        assertEquals(0, repo.advances)

        vm.confirmDipu()
        advanceUntilIdle()
        assertNull(vm.state.value.prompt)
        assertEquals(1, repo.advances)
        assertEquals(ContractStatus.CONFIRMED, vm.state.value.contracts.single().status)
    }

    @Test
    fun `create event opens a date prompt when performanceDate is missing`() = runTest(dispatcher) {
        val repo = FakeContractsRepository(dipuConfirmed = 0, dipuLimit = 5)
        val undated = contract(performanceDate = null)
        val dated = contract(id = "dated", performanceDate = Instant.parse("2026-08-01T10:00:00Z"))
        repo.contracts = listOf(undated, dated)
        val vm = ContractsViewModel(repo, setOf(Permission.CONTRACTS_WRITE), today = { LocalDate.parse("2026-06-15") })
        advanceUntilIdle()

        vm.createEvent(undated)
        advanceUntilIdle()
        assertEquals(ContractPrompt.EventDate(undated.id), vm.state.value.prompt)
        assertEquals(0, repo.eventCalls)

        val chosen = Instant.parse("2026-09-01T18:00:00Z")
        vm.submitEventDate(undated.id, chosen, endDate = null, allDay = true)
        advanceUntilIdle()
        assertNull(vm.state.value.prompt)
        assertEquals(1, repo.eventCalls)
        assertEquals(chosen, repo.lastEventRequest?.date)
        assertEquals(true, repo.lastEventRequest?.allDay)

        vm.createEvent(dated)
        advanceUntilIdle()
        assertEquals(2, repo.eventCalls)
        assertNull(repo.lastEventRequest?.date)
    }

    private fun contract(
        id: String = "c1",
        type: ContractType = ContractType.DIRECT,
        status: ContractStatus = ContractStatus.TO_CONTACT,
        performanceDate: Instant? = null,
    ) = Contract(
        id = id,
        title = "Actuació",
        type = type,
        status = status,
        performanceDate = performanceDate,
        version = 1,
        createdAt = now,
        updatedAt = now,
    )

    private class FakeContractsRepository(
        private val dipuConfirmed: Int,
        private val dipuLimit: Int,
    ) : ContractsRepository {
        var contracts: List<Contract> = emptyList()
        var advances: Int = 0
        var eventCalls: Int = 0
        var lastEventRequest: CreateEventFromContractRequest? = null

        override suspend fun list(query: ContractQuery): List<Contract> = contracts

        override suspend fun summary(year: Int): ContractSummary = emptyContractSummary(dipuLimit).copy(
            dipuCatalog = DipuCatalogSummary(confirmed = dipuConfirmed, limit = dipuLimit, total = dipuConfirmed),
        )

        override suspend fun get(id: String): Contract = contracts.first { it.id == id }

        override suspend fun save(original: Contract?, input: ContractCreate): Contract = contracts.first()

        override suspend fun advance(contract: Contract): Contract {
            advances++
            val next = nextContractStatus(contract.status) ?: contract.status
            val updated = contract.copy(status = next, version = contract.version + 1)
            contracts = contracts.map { if (it.id == contract.id) updated else it }
            return updated
        }

        override suspend fun createEvent(id: String, request: CreateEventFromContractRequest): CreateEventFromContractResponse {
            eventCalls++
            lastEventRequest = request
            val event = Event(
                id = "event-$id",
                name = "Actuació",
                date = request.date ?: Instant.parse("2026-08-01T10:00:00Z"),
                allDay = request.allDay ?: false,
                type = EventType.ACTUACIO,
                category = EventCategory.ACTUACIO,
                status = EventStatus.PLANNED,
                contractId = id,
                version = 1,
                createdAt = Instant.parse("2026-06-15T10:00:00Z"),
                updatedAt = Instant.parse("2026-06-15T10:00:00Z"),
            )
            contracts = contracts.map { if (it.id == id) it.copy(eventId = event.id, version = it.version + 1) else it }
            return CreateEventFromContractResponse(contracts.first { it.id == id }, event)
        }

        override suspend fun archive(id: String) = Unit
        override suspend fun hardDelete(id: String) = Unit
    }
}
