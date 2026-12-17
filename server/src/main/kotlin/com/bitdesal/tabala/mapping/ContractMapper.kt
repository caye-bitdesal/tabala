package com.bitdesal.tabala.mapping

import com.bitdesal.tabala.api.MoneyCents
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.model.Contract
import com.bitdesal.tabala.model.ContractBilling
import com.bitdesal.tabala.model.ContractClient
import com.bitdesal.tabala.model.ContractContact
import com.bitdesal.tabala.model.ContractGrant
import com.bitdesal.tabala.model.enums.ContractStatus
import com.bitdesal.tabala.model.enums.ContractType
import com.bitdesal.tabala.model.enums.PaymentMethod
import kotlinx.datetime.LocalDate
import migrations.Contracts
import kotlin.time.Instant

internal fun ContractType.toDbValue(): String = name.lowercase()

internal fun ContractStatus.toDbValue(): String = name.lowercase()

internal fun PaymentMethod.toDbValue(): String = name.lowercase()

internal fun String.toContractType(): ContractType =
    ContractType.entries.first { it.toDbValue() == this }

internal fun String.toContractStatus(): ContractStatus =
    ContractStatus.entries.first { it.toDbValue() == this }

private fun String?.toPaymentMethod(): PaymentMethod? =
    this?.let { raw -> PaymentMethod.entries.first { it.toDbValue() == raw } }

class ContractNotFoundException : RuntimeException()

class ContractMapper {
    fun load(db: TabalaDatabase, id: String, today: LocalDate): Contract {
        val row = db.contractsQueries.findById(id).executeAsOneOrNull() ?: throw ContractNotFoundException()
        return toContract(row, today)
    }

    fun toContract(row: Contracts, today: LocalDate): Contract {
        val status = row.status.toContractStatus()
        val client = contractClient(row)
        val contact = contractContact(row)
        val grant = contractGrant(row)
        val billing = contractBilling(row)
        return Contract(
            id = row.id,
            title = row.title,
            type = row.type.toContractType(),
            status = status,
            client = client,
            contact = contact,
            amount = row.amount_cents?.let(::MoneyCents),
            vatIncluded = row.vat_included != 0L,
            performanceDate = row.performance_date?.let(Instant::parse),
            nextAction = row.next_action,
            nextActionAt = row.next_action_at?.let(LocalDate::parse),
            ownerId = row.owner_id,
            eventId = row.event_id,
            grant = grant,
            billing = billing,
            discardReason = row.discard_reason,
            notes = row.notes,
            archived = row.archived != 0L,
            overdue = isOverdue(row.next_action_at, status, row.archived != 0L, today),
            version = row.version.toInt(),
            createdAt = Instant.parse(row.created_at),
            updatedAt = Instant.parse(row.updated_at),
        )
    }
}

internal fun isOverdue(
    nextActionAt: String?,
    status: ContractStatus,
    archived: Boolean,
    today: LocalDate,
): Boolean {
    if (archived || nextActionAt == null) return false
    if (status == ContractStatus.PAID || status == ContractStatus.DISCARDED) return false
    return nextActionAt < today.toString()
}

private fun contractClient(row: Contracts): ContractClient? {
    val client = ContractClient(
        name = row.client_name,
        taxId = row.client_tax_id,
        municipality = row.client_municipality,
        address = row.client_address,
    )
    return client.takeUnless { it.name == null && it.taxId == null && it.municipality == null && it.address == null }
}

private fun contractContact(row: Contracts): ContractContact? {
    val contact = ContractContact(
        name = row.contact_name,
        position = row.contact_position,
        phone = row.contact_phone,
        email = row.contact_email,
        verifiedAt = row.contact_verified_at?.let(LocalDate::parse),
    )
    val empty = contact.name == null && contact.position == null && contact.phone == null &&
        contact.email == null && contact.verifiedAt == null
    return contact.takeUnless { empty }
}

private fun contractGrant(row: Contracts): ContractGrant? {
    val grant = ContractGrant(
        body = row.grant_body,
        call = row.grant_call,
        applicationDeadline = row.grant_application_deadline?.let(LocalDate::parse),
        justificationDeadline = row.grant_justification_deadline?.let(LocalDate::parse),
        requestedAmount = row.grant_requested_amount_cents?.let(::MoneyCents),
        grantedAmount = row.grant_granted_amount_cents?.let(::MoneyCents),
    )
    return grant.takeUnless { !it.hasData() }
}

private fun contractBilling(row: Contracts): ContractBilling? {
    val billing = ContractBilling(
        invoiceNumber = row.billing_invoice_number,
        invoicedAt = row.billing_invoiced_at?.let(LocalDate::parse),
        paidAt = row.billing_paid_at?.let(LocalDate::parse),
        paymentMethod = row.billing_payment_method.toPaymentMethod(),
    )
    val empty = billing.invoiceNumber == null && billing.invoicedAt == null &&
        billing.paidAt == null && billing.paymentMethod == null
    return billing.takeUnless { empty }
}

internal fun ContractGrant.hasData(): Boolean =
    !body.isNullOrBlank() || !call.isNullOrBlank() ||
        applicationDeadline != null || justificationDeadline != null ||
        requestedAmount != null || grantedAmount != null
