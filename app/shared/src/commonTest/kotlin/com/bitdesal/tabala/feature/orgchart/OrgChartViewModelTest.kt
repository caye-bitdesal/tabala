package com.bitdesal.tabala.feature.orgchart

import com.bitdesal.tabala.api.ApiErrorDetail
import com.bitdesal.tabala.api.ApiErrorResponse
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.Permission
import com.bitdesal.tabala.api.client.ApiClientException
import com.bitdesal.tabala.model.Area
import com.bitdesal.tabala.model.AreaCreate
import com.bitdesal.tabala.model.AreaPatch
import com.bitdesal.tabala.model.OrgChartResponse
import com.bitdesal.tabala.model.OrgRole
import com.bitdesal.tabala.model.OrgRoleCreate
import com.bitdesal.tabala.model.OrgRoleHolder
import com.bitdesal.tabala.model.OrgRoleHoldersUpdate
import com.bitdesal.tabala.model.OrgRolePatch
import com.bitdesal.tabala.model.UserBoard
import com.bitdesal.tabala.model.enums.AreaKind
import com.bitdesal.tabala.model.enums.AreaStatus
import com.bitdesal.tabala.model.enums.MemberStatus
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class OrgChartViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val now = Instant.parse("2026-06-15T10:00:00Z")

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `summary counts person filter vacant roles and version conflict`() = runTest(dispatcher) {
        val repo = FakeOrgChartRepository(sampleChart())
        val vm = OrgChartViewModel(repo, setOf(Permission.ORG_CHART_READ, Permission.USERS_WRITE))
        advanceUntilIdle()

        val summary = vm.state.value.summary
        assertEquals(2, summary.areaCount)
        assertEquals(3, summary.roleCount)
        assertEquals(1, summary.vacantCount)
        assertEquals(1, summary.peopleWithRolesCount)

        vm.setPersonQuery("toni")
        assertEquals(OrgChartPersonMatch("Toni", listOf("Presidència", "Tresoreria")), vm.state.value.personMatch)
        assertEquals(setOf("presidencia", "tresoreria"), vm.state.value.highlightedRoleIds)

        vm.setVacantOnly(true)
        assertEquals(listOf("Secretaria"), vm.state.value.visibleAreas.flatMap { it.roles }.map { it.name })
        assertEquals(OrgChartPersonMatch("Toni", listOf("Presidència", "Tresoreria")), vm.state.value.personMatch)

        repo.failWithConflict = true
        vm.replaceHolders("presidencia", listOf("u1"))
        advanceUntilIdle()
        assertTrue(vm.state.value.conflict)
        assertEquals(OrgChartError.CONFLICT, vm.state.value.error)
    }

    @Test
    fun `write controls stay hidden without board permission`() = runTest(dispatcher) {
        val member = OrgChartViewModel(FakeOrgChartRepository(sampleChart()), setOf(Permission.ORG_CHART_READ))
        advanceUntilIdle()
        assertFalse(member.state.value.canWrite)

        member.showManageAreas(true)
        member.showCreateArea(true)
        member.editArea(sampleChart().areas.first())
        member.editRole(sampleChart().areas.first().roles.first())
        assertFalse(member.state.value.managingAreas)
        assertFalse(member.state.value.creatingArea)
        assertEquals(null, member.state.value.editingArea)
        assertEquals(null, member.state.value.editingRole)
    }

    @Test
    fun `a later candidate search wins over an in-flight query`() = runTest(dispatcher) {
        val repo = FakeOrgChartRepository(sampleChart())
        repo.members = { query: String ->
            delay(if (query == "ton") 1.seconds else 10.milliseconds)
            listOf(
                UserBoard(
                    id = query,
                    name = query,
                    status = MemberStatus.ACTIVE,
                    version = 1,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }
        val vm = OrgChartViewModel(repo, setOf(Permission.USERS_WRITE))
        advanceUntilIdle()

        vm.searchCandidates("ton")
        vm.searchCandidates("toni")
        advanceUntilIdle()

        assertEquals(listOf("toni"), vm.state.value.candidates.map { it.id })
    }

    private fun holder() = OrgRoleHolder(id = "u1", name = "Toni", nickname = "Toni")

    private fun role(id: String, name: String, holders: List<OrgRoleHolder> = emptyList()) = OrgRole(
        id = id,
        areaId = "junta",
        name = name,
        holderIds = holders.map { it.id },
        holders = holders,
        vacant = holders.isEmpty(),
        version = 1,
        createdAt = now,
        updatedAt = now,
    )

    private fun sampleChart(): OrgChartResponse {
        val toni = holder()
        val junta = Area(
            id = "junta",
            name = "Junta directiva",
            slug = "junta",
            kind = AreaKind.BOARD,
            status = AreaStatus.ACTIVE,
            roles = listOf(
                role("presidencia", "Presidència", listOf(toni)),
                role("tresoreria", "Tresoreria", listOf(toni)),
                role("secretaria", "Secretaria"),
            ),
            version = 1,
            createdAt = now,
            updatedAt = now,
        )
        val tecnica = Area(
            id = "tecnica",
            name = "Tècnica",
            slug = "tecnica",
            kind = AreaKind.AREA,
            status = AreaStatus.ACTIVE,
            version = 1,
            createdAt = now,
            updatedAt = now,
        )
        return OrgChartResponse(listOf(junta, tecnica))
    }

    private class FakeOrgChartRepository(private val chart: OrgChartResponse) : OrgChartRepository {
        var failWithConflict: Boolean = false
        var members: suspend (String) -> List<UserBoard> = { emptyList() }

        override suspend fun load(): OrgChartResponse = chart
        override suspend fun createArea(input: AreaCreate): Area = error("unused")
        override suspend fun patchArea(id: String, patch: AreaPatch): Area = error("unused")
        override suspend fun deleteArea(id: String) = Unit
        override suspend fun createRole(input: OrgRoleCreate): OrgRole = error("unused")
        override suspend fun patchRole(id: String, patch: OrgRolePatch): OrgRole = error("unused")
        override suspend fun deleteRole(id: String) = Unit
        override suspend fun replaceHolders(id: String, update: OrgRoleHoldersUpdate): OrgRole {
            if (failWithConflict) {
                throw ApiClientException(
                    HttpStatusCode.Conflict,
                    ApiErrorResponse(ApiErrorDetail(ErrorCodes.VERSION_CONFLICT, "changed")),
                )
            }
            error("unused")
        }

        override suspend fun activeMembers(query: String): List<UserBoard> = members(query)
    }
}
