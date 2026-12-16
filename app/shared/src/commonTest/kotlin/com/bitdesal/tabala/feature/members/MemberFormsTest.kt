package com.bitdesal.tabala.feature.members

import com.bitdesal.tabala.api.Permission
import com.bitdesal.tabala.model.*
import com.bitdesal.tabala.model.enums.MemberStatus
import com.bitdesal.tabala.model.enums.PreferredLocale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import kotlinx.datetime.LocalDate
import kotlin.test.*
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class MemberFormsTest {
    @Test
    fun `draft rejects invalid dates and numbers instead of silently clearing them`() {
        val member = UserCreate("Sam", birthDate = LocalDate.parse("1997-04-05"), memberNumber = 3)
        val draft = MemberDraft(member)
        assertFalse(draft.dirty)
        draft.birth = "2021-02-29"
        assertNull(draft.parsed())
        draft.birth = ""
        draft.number = "bad"
        assertNull(draft.parsed())
        draft.number = "7"
        draft.data = draft.data.copy(preferredLocale = PreferredLocale.EN)
        assertEquals(member.copy(birthDate = null, memberNumber = 7, preferredLocale = PreferredLocale.EN), draft.parsed())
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

private class RecordingMembers : MembersRepository {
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
    override suspend fun avatar(file: FileRef, thumbnail: Boolean): ByteArray = error("Unexpected avatar")
}
