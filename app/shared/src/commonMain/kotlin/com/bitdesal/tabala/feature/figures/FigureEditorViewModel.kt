package com.bitdesal.tabala.feature.figures

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bitdesal.tabala.api.Permission
import com.bitdesal.tabala.feature.members.MemberImage
import com.bitdesal.tabala.model.*
import com.bitdesal.tabala.validation.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

val figureLevels = POSITION_Z_MIN..POSITION_Z_MAX
val figureAxis = POSITION_XY_MIN..POSITION_XY_MAX

data class Cell(val x: Int, val y: Int, val z: Int) {
    val valid get() = x in figureAxis && y in figureAxis && z in figureLevels
}

data class PendingMove(val from: Cell, val target: PositionInput)

private fun Figure.cells() = positions.associate {
    Cell(it.x, it.y, it.z) to PositionInput(it.id, it.positionTypeId, it.userId, it.x, it.y, it.z)
}

data class FigureEditorUiState(
    val canWrite: Boolean,
    val figure: Figure? = null,
    val types: List<PositionType> = emptyList(),
    val members: List<FigureMember> = emptyList(),
    val draft: Map<Cell, PositionInput> = emptyMap(),
    val selected: Cell = Cell(0, 0, 0),
    val pending: PendingMove? = null,
    val busy: Boolean = false,
    val error: FigureError? = null,
    val deleted: Boolean = false,
) {
    val dirty get() = figure != null && draft != figure.cells()
    val editable get() = canWrite && !busy && pending == null && figure != null && error != FigureError.CONFLICT

    fun request(): PutFigurePositionsRequest? {
        val version = figure?.version ?: return null
        val positions = draft.values.sortedWith(compareBy({ it.z }, { it.y }, { it.x }))
        val request = PutFigurePositionsRequest(version, positions)
        return request.takeIf { pending == null && FigureValidator.validatePutPositions(it).errors.isEmpty() }
    }
}

class FigureEditorViewModel(
    private val repository: FiguresRepository,
    permissions: Collection<String>,
    private val id: String,
) : ViewModel() {
    private val loadDirectory = Permission.USERS_READ in permissions
    private val board = Permission.USERS_WRITE in permissions
    private val mutable = MutableStateFlow(FigureEditorUiState(Permission.FIGURES_WRITE in permissions))
    val state = mutable.asStateFlow()

    init { reload() }

    fun reload() = perform {
        val figure = repository.get(id)
        val types = repository.types()
        val members = if (loadDirectory) repository.members(board) else emptyList()
        mutable.update {
            it.copy(figure = figure, types = types, members = members, draft = figure.cells(), pending = null)
        }
    }

    fun select(cell: Cell) = mutable.update {
        if (cell.valid && it.pending == null) it.copy(selected = cell) else it
    }

    fun place(typeId: String, userId: String?) = mutable.update { current ->
        if (!current.editable || current.types.none { it.id == typeId }) return@update current
        val cell = current.selected
        val position = PositionInput(current.draft[cell]?.id, typeId, userId, cell.x, cell.y, cell.z)
        val other = userId?.let { user -> current.draft.entries.firstOrNull { it.value.userId == user }?.key }
        if (other != null && other != cell) current.copy(pending = PendingMove(other, position))
        else current.copy(draft = current.draft + (cell to position))
    }

    fun confirmMove(move: Boolean) = mutable.update { current ->
        val pending = current.pending ?: return@update current
        if (!move) return@update current.copy(pending = null)
        val origin = current.draft.getValue(pending.from).copy(userId = null)
        current.copy(
            draft = current.draft + (pending.from to origin) + (current.selected to pending.target), pending = null,
        )
    }

    fun drag(from: Cell, to: Cell) = mutable.update { current ->
        val position = current.draft[from] ?: return@update current
        if (!current.editable || !to.valid || to in current.draft) return@update current
        val moved = position.copy(x = to.x, y = to.y, z = to.z)
        current.copy(draft = current.draft - from + (to to moved), selected = to)
    }

    fun remove() = mutable.update { if (it.editable) it.copy(draft = it.draft - it.selected) else it }
    fun discard() = mutable.update {
        if (it.canWrite && !it.busy) it.copy(draft = it.figure?.cells().orEmpty(), error = null) else it
    }

    fun save() {
        val current = state.value
        if (!current.editable || !current.dirty) return
        val input = current.request() ?: return mutable.update { it.copy(error = FigureError.INVALID) }
        perform { accept(repository.replace(id, input)) }
    }

    fun update(input: FigureCreate, image: MemberImage?) {
        val current = state.value
        val figure = current.figure ?: return
        if (current.editable && !current.dirty) perform {
            val saved = repository.update(figure, input)
            accept(saved)
            if (image != null) {
                if (repository.attach(id, image)) accept(repository.get(id))
                else mutable.update { it.copy(error = FigureError.IMAGE) }
            }
        }
    }

    suspend fun preview(file: FileRef) = repository.preview(file)

    fun image(image: MemberImage?) {
        if (!state.value.editable || state.value.dirty) return
        perform {
            repository.image(id, image)
            accept(repository.get(id))
        }
    }

    fun delete() {
        if (!state.value.editable) return
        perform {
            repository.delete(id)
            mutable.update { it.copy(deleted = true) }
        }
    }

    private fun accept(figure: Figure) = mutable.update { it.copy(figure = figure, draft = figure.cells()) }

    private fun perform(action: suspend () -> Unit) {
        if (state.value.busy) return
        mutable.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                action()
            } catch (e: Exception) {
                val error = e.figureError()
                mutable.update { it.copy(error = error) }
            } finally {
                mutable.update { it.copy(busy = false) }
            }
        }
    }
}
