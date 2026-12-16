package com.bitdesal.tabala.api

import com.bitdesal.tabala.model.Attendance
import com.bitdesal.tabala.model.EmergencyContact
import com.bitdesal.tabala.model.FileRef
import com.bitdesal.tabala.model.OrgRoleSummary
import com.bitdesal.tabala.model.UserAccount
import com.bitdesal.tabala.model.UserConsent
import com.bitdesal.tabala.model.UserGuardian
import com.bitdesal.tabala.model.UserPositionSummary
import com.bitdesal.tabala.model.UserSelf
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.model.enums.AccountStatus
import com.bitdesal.tabala.model.enums.AttendanceStatus
import com.bitdesal.tabala.model.enums.DocumentKind
import com.bitdesal.tabala.model.enums.MemberStatus
import com.bitdesal.tabala.model.enums.PreferredLocale
import com.bitdesal.tabala.model.enums.Relationship
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

class MeExportResponseTest {

    private val now = Instant.parse("2026-08-15T18:00:00Z")

    @Test
    fun `MeExportResponse round-trips with formatVersion 1 and all RGPD sections`() {
        val export = MeExportResponse(
            exportedAt = now,
            user = UserSelf(
                id = "u-minor",
                name = "Pau",
                lastNames = "Vidal",
                nickname = "Pauet",
                isMinor = true,
                email = "pau@example.org",
                phoneNumber = "+34600111222",
                status = MemberStatus.ACTIVE,
                preferredLocale = PreferredLocale.CA,
                emergencyContact = EmergencyContact(
                    name = "Maria Vidal",
                    relationship = Relationship.MOTHER,
                    phone = "+34600000010",
                ),
                guardians = listOf(
                    UserGuardian(
                        name = "Maria Vidal",
                        relationship = Relationship.MOTHER,
                        phone = "+34600000010",
                        email = "maria@example.org",
                    ),
                ),
                consent = UserConsent(
                    dataProcessing = true,
                    publicProfile = false,
                    imageRights = true,
                    whatsapp = true,
                    signedAt = now,
                    signedBy = "Maria Vidal",
                ),
                account = UserAccount(
                    role = AccountRole.MEMBER,
                    loginEmail = "pau@example.org",
                    status = AccountStatus.ACTIVE,
                    googleLinked = true,
                ),
                notes = "Al·lèrgia als fruits secs",
                orgRoles = listOf(
                    OrgRoleSummary(
                        orgRoleId = "role-1",
                        name = "Pinyes",
                        areaId = "area-1",
                        areaName = "Tècnica",
                    ),
                ),
                positions = listOf(
                    UserPositionSummary(
                        positionId = "pos-1",
                        figureId = "fig-1",
                        positionTypeId = "pinya",
                    ),
                ),
                version = 2,
                createdAt = now,
                updatedAt = now,
            ),
            positions = listOf(
                UserPositionSummary(
                    positionId = "pos-1",
                    figureId = "fig-1",
                    positionTypeId = "pinya",
                ),
            ),
            attendance = listOf(
                Attendance(
                    id = "att-1",
                    eventId = "ev-1",
                    userId = "u-minor",
                    status = AttendanceStatus.YES,
                    comment = "Arribe 10 minuts tard",
                    answeredAt = now,
                    createdAt = now,
                    updatedAt = now,
                ),
            ),
            documents = listOf(
                DocumentSummary(
                    id = "doc-1",
                    title = "Consentiment signat 2026",
                    kind = DocumentKind.CONSENT,
                    date = LocalDate(2026, 8, 15),
                    file = FileRef(
                        id = "file-1",
                        url = "https://api.muixerangadelx.com/api/v1/files/file-1/consent.pdf",
                        contentType = "application/pdf",
                        size = 4096L,
                    ),
                    notes = "Signat per la mare",
                    createdAt = now,
                ),
            ),
            sessions = listOf(
                SessionSummary(
                    id = "sid-1",
                    clientType = AuthClientType.WEB,
                    userAgent = "Mozilla/5.0",
                    createdAt = now,
                    lastUsedAt = now,
                    expiresAt = Instant.parse("2026-09-14T18:00:00Z"),
                    current = true,
                ),
            ),
        )

        val encoded = TabalaJson.encodeToString(export)
        assertTrue(encoded.contains(""""formatVersion":1"""))
        assertTrue(encoded.contains(""""exportedAt":"2026-08-15T18:00:00Z""""))
        assertTrue(encoded.contains(""""kind":"consent""""))

        val decoded = TabalaJson.decodeFromString<MeExportResponse>(encoded)
        assertEquals(ME_EXPORT_FORMAT_VERSION, decoded.formatVersion)
        assertEquals(1, decoded.formatVersion)
        assertEquals(export, decoded)
    }
}
