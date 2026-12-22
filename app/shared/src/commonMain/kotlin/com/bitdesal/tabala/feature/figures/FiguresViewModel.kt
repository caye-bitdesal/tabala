package com.bitdesal.tabala.feature.figures

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.Permission
import com.bitdesal.tabala.api.client.ApiClientException
import com.bitdesal.tabala.feature.members.MemberImage
import com.bitdesal.tabala.model.Figure
import com.bitdesal.tabala.model.FigureCreate
import com.bitdesal.tabala.model.FigureTemplate
import com.bitdesal.tabala.model.FigureTemplateCreate
import com.bitdesal.tabala.model.PositionType
import com.bitdesal.tabala.model.enums.FigureStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class FigureError { CONFLICT, DUPLICATE, INVALID, IN_USE, FAILED, IMAGE }

internal suspend fun FiguresRepository.attach(id: String, selected: MemberImage): Boolean = try {
    image(id, selected)
    true
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    false
}

internal suspend fun TemplatesRepository.attachTemplate(id: String, selected: MemberImage): Boolean = try {
    image(id, selected)
    true
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    false
}

internal fun Exception.figureError(): FigureError {
    if (this is CancellationException) throw this
    return when ((this as? ApiClientException)?.errorResponse?.code) {
        ErrorCodes.VERSION_CONFLICT -> FigureError.CONFLICT
        ErrorCodes.DUPLICATE -> FigureError.DUPLICATE
        ErrorCodes.VALIDATION_FAILED -> FigureError.INVALID
        ErrorCodes.IN_USE -> FigureError.IN_USE
        ErrorCodes.FILE_TOO_LARGE, ErrorCodes.UNSUPPORTED_MEDIA_TYPE -> FigureError.IMAGE
        else -> FigureError.FAILED
    }
}

data class FiguresUiState(
    val canWrite: Boolean,
    val canManageTypes: Boolean,
    val figures: List<Figure> = emptyList(),
    val templates: List<FigureTemplate> = emptyList(),
    val types: List<PositionType> = emptyList(),
    val query: String = "",
    val status: FigureStatus? = null,
    val busy: Boolean = false,
    val error: FigureError? = null,
    val createdId: String? = null,
    val createdTemplateId: String? = null,
) {
    val filtered get() = figures.filter {
        (status == null || it.status == status) && it.name.contains(query.trim(), ignoreCase = true)
    }
    val filteredTemplates get() = templates.filter { it.name.contains(query.trim(), ignoreCase = true) }
}

class FiguresViewModel(
    private val repository: FiguresRepository,
    private val templates: TemplatesRepository,
    permissions: Collection<String>,
) : ViewModel() {
    private val mutable = MutableStateFlow(FiguresUiState(
        canWrite = Permission.FIGURES_WRITE in permissions,
        canManageTypes = Permission.POSITION_TYPES_WRITE in permissions,
    ))
    val state = mutable.asStateFlow()

    fun search(query: String) = mutable.update { it.copy(query = query) }
    fun filter(status: FigureStatus?) = mutable.update { it.copy(status = status) }
    fun clearError() = mutable.update { it.copy(error = null) }
    fun consumeCreated() = mutable.update { it.copy(createdId = null, createdTemplateId = null) }

    fun reload() = perform {
        val figures = repository.list()
        val catalog = templates.list()
        val types = if (state.value.canManageTypes) repository.types() else emptyList()
        mutable.update { it.copy(figures = figures, templates = catalog, types = types) }
    }

    fun create(input: FigureCreate, image: MemberImage?) {
        if (!state.value.canWrite) return
        perform {
            val created = repository.create(input)
            val uploadFailed = image != null && !repository.attach(created.id, image)
            mutable.update { it.copy(createdId = created.id, error = if (uploadFailed) FigureError.IMAGE else null) }
        }
    }

    fun createTemplate(input: FigureTemplateCreate, image: MemberImage?) {
        if (!state.value.canWrite) return
        perform {
            val created = templates.create(input)
            val uploadFailed = image != null && !templates.attachTemplate(created.id, image)
            mutable.update {
                it.copy(createdTemplateId = created.id, error = if (uploadFailed) FigureError.IMAGE else null)
            }
        }
    }

    fun saveType(type: PositionType?, name: String) {
        if (!state.value.canManageTypes) return
        perform {
            val saved = repository.saveType(type, name.trim())
            mutable.update { current ->
                val types = current.types.filterNot { it.id == saved.id } + saved
                current.copy(types = types.sortedBy { it.name.lowercase() })
            }
        }
    }

    fun deleteType(id: String) {
        if (!state.value.canManageTypes) return
        perform {
            repository.deleteType(id)
            mutable.update { current -> current.copy(types = current.types.filterNot { it.id == id }) }
        }
    }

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
