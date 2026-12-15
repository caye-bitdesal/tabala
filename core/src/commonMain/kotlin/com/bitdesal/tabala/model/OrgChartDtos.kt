package com.bitdesal.tabala.model

import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.model.enums.AreaKind
import com.bitdesal.tabala.model.enums.AreaStatus
import com.bitdesal.tabala.model.enums.MeetingFrequency
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
data class OrgRoleHolder(
    val id: String,
    val name: String,
    val lastNames: String? = null,
    val nickname: String? = null,
    val avatar: FileRef? = null,
)

@Serializable
data class OrgRole(
    val id: String,
    val areaId: String,
    val name: String,
    val description: String? = null,
    val isLead: Boolean = false,
    val order: Int? = null,
    val holderIds: List<String> = emptyList(),
    val holders: List<OrgRoleHolder> = emptyList(),
    val vacant: Boolean = true,
    val version: Int,
    val createdAt: Instant,
    val updatedAt: Instant,
)

@Serializable
data class OrgRolePublic(
    val id: String,
    val areaId: String,
    val name: String,
    val isLead: Boolean = false,
    val order: Int? = null,
    val holders: List<OrgRoleHolder> = emptyList(),
)

@Serializable
data class OrgRoleCreate(
    val areaId: String,
    val name: String,
    val description: String? = null,
    val isLead: Boolean = false,
    val order: Int? = null,
    val holderIds: List<String> = emptyList(),
)

@Serializable
data class OrgRolePatch(
    val version: Int,
    val areaId: PatchField<String> = PatchField.Absent,
    val name: PatchField<String> = PatchField.Absent,
    val description: PatchField<String> = PatchField.Absent,
    val isLead: PatchField<Boolean> = PatchField.Absent,
    val order: PatchField<Int> = PatchField.Absent,
)

@Serializable
data class OrgRoleHoldersUpdate(
    val holderIds: List<String>,
    val version: Int,
)

@Serializable
data class Area(
    val id: String,
    val name: String,
    val slug: String,
    val kind: AreaKind,
    val description: String? = null,
    val status: AreaStatus,
    val order: Int? = null,
    val color: String? = null,
    val whatsappGroup: String? = null,
    val meetingFrequency: MeetingFrequency? = null,
    val notes: String? = null,
    val roles: List<OrgRole> = emptyList(),
    val version: Int,
    val createdAt: Instant,
    val updatedAt: Instant,
)

@Serializable
data class AreaPublic(
    val id: String,
    val name: String,
    val slug: String,
    val kind: AreaKind,
    val order: Int? = null,
    val roles: List<OrgRolePublic> = emptyList(),
)

@Serializable
data class AreaCreate(
    val name: String,
    val slug: String,
    val kind: AreaKind = AreaKind.AREA,
    val description: String? = null,
    val status: AreaStatus = AreaStatus.ACTIVE,
    val order: Int? = null,
    val color: String? = null,
    val whatsappGroup: String? = null,
    val meetingFrequency: MeetingFrequency? = null,
    val notes: String? = null,
)

@Serializable
data class AreaPatch(
    val version: Int,
    val name: PatchField<String> = PatchField.Absent,
    val slug: PatchField<String> = PatchField.Absent,
    val kind: PatchField<AreaKind> = PatchField.Absent,
    val description: PatchField<String> = PatchField.Absent,
    val status: PatchField<AreaStatus> = PatchField.Absent,
    val order: PatchField<Int> = PatchField.Absent,
    val color: PatchField<String> = PatchField.Absent,
    val whatsappGroup: PatchField<String> = PatchField.Absent,
    val meetingFrequency: PatchField<MeetingFrequency> = PatchField.Absent,
    val notes: PatchField<String> = PatchField.Absent,
)

@Serializable
data class OrgChartResponse(
    val areas: List<Area>,
)

@Serializable
data class PublicOrgChartResponse(
    val areas: List<AreaPublic>,
)
