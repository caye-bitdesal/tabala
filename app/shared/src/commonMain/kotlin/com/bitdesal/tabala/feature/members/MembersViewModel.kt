package com.bitdesal.tabala.feature.members

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.Permission
import com.bitdesal.tabala.api.client.ApiClientException
import com.bitdesal.tabala.model.*
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.model.enums.MemberStatus
import com.bitdesal.tabala.validation.FieldValidators
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val MAX_AVATAR_CACHE_BYTES = 4 * 1024 * 1024
private const val MAX_AVATAR_ENTRIES = 200

// LRU of encoded bytes (not decoded bitmaps); Mutex guards map access across repository suspends.
private class AvatarCache {
    private val mutex = Mutex()
    private val entries = linkedMapOf<Pair<FileRef, Boolean>, ByteArray>()
    private var size = 0

    suspend fun load(file: FileRef, thumbnail: Boolean, repository: MembersRepository): ByteArray {
        val key = file to (thumbnail && file.thumbUrl != null)
        mutex.withLock {
            entries.remove(key)?.let { cached ->
                entries[key] = cached
                return cached
            }
        }
        val bytes = repository.avatar(file, thumbnail)
        if (bytes.isEmpty() || bytes.size > MAX_AVATAR_CACHE_BYTES) return bytes
        return mutex.withLock {
            entries[key]?.let { return@withLock it }
            while (entries.size >= MAX_AVATAR_ENTRIES || size + bytes.size > MAX_AVATAR_CACHE_BYTES) {
                val oldest = entries.entries.first()
                size -= oldest.value.size
                entries.remove(oldest.key)
            }
            entries[key] = bytes
            size += bytes.size
            bytes
        }
    }
}

internal fun whatsappInvite(phone: String?, message: String): String? {
    val number = phone?.let(FieldValidators::normalizeEsPhone) ?: return null
    return "https://wa.me/${number.removePrefix("+")}?text=${message.encodeURLParameter()}"
}

enum class MemberMetric { ACTIVE, ACCOUNT, MINOR, PUBLIC;
    fun matches(row: MemberRow) = when (this) {
        ACTIVE -> row.status == MemberStatus.ACTIVE
        ACCOUNT -> row.access != null
        MINOR -> row.minor
        PUBLIC -> row.publicProfile
    }
}

data class MemberFilters(
    val metric: MemberMetric? = MemberMetric.ACTIVE,
    val search: String = "",
    val roleId: String? = null,
    val access: AccountRole? = null,
    val noAccess: Boolean = false,
) {
    fun matches(row: MemberRow): Boolean {
        if (metric?.matches(row) == false || noAccess && row.access != null || access != null && row.access != access) return false
        if (roleId != null && row.roles.none { it.orgRoleId == roleId }) return false
        return listOfNotNull(row.fullName, row.nickname, row.email).any { it.contains(search.trim(), ignoreCase = true) }
    }
}

enum class MemberTab { PERSONAL, GROUP, CONTACT, GUARDIANS, CONSENT, ACCESS }
enum class MemberError { CONFLICT, DUPLICATE, INVALID, IN_USE, FAILED }

data class MembersUiState(
    val canEdit: Boolean, val canAdmin: Boolean,
    val rows: List<MemberRow> = emptyList(), val filters: MemberFilters = MemberFilters(),
    val detail: MemberDetail? = null, val tab: MemberTab = MemberTab.PERSONAL,
    val creating: Boolean = false, val busy: Boolean = false, val error: MemberError? = null,
    val closeRequested: Boolean = false, val eraseConfirmedOnce: Boolean = false,
) {
    val metrics get() = if (canEdit) MemberMetric.entries else listOf(MemberMetric.ACTIVE, MemberMetric.MINOR)
    val tabs get() = when {
        !canEdit -> listOf(MemberTab.PERSONAL, MemberTab.GROUP, MemberTab.CONTACT)
        canAdmin && !creating -> MemberTab.entries
        else -> MemberTab.entries - MemberTab.ACCESS
    }
}

