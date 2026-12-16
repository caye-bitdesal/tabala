package com.bitdesal.tabala.i18n

import com.bitdesal.tabala.api.MeResponse
import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.api.client.MuixerangaApi
import com.bitdesal.tabala.model.UserPatchMe
import com.bitdesal.tabala.model.enums.PreferredLocale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

interface LanguagePlatform {
    fun readCode(): String? = null
    fun saveCode(code: String) = Unit
    fun updateDocument(code: String, title: String) = Unit

    object InMemory : LanguagePlatform
}

/** UI-thread state shared by login, the shell and profile. Only the language code survives logout. */
class LanguageManager(
    private val api: MuixerangaApi,
    private val platform: LanguagePlatform = LanguagePlatform.InMemory,
) {
    private val cachedCode = platform.readCode()
    private val active = MutableStateFlow(
        PreferredLocale.entries.firstOrNull { it.code == cachedCode } ?: PreferredLocale.CA,
    )
    val language = active.asStateFlow()
    private val failed = MutableStateFlow(false)
    val syncFailed = failed.asStateFlow()
    private val syncing = MutableStateFlow(false)
    val isSyncing = syncing.asStateFlow()

    private var loginChoice: PreferredLocale? = null
    private var writer: Job? = null

    fun updateDocument(title: String) = platform.updateDocument(active.value.code, title)

    internal fun select(locale: PreferredLocale, signedIn: Boolean) {
        if (!signedIn) loginChoice = locale
        applyLanguage(locale)
    }

    internal fun startSession(me: MeResponse, interactive: Boolean): Boolean {
        val choice = loginChoice.takeIf { interactive }
        endSession()
        applyLanguage(choice ?: me.user.preferredLocale)
        return active.value != me.user.preferredLocale
    }

    internal fun endSession() {
        writer?.cancel()
        writer = null
        loginChoice = null
        failed.value = false
        syncing.value = false
    }

    private fun applyLanguage(locale: PreferredLocale) {
        active.value = locale
        platform.saveCode(locale.code)
    }

    // Serialize writes, coalescing rapid selections. An older reply advances the version but
    // never changes the displayed language. The job belongs to the signed-in ViewModel.
    internal fun sync(
        scope: CoroutineScope,
        currentMe: () -> MeResponse?,
        onUpdated: (MeResponse) -> Unit,
    ) {
        val accountId = currentMe()?.user?.id ?: return
        if (writer?.isActive == true) return
        val refreshFirst = failed.value
        failed.value = false
        syncing.value = true
        writer = scope.launch {
            try {
                // A failed request may have committed, or another device may have changed the version.
                if (refreshFirst) {
                    val fresh = api.getMe()
                    currentCoroutineContext().ensureActive()
                    if (fresh.user.id != accountId) return@launch
                    onUpdated(fresh)
                }
                while (true) {
                    val me = currentMe() ?: break
                    val target = active.value
                    if (me.user.id != accountId || me.user.preferredLocale == target) break
                    val saved = api.patchMe(
                        UserPatchMe(version = me.user.version, preferredLocale = PatchField.Value(target)),
                    )
                    currentCoroutineContext().ensureActive()
                    check(saved.id == accountId && saved.version > me.user.version && saved.preferredLocale == target)
                    onUpdated(me.copy(user = saved))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                failed.value = true
            } finally {
                if (currentCoroutineContext()[Job]?.isActive == true) syncing.value = false
            }
        }
    }
}
