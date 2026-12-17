package com.bitdesal.tabala.feature.contracts

import com.bitdesal.tabala.api.MoneyCents
import com.bitdesal.tabala.model.Contract
import com.bitdesal.tabala.model.enums.ContractStatus
import com.bitdesal.tabala.model.enums.ContractType
import com.bitdesal.tabala.model.enums.PreferredLocale
import com.bitdesal.tabala.util.DateTimeFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

class ContractDraftTest {
    @Test
    fun `client details save without billing`() {
        val draft = ContractDraft(
            title = "Festes d'Elx",
            clientName = "Concejalía de Festes",
            taxId = "34534534534f",
            municipality = "Elx",
        )
        val created = draft.toCreate(PreferredLocale.ES, null)
        assertTrue(draft.problems(PreferredLocale.ES).isEmpty())
        assertEquals("Festes d'Elx", created?.title)
        assertEquals("34534534534f", created?.client?.taxId)
        assertNull(created?.billing)
        assertNull(created?.contact)
    }

    @Test
    fun `a trailing separator and a spanish phone still save`() {
        val draft = ContractDraft(
            title = "Festa",
            amount = "450,",
            phone = "0034612345678",
            email = "Festes@Elx.es",
            requestedAmount = "no-importa",
        )
        val created = draft.toCreate(PreferredLocale.ES, null)
        assertEquals(MoneyCents(45_000), created?.amount)
        assertEquals("+34612345678", created?.contact?.phone)
        assertEquals("festes@elx.es", created?.contact?.email)
        assertNull(created?.grant)
    }

    @Test
    fun `an incomplete phone is reported on the phone field`() {
        val draft = ContractDraft(title = "Festa", phone = "612")
        assertEquals(setOf(ContractFieldError.PHONE), draft.problems(PreferredLocale.ES))
        assertNull(draft.toCreate(PreferredLocale.ES, null))
    }

    @Test
    fun `a picked performance date round trips`() {
        val day = LocalDate(2026, 12, 17)
        val text = DateTimeFormat.formatInputDate(day, PreferredLocale.ES)
        val created = ContractDraft(title = "Festa", performanceDate = text).toCreate(PreferredLocale.ES, null)
        val stored = created?.performanceDate?.let { DateTimeFormat.toMadridLocalDateTime(it).date }
        assertEquals(day, stored)
    }

    @Test
    fun `a title alone can be saved and a local phone is normalized`() {
        val plain = ContractDraft(title = "Festa").toCreate(PreferredLocale.CA, null)
        assertEquals("Festa", plain?.title)
        assertNull(plain?.contact)
        val withPhone = ContractDraft(title = "Festa", phone = "612345678").toCreate(PreferredLocale.CA, null)
        assertEquals("+34612345678", withPhone?.contact?.phone)
    }

    @Test
    fun `money and phone fields keep only numeric characters`() {
        assertEquals("12.34", filterMoneyInput("12a.3x45"))
        assertEquals("1500", filterMoneyInput("1 500 €"))
        assertEquals("0,50", filterMoneyInput("0,509"))
        assertEquals("+34612", filterPhoneInput("abc+34 612"))
        assertEquals("+34612", filterPhoneInput("+34+612"))
    }

    @Test
    fun `discarded contract without a reason cannot be saved`() {
        val draft = ContractDraft(title = "Festa", status = ContractStatus.DISCARDED, amount = "10.00")
        assertNull(draft.toCreate(PreferredLocale.CA, null))
    }

    @Test
    fun `direct contract keeps the owner and ignores grant fields`() {
        val original = sample()
        val draft = original.toDraft(PreferredLocale.CA).copy(title = "Nova", grantBody = "Diputació")
        val created = draft.toCreate(PreferredLocale.CA, original)
        assertEquals("Nova", created?.title)
        assertEquals(original.ownerId, created?.ownerId)
        assertEquals(MoneyCents(1_000), created?.amount)
        assertNull(created?.grant)
    }

    @Test
    fun `editing keeps the original performance instant on the same Madrid date`() {
        val original = sample().copy(performanceDate = Instant.parse("2026-11-26T18:30:00Z"))
        val created = original.toDraft(PreferredLocale.CA).toCreate(PreferredLocale.CA, original)
        assertEquals(original.performanceDate, created?.performanceDate)
    }

    @Test
    fun `grouped euro amounts stay savable`() {
        val spanish = ContractDraft(title = "Festa", amount = "1.500,00").toCreate(PreferredLocale.CA, null)
        val english = ContractDraft(title = "Festa", amount = "1,500.00").toCreate(PreferredLocale.EN, null)
        assertEquals(MoneyCents(150_000), spanish?.amount)
        assertEquals(MoneyCents(150_000), english?.amount)
        assertEquals(MoneyCents(1_050), parseMoney("10.50"))
        assertEquals(MoneyCents(1_050), parseMoney("10,5"))
    }

    @Test
    fun `a leading minus parses and validation still rejects a negative amount`() {
        assertEquals(MoneyCents(-1_000), parseMoney("-10.00"))
        assertEquals(MoneyCents(-1_500), parseMoney(moneyField(MoneyCents(-1_500))))
        assertNull(ContractDraft(title = "Festa", amount = "-10.00").toCreate(PreferredLocale.CA, null))
    }

    @Test
    fun `grant contracts keep the grant body`() {
        val draft = ContractDraft(title = "Subvenció", type = ContractType.GRANT, grantBody = "Diputació")
        val created = draft.toCreate(PreferredLocale.CA, null)
        assertEquals("Diputació", created?.grant?.body)
    }

    private fun sample() = Contract(
        id = "c1",
        title = "Festa",
        type = ContractType.DIRECT,
        amount = MoneyCents(1_000),
        ownerId = "owner-1",
        version = 2,
        createdAt = Instant.parse("2026-06-01T10:00:00Z"),
        updatedAt = Instant.parse("2026-06-02T10:00:00Z"),
    )
}
