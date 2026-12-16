package com.bitdesal.tabala.model

import com.bitdesal.tabala.api.MoneyCents
import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.model.enums.ContractStatus
import com.bitdesal.tabala.model.enums.ContractType
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
data class Contract(
    val id: String,
    val title: String,
    val type: ContractType,
    val status: ContractStatus = ContractStatus.TO_CONTACT,
    val client: ContractClient? = null,
    val contact: ContractContact? = null,
    val amount: MoneyCents? = null,
    val vatIncluded: Boolean = false,
    val performanceDate: Instant? = null,
    val nextAction: String? = null,
    val nextActionAt: LocalDate? = null,
    val ownerId: String? = null,
    val eventId: String? = null,
    val grant: ContractGrant? = null,
    val billing: ContractBilling? = null,
    val discardReason: String? = null,
    val notes: String? = null,
    val archived: Boolean = false,
    val overdue: Boolean = false,
    val version: Int,
    val createdAt: Instant,
    val updatedAt: Instant,
)

@Serializable
data class ContractCreate(
    val title: String,
    val type: ContractType,
    val status: ContractStatus = ContractStatus.TO_CONTACT,
    val client: ContractClient? = null,
    val contact: ContractContact? = null,
    val amount: MoneyCents? = null,
    val vatIncluded: Boolean = false,
    val performanceDate: Instant? = null,
    val nextAction: String? = null,
    val nextActionAt: LocalDate? = null,
    val ownerId: String? = null,
    val grant: ContractGrant? = null,
    val billing: ContractBilling? = null,
    val discardReason: String? = null,
    val notes: String? = null,
)

@Serializable
data class ContractPatch(
    val version: Int,
    val title: PatchField<String> = PatchField.Absent,
    val type: PatchField<ContractType> = PatchField.Absent,
    val status: PatchField<ContractStatus> = PatchField.Absent,
    val client: PatchField<ContractClient> = PatchField.Absent,
    val contact: PatchField<ContractContact> = PatchField.Absent,
    val amount: PatchField<MoneyCents> = PatchField.Absent,
    val vatIncluded: PatchField<Boolean> = PatchField.Absent,
    val performanceDate: PatchField<Instant> = PatchField.Absent,
    val nextAction: PatchField<String> = PatchField.Absent,
    val nextActionAt: PatchField<LocalDate> = PatchField.Absent,
    val ownerId: PatchField<String> = PatchField.Absent,
    val grant: PatchField<ContractGrant> = PatchField.Absent,
    val billing: PatchField<ContractBilling> = PatchField.Absent,
    val discardReason: PatchField<String> = PatchField.Absent,
    val notes: PatchField<String> = PatchField.Absent,
    val archived: PatchField<Boolean> = PatchField.Absent,
)

@Serializable
data class AdvanceContractRequest(
    val version: Int,
)

@Serializable
data class CreateEventFromContractRequest(
    val date: Instant? = null,
    val endDate: Instant? = null,
    val allDay: Boolean? = null,
)

@Serializable
data class CreateEventFromContractResponse(
    val contract: Contract,
    val event: Event,
)

@Serializable
data class DipuCatalogSummary(
    val confirmed: Int,
    val limit: Int,
    val total: Int,
)

@Serializable
data class ContractStatusSummary(
    val count: Int,
    val amount: MoneyCents,
)

@Serializable
data class ContractSummary(
    val confirmedIncome: MoneyCents,
    val openCount: Int,
    val openAmount: MoneyCents,
    val pendingPaymentAmount: MoneyCents,
    val overdueCount: Int,
    val dipuCatalog: DipuCatalogSummary,
    val byStatus: Map<ContractStatus, ContractStatusSummary>,
)
