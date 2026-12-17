package com.bitdesal.tabala.feature.orgchart

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.api.Permission
import com.bitdesal.tabala.api.client.ApiClientException
import com.bitdesal.tabala.model.Area
import com.bitdesal.tabala.model.AreaCreate
import com.bitdesal.tabala.model.AreaPatch
import com.bitdesal.tabala.model.OrgChartResponse
import com.bitdesal.tabala.model.OrgRole
import com.bitdesal.tabala.model.OrgRoleCreate
import com.bitdesal.tabala.model.OrgRoleHoldersUpdate
import com.bitdesal.tabala.model.OrgRolePatch
import com.bitdesal.tabala.model.UserBoard
import com.bitdesal.tabala.model.enums.AreaKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class OrgChartError { CONFLICT, DUPLICATE, IN_USE, INVALID, FAILED }

data class OrgChartUiState(
    val canWrite: Boolean,
    val chart: OrgChartResponse? = null,
    val summary: OrgChartSummary = OrgChartSummary(),
    val visibleAreas: List<Area> = emptyList(),
    val personQuery: String = "",
    val personMatch: OrgChartPersonMatch? = null,
    val highlightedRoleIds: Set<String> = emptySet(),
    val vacantOnly: Boolean = false,
    val managingAreas: Boolean = false,
    val editingArea: Area? = null,
    val creatingArea: Boolean = false,
    val editingRole: OrgRole? = null,
    val candidates: List<UserBoard> = emptyList(),
    val busy: Boolean = false,
    val conflict: Boolean = false,
    val error: OrgChartError? = null,
)

