package com.bitdesal.tabala.model

import com.bitdesal.tabala.api.MoneyCents
import com.bitdesal.tabala.api.PagedResponse
import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.model.enums.AreaKind
import com.bitdesal.tabala.model.enums.ContractStatus
import com.bitdesal.tabala.model.enums.ContractType
import com.bitdesal.tabala.model.enums.DocumentKind
import com.bitdesal.tabala.model.enums.EventCategory
import com.bitdesal.tabala.model.enums.EventStatus
import com.bitdesal.tabala.model.enums.EventType
import com.bitdesal.tabala.model.enums.FigureStatus
import com.bitdesal.tabala.model.enums.InventoryCategory
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class ContractFixturesRoundTripTest {

    @Test
    fun `decodes spec section 6_8 EventPublic JSON fixture verbatim`() {
        val raw = """
            {
              "id": "0193b2c4-0000-7000-8000-000000000001",
              "name": "I Diada Muixeranga d'Elx",
              "date": "2025-11-22T09:00:00Z",
              "endDate": null,
              "allDay": false,
              "type": "actuacio",
              "category": "diada",
              "status": "confirmed",
              "description": "Primera diada de la colla, amb colles convidades.",
              "image": {
                "id": "file-1",
                "url": "https://api.muixerangadelx.com/api/v1/files/file-1/cartell.webp",
                "contentType": "image/webp",
                "size": 183442
              },
              "gallery": [],
              "link": null,
              "location": { "latitude": 38.2669, "longitude": -0.6984 },
              "locationName": "Plaça de Baix, Elx",
              "address": null,
              "figureIds": [],
              "groupIds": ["g-1"],
              "futureUnknownField": "ignored"
            }
        """.trimIndent()

        val decoded = TabalaJson.decodeFromString<EventPublic>(raw)
        assertEquals("I Diada Muixeranga d'Elx", decoded.name)
        assertEquals(Instant.parse("2025-11-22T09:00:00Z"), decoded.date)
        assertNull(decoded.endDate)
        assertEquals(EventType.ACTUACIO, decoded.type)
        assertEquals(EventCategory.DIADA, decoded.category)
        assertEquals(EventStatus.CONFIRMED, decoded.status)
        assertEquals(183442L, decoded.image?.size)
        assertEquals(GeoPoint(38.2669, -0.6984), decoded.location)
        assertEquals(listOf("g-1"), decoded.groupIds)
    }

    @Test
    fun `remaining Create, Patch, and Public DTOs round-trip cleanly`() {
        val areaCreate = AreaCreate(name = "Tècnica", slug = "tecnica", kind = AreaKind.AREA, color = "#BB2029")
        assertEquals(areaCreate, TabalaJson.decodeFromString<AreaCreate>(TabalaJson.encodeToString(areaCreate)))

        val roleCreate = OrgRoleCreate(areaId = "a-1", name = "Mestre/a", isLead = true)
        assertEquals(roleCreate, TabalaJson.decodeFromString<OrgRoleCreate>(TabalaJson.encodeToString(roleCreate)))

        val rolePatch = OrgRolePatch(version = 2, description = PatchField.Null, isLead = PatchField.Value(false))
        assertEquals(rolePatch, TabalaJson.decodeFromString<OrgRolePatch>(TabalaJson.encodeToString(rolePatch)))

        val eventCreate = EventCreate(
            name = "Assaig divendres",
            date = Instant.parse("2026-09-04T19:00:00Z"),
            category = EventCategory.ASSAIG,
        )
        assertEquals(eventCreate, TabalaJson.decodeFromString<EventCreate>(TabalaJson.encodeToString(eventCreate)))

        val contractCreate = ContractCreate(
            title = "Subvenció Ajuntament",
            type = ContractType.GRANT,
            status = ContractStatus.TO_CONTACT,
            amount = MoneyCents(120000),
        )
        assertEquals(
            contractCreate,
            TabalaJson.decodeFromString<ContractCreate>(TabalaJson.encodeToString(contractCreate)),
        )

        val advance = AdvanceContractRequest(version = 3)
        assertEquals(advance, TabalaJson.decodeFromString<AdvanceContractRequest>(TabalaJson.encodeToString(advance)))

        val inventoryCreate = InventoryItemCreate(
            name = "Faixa blava",
            category = InventoryCategory.CLOTHING,
            variants = listOf(InventoryVariant("única", 10, 2)),
            unitCost = MoneyCents(850),
        )
        assertEquals(
            inventoryCreate,
            TabalaJson.decodeFromString<InventoryItemCreate>(TabalaJson.encodeToString(inventoryCreate)),
        )

        val inventoryPatch = InventoryItemPatch(
            version = 2,
            salePrice = PatchField.Null,
            archived = PatchField.Value(true),
        )
        assertEquals(
            inventoryPatch,
            TabalaJson.decodeFromString<InventoryItemPatch>(TabalaJson.encodeToString(inventoryPatch)),
        )

        val groupPublic = GroupPublic(id = "g-1", name = "Muixeranga d'Elx", isOwn = true)
        assertEquals(groupPublic, TabalaJson.decodeFromString<GroupPublic>(TabalaJson.encodeToString(groupPublic)))

        val groupPatch = GroupPatch(version = 1, website = PatchField.Null)
        assertEquals(groupPatch, TabalaJson.decodeFromString<GroupPatch>(TabalaJson.encodeToString(groupPatch)))

        val achievementCreate = AchievementCreate(title = "Torre de 5", year = 2026)
        assertEquals(
            achievementCreate,
            TabalaJson.decodeFromString<AchievementCreate>(TabalaJson.encodeToString(achievementCreate)),
        )

        val achievementPatch = AchievementPatch(version = 1, subtitle = PatchField.Null)
        assertEquals(
            achievementPatch,
            TabalaJson.decodeFromString<AchievementPatch>(TabalaJson.encodeToString(achievementPatch)),
        )

        val achievementPublic = AchievementPublic(id = "ach-1", title = "Torre de 5", year = 2026)
        assertEquals(
            achievementPublic,
            TabalaJson.decodeFromString<AchievementPublic>(TabalaJson.encodeToString(achievementPublic)),
        )

        val figureCreate = FigureCreate(name = "Pinet", defaultTemplateId = "tpl-1", status = FigureStatus.LEARNING)
        assertEquals(figureCreate, TabalaJson.decodeFromString<FigureCreate>(TabalaJson.encodeToString(figureCreate)))

        val figurePatch = FigurePatch(version = 4, videoUrl = PatchField.Null)
        assertEquals(figurePatch, TabalaJson.decodeFromString<FigurePatch>(TabalaJson.encodeToString(figurePatch)))

        val posTypeCreate = PositionTypeCreate(name = "Baix")
        assertEquals(
            posTypeCreate,
            TabalaJson.decodeFromString<PositionTypeCreate>(TabalaJson.encodeToString(posTypeCreate)),
        )

        val posTypePatch = PositionTypePatch(version = 1, name = PatchField.Value("Bases"))
        assertEquals(
            posTypePatch,
            TabalaJson.decodeFromString<PositionTypePatch>(TabalaJson.encodeToString(posTypePatch)),
        )

        val posTypePublic = PositionTypePublic(id = "baix", name = "Baix")
        assertEquals(
            posTypePublic,
            TabalaJson.decodeFromString<PositionTypePublic>(TabalaJson.encodeToString(posTypePublic)),
        )

        val docCreate = DocumentCreate(title = "Estatuts", kind = DocumentKind.STATUTES, date = LocalDate(2022, 1, 1))
        assertEquals(docCreate, TabalaJson.decodeFromString<DocumentCreate>(TabalaJson.encodeToString(docCreate)))

        val docPatch = DocumentPatch(version = 2, notes = PatchField.Null)
        assertEquals(docPatch, TabalaJson.decodeFromString<DocumentPatch>(TabalaJson.encodeToString(docPatch)))

        val paged = PagedResponse(items = listOf(posTypePublic), page = 1, perPage = 50, totalItems = 1, totalPages = 1)
        assertEquals(
            paged,
            TabalaJson.decodeFromString<PagedResponse<PositionTypePublic>>(TabalaJson.encodeToString(paged)),
        )
    }
}
