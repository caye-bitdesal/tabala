package com.bitdesal.tabala.feature.figures

import com.bitdesal.tabala.api.*
import com.bitdesal.tabala.api.client.ApiClientException
import com.bitdesal.tabala.feature.members.MemberImage
import com.bitdesal.tabala.model.*
import com.bitdesal.tabala.model.enums.AccountRole
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.*
import kotlin.test.*
import kotlin.time.Instant

private val now = Instant.parse("2026-01-01T00:00:00Z")
private val original = Figure(
    id = "tower", name = "Tower", version = 3, createdAt = now, updatedAt = now,
    positions = listOf(Position("saved", "tower", "bases", "member", 0, 0, 0)),
)

@OptIn(ExperimentalCoroutinesApi::class)
class FigureEditorViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repo = FakeFigures()
    private val board = permissionsForRole(AccountRole.BOARD)

    @BeforeTest fun setup() = Dispatchers.setMain(dispatcher)
    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun duplicateAcrossLevelsRequiresConfirmationAndSendsOneVersionedDraft() = runTest(dispatcher) {
        val vm = FigureEditorViewModel(repo, board, original.id)
        advanceUntilIdle()
        val destination = Cell(-20, 20, 8)
        vm.select(destination)
        vm.place("bases", "member")
        assertEquals(Cell(0, 0, 0), vm.state.value.pending?.from)
        assertNull(vm.state.value.request())
        vm.confirmMove(false)
        assertFalse(vm.state.value.dirty)
        vm.place("bases", "member")
        vm.confirmMove(true)
        vm.save()
        advanceUntilIdle()
        val request = assertNotNull(repo.request)
        val json = TabalaJson.encodeToJsonElement(request).jsonObject
        assertEquals(3, json.getValue("version").jsonPrimitive.int)
        assertEquals(2, json.getValue("positions").jsonArray.size)
        assertEquals(PositionInput("saved", "bases", null, 0, 0, 0), request.positions.first())
        assertEquals(PositionInput(null, "bases", "member", -20, 20, 8), request.positions.last())
        assertEquals(4, vm.state.value.figure?.version)
        assertFalse(vm.state.value.dirty)
    }

    @Test
    fun invalidDropsAreIgnoredAndConflictPreservesDraftUntilReload() = runTest(dispatcher) {
        val vm = FigureEditorViewModel(repo, board, original.id)
        advanceUntilIdle()
        val source = Cell(0, 0, 0)
        for (bad in listOf(Cell(21, 0, 0), Cell(0, -21, 0), Cell(0, 0, 9), Cell(0, 0, -1))) {
            vm.select(bad)
            vm.drag(source, bad)
            assertEquals(source, vm.state.value.selected)
            assertFalse(vm.state.value.dirty)
        }
        val target = Cell(20, -20, 0)
        vm.drag(source, target)
        repo.figure = original.copy(version = 7)
        vm.save()
        advanceUntilIdle()
        assertEquals(FigureError.CONFLICT, vm.state.value.error)
        assertEquals("saved", vm.state.value.draft[target]?.id)
        vm.reload()
        advanceUntilIdle()
        assertEquals(7, vm.state.value.figure?.version)
        assertFalse(vm.state.value.dirty)
        assertNull(vm.state.value.error)
    }

    @Test
    fun membersAreReadOnlyAndBoardCannotManageTypes() = runTest(dispatcher) {
        val vm = FigureEditorViewModel(repo, permissionsForRole(AccountRole.MEMBER), original.id)
        advanceUntilIdle()
        vm.remove()
        vm.save()
        assertFalse(vm.state.value.canWrite)
        assertFalse(vm.state.value.dirty)
        assertEquals(0, repo.directoryReads)
        val list = FiguresViewModel(repo, board)
        assertTrue(list.state.value.canWrite)
        assertFalse(list.state.value.canManageTypes)
        list.saveType(null, "New")
        advanceUntilIdle()
        assertTrue(FiguresViewModel(repo, permissionsForRole(AccountRole.TECHNICAL)).state.value.canManageTypes)
        assertNull(repo.request)
    }
}

internal class FakeFigures : FiguresRepository {
    var figure = original
    var request: PutFigurePositionsRequest? = null
    var directoryReads = 0
    override suspend fun list() = listOf(figure)
    override suspend fun get(id: String) = figure
    override suspend fun types() = listOf(PositionType("bases", "Bases", 1, now, now))
    override suspend fun members(board: Boolean): List<FigureMember> {
        directoryReads++
        return listOf(FigureMember("member", "Test"))
    }
    override suspend fun replace(id: String, request: PutFigurePositionsRequest): Figure {
        if (request.version != figure.version) throw ApiClientException(
            HttpStatusCode.Conflict, ApiErrorResponse(ApiErrorDetail(ErrorCodes.VERSION_CONFLICT, "Changed")),
        )
        this.request = request
        figure = figure.copy(version = figure.version + 1, positions = request.positions.map {
            Position(it.id ?: "created", id, it.positionTypeId, it.userId, it.x, it.y, it.z)
        })
        return figure
    }
    override suspend fun create(input: FigureCreate): Figure = error("Unexpected create")
    override suspend fun update(original: Figure, input: FigureCreate): Figure = error("Unexpected update")
    override suspend fun delete(id: String): Unit = error("Unexpected delete")
    override suspend fun preview(file: FileRef): ByteArray = error("Unexpected preview")
    override suspend fun image(id: String, image: MemberImage?): Unit = error("Unexpected upload")
    override suspend fun saveType(type: PositionType?, name: String): PositionType = error("Unexpected type write")
    override suspend fun deleteType(id: String): Unit = error("Unexpected type deletion")
}
