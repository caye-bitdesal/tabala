package com.bitdesal.tabala.feature.figures

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bitdesal.tabala.api.Permission
import com.bitdesal.tabala.feature.members.MemberImage
import com.bitdesal.tabala.model.Figure
import com.bitdesal.tabala.model.FigureCreate
import com.bitdesal.tabala.model.FigureTemplate
import com.bitdesal.tabala.model.FileRef
import com.bitdesal.tabala.model.PositionType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FigureEditorUiState(
    val canWrite: Boolean,
    val figure: Figure? = null,
    val templates: List<FigureTemplate> = emptyList(),
    val types: List<PositionType> = emptyList(),
    val busy: Boolean = false,
    val error: FigureError? = null,
    val deleted: Boolean = false,
) {
    val editable get() = canWrite && !busy && figure != null && error != FigureError.CONFLICT
}

class FigureEditorViewModel(
    private val repository: FiguresRepository,
    private val templates: TemplatesRepository,
    permissions: Collection<String>,
    private val id: String,
) : ViewModel() {
    private val mutable = MutableStateFlow(FigureEditorUiState(Permission.FIGURES_WRITE in permissions))
    val state = mutable.asStateFlow()

    init { reload() }

    fun reload() = perform {
        val figure = repository.get(id)
        val catalog = templates.list()
        val types = repository.types()
        mutable.update { it.copy(figure = figure, templates = catalog, types = types) }
    }

    fun update(input: FigureCreate, image: MemberImage?) {
        val current = state.value
        val figure = current.figure ?: return
        if (current.editable) perform {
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
        if (!state.value.editable) return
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

    private fun accept(figure: Figure) = mutable.update { it.copy(figure = figure) }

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
