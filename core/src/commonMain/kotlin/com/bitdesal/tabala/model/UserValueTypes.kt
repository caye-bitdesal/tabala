package com.bitdesal.tabala.model

import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.model.enums.AccountStatus
import com.bitdesal.tabala.model.enums.Relationship
import com.bitdesal.tabala.model.enums.ShirtSize
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
data class UserSizes(
    val shirt: ShirtSize? = null,
    val trousers: String? = null,
)

@Serializable
data class EmergencyContact(
    val name: String? = null,
    val relationship: Relationship? = null,
    val phone: String? = null,
)

@Serializable
data class UserConsent(
    val dataProcessing: Boolean = false,
    val publicProfile: Boolean = false,
    val imageRights: Boolean = false,
    val whatsapp: Boolean = false,
    val signedAt: Instant? = null,
    val signedBy: String? = null,
)

@Serializable
data class UserAccount(
    val role: AccountRole,
    val loginEmail: String,
    val status: AccountStatus,
    val invitedAt: Instant? = null,
    val lastLoginAt: Instant? = null,
    val googleLinked: Boolean = false,
)

@Serializable
data class UserGuardian(
    val name: String,
    val relationship: Relationship? = null,
    val phone: String? = null,
    val email: String? = null,
    val userId: String? = null,
)

@Serializable
data class OrgRoleSummary(
    val orgRoleId: String,
    val name: String,
    val areaId: String,
    val areaName: String,
)

@Serializable
data class UserPositionSummary(
    val positionId: String,
    val figureId: String,
    val positionTypeId: String,
)