class OrgChartViewModel(
    private val repository: OrgChartRepository,
    permissions: Collection<String>,
) : ViewModel() {
    private val mutable = MutableStateFlow(OrgChartUiState(canWrite = Permission.USERS_WRITE in permissions))
    val state = mutable.asStateFlow()
    private var candidateSearch: Job? = null

    init {
        refresh()
    }

    fun setPersonQuery(query: String) {
        mutable.update { it.copy(personQuery = query) }
        republish()
    }

    fun setVacantOnly(enabled: Boolean) {
        mutable.update { it.copy(vacantOnly = enabled) }
        republish()
    }

    fun reload() {
        mutable.update { it.copy(conflict = false, error = null) }
        refresh()
    }

    fun showManageAreas(open: Boolean) = mutable.update { it.copy(managingAreas = open && it.canWrite, error = null) }

    fun editArea(area: Area?) = mutable.update {
        if (area != null && !it.canWrite) it
        else it.copy(editingArea = area, creatingArea = false, error = null)
    }

    fun showCreateArea(open: Boolean) = mutable.update {
        it.copy(
            creatingArea = open && it.canWrite,
            editingArea = null,
            managingAreas = if (open) false else it.managingAreas,
            error = null,
        )
    }

    fun editRole(role: OrgRole?) {
        if (role != null && !mutable.value.canWrite) return
        if (role == null) candidateSearch?.cancel()
        mutable.update { it.copy(editingRole = role, candidates = if (role == null) emptyList() else it.candidates, error = null) }
        if (role != null && mutable.value.canWrite) searchCandidates("")
    }

    fun searchCandidates(query: String) {
        if (!mutable.value.canWrite) return
        candidateSearch?.cancel()
        candidateSearch = viewModelScope.launch {
            try {
                val people = repository.activeMembers(query)
                mutable.update { it.copy(candidates = people) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutable.update { it.copy(error = OrgChartError.FAILED) }
            }
        }
    }

    fun createArea(input: AreaCreate) = mutate { repository.createArea(input) }
    fun patchArea(id: String, patch: AreaPatch) = mutate { repository.patchArea(id, patch) }
    fun deleteArea(id: String) = mutate { repository.deleteArea(id) }
    fun createRole(input: OrgRoleCreate) = mutate { repository.createRole(input) }
    fun patchRole(id: String, patch: OrgRolePatch) = mutate { repository.patchRole(id, patch) }
    fun deleteRole(id: String) = mutate { repository.deleteRole(id) }

    fun replaceHolders(roleId: String, holderIds: List<String>) {
        val version = role(roleId)?.version ?: return
        mutate { repository.replaceHolders(roleId, OrgRoleHoldersUpdate(holderIds.distinct(), version)) }
    }

    fun saveRole(
        role: OrgRole,
        name: String,
        description: String?,
        isLead: Boolean,
        holderIds: List<String>,
    ) = mutate {
        val descriptionPatch = when {
            description == role.description -> PatchField.Absent
            description == null -> PatchField.Null
            else -> PatchField.Value(description)
        }
        val changed = name != role.name || descriptionPatch != PatchField.Absent || isLead != role.isLead
        val current = if (changed) {
            repository.patchRole(
                role.id,
                OrgRolePatch(
                    version = role.version,
                    name = if (name != role.name) PatchField.Value(name) else PatchField.Absent,
                    description = descriptionPatch,
                    isLead = if (isLead != role.isLead) PatchField.Value(isLead) else PatchField.Absent,
                ),
            )
        } else {
            role
        }
        repository.replaceHolders(current.id, OrgRoleHoldersUpdate(holderIds.distinct(), current.version))
    }

    fun moveArea(id: String, delta: Int) {
        val areas = mutable.value.chart?.areas?.filter { it.kind != AreaKind.BOARD }.orEmpty()
        val index = areas.indexOfFirst { it.id == id }
        val target = index + delta
        if (index < 0 || target !in areas.indices) return
        val current = areas[index]
        val other = areas[target]
        mutate {
            val left = current.order ?: index
            val right = other.order ?: target
            val firstOrder = if (left == right) target else right
            val secondOrder = if (left == right) index else left
            repository.patchArea(current.id, AreaPatch(version = current.version, order = PatchField.Value(firstOrder)))
            val latestOther = repository.load().areas.first { it.id == other.id }
            repository.patchArea(
                latestOther.id,
                AreaPatch(version = latestOther.version, order = PatchField.Value(secondOrder)),
            )
        }
    }

    private fun refresh() {
        viewModelScope.launch {
            mutable.update { it.copy(busy = true, error = if (it.conflict) it.error else null) }
            try {
                val chart = repository.load()
                mutable.update { it.copy(chart = chart, busy = false) }
                republish()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutable.update { it.copy(busy = false, error = OrgChartError.FAILED) }
            }
        }
    }

    private fun mutate(block: suspend () -> Unit) {
        if (!mutable.value.canWrite || mutable.value.busy) return
        viewModelScope.launch {
            mutable.update { it.copy(busy = true, error = null) }
            try {
                block()
                val chart = repository.load()
                mutable.update {
                    it.copy(
                        chart = chart,
                        busy = false,
                        conflict = false,
                        error = null,
                        creatingArea = false,
                        editingArea = null,
                        editingRole = null,
                    )
                }
                republish()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                val code = (e as? ApiClientException)?.errorResponse?.code
                val conflict = code == ErrorCodes.VERSION_CONFLICT
                mutable.update {
                    it.copy(
                        busy = false,
                        conflict = conflict,
                        error = when (code) {
                            ErrorCodes.VERSION_CONFLICT -> OrgChartError.CONFLICT
                            ErrorCodes.DUPLICATE -> OrgChartError.DUPLICATE
                            ErrorCodes.IN_USE -> OrgChartError.IN_USE
                            ErrorCodes.VALIDATION_FAILED -> OrgChartError.INVALID
                            else -> OrgChartError.FAILED
                        },
                    )
                }
            }
        }
    }

    private fun republish() {
        val current = mutable.value
        val projection = projectOrgChart(current.chart, current.personQuery, current.vacantOnly)
        mutable.update {
            it.copy(
                summary = projection.summary,
                visibleAreas = projection.visibleAreas,
                highlightedRoleIds = projection.highlightedRoleIds,
                personMatch = projection.personMatch,
            )
        }
    }

    private fun role(id: String): OrgRole? =
        mutable.value.chart?.areas?.asSequence()?.flatMap { it.roles.asSequence() }?.firstOrNull { it.id == id }
}
