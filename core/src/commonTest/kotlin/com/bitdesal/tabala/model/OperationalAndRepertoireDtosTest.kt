package com.bitdesal.tabala.model

import com.bitdesal.tabala.api.MoneyCents
import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.model.enums.AttendanceStatus
import com.bitdesal.tabala.model.enums.ContractStatus
import com.bitdesal.tabala.model.enums.ContractType
import com.bitdesal.tabala.model.enums.DocumentKind
import com.bitdesal.tabala.model.enums.DressCode
import com.bitdesal.tabala.model.enums.EventCategory
import com.bitdesal.tabala.model.enums.EventStatus
import com.bitdesal.tabala.model.enums.EventType
import com.bitdesal.tabala.model.enums.FigureStatus
import com.bitdesal.tabala.model.enums.InventoryCategory
import com.bitdesal.tabala.model.enums.ItemCondition
import com.bitdesal.tabala.model.enums.PaymentMethod
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class OperationalAndRepertoireDtosTest {

    private val now = Instant.parse("2026-08-15T18:00:00Z")
    private val later = Instant.parse("2026-08-15T21:00:00Z")
    private val fileRef = FileRef(
        id = "f-1",
        url = "https://api.muixerangadelx.com/api/v1/files/f-1/photo.webp",
        thumbUrl = "https://api.muixerangadelx.com/api/v1/files/f-1/thumb/photo.webp",
        contentType = "image/webp",
        size = 42000L,
    )

    @Test
    fun `Event DTOs round-trip cleanly`() {
        val event = Event(
            id = "e-1",
            name = "I Diada Muixeranga d'Elx",
            date = now,
            endDate = later,
            allDay = false,
            type = EventType.ACTUACIO,
            category = EventCategory.DIADA,
            status = EventStatus.CONFIRMED,
            published = true,
            description = "Primera diada de la colla.",
            image = fileRef,
            gallery = listOf(fileRef),
            location = GeoPoint(38.2669, -0.6984),
            locationName = "Plaça de Baix, Elx",
            figureIds = listOf("fig-1"),
            groupIds = listOf("g-1"),
            dressCode = DressCode.FULL,
            attendanceOpen = true,
            notes = "Permís sol·licitat",
            contractId = "c-1",
            documentIds = listOf("d-1"),
            attendanceSummary = AttendanceSummary(yes = 25, maybe = 3),
            version = 2,
            createdAt = now,
            updatedAt = now,
        )
        assertEquals(event, TabalaJson.decodeFromString<Event>(TabalaJson.encodeToString(event)))

        val eventPublic = EventPublic(
            id = "e-1",
            name = "I Diada Muixeranga d'Elx",
            date = now,
            type = EventType.ACTUACIO,
            category = EventCategory.DIADA,
            status = EventStatus.CONFIRMED,
        )
        assertEquals(eventPublic, TabalaJson.decodeFromString<EventPublic>(TabalaJson.encodeToString(eventPublic)))

        val eventPatch = EventPatch(version = 2, name = PatchField.Value("II Diada"), notes = PatchField.Null)
        assertEquals(eventPatch, TabalaJson.decodeFromString<EventPatch>(TabalaJson.encodeToString(eventPatch)))
    }

    @Test
    fun `Contract DTOs use MoneyCents and PatchField accurately`() {
        val contract = Contract(
            id = "c-1",
            title = "Ajuntament de Novelda – catàleg Dipu",
            type = ContractType.DIPU_CATALOG,
            status = ContractStatus.CONFIRMED,
            client = ContractClient(name = "Ajuntament de Novelda", municipality = "Novelda"),
            contact = ContractContact(name = "Joan", email = "cultura@novelda.es", verifiedAt = LocalDate(2026, 4, 1)),
            amount = MoneyCents(45000),
            vatIncluded = false,
            performanceDate = now,
            nextAction = "Enviar factura",
            nextActionAt = LocalDate(2026, 8, 20),
            billing = ContractBilling(invoiceNumber = "2026-01", paymentMethod = PaymentMethod.TRANSFER),
            overdue = false,
            version = 3,
            createdAt = now,
            updatedAt = now,
        )
        val encoded = TabalaJson.encodeToString(contract)
        assertTrue(encoded.contains(""""amount":450.00"""))
        assertEquals(contract, TabalaJson.decodeFromString<Contract>(encoded))

        val summary = ContractSummary(
            confirmedIncome = MoneyCents(125000),
            openCount = 4,
            openAmount = MoneyCents(90000),
            pendingPaymentAmount = MoneyCents(45000),
            overdueCount = 1,
            dipuCatalog = DipuCatalogSummary(confirmed = 3, limit = 5, total = 4),
            byStatus = mapOf(
                ContractStatus.CONFIRMED to ContractStatusSummary(count = 2, amount = MoneyCents(90000)),
            ),
        )
        assertEquals(summary, TabalaJson.decodeFromString<ContractSummary>(TabalaJson.encodeToString(summary)))

        val createEventReq = CreateEventFromContractRequest(date = now, endDate = later, allDay = false)
        assertEquals(
            createEventReq,
            TabalaJson.decodeFromString<CreateEventFromContractRequest>(TabalaJson.encodeToString(createEventReq)),
        )

        val contractPatch = ContractPatch(
            version = 3,
            amount = PatchField.Value(MoneyCents(50000)),
            discardReason = PatchField.Null,
        )
        assertEquals(
            contractPatch,
            TabalaJson.decodeFromString<ContractPatch>(TabalaJson.encodeToString(contractPatch)),
        )
    }

    @Test
    fun `InventoryItem DTOs include supplier reorder, sales counters, and MoneyCents`() {
        val item = InventoryItem(
            id = "inv-1",
            name = "Camiseta oficial",
            category = InventoryCategory.MERCH,
            variants = listOf(InventoryVariant("S", 10, 5), InventoryVariant("M", 2, 5)),
            totalQuantity = 12,
            lowStock = true,
            forSale = true,
            salePrice = MoneyCents(1500),
            memberPrice = MoneyCents(1200),
            unitCost = MoneyCents(650),
            supplier = "Tèxtil Elx",
            supplierContact = "comandes@textilelx.es",
            supplierReference = "REF-42",
            minOrderQty = 50,
            leadTime = "2 setmanes",
            lastOrderedAt = LocalDate(2026, 3, 1),
            unitsSold = 34,
            revenue = MoneyCents(51000),
            condition = ItemCondition.NEW,
            storageLocation = "Magatzem local",
            version = 4,
            createdAt = now,
            updatedAt = now,
        )
        val encoded = TabalaJson.encodeToString(item)
        assertTrue(encoded.contains(""""salePrice":15.00"""))
        assertTrue(encoded.contains(""""revenue":510.00"""))
        assertEquals(item, TabalaJson.decodeFromString<InventoryItem>(encoded))

        val sell = InventorySellRequest(variant = "M", quantity = 2, unitPrice = MoneyCents(1500))
        assertEquals(sell, TabalaJson.decodeFromString<InventorySellRequest>(TabalaJson.encodeToString(sell)))

        val adjust = InventoryAdjustRequest(variant = "S", delta = -1)
        assertEquals(adjust, TabalaJson.decodeFromString<InventoryAdjustRequest>(TabalaJson.encodeToString(adjust)))

        val summary = InventorySummary(
            itemCount = 12,
            merchUnits = 150,
            merchSaleValue = MoneyCents(225000),
            lowStockCount = 3,
            uncountedCount = 1,
        )
        assertEquals(summary, TabalaJson.decodeFromString<InventorySummary>(TabalaJson.encodeToString(summary)))
    }

    @Test
    fun `Group, Achievement, Figure, Position, PositionType, Document, and Attendance DTOs round-trip`() {
        val group = Group(
            id = "g-1",
            name = "Muixeranga d'Elx",
            subtitle = "Fem pinya com una tabala",
            foundation = 2022,
            faixa = listOf("#14005E"),
            shirt = listOf("#BB2029", "#FFC432"),
            trousers = listOf("#FFFFFF"),
            isOwn = true,
            socialLinks = SocialLinks(instagram = "@muixerangadelx"),
            version = 1,
            createdAt = now,
            updatedAt = now,
        )
        assertEquals(group, TabalaJson.decodeFromString<Group>(TabalaJson.encodeToString(group)))

        val achievement = Achievement(
            id = "ach-1",
            title = "Primera torre de 5",
            year = 2025,
            groupId = "g-1",
            version = 1,
            createdAt = now,
            updatedAt = now,
        )
        assertEquals(achievement, TabalaJson.decodeFromString<Achievement>(TabalaJson.encodeToString(achievement)))

        val slot = TemplateSlot("p-1", "tpl-1", "baix", 0, 0, 0)
        val template = FigureTemplate(
            id = "tpl-1",
            name = "Alta clàssica de 4",
            levels = 4,
            peopleRequired = 25,
            difficulty = 3,
            slots = listOf(slot),
            version = 2,
            createdAt = now,
            updatedAt = now,
        )
        assertEquals(template, TabalaJson.decodeFromString<FigureTemplate>(TabalaJson.encodeToString(template)))

        val figure = Figure(
            id = "fig-1",
            name = "Alta clàssica de 4",
            defaultTemplateId = "tpl-1",
            defaultTemplate = template,
            status = FigureStatus.CONSOLIDATED,
            firstPerformedAt = LocalDate(2024, 10, 9),
            videoUrl = "https://example.org/video",
            version = 2,
            createdAt = now,
            updatedAt = now,
        )
        assertEquals(figure, TabalaJson.decodeFromString<Figure>(TabalaJson.encodeToString(figure)))

        val figurePublic = FigurePublic(
            id = "fig-1",
            name = "Alta clàssica de 4",
            defaultTemplate = FigureTemplatePublic("tpl-1", "Alta clàssica de 4", 4, 25, 3, listOf(slot)),
        )
        val figPubJson = TabalaJson.encodeToString(figurePublic)
        assertFalse(figPubJson.contains("videoUrl"))
        assertFalse(figPubJson.contains("userId"))
        assertEquals(figurePublic, TabalaJson.decodeFromString<FigurePublic>(figPubJson))

        val putSlots = PutTemplateSlotsRequest(
            version = 2,
            slots = listOf(TemplateSlotInput(positionTypeId = "baix", x = 0, y = 0, z = 0)),
        )
        assertEquals(putSlots, TabalaJson.decodeFromString<PutTemplateSlotsRequest>(TabalaJson.encodeToString(putSlots)))

        val lineup = Lineup(
            id = "lu-1",
            eventId = "ev-1",
            figureId = "fig-1",
            templateId = "tpl-1",
            figureName = "Alta clàssica de 4",
            positions = listOf(LineupPosition("lp-1", "lu-1", "p-1", "baix", "u-1", 0, 0, 0, true)),
            version = 1,
            createdAt = now,
            updatedAt = now,
        )
        assertEquals(lineup, TabalaJson.decodeFromString<Lineup>(TabalaJson.encodeToString(lineup)))

        val positionType = PositionType(id = "baix", name = "Baix", version = 1, createdAt = now, updatedAt = now)
        assertEquals(positionType, TabalaJson.decodeFromString<PositionType>(TabalaJson.encodeToString(positionType)))

        val document = Document(
            id = "d-1",
            title = "Acta assemblea 2026",
            kind = DocumentKind.MINUTES,
            date = LocalDate(2026, 2, 10),
            file = fileRef,
            version = 1,
            createdAt = now,
            updatedAt = now,
        )
        assertEquals(document, TabalaJson.decodeFromString<Document>(TabalaJson.encodeToString(document)))

        val attendance = Attendance(
            id = "att-1",
            eventId = "e-1",
            userId = "u-1",
            status = AttendanceStatus.YES,
            comment = "Arribe 10 min tard",
            answeredAt = now,
            createdAt = now,
            updatedAt = now,
        )
        assertEquals(attendance, TabalaJson.decodeFromString<Attendance>(TabalaJson.encodeToString(attendance)))

        val upsertAttendance = AttendanceUpsertRequest(status = AttendanceStatus.ATTENDED, comment = null)
        assertEquals(
            upsertAttendance,
            TabalaJson.decodeFromString<AttendanceUpsertRequest>(TabalaJson.encodeToString(upsertAttendance)),
        )
    }
}
