package com.bitdesal.tabala.model

import com.bitdesal.tabala.api.MoneyCents
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.model.enums.AccountStatus
import com.bitdesal.tabala.model.enums.PaymentMethod
import com.bitdesal.tabala.model.enums.Relationship
import com.bitdesal.tabala.model.enums.ShirtSize
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.time.Instant

class ValueTypesTest {

    @Test
    fun `common value types round-trip cleanly`() {
        val fileRef = FileRef(
            id = "f-1",
            url = "https://api.muixerangadelx.com/api/v1/files/f-1/cartell.webp",
            thumbUrl = "https://api.muixerangadelx.com/api/v1/files/f-1/thumb/cartell.webp",
            contentType = "image/webp",
            size = 183442L,
        )
        assertEquals(fileRef, TabalaJson.decodeFromString<FileRef>(TabalaJson.encodeToString(fileRef)))

        val fileRefNoThumb = FileRef(
            id = "f-2",
            url = "https://api.muixerangadelx.com/api/v1/files/f-2/doc.pdf",
            contentType = "application/pdf",
            size = 9000L,
        )
        val encodedNoThumb = TabalaJson.encodeToString(fileRefNoThumb)
        assertFalse(encodedNoThumb.contains("thumbUrl"))
        assertEquals(fileRefNoThumb, TabalaJson.decodeFromString<FileRef>(encodedNoThumb))

        val geoPoint = GeoPoint(latitude = 38.2669, longitude = -0.6984)
        assertEquals(geoPoint, TabalaJson.decodeFromString<GeoPoint>(TabalaJson.encodeToString(geoPoint)))

        val address = PostalAddress(
            street = "Plaça de Baix, 1",
            postalCode = "03202",
            city = "Elx",
            province = "Alacant",
        )
        assertEquals(address, TabalaJson.decodeFromString<PostalAddress>(TabalaJson.encodeToString(address)))

        val social = SocialLinks(instagram = "@muixerangadelx", youtube = "https://youtube.com/@muixerangadelx")
        assertEquals(social, TabalaJson.decodeFromString<SocialLinks>(TabalaJson.encodeToString(social)))

        val summary = AttendanceSummary(yes = 30, no = 5, maybe = 3, attended = 28, absent = 2)
        assertEquals(summary, TabalaJson.decodeFromString<AttendanceSummary>(TabalaJson.encodeToString(summary)))
    }

    @Test
    fun `user value types round-trip cleanly`() {
        val sizes = UserSizes(shirt = ShirtSize.KIDS_8, trousers = "38")
        assertEquals(sizes, TabalaJson.decodeFromString<UserSizes>(TabalaJson.encodeToString(sizes)))

        val emergency = EmergencyContact(
            name = "Maria Pérez",
            relationship = Relationship.MOTHER,
            phone = "+34600111222",
        )
        assertEquals(emergency, TabalaJson.decodeFromString<EmergencyContact>(TabalaJson.encodeToString(emergency)))

        val consent = UserConsent(
            dataProcessing = true,
            publicProfile = true,
            imageRights = false,
            whatsapp = true,
            signedAt = Instant.parse("2026-08-15T18:00:00Z"),
            signedBy = "Maria Pérez",
        )
        assertEquals(consent, TabalaJson.decodeFromString<UserConsent>(TabalaJson.encodeToString(consent)))

        val account = UserAccount(
            role = AccountRole.BOARD,
            loginEmail = "toni@example.org",
            status = AccountStatus.ACTIVE,
            invitedAt = Instant.parse("2026-01-10T10:00:00Z"),
            lastLoginAt = Instant.parse("2026-08-15T18:00:00Z"),
            googleLinked = true,
        )
        assertEquals(account, TabalaJson.decodeFromString<UserAccount>(TabalaJson.encodeToString(account)))

        val guardian = UserGuardian(
            name = "Maria Pérez",
            relationship = Relationship.LEGAL_GUARDIAN,
            phone = "+34600111222",
            email = "maria@example.org",
            userId = "u-2",
        )
        assertEquals(guardian, TabalaJson.decodeFromString<UserGuardian>(TabalaJson.encodeToString(guardian)))

        val orgRole = OrgRoleSummary(
            orgRoleId = "r-1",
            name = "Presidència",
            areaId = "a-board",
            areaName = "Junta directiva",
        )
        assertEquals(orgRole, TabalaJson.decodeFromString<OrgRoleSummary>(TabalaJson.encodeToString(orgRole)))

        val position = UserPositionSummary(
            positionId = "p-1",
            figureId = "fig-1",
            positionTypeId = "baix",
        )
        assertEquals(position, TabalaJson.decodeFromString<UserPositionSummary>(TabalaJson.encodeToString(position)))
    }

    @Test
    fun `contract and inventory value types round-trip cleanly`() {
        val client = ContractClient(
            name = "Ajuntament de Novelda",
            taxId = "P0309300E",
            municipality = "Novelda",
            address = "Plaça Vella, 1",
        )
        assertEquals(client, TabalaJson.decodeFromString<ContractClient>(TabalaJson.encodeToString(client)))

        val contact = ContractContact(
            name = "Joan Garcia",
            position = "Regidor de Cultura",
            phone = "+34600333444",
            email = "cultura@novelda.es",
            verifiedAt = LocalDate(2026, 4, 10),
        )
        assertEquals(contact, TabalaJson.decodeFromString<ContractContact>(TabalaJson.encodeToString(contact)))

        val grant = ContractGrant(
            body = "Diputació d'Alacant",
            call = "Cultura 2026",
            applicationDeadline = LocalDate(2026, 5, 1),
            justificationDeadline = LocalDate(2026, 11, 30),
            requestedAmount = MoneyCents(200000),
            grantedAmount = MoneyCents(150000),
        )
        assertEquals(grant, TabalaJson.decodeFromString<ContractGrant>(TabalaJson.encodeToString(grant)))

        val billing = ContractBilling(
            invoiceNumber = "2026-004",
            invoicedAt = LocalDate(2026, 9, 1),
            paidAt = LocalDate(2026, 9, 15),
            paymentMethod = PaymentMethod.TRANSFER,
        )
        assertEquals(billing, TabalaJson.decodeFromString<ContractBilling>(TabalaJson.encodeToString(billing)))

        val variant = InventoryVariant(label = "M", quantity = 12, minStock = 5)
        assertEquals(variant, TabalaJson.decodeFromString<InventoryVariant>(TabalaJson.encodeToString(variant)))
    }
}
