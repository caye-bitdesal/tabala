package com.bitdesal.tabala.model

import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.model.enums.AccountStatus
import com.bitdesal.tabala.model.enums.AreaKind
import com.bitdesal.tabala.model.enums.AreaStatus
import com.bitdesal.tabala.model.enums.MeetingFrequency
import com.bitdesal.tabala.model.enums.MemberStatus
import com.bitdesal.tabala.model.enums.MembershipType
import com.bitdesal.tabala.model.enums.PreferredLocale
import com.bitdesal.tabala.model.enums.Relationship
import com.bitdesal.tabala.model.enums.ShirtSize
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class UserAndOrgChartDtosTest {

    private val now = Instant.parse("2026-08-15T18:00:00Z")

    @Test
    fun `User audience DTOs serialize cleanly without boardRole fields`() {
        val self = UserSelf(
            id = "u-1",
            name = "Toni",
            lastNames = "Pérez",
            nickname = "Tabalet",
            isMinor = true,
            email = "toni@example.org",
            phoneNumber = "+34600111222",
            address = PostalAddress(city = "Elx"),
            status = MemberStatus.ACTIVE,
            membershipType = MembershipType.MEMBER,
            joinedAt = LocalDate(2023, 9, 1),
            heightCm = 145,
            sizes = UserSizes(shirt = ShirtSize.KIDS_12, trousers = "34"),
            preferredLocale = PreferredLocale.CA,
            emergencyContact = EmergencyContact(name = "Maria", relationship = Relationship.MOTHER, phone = "+34600000001"),
            guardians = listOf(UserGuardian(name = "Maria", relationship = Relationship.MOTHER, phone = "+34600000001")),
            consent = UserConsent(dataProcessing = true, signedAt = now, signedBy = "Maria"),
            account = UserAccount(role = AccountRole.MEMBER, loginEmail = "toni@example.org", status = AccountStatus.ACTIVE),
            notes = "Porta faixa blava",
            version = 2,
            createdAt = now,
            updatedAt = now,
        )
        val selfJson = TabalaJson.encodeToString(self)
        assertFalse(selfJson.contains("boardRole"))
        assertEquals(self, TabalaJson.decodeFromString<UserSelf>(selfJson))

        val board = UserBoard(
            id = "u-1",
            name = "Toni",
            birthDate = LocalDate(2014, 5, 2),
            isMinor = true,
            documentId = "12345678A",
            status = MemberStatus.ACTIVE,
            memberNumber = 42,
            preferredLocale = PreferredLocale.ES,
            guardians = listOf(UserGuardian(name = "Maria", relationship = Relationship.MOTHER)),
            version = 2,
            createdAt = now,
            updatedAt = now,
        )
        val boardJson = TabalaJson.encodeToString(board)
        assertFalse(boardJson.contains("boardRole"))
        assertEquals(board, TabalaJson.decodeFromString<UserBoard>(boardJson))

        val staff = UserStaff(
            id = "u-1",
            name = "Toni",
            isMinor = true,
            status = MemberStatus.ACTIVE,
            heightCm = 145,
            version = 2,
            createdAt = now,
            updatedAt = now,
        )
        assertEquals(staff, TabalaJson.decodeFromString<UserStaff>(TabalaJson.encodeToString(staff)))

        val publicUser = UserPublic(
            id = "u-2",
            name = "Anna",
            lastNames = "Soler",
            orgRoles = listOf(OrgRoleSummary("r-1", "Presidència", "a-1", "Junta directiva")),
        )
        assertEquals(publicUser, TabalaJson.decodeFromString<UserPublic>(TabalaJson.encodeToString(publicUser)))
    }

    @Test
    fun `UserPatch, UserPatchMe, AccountPatch, and AnonymizeRequest use PatchField and version`() {
        val patchMe = UserPatchMe(
            version = 4,
            nickname = PatchField.Null,
            preferredLocale = PatchField.Value(PreferredLocale.ES),
            consent = PatchField.Value(
                UserConsentPatch(
                    dataProcessing = PatchField.Value(true),
                    signedBy = PatchField.Value("Toni Pérez"),
                ),
            ),
        )
        val patchMeJson = TabalaJson.encodeToString(patchMe)
        assertTrue(patchMeJson.contains(""""nickname":null"""))
        assertTrue(patchMeJson.contains(""""preferredLocale":"es""""))
        assertFalse(patchMeJson.contains("phoneNumber"))
        assertEquals(patchMe, TabalaJson.decodeFromString<UserPatchMe>(patchMeJson))

        val userPatch = UserPatch(
            version = 3,
            status = PatchField.Value(MemberStatus.DELETED),
            notes = PatchField.Null,
        )
        assertEquals(userPatch, TabalaJson.decodeFromString<UserPatch>(TabalaJson.encodeToString(userPatch)))

        val accountCreate = AccountCreate(loginEmail = "toni@example.org", role = AccountRole.TECHNICAL)
        assertEquals(accountCreate, TabalaJson.decodeFromString<AccountCreate>(TabalaJson.encodeToString(accountCreate)))

        val accountPatch = AccountPatch(version = 1, role = PatchField.Value(AccountRole.BOARD))
        assertEquals(accountPatch, TabalaJson.decodeFromString<AccountPatch>(TabalaJson.encodeToString(accountPatch)))

        val anonymize = AnonymizeRequest(confirm = true)
        assertEquals(anonymize, TabalaJson.decodeFromString<AnonymizeRequest>(TabalaJson.encodeToString(anonymize)))
    }

    @Test
    fun `OrgChart private and public DTOs round-trip cleanly`() {
        val holder = OrgRoleHolder(id = "u-2", name = "Anna", lastNames = "Soler")
        val role = OrgRole(
            id = "r-1",
            areaId = "a-board",
            name = "Presidència",
            isLead = true,
            order = 1,
            holderIds = listOf("u-2"),
            holders = listOf(holder),
            vacant = false,
            version = 1,
            createdAt = now,
            updatedAt = now,
        )
        val area = Area(
            id = "a-board",
            name = "Junta directiva",
            slug = "junta-directiva",
            kind = AreaKind.BOARD,
            status = AreaStatus.ACTIVE,
            order = 0,
            color = "#14005E",
            meetingFrequency = MeetingFrequency.MONTHLY,
            notes = "Reunió primer dilluns",
            roles = listOf(role),
            version = 1,
            createdAt = now,
            updatedAt = now,
        )
        val orgChart = OrgChartResponse(areas = listOf(area))
        assertEquals(orgChart, TabalaJson.decodeFromString<OrgChartResponse>(TabalaJson.encodeToString(orgChart)))

        val publicOrgChart = PublicOrgChartResponse(
            areas = listOf(
                AreaPublic(
                    id = "a-board",
                    name = "Junta directiva",
                    slug = "junta-directiva",
                    kind = AreaKind.BOARD,
                    order = 0,
                    roles = listOf(
                        OrgRolePublic(
                            id = "r-1",
                            areaId = "a-board",
                            name = "Presidència",
                            isLead = true,
                            order = 1,
                            holders = listOf(holder),
                        ),
                    ),
                ),
            ),
        )
        val publicJson = TabalaJson.encodeToString(publicOrgChart)
        assertFalse(publicJson.contains("vacant"))
        assertFalse(publicJson.contains("notes"))
        assertEquals(publicOrgChart, TabalaJson.decodeFromString<PublicOrgChartResponse>(publicJson))

        val areaPatch = AreaPatch(
            version = 2,
            meetingFrequency = PatchField.Value(MeetingFrequency.BIWEEKLY),
            notes = PatchField.Null,
        )
        assertEquals(areaPatch, TabalaJson.decodeFromString<AreaPatch>(TabalaJson.encodeToString(areaPatch)))

        val holdersUpdate = OrgRoleHoldersUpdate(holderIds = listOf("u-2", "u-3"), version = 3)
        assertEquals(
            holdersUpdate,
            TabalaJson.decodeFromString<OrgRoleHoldersUpdate>(TabalaJson.encodeToString(holdersUpdate)),
        )
    }
}
