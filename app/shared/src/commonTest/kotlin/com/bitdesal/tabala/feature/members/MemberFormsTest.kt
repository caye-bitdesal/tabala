package com.bitdesal.tabala.feature.members

import com.bitdesal.tabala.api.Permission
import com.bitdesal.tabala.model.*
import com.bitdesal.tabala.model.enums.MemberStatus
import com.bitdesal.tabala.model.enums.PreferredLocale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.*
import kotlinx.datetime.LocalDate
import kotlin.test.*
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class MemberFormsTest {
    @Test
    fun `draft rejects invalid dates and numbers instead of silently clearing them`() {
        val member = UserCreate("Sam", birthDate = LocalDate.parse("1997-04-05"), memberNumber = 3)
        val draft = MemberDraft(member, PreferredLocale.CA)
        assertEquals("05-04-1997", draft.birth)
        assertFalse(draft.dirty(PreferredLocale.CA))
        draft.birth = "29-02-2021"
        assertNull(draft.parsed(PreferredLocale.CA))
        draft.birth = ""
        draft.number = "bad"
        assertNull(draft.parsed(PreferredLocale.CA))
        draft.number = "7"
        draft.data = draft.data.copy(preferredLocale = PreferredLocale.EN)
        assertEquals(member.copy(birthDate = null, memberNumber = 7, preferredLocale = PreferredLocale.EN), draft.parsed(PreferredLocale.CA))
    }

    @Test
    fun `returning to a row reuses its thumbnail but not a different file or viewer`() = runTest {
        val repo = RecordingMembers()
        val permissions = listOf(Permission.USERS_READ)
        val vm = MembersViewModel(repo, permissions)
        val file = FileRef("one", "/one", "/one/thumb", "image/png", 100)
        val thumbnail = vm.avatar(file, thumbnail = true)
        assertContentEquals(thumbnail, vm.avatar(file.copy(), thumbnail = true))
        assertEquals(1, repo.avatarRequests)
        vm.avatar(file, thumbnail = false)
        vm.avatar(file.copy(id = "two", url = "/two", thumbUrl = "/two/thumb"), thumbnail = true)
        MembersViewModel(repo, permissions).avatar(file, thumbnail = true)
        assertEquals(4, repo.avatarRequests)
        vm.clearAvatars()
        vm.avatar(file, thumbnail = true)
        assertEquals(5, repo.avatarRequests)
    }

    @Test
    fun `parallel avatar loads keep a consistent cache`() = runTest {
        val repo = RecordingMembers { byteArrayOf(1) }
        val vm = MembersViewModel(repo, listOf(Permission.USERS_READ))
        val files = List(30) { i -> FileRef("f$i", "/$i", "/$i/t", "image/png", 10) }
        coroutineScope { files.map { file -> async { vm.avatar(file, thumbnail = true) } }.awaitAll() }
        assertEquals(30, repo.avatarRequests)
        coroutineScope { files.map { file -> async { vm.avatar(file, thumbnail = true) } }.awaitAll() }
        assertEquals(30, repo.avatarRequests)
    }

    @Test
    fun `avatar cache evicts the least recently used bytes and retries failures`() = runTest {
        val repo = RecordingMembers { attempt ->
            if (attempt == 1) error("Temporary failure")
            ByteArray(2 * 1024 * 1024)
        }
        val vm = MembersViewModel(repo, listOf(Permission.USERS_READ))
        suspend fun load(id: String) = vm.avatar(FileRef(id, "/$id", null, "image/png", 1), thumbnail = true)
        assertFailsWith<IllegalStateException> { load("a") }
        load("a")
        load("b")
        load("a")
        load("c")
        load("a")
        assertEquals(4, repo.avatarRequests)
        load("b")
        assertEquals(5, repo.avatarRequests)
    }

    @Test
    fun `staff cannot edit and admin confirmation is tied to the selected person`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val repo = RecordingMembers()
            val staff = MembersViewModel(repo, listOf(Permission.USERS_READ))
            staff.open("one")
            advanceUntilIdle()
            assertIs<MemberDetail.Staff>(staff.state.value.detail)
            staff.create(true)
            staff.tab(MemberTab.ACCESS)
            staff.confirmErasure(true)
            staff.anonymize()
            staff.delete()
            staff.save(UserCreate("No write"))
            advanceUntilIdle()
            assertFalse(staff.state.value.creating)
            assertEquals(MemberTab.PERSONAL, staff.state.value.tab)
            assertTrue(repo.writes.isEmpty())
            val admin = MembersViewModel(repo, listOf(Permission.USERS_READ, Permission.USERS_WRITE, Permission.ACCOUNTS_ADMIN))
            admin.open("one")
            advanceUntilIdle()
            admin.tab(MemberTab.ACCESS)
            admin.confirmErasure(true)
            admin.open("two")
            advanceUntilIdle()
            admin.anonymize()
            advanceUntilIdle()
            assertTrue(repo.writes.isEmpty())
            admin.tab(MemberTab.ACCESS)
            admin.confirmErasure(true)
            admin.anonymize()
            admin.anonymize()
            advanceUntilIdle()
            assertEquals(listOf("two"), repo.writes)
            assertTrue(admin.state.value.closeRequested)
        } finally {
            Dispatchers.resetMain()
        }
    }
}

private class RecordingMembers(
    private val response: (Int) -> ByteArray = { byteArrayOf(it.toByte()) },
) : MembersRepository {
    val writes = mutableListOf<String>()
    private val now = Instant.parse("2026-01-01T00:00:00Z")
    override suspend fun detail(id: String, board: Boolean): MemberDetail = if (board) {
        MemberDetail.Board(UserBoard(id, "Person", status = MemberStatus.ACTIVE, version = 1, createdAt = now, updatedAt = now))
    } else {
        MemberDetail.Staff(UserStaff(id, "Person", status = MemberStatus.ACTIVE, version = 1, createdAt = now, updatedAt = now))
    }
    override suspend fun directory(board: Boolean) = emptyList<MemberRow>()
    override suspend fun anonymize(id: String) { writes += id }
    override suspend fun save(original: UserBoard?, member: UserCreate): UserBoard = error("Unexpected save")
    override suspend fun delete(id: String) { writes += id }
    override suspend fun invite(id: String, input: AccountCreate) { writes += id }
    override suspend fun updateAccount(id: String, input: AccountPatch) { writes += id }
    override suspend fun unlink(id: String) { writes += id }
    override suspend fun removeAccount(id: String) { writes += id }
    override suspend fun changeAvatar(id: String, image: MemberImage?) { writes += id }
    var avatarRequests = 0
        private set

    override suspend fun avatar(file: FileRef, thumbnail: Boolean): ByteArray {
        avatarRequests++
        return response(avatarRequests)
    }
}
