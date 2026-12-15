package com.bitdesal.tabala.model.enums

import com.bitdesal.tabala.i18n.labelCa
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EnumsAndLabelsTest {

    private val json = Json

    @Test
    fun `every enum serializes with expected snake_case wire values`() {
        assertWireValues(
            AccountRole.serializer(),
            mapOf(
                AccountRole.MEMBER to "member",
                AccountRole.TECHNICAL to "technical",
                AccountRole.BOARD to "board",
                AccountRole.ADMIN to "admin",
            ),
            AccountRole.entries,
        )
        assertWireValues(
            AccountStatus.serializer(),
            mapOf(
                AccountStatus.INVITED to "invited",
                AccountStatus.ACTIVE to "active",
                AccountStatus.DISABLED to "disabled",
            ),
            AccountStatus.entries,
        )
        assertWireValues(
            MemberStatus.serializer(),
            mapOf(
                MemberStatus.ACTIVE to "active",
                MemberStatus.INACTIVE to "inactive",
                MemberStatus.ON_LEAVE to "on_leave",
                MemberStatus.DELETED to "deleted",
            ),
            MemberStatus.entries,
        )
        assertWireValues(
            MembershipType.serializer(),
            mapOf(
                MembershipType.MEMBER to "member",
                MembershipType.COLLABORATOR to "collaborator",
                MembershipType.HONORARY to "honorary",
            ),
            MembershipType.entries,
        )
        assertWireValues(
            Relationship.serializer(),
            mapOf(
                Relationship.MOTHER to "mother",
                Relationship.FATHER to "father",
                Relationship.LEGAL_GUARDIAN to "legal_guardian",
                Relationship.PARTNER to "partner",
                Relationship.SIBLING to "sibling",
                Relationship.GRANDPARENT to "grandparent",
                Relationship.FRIEND to "friend",
                Relationship.OTHER to "other",
            ),
            Relationship.entries,
        )
        assertWireValues(
            ShirtSize.serializer(),
            mapOf(
                ShirtSize.XS to "xs",
                ShirtSize.S to "s",
                ShirtSize.M to "m",
                ShirtSize.L to "l",
                ShirtSize.XL to "xl",
                ShirtSize.XXL to "xxl",
                ShirtSize.XXXL to "xxxl",
                ShirtSize.KIDS_4 to "kids_4",
                ShirtSize.KIDS_6 to "kids_6",
                ShirtSize.KIDS_8 to "kids_8",
                ShirtSize.KIDS_10 to "kids_10",
                ShirtSize.KIDS_12 to "kids_12",
                ShirtSize.KIDS_14 to "kids_14",
            ),
            ShirtSize.entries,
        )
        assertWireValues(
            PreferredLocale.serializer(),
            mapOf(
                PreferredLocale.CA to "ca",
                PreferredLocale.ES to "es",
                PreferredLocale.EN to "en",
            ),
            PreferredLocale.entries,
        )
        assertWireValues(
            AreaKind.serializer(),
            mapOf(
                AreaKind.BOARD to "board",
                AreaKind.AREA to "area",
            ),
            AreaKind.entries,
        )
        assertWireValues(
            AreaStatus.serializer(),
            mapOf(
                AreaStatus.ACTIVE to "active",
                AreaStatus.DEVELOPING to "developing",
                AreaStatus.INACTIVE to "inactive",
            ),
            AreaStatus.entries,
        )
        assertWireValues(
            MeetingFrequency.serializer(),
            mapOf(
                MeetingFrequency.WEEKLY to "weekly",
                MeetingFrequency.BIWEEKLY to "biweekly",
                MeetingFrequency.MONTHLY to "monthly",
                MeetingFrequency.AS_NEEDED to "as_needed",
            ),
            MeetingFrequency.entries,
        )
        assertWireValues(
            EventType.serializer(),
            mapOf(
                EventType.ASSAIG to "assaig",
                EventType.ACTUACIO to "actuacio",
                EventType.ALTRE to "altre",
            ),
            EventType.entries,
        )
        assertWireValues(
            EventCategory.serializer(),
            mapOf(
                EventCategory.ACTUACIO to "actuacio",
                EventCategory.TALLER to "taller",
                EventCategory.DIADA to "diada",
                EventCategory.TROBADA to "trobada",
                EventCategory.ASSAIG to "assaig",
                EventCategory.REUNIO to "reunio",
                EventCategory.TERMINI to "termini",
                EventCategory.ALTRE to "altre",
            ),
            EventCategory.entries,
        )
        assertWireValues(
            EventStatus.serializer(),
            mapOf(
                EventStatus.PLANNED to "planned",
                EventStatus.CONFIRMED to "confirmed",
                EventStatus.DONE to "done",
                EventStatus.CANCELLED to "cancelled",
            ),
            EventStatus.entries,
        )
        assertWireValues(
            DressCode.serializer(),
            mapOf(
                DressCode.FULL to "full",
                DressCode.SHIRT to "shirt",
                DressCode.CASUAL to "casual",
                DressCode.NONE to "none",
            ),
            DressCode.entries,
        )
        assertWireValues(
            ContractType.serializer(),
            mapOf(
                ContractType.DIPU_CATALOG to "dipu_catalog",
                ContractType.GRANT to "grant",
                ContractType.DIRECT to "direct",
                ContractType.EXCHANGE to "exchange",
                ContractType.NEIGHBOURHOOD_PARTY to "neighbourhood_party",
                ContractType.OTHER to "other",
            ),
            ContractType.entries,
        )
        assertWireValues(
            ContractStatus.serializer(),
            mapOf(
                ContractStatus.TO_CONTACT to "to_contact",
                ContractStatus.CONTACTED to "contacted",
                ContractStatus.PROPOSAL_SENT to "proposal_sent",
                ContractStatus.NEGOTIATING to "negotiating",
                ContractStatus.CONFIRMED to "confirmed",
                ContractStatus.DONE to "done",
                ContractStatus.INVOICED to "invoiced",
                ContractStatus.PAID to "paid",
                ContractStatus.DISCARDED to "discarded",
            ),
            ContractStatus.entries,
        )
        assertWireValues(
            PaymentMethod.serializer(),
            mapOf(
                PaymentMethod.TRANSFER to "transfer",
                PaymentMethod.CASH to "cash",
                PaymentMethod.BIZUM to "bizum",
                PaymentMethod.OTHER to "other",
            ),
            PaymentMethod.entries,
        )
        assertWireValues(
            InventoryCategory.serializer(),
            mapOf(
                InventoryCategory.MERCH to "merch",
                InventoryCategory.CLOTHING to "clothing",
                InventoryCategory.TECHNICAL to "technical",
                InventoryCategory.OTHER to "other",
            ),
            InventoryCategory.entries,
        )
        assertWireValues(
            ItemCondition.serializer(),
            mapOf(
                ItemCondition.NEW to "new",
                ItemCondition.GOOD to "good",
                ItemCondition.WORN to "worn",
                ItemCondition.BROKEN to "broken",
                ItemCondition.LOST to "lost",
            ),
            ItemCondition.entries,
        )
        assertWireValues(
            FigureStatus.serializer(),
            mapOf(
                FigureStatus.LEARNING to "learning",
                FigureStatus.CONSOLIDATED to "consolidated",
                FigureStatus.RETIRED to "retired",
            ),
            FigureStatus.entries,
        )
        assertWireValues(
            DocumentKind.serializer(),
            mapOf(
                DocumentKind.MINUTES to "minutes",
                DocumentKind.INVOICE to "invoice",
                DocumentKind.CONTRACT to "contract",
                DocumentKind.GRANT to "grant",
                DocumentKind.STATUTES to "statutes",
                DocumentKind.INSURANCE to "insurance",
                DocumentKind.CONSENT to "consent",
                DocumentKind.OTHER to "other",
            ),
            DocumentKind.entries,
        )
        assertWireValues(
            AttendanceStatus.serializer(),
            mapOf(
                AttendanceStatus.YES to "yes",
                AttendanceStatus.NO to "no",
                AttendanceStatus.MAYBE to "maybe",
                AttendanceStatus.ATTENDED to "attended",
                AttendanceStatus.ABSENT to "absent",
            ),
            AttendanceStatus.entries,
        )
    }

    @Test
    fun `every enum value has a non-blank Valencian labelCa`() {
        AccountRole.entries.forEach { assertTrue(it.labelCa().isNotBlank()) }
        AccountStatus.entries.forEach { assertTrue(it.labelCa().isNotBlank()) }
        MemberStatus.entries.forEach { assertTrue(it.labelCa().isNotBlank()) }
        MembershipType.entries.forEach { assertTrue(it.labelCa().isNotBlank()) }
        Relationship.entries.forEach { assertTrue(it.labelCa().isNotBlank()) }
        ShirtSize.entries.forEach { assertTrue(it.labelCa().isNotBlank()) }
        PreferredLocale.entries.forEach { assertTrue(it.labelCa().isNotBlank()) }
        AreaKind.entries.forEach { assertTrue(it.labelCa().isNotBlank()) }
        AreaStatus.entries.forEach { assertTrue(it.labelCa().isNotBlank()) }
        MeetingFrequency.entries.forEach { assertTrue(it.labelCa().isNotBlank()) }
        EventType.entries.forEach { assertTrue(it.labelCa().isNotBlank()) }
        EventCategory.entries.forEach { assertTrue(it.labelCa().isNotBlank()) }
        EventStatus.entries.forEach { assertTrue(it.labelCa().isNotBlank()) }
        DressCode.entries.forEach { assertTrue(it.labelCa().isNotBlank()) }
        ContractType.entries.forEach { assertTrue(it.labelCa().isNotBlank()) }
        ContractStatus.entries.forEach { assertTrue(it.labelCa().isNotBlank()) }
        PaymentMethod.entries.forEach { assertTrue(it.labelCa().isNotBlank()) }
        InventoryCategory.entries.forEach { assertTrue(it.labelCa().isNotBlank()) }
        ItemCondition.entries.forEach { assertTrue(it.labelCa().isNotBlank()) }
        FigureStatus.entries.forEach { assertTrue(it.labelCa().isNotBlank()) }
        DocumentKind.entries.forEach { assertTrue(it.labelCa().isNotBlank()) }
        AttendanceStatus.entries.forEach { assertTrue(it.labelCa().isNotBlank()) }

        assertEquals("Eliminat", MemberStatus.DELETED.labelCa())
        assertEquals("Junta directiva", AreaKind.BOARD.labelCa())
        assertEquals("Àrea", AreaKind.AREA.labelCa())
        assertEquals("Infantil 14", ShirtSize.KIDS_14.labelCa())
        assertEquals("Valencià", PreferredLocale.CA.labelCa())
        assertEquals("Segons necessitat", MeetingFrequency.AS_NEEDED.labelCa())
    }

    private fun <T> assertWireValues(
        serializer: KSerializer<T>,
        expected: Map<T, String>,
        entries: List<T>,
    ) {
        assertEquals(entries.size, expected.size)
        for ((value, wire) in expected) {
            val encoded = json.encodeToString(serializer, value)
            assertEquals("\"$wire\"", encoded)
            assertEquals(value, json.decodeFromString(serializer, encoded))
        }
    }
}
