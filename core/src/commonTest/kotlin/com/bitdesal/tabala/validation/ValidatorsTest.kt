package com.bitdesal.tabala.validation

import com.bitdesal.tabala.api.MoneyCents
import com.bitdesal.tabala.model.AreaCreate
import com.bitdesal.tabala.model.ContractCreate
import com.bitdesal.tabala.model.ContractGrant
import com.bitdesal.tabala.model.EventCreate
import com.bitdesal.tabala.model.GroupCreate
import com.bitdesal.tabala.model.InventoryItemCreate
import com.bitdesal.tabala.model.InventorySellRequest
import com.bitdesal.tabala.model.InventoryVariant
import com.bitdesal.tabala.model.LineupAssignment
import com.bitdesal.tabala.model.PutLineupAssignmentsRequest
import com.bitdesal.tabala.model.PutTemplateSlotsRequest
import com.bitdesal.tabala.model.TemplateSlotInput
import com.bitdesal.tabala.model.UserCreate
import com.bitdesal.tabala.model.UserGuardian
import com.bitdesal.tabala.model.enums.ContractStatus
import com.bitdesal.tabala.model.enums.ContractType
import com.bitdesal.tabala.model.enums.EventCategory
import com.bitdesal.tabala.model.enums.InventoryCategory
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class ValidatorsTest {

    private val today = LocalDate(2026, 12, 15)

    @Test
    fun `primitive validators normalize email, ES phone, hex color, and MoneyCents`() {
        assertEquals("toni@example.org", FieldValidators.normalizeEmail("  TONI@Example.ORG "))
        assertTrue(FieldValidators.isValidEmail("toni@example.org"))
        assertFalse(FieldValidators.isValidEmail("not-an-email"))

        assertTrue(FieldValidators.isValidE164Phone("+34600111222"))
        assertFalse(FieldValidators.isValidE164Phone("600111222"))
        assertEquals("+34600111222", FieldValidators.normalizeEsPhone("600 111 222"))
        assertEquals("+34600111222", FieldValidators.normalizeEsPhone("+34 600-111-222"))
        assertNull(FieldValidators.normalizeEsPhone("12345"))

        assertTrue(FieldValidators.isValidHexColor("#BB2029"))
        assertTrue(FieldValidators.isValidHexColor("#14005e"))
        assertFalse(FieldValidators.isValidHexColor("BB2029"))
        assertFalse(FieldValidators.isValidHexColor("#12345"))

        assertTrue(FieldValidators.isNonNegativeMoney(MoneyCents.ZERO))
        assertTrue(FieldValidators.isNonNegativeMoney(MoneyCents(100)))
        assertFalse(FieldValidators.isNonNegativeMoney(MoneyCents(-1)))
    }

    @Test
    fun `UserValidator requires guardians for minors and checks heightCm bounds`() {
        val minorWithoutGuardian = UserCreate(
            name = "Pau",
            birthDate = LocalDate(2012, 5, 1),
            heightCm = 140,
            guardians = emptyList(),
        )
        val minorResult = UserValidator.validateCreate(minorWithoutGuardian, today)
        assertFalse(minorResult.isValid)
        assertEquals("required_for_minor", minorResult.errors["guardians"])

        val minorWithGuardian = minorWithoutGuardian.copy(
            guardians = listOf(UserGuardian(name = "Maria", phone = "+34600111222")),
        )
        assertTrue(UserValidator.validateCreate(minorWithGuardian, today).isValid)

        val badHeight = UserCreate(name = "Anna", heightCm = 49)
        assertEquals("out_of_range", UserValidator.validateCreate(badHeight, today).errors["heightCm"])
        val tooTall = UserCreate(name = "Anna", heightCm = 251)
        assertEquals("out_of_range", UserValidator.validateCreate(tooTall, today).errors["heightCm"])
        assertTrue(UserValidator.validateCreate(UserCreate(name = "Anna", heightCm = 170), today).isValid)
        assertEquals("out_of_range", UserValidator.validateCreate(UserCreate(name = "Anna", weightKg = 9), today).errors["weightKg"])
        assertTrue(UserValidator.validateCreate(UserCreate(name = "Anna", weightKg = 15), today).isValid)
        assertTrue(UserValidator.validateCreate(UserCreate(name = "Anna", weightKg = 68), today).isValid)
    }

    @Test
    fun `EventValidator requires endDate after or equal to date`() {
        val start = Instant.parse("2026-08-15T18:00:00Z")
        val before = Instant.parse("2026-08-15T17:00:00Z")
        val invalid = EventCreate(name = "Assaig", date = start, endDate = before, category = EventCategory.ASSAIG)
        val result = EventValidator.validateCreate(invalid)
        assertFalse(result.isValid)
        assertEquals("must_be_after_date", result.errors["endDate"])

        val validSame = invalid.copy(endDate = start)
        assertTrue(EventValidator.validateCreate(validSame).isValid)
    }

    @Test
    fun `ContractValidator requires discardReason when discarded and rejects negative MoneyCents`() {
        val discardedNoReason = ContractCreate(
            title = "Festa barri",
            type = ContractType.NEIGHBOURHOOD_PARTY,
            status = ContractStatus.DISCARDED,
            amount = MoneyCents(-100),
            grant = ContractGrant(requestedAmount = MoneyCents(-50)),
        )
        val result = ContractValidator.validateCreate(discardedNoReason)
        assertFalse(result.isValid)
        assertEquals("required_when_discarded", result.errors["discardReason"])
        assertEquals("must_be_non_negative", result.errors["amount"])
        assertEquals("must_be_non_negative", result.errors["grant.requestedAmount"])

        val valid = discardedNoReason.copy(
            discardReason = "Sense disponibilitat",
            amount = MoneyCents(45000),
            grant = ContractGrant(requestedAmount = MoneyCents(10000)),
        )
        assertTrue(ContractValidator.validateCreate(valid).isValid)
    }

    @Test
    fun `InventoryValidator enforces at least one variant, unique labels, and non-negative quantities and money`() {
        val noVariants = InventoryItemCreate(
            name = "Camiseta",
            category = InventoryCategory.MERCH,
            variants = emptyList(),
            salePrice = MoneyCents(-500),
        )
        val emptyResult = InventoryValidator.validateCreate(noVariants)
        assertFalse(emptyResult.isValid)
        assertEquals("min_one_required", emptyResult.errors["variants"])
        assertEquals("must_be_non_negative", emptyResult.errors["salePrice"])

        val dupAndNeg = noVariants.copy(
            variants = listOf(
                InventoryVariant("M", quantity = 5, minStock = 2),
                InventoryVariant(" m ", quantity = -1, minStock = -2),
            ),
            salePrice = MoneyCents(1500),
        )
        val dupResult = InventoryValidator.validateCreate(dupAndNeg)
        assertFalse(dupResult.isValid)
        assertEquals("duplicate_label", dupResult.errors["variants"])
        assertEquals("must_be_non_negative", dupResult.errors["variants[1].quantity"])
        assertEquals("must_be_non_negative", dupResult.errors["variants[1].minStock"])

        val badSell = InventorySellRequest(variant = "M", quantity = 0, unitPrice = MoneyCents(-1))
        val sellResult = InventoryValidator.validateSell(badSell)
        assertFalse(sellResult.isValid)
        assertEquals("must_be_positive", sellResult.errors["quantity"])
        assertEquals("must_be_non_negative", sellResult.errors["unitPrice"])
    }

    @Test
    fun `FigureValidator verifies template slot bounds and unique coordinates`() {
        val invalidSlots = PutTemplateSlotsRequest(
            version = 1,
            slots = listOf(
                TemplateSlotInput(positionTypeId = "baix", x = 0, y = 0, z = 0),
                TemplateSlotInput(positionTypeId = "mans", x = 0, y = 0, z = 0),
                TemplateSlotInput(positionTypeId = "segon", x = 21, y = -21, z = 9),
            ),
        )
        val result = FigureValidator.validatePutSlots(invalidSlots)
        assertFalse(result.isValid)
        assertEquals("duplicate_coordinates", result.errors["slots[1].coords"])
        assertEquals("out_of_range", result.errors["slots[2].x"])
        assertEquals("out_of_range", result.errors["slots[2].y"])
        assertEquals("out_of_range", result.errors["slots[2].z"])

        val validSlots = PutTemplateSlotsRequest(
            version = 1,
            slots = listOf(
                TemplateSlotInput(positionTypeId = "baix", x = -20, y = 20, z = 0),
                TemplateSlotInput(positionTypeId = "mans", x = 0, y = 0, z = 8),
                TemplateSlotInput(positionTypeId = "mans", x = 1, y = 0, z = 8),
            ),
        )
        assertTrue(FigureValidator.validatePutSlots(validSlots).isValid)
    }

    @Test
    fun `FigureValidator rejects duplicate lineup assignments`() {
        val invalid = PutLineupAssignmentsRequest(
            version = 1,
            assignments = listOf(
                LineupAssignment("lp-1", "u-1"),
                LineupAssignment("lp-2", "u-1"),
            ),
        )
        val result = FigureValidator.validatePutAssignments(invalid)
        assertFalse(result.isValid)
        assertEquals("duplicate_user", result.errors["assignments[1].userId"])
        assertTrue(
            FigureValidator.validatePutAssignments(
                PutLineupAssignmentsRequest(1, listOf(LineupAssignment("lp-1", "u-1"), LineupAssignment("lp-2"))),
            ).isValid,
        )
    }

    @Test
    fun `OrgAndRepertoireValidator validates hex colors on areas and groups`() {
        val badArea = AreaCreate(name = "Tècnica", slug = "tecnica", color = "red")
        assertEquals("invalid_color", OrgAndRepertoireValidator.validateAreaCreate(badArea).errors["color"])

        val badGroup = GroupCreate(name = "Colla", faixa = listOf("#14005E", "bad"))
        assertEquals("invalid_color", OrgAndRepertoireValidator.validateGroupCreate(badGroup).errors["faixa[1]"])
    }
}