class MembersViewModel(private val repository: MembersRepository, permissions: Collection<String>) : ViewModel() {
    private val mutable = MutableStateFlow(MembersUiState(Permission.USERS_WRITE in permissions, Permission.ACCOUNTS_ADMIN in permissions))
    val state = mutable.asStateFlow()
    private var avatars = AvatarCache()
    private var loading: Job? = null
    private var selectedId: String? = null
    private val board get() = (state.value.detail as? MemberDetail.Board)?.user

    fun open(id: String?) {
        loading?.cancel()
        selectedId = id
        mutable.update { it.copy(detail = null, error = null, creating = false, closeRequested = false,
            tab = MemberTab.PERSONAL, eraseConfirmedOnce = false, busy = false) }
        runOperation { refresh(id) }
    }

    private suspend fun refresh(id: String?) {
        val full = state.value.canEdit
        val detail = id?.let { repository.detail(it, full) }
        val rows = repository.directory(full)
        if (selectedId == id) mutable.update { it.copy(rows = rows, detail = detail) }
    }

    private fun runOperation(action: suspend () -> Unit) {
        if (state.value.busy) return
        mutable.update { it.copy(busy = true, error = null) }
        loading = viewModelScope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                val error = when ((e as? ApiClientException)?.errorResponse?.code) {
                    ErrorCodes.VERSION_CONFLICT -> MemberError.CONFLICT
                    ErrorCodes.DUPLICATE -> MemberError.DUPLICATE
                    ErrorCodes.VALIDATION_FAILED -> MemberError.INVALID
                    ErrorCodes.IN_USE -> MemberError.IN_USE
                    else -> MemberError.FAILED
                }
                mutable.update { it.copy(error = error) }
            } finally {
                if (isActive) mutable.update { it.copy(busy = false) }
            }
        }
    }

    fun filter(filters: MemberFilters) = mutable.update { it.copy(filters = filters) }
    fun tab(tab: MemberTab) = mutable.update { if (tab in it.tabs) it.copy(tab = tab, eraseConfirmedOnce = false) else it }
    fun create(show: Boolean) = mutable.update {
        it.copy(creating = show && it.canEdit, tab = MemberTab.PERSONAL, error = null)
    }
    fun reload() {
        clearAvatars()
        open(selectedId)
    }
    fun invalid() = mutable.update { it.copy(error = MemberError.INVALID) }
    fun save(input: UserCreate) {
        val original = board
        if (!state.value.canEdit || original == null && !state.value.creating) return
        runOperation {
            repository.save(original, input)
            mutable.update { it.copy(creating = false, closeRequested = original != null) }
            if (original == null) refresh(null)
        }
    }

    private fun change(admin: Boolean = false, close: Boolean = false, action: suspend (String) -> Unit) {
        val id = board?.id ?: return
        if (!state.value.canEdit || admin && !state.value.canAdmin) return
        runOperation {
            action(id)
            if (close) clearAvatars()
            if (id == selectedId) {
                if (close) mutable.update { it.copy(closeRequested = true) } else refresh(id)
            }
        }
    }

    fun delete() = change(close = true, action = repository::delete)
    fun changeAvatar(image: MemberImage?) = change {
        repository.changeAvatar(it, image)
        clearAvatars()
    }

    // Replace the cache so in-flight requests cannot repopulate it after disposal.
    internal fun clearAvatars() { avatars = AvatarCache() }
    suspend fun avatar(file: FileRef, thumbnail: Boolean) = avatars.load(file, thumbnail, repository)

    fun invite(input: AccountCreate) = change(admin = true) { repository.invite(it, input) }
    fun updateAccount(input: AccountPatch) = change(admin = true) { repository.updateAccount(it, input) }
    fun unlink() = change(admin = true, action = repository::unlink)
    fun removeAccount() = change(admin = true, action = repository::removeAccount)
    fun confirmErasure(confirmed: Boolean) = mutable.update { it.copy(eraseConfirmedOnce = confirmed && it.canAdmin) }
    fun anonymize() {
        if (!state.value.eraseConfirmedOnce) return
        confirmErasure(false)
        change(admin = true, close = true, action = repository::anonymize)
    }
}
