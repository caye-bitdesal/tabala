package com.bitdesal.tabala.feature.figures

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bitdesal.tabala.api.Permission
import com.bitdesal.tabala.model.Lineup
import com.bitdesal.tabala.model.LineupAssignment
import com.bitdesal.tabala.model.PositionType
import com.bitdesal.tabala.model.PutLineupAssignmentsRequest
import com.bitdesal.tabala.validation.FigureValidator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PendingMove(val from: Cell, val userId: String?)

private fun Lineup.cells() = positions.associate {
    Cell(it.x, it.y, it.z) to GridOccupant(it.id, it.positionTypeId, it.userId, it.x, it.y, it.z)
}

data class LineupEditorUiState(
    val canWrite: Boolean,
    val lineup: Lineup? = null,
    val types: List<PositionType> = emptyList(),
    val members: List<FigureMember> = emptyList(),
    val draft: Map<Cell, GridOccupant> = emptyMap(),
    val selected: Cell = Cell(0, 0, 0),
    val pending: PendingMove? = null,
    val busy: Boolean = false,
    val error: FigureError? = null,
) {
    val dirty get() = lineup != null && draft != lineup.cells()
    val editable get() = canWrite && !busy && pending == null && lineup != null && error != FigureError.CONFLICT

    fun request(): PutLineupAssignmentsRequest? {
        val version = lineup?.version ?: return null
        val assignments = draft.values.map { LineupAssignment(it.id ?: return null, it.userId) }
        val request = PutLineupAssignmentsRequest(version, assignments)
        return request.takeIf { pending == null && FigureValidator.validatePutAssignments(it).errors.isEmpty() }
    }
}

class LineupEditorViewModel(
    private val repository: LineupsRepository,
    permissions: Collection<String>,
    private val id: String,
) : ViewModel() {
    private val loadDirectory = Permission.USERS_READ in permissions
    private val board = Permission.USERS_WRITE in permissions
    private val mutable = MutableStateFlow(LineupEditorUiState(Permission.FIGURES_WRITE in permissions))
    val state = mutable.asStateFlow()

    init { reload() }

    fun reload() = perform {
        val lineup = repository.get(id)
        val types = repository.types()
        val members = if (loadDirectory) repository.members(board) else emptyList()
        val cells = lineup.cells()
        mutable.update { current ->
            val selected = if (current.selected in cells) {
                current.selected
            } else {
                cells.keys.sortedWith(compareBy<Cell>({ it.z }, { it.y }, { it.x })).firstOrNull() ?: current.selected
            }
            current.copy(
                lineup = lineup,
                types = types,
                members = members,
                draft = cells,
                selected = selected,
                pending = null,
            )
        }
    }

    fun select(cell: Cell) = mutable.update {
        if (cell.valid && it.pending == null) it.copy(selected = cell) else it
    }

    fun assign(userId: String?) = mutable.update { current ->
        if (!current.editable) return@update current
        val cell = current.selected
        val occupant = current.draft[cell] ?: return@update current
        val other = userId?.let { user -> current.draft.entries.firstOrNull { it.value.userId == user }?.key }
        if (other != null && other != cell) current.copy(pending = PendingMove(other, userId))
        else current.copy(draft = current.draft + (cell to occupant.copy(userId = userId)))
    }

    fun confirmMove(move: Boolean) = mutable.update { current ->
        val pending = current.pending ?: return@update current
        if (!move) return@update current.copy(pending = null)
        val fromOccupant = current.draft[pending.from] ?: return@update current.copy(pending = null)
        val toOccupant = current.draft[current.selected] ?: return@update current.copy(pending = null)
        current.copy(
            draft = current.draft + (pending.from to fromOccupant.copy(userId = null)) +
                (current.selected to toOccupant.copy(userId = pending.userId)),
            pending = null,
        )
    }

    fun discard() = mutable.update {
        if (it.canWrite && !it.busy) it.copy(draft = it.lineup?.cells().orEmpty(), error = null, pending = null) else it
    }

    fun save() {
        val current = state.value
        if (!current.editable || !current.dirty) return
        val input = current.request() ?: return mutable.update { it.copy(error = FigureError.INVALID) }
        perform { accept(repository.assign(id, input)) }
    }

    private fun accept(lineup: Lineup) = mutable.update { it.copy(lineup = lineup, draft = lineup.cells()) }

    private fun perform(action: suspend () -> Unit) {
        if (state.value.busy) return
        mutable.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                action()
            } catch (e: Exception) {
                mutable.update { it.copy(error = e.figureError()) }
            } finally {
                mutable.update { it.copy(busy = false) }
            }
        }
    }
}

class LineupPanelViewModel(
    private val repository: LineupsRepository,
    permissions: Collection<String>,
    private val eventId: String,
) : ViewModel() {
    data class State(
        val canWrite: Boolean,
        val lineups: List<Lineup> = emptyList(),
        val figures: List<com.bitdesal.tabala.model.Figure> = emptyList(),
        val templates: List<com.bitdesal.tabala.model.FigureTemplate> = emptyList(),
        val busy: Boolean = false,
        val error: FigureError? = null,
        val createdId: String? = null,
    )

    private val mutable = MutableStateFlow(State(Permission.FIGURES_WRITE in permissions))
    val state = mutable.asStateFlow()

    fun reload() = perform {
        mutable.update {
            it.copy(lineups = repository.list(eventId), figures = repository.figures(), templates = repository.templates())
        }
    }

    fun create(figureId: String, templateId: String?) {
        if (!state.value.canWrite) return
        perform {
            val created = repository.create(eventId, com.bitdesal.tabala.model.LineupCreate(figureId, templateId))
            mutable.update { it.copy(createdId = created.id, lineups = repository.list(eventId)) }
        }
    }

    fun consumeCreated() = mutable.update { it.copy(createdId = null) }

    fun delete(id: String) {
        if (!state.value.canWrite) return
        perform {
            repository.delete(id)
            mutable.update { it.copy(lineups = repository.list(eventId)) }
        }
    }

    private fun perform(action: suspend () -> Unit) {
        if (state.value.busy) return
        mutable.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                action()
            } catch (e: Exception) {
                mutable.update { it.copy(error = e.figureError()) }
            } finally {
                mutable.update { it.copy(busy = false) }
            }
        }
    }
}
