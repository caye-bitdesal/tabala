package com.bitdesal.tabala.feature.figures

import com.bitdesal.tabala.api.*
import com.bitdesal.tabala.api.client.ApiClientException
import com.bitdesal.tabala.feature.members.MemberImage
import com.bitdesal.tabala.model.*
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.validation.FigureValidator
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.*
import kotlin.test.*
import kotlin.time.Instant

private val now = Instant.parse("2026-01-01T00:00:00Z")
private val originalTemplate = FigureTemplate(
    id = "tpl", name = "Tower", version = 3, createdAt = now, updatedAt = now,
    slots = listOf(TemplateSlot("saved", "tpl", "bases", 0, 0, 0)),
)
private val originalLineup = Lineup(
    id = "lu", eventId = "ev", figureId = "fig", templateId = "tpl", figureName = "Tower",
    positions = listOf(LineupPosition("lp-1", "lu", "saved", "bases", "member", 0, 0, 0, true)),
    version = 3, createdAt = now, updatedAt = now,
)

@OptIn(ExperimentalCoroutinesApi::class)
class FigureEditorViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val templates = FakeTemplates()
    private val lineups = FakeLineups()
    private val figures = FakeFigures()
    private val board = permissionsForRole(AccountRole.BOARD)

    @BeforeTest fun setup() = Dispatchers.setMain(dispatcher)
    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun templateSlotsSaveSendsVersionedStructureWithoutPeople() = runTest(dispatcher) {
        val vm = TemplateEditorViewModel(templates, board, originalTemplate.id)
        advanceUntilIdle()
        vm.select(Cell(-20, 20, 8))
        vm.place("bases")
        vm.save()
        advanceUntilIdle()
        val request = assertNotNull(templates.request)
        val json = TabalaJson.encodeToJsonElement(request).jsonObject
        assertEquals(3, json.getValue("version").jsonPrimitive.int)
        assertEquals(2, json.getValue("slots").jsonArray.size)
        assertFalse(json.toString().contains("userId"))
        assertEquals(TemplateSlotInput("saved", "bases", 0, 0, 0), request.slots.first())
        assertEquals(TemplateSlotInput(null, "bases", -20, 20, 8), request.slots.last())
        assertEquals(4, vm.state.value.template?.version)
        assertFalse(vm.state.value.dirty)
    }

    @Test
    fun lineupAssignmentsKeepSnapshotGeometryAndRejectConflicts() = runTest(dispatcher) {
        val vm = LineupEditorViewModel(lineups, board, originalLineup.id)
        advanceUntilIdle()
        val destination = Cell(0, 0, 0)
        vm.select(destination)
        vm.assign(null)
        vm.save()
        advanceUntilIdle()
        val request = assertNotNull(lineups.request)
        val json = TabalaJson.encodeToJsonElement(request).jsonObject
        assertEquals(3, json.getValue("version").jsonPrimitive.int)
        assertEquals(1, json.getValue("assignments").jsonArray.size)
        assertFalse(json.toString().contains("\"x\""))
        assertEquals(4, vm.state.value.lineup?.version)
        assertEquals(0, vm.state.value.lineup?.positions?.single()?.x)
        lineups.lineup = originalLineup.copy(version = 7)
        vm.assign("member")
        vm.save()
        advanceUntilIdle()
        assertEquals(FigureError.CONFLICT, vm.state.value.error)
    }

    @Test
    fun templateSlotValidationRejectsDuplicateAndOutOfRangeCells() {
        val invalid = PutTemplateSlotsRequest(
            1,
            listOf(
                TemplateSlotInput(positionTypeId = "bases", x = 0, y = 0, z = 0),
                TemplateSlotInput(positionTypeId = "bases", x = 0, y = 0, z = 0),
                TemplateSlotInput(positionTypeId = "bases", x = 21, y = -21, z = 9),
            ),
        )
        val result = FigureValidator.validatePutSlots(invalid)
        assertFalse(result.isValid)
        assertEquals("duplicate_coordinates", result.errors["slots[1].coords"])
        assertEquals("out_of_range", result.errors["slots[2].x"])
        assertTrue(
            FigureValidator.validatePutSlots(
                PutTemplateSlotsRequest(1, listOf(TemplateSlotInput(positionTypeId = "bases", x = -20, y = 20, z = 8))),
            ).isValid,
        )
    }

    @Test
    fun membersAreReadOnlyAndBoardCannotManageTypes() = runTest(dispatcher) {
        val vm = TemplateEditorViewModel(templates, permissionsForRole(AccountRole.MEMBER), originalTemplate.id)
        advanceUntilIdle()
        vm.remove()
        vm.save()
        assertFalse(vm.state.value.canWrite)
        assertFalse(vm.state.value.dirty)
        val list = FiguresViewModel(figures, templates, board)
        assertTrue(list.state.value.canWrite)
        assertFalse(list.state.value.canManageTypes)
        list.saveType(null, "New")
        advanceUntilIdle()
        assertTrue(FiguresViewModel(figures, templates, permissionsForRole(AccountRole.TECHNICAL)).state.value.canManageTypes)
        assertNull(templates.request)
    }
}

