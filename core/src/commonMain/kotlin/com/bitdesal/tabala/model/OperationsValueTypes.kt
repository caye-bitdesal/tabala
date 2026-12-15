package com.bitdesal.tabala.model

import com.bitdesal.tabala.api.MoneyCents
import com.bitdesal.tabala.model.enums.PaymentMethod
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

@Serializable
data class ContractClient(
    val name: String? = null,
    val taxId: String? = null,
    val municipality: String? = null,
    val address: String? = null,
)

@Serializable
data class ContractContact(
    val name: String? = null,
    val position: String? = null,
    val phone: String? = null,
    val email: String? = null,
    val verifiedAt: LocalDate? = null,
)

@Serializable
data class ContractGrant(
    val body: String? = null,
    val call: String? = null,
    val applicationDeadline: LocalDate? = null,
    val justificationDeadline: LocalDate? = null,
    val requestedAmount: MoneyCents? = null,
    val grantedAmount: MoneyCents? = null,
)

@Serializable
data class ContractBilling(
    val invoiceNumber: String? = null,
    val invoicedAt: LocalDate? = null,
    val paidAt: LocalDate? = null,
    val paymentMethod: PaymentMethod? = null,
)

@Serializable
data class InventoryVariant(
    val label: String,
    val quantity: Int = 0,
    val minStock: Int = 0,
)
