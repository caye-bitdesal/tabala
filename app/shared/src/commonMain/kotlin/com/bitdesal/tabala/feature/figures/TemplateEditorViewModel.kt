package com.bitdesal.tabala.feature.figures

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bitdesal.tabala.api.Permission
import com.bitdesal.tabala.feature.members.MemberImage
import com.bitdesal.tabala.model.*
import com.bitdesal.tabala.validation.FigureValidator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

val figureLevels = com.bitdesal.tabala.validation.POSITION_Z_MIN..com.bitdesal.tabala.validation.POSITION_Z_MAX
val figureAxis = com.bitdesal.tabala.validation.POSITION_XY_MIN..com.bitdesal.tabala.validation.POSITION_XY_MAX

data class Cell(val x: Int, val y: Int, val z: Int) {
    val valid get() = x in figureAxis && y in figureAxis && z in figureLevels
}

data class GridOccupant(
    val id: String? = null,
    val positionTypeId: String,
    val userId: String? = null,
    val x: Int,
    val y: Int,
    val z: Int,
)

private fun FigureTemplate.cells() = slots.associate {
    Cell(it.x, it.y, it.z) to GridOccupant(it.id, it.positionTypeId, null, it.x, it.y, it.z)
}

data class TemplateEditorUiState(
    val canWrite: Boolean,
    val template: FigureTemplate? = null,
    val types: List<PositionType> = emptyList(),
    val draft: Map<Cell, GridOccupant> = emptyMap(),
    val selected: Cell = Cell(0, 0, 0),
    val busy: Boolean = false,
    val error: FigureError? = null,
    val deleted: Boolean = false,
) {
    val dirty get() = template != null && draft != template.cells()
    val editable get() = canWrite && !busy && template != null && error != FigureError.CONFLICT

    fun request(): PutTemplateSlotsRequest? {
        val version = template?.version ?: return null
        val slots = draft.values.sortedWith(compareBy({ it.z }, { it.y }, { it.x })).map {
            TemplateSlotInput(it.id, it.positionTypeId, it.x, it.y, it.z)
        }
        val request = PutTemplateSlotsRequest(version, slots)
        return request.takeIf { FigureValidator.validatePutSlots(it).errors.isEmpty() }
    }
}

class TemplateEditorViewModel(
    private val repository: TemplatesRepository,
    permissions: Collection<String>,
    private val id: String,
) : ViewModel() {
    private val mutable = MutableStateFlow(TemplateEditorUiState(Permission.FIGURES_WRITE in permissions))
    val state = mutable.asStateFlow()

    init { reload() }

    fun reload() = perform {
        val template = repository.get(id)
        val types = repository.types()
        mutable.update { it.copy(template = template, types = types, draft = template.cells()) }
    }

    fun select(cell: Cell) = mutable.update { if (cell.valid) it.copy(selected = cell) else it }

    fun place(typeId: String) = mutable.update { current ->
        if (!current.editable || current.types.none { it.id == typeId }) return@update current
        val cell = current.selected
        val occupant = GridOccupant(current.draft[cell]?.id, typeId, null, cell.x, cell.y, cell.z)
        current.copy(draft = current.draft + (cell to occupant))
    }

    fun drag(from: Cell, to: Cell) = mutable.update { current ->
        val occupant = current.draft[from] ?: return@update current
        if (!current.editable || !to.valid || to in current.draft) return@update current
        current.copy(draft = current.draft - from + (to to occupant.copy(x = to.x, y = to.y, z = to.z)), selected = to)
    }

    fun remove() = mutable.update { if (it.editable) it.copy(draft = it.draft - it.selected) else it }
    fun discard() = mutable.update {
        if (it.canWrite && !it.busy) it.copy(draft = it.template?.cells().orEmpty(), error = null) else it
    }

    fun save() {
        val current = state.value
        if (!current.editable || !current.dirty) return
        val input = current.request() ?: return mutable.update { it.copy(error = FigureError.INVALID) }
        perform { accept(repository.replaceSlots(id, input)) }
    }

    fun update(input: FigureTemplateCreate, image: MemberImage?) {
        val current = state.value
        val template = current.template ?: return
        if (current.editable && !current.dirty) perform {
            val saved = repository.update(template, input)
            accept(saved)
            if (image != null) {
                if (repository.attachTemplate(id, image)) accept(repository.get(id))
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

    private fun accept(template: FigureTemplate) = mutable.update { it.copy(template = template, draft = template.cells()) }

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