internal class FakeFigures : FiguresRepository {
    var figure = Figure(
        id = "tower", name = "Tower", defaultTemplateId = originalTemplate.id, defaultTemplate = originalTemplate,
        version = 1, createdAt = now, updatedAt = now,
    )
    override suspend fun list() = listOf(figure)
    override suspend fun get(id: String) = figure
    override suspend fun types() = listOf(PositionType("bases", "Bases", 1, now, now))
    override suspend fun members(board: Boolean) = listOf(
        FigureMember("member", "Test"),
        FigureMember("m-anna", "Anna"),
    )
    override suspend fun create(input: FigureCreate): Figure = error("Unexpected create")
    override suspend fun update(original: Figure, input: FigureCreate): Figure = error("Unexpected update")
    override suspend fun delete(id: String): Unit = error("Unexpected delete")
    override suspend fun preview(file: FileRef): ByteArray = error("Unexpected preview")
    override suspend fun image(id: String, image: MemberImage?): Unit = error("Unexpected upload")
    override suspend fun saveType(type: PositionType?, name: String): PositionType = error("Unexpected type write")
    override suspend fun deleteType(id: String): Unit = error("Unexpected type deletion")
}

internal class FakeTemplates : TemplatesRepository {
    var template = originalTemplate
    var request: PutTemplateSlotsRequest? = null
    override suspend fun list() = listOf(template)
    override suspend fun get(id: String) = template
    override suspend fun types() = listOf(PositionType("bases", "Bases", 1, now, now))
    override suspend fun replaceSlots(id: String, request: PutTemplateSlotsRequest): FigureTemplate {
        if (request.version != template.version) throw ApiClientException(
            HttpStatusCode.Conflict, ApiErrorResponse(ApiErrorDetail(ErrorCodes.VERSION_CONFLICT, "Changed")),
        )
        this.request = request
        template = template.copy(version = template.version + 1, slots = request.slots.map {
            TemplateSlot(it.id ?: "created", id, it.positionTypeId, it.x, it.y, it.z)
        })
        return template
    }
    override suspend fun create(input: FigureTemplateCreate): FigureTemplate = error("Unexpected create")
    override suspend fun update(original: FigureTemplate, input: FigureTemplateCreate): FigureTemplate =
        error("Unexpected update")
    override suspend fun delete(id: String): Unit = error("Unexpected delete")
    override suspend fun preview(file: FileRef): ByteArray = error("Unexpected preview")
    override suspend fun image(id: String, image: MemberImage?): Unit = error("Unexpected upload")
}

internal class FakeLineups : LineupsRepository {
    var lineup = originalLineup
    var request: PutLineupAssignmentsRequest? = null
    override suspend fun list(eventId: String) = listOf(lineup)
    override suspend fun get(id: String) = lineup
    override suspend fun create(eventId: String, input: LineupCreate) = lineup
    override suspend fun delete(id: String) = Unit
    override suspend fun figures() = emptyList<Figure>()
    override suspend fun templates() = listOf(originalTemplate)
    override suspend fun types() = listOf(PositionType("bases", "Bases", 1, now, now))
    override suspend fun members(board: Boolean) = listOf(
        FigureMember("member", "Test"),
        FigureMember("m-anna", "Anna"),
    )
    override suspend fun assign(id: String, request: PutLineupAssignmentsRequest): Lineup {
        if (request.version != lineup.version) throw ApiClientException(
            HttpStatusCode.Conflict, ApiErrorResponse(ApiErrorDetail(ErrorCodes.VERSION_CONFLICT, "Changed")),
        )
        this.request = request
        val assigned = request.assignments.associate { it.slotId to it.userId }
        lineup = lineup.copy(
            version = lineup.version + 1,
            positions = lineup.positions.map { it.copy(userId = assigned[it.id], assigned = assigned[it.id] != null) },
        )
        return lineup
    }
}
