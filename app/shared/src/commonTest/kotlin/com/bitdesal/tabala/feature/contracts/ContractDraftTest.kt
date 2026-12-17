package com.bitdesal.tabala.feature.contracts

import com.bitdesal.tabala.api.MoneyCents
import com.bitdesal.tabala.model.Contract
import com.bitdesal.tabala.model.enums.ContractStatus
import com.bitdesal.tabala.model.enums.ContractType
import com.bitdesal.tabala.model.enums.PreferredLocale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class ContractDraftTest {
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
