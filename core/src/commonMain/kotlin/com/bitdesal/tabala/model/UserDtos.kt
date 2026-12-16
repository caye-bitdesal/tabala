package com.bitdesal.tabala.model

import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.model.enums.AccountStatus
import com.bitdesal.tabala.model.enums.MemberStatus
import com.bitdesal.tabala.model.enums.MembershipType
import com.bitdesal.tabala.model.enums.PreferredLocale
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
data class UserPublic(
    val id: String,
    val name: String,
    val lastNames: String? = null,
    val nickname: String? = null,
    val aboutMe: String? = null,
    val avatar: FileRef? = null,
    val orgRoles: List<OrgRoleSummary> = emptyList(),
)

@Serializable
data class UserStaff(
    val id: String,
    val name: String,
    val lastNames: String? = null,
    val nickname: String? = null,
    val isMinor: Boolean = false,
    val aboutMe: String? = null,
    val avatar: FileRef? = null,
    val status: MemberStatus,
    val membershipType: MembershipType? = null,
    val joinedAt: LocalDate? = null,
    val heightCm: Int? = null,
    val weightKg: Int? = null,
    val emergencyContact: EmergencyContact? = null,
    val groupId: String? = null,
    val orgRoles: List<OrgRoleSummary> = emptyList(),
    val positions: List<UserPositionSummary> = emptyList(),
    val version: Int,
    val createdAt: Instant,
    val updatedAt: Instant,
)

@Serializable
data class UserSelf(
    val id: String,
    val name: String,
    val lastNames: String? = null,
    val nickname: String? = null,
    val isMinor: Boolean = false,
    val email: String? = null,
    val phoneNumber: String? = null,
    val address: PostalAddress? = null,
    val aboutMe: String? = null,
    val avatar: FileRef? = null,
    val status: MemberStatus,
    val membershipType: MembershipType? = null,
    val joinedAt: LocalDate? = null,
    val heightCm: Int? = null,
    val sizes: UserSizes? = null,
    val preferredLocale: PreferredLocale = PreferredLocale.CA,
    val emergencyContact: EmergencyContact? = null,
    val guardians: List<UserGuardian> = emptyList(),
    val consent: UserConsent = UserConsent(),
    val account: UserAccount? = null,
    val notes: String? = null,
    val groupId: String? = null,
    val orgRoles: List<OrgRoleSummary> = emptyList(),
    val positions: List<UserPositionSummary> = emptyList(),
    val version: Int,
    val createdAt: Instant,
    val updatedAt: Instant,
)

@Serializable
data class UserBoard(
    val id: String,
    val name: String,
    val lastNames: String? = null,
    val nickname: String? = null,
    val birthDate: LocalDate? = null,
    val isMinor: Boolean = false,
    val documentId: String? = null,
    val email: String? = null,
    val phoneNumber: String? = null,
    val address: PostalAddress? = null,
    val aboutMe: String? = null,
    val avatar: FileRef? = null,
    val status: MemberStatus,
    val membershipType: MembershipType? = null,
    val memberNumber: Int? = null,
    val joinedAt: LocalDate? = null,
    val leftAt: LocalDate? = null,
    val heightCm: Int? = null,
    val weightKg: Int? = null,
    val sizes: UserSizes? = null,
    val preferredLocale: PreferredLocale = PreferredLocale.CA,
    val emergencyContact: EmergencyContact? = null,
    val guardians: List<UserGuardian> = emptyList(),
    val consent: UserConsent = UserConsent(),
    val account: UserAccount? = null,
    val notes: String? = null,
    val groupId: String? = null,
    val orgRoles: List<OrgRoleSummary> = emptyList(),
    val positions: List<UserPositionSummary> = emptyList(),
    val version: Int,
    val createdAt: Instant,
    val updatedAt: Instant,
)

@Serializable
data class UserCreate(
    val name: String,
    val lastNames: String? = null,
    val nickname: String? = null,
    val birthDate: LocalDate? = null,
    val documentId: String? = null,
    val email: String? = null,
    val phoneNumber: String? = null,
    val address: PostalAddress? = null,
    val aboutMe: String? = null,
    val status: MemberStatus = MemberStatus.ACTIVE,
    val membershipType: MembershipType? = null,
    val memberNumber: Int? = null,
    val joinedAt: LocalDate? = null,
    val leftAt: LocalDate? = null,
    val heightCm: Int? = null,
    val weightKg: Int? = null,
    val sizes: UserSizes? = null,
    val preferredLocale: PreferredLocale = PreferredLocale.CA,
    val emergencyContact: EmergencyContact? = null,
    val guardians: List<UserGuardian> = emptyList(),
    val consent: UserConsent = UserConsent(),
    val notes: String? = null,
    val groupId: String? = null,
)

@Serializable
data class UserConsentPatch(
    val dataProcessing: PatchField<Boolean> = PatchField.Absent,
    val publicProfile: PatchField<Boolean> = PatchField.Absent,
    val imageRights: PatchField<Boolean> = PatchField.Absent,
    val whatsapp: PatchField<Boolean> = PatchField.Absent,
    val signedAt: PatchField<Instant> = PatchField.Absent,
    val signedBy: PatchField<String> = PatchField.Absent,
)

@Serializable
data class UserPatch(
    val version: Int,
    val name: PatchField<String> = PatchField.Absent,
    val lastNames: PatchField<String> = PatchField.Absent,
    val nickname: PatchField<String> = PatchField.Absent,
    val birthDate: PatchField<LocalDate> = PatchField.Absent,
    val documentId: PatchField<String> = PatchField.Absent,
    val email: PatchField<String> = PatchField.Absent,
    val phoneNumber: PatchField<String> = PatchField.Absent,
    val address: PatchField<PostalAddress> = PatchField.Absent,
    val aboutMe: PatchField<String> = PatchField.Absent,
    val status: PatchField<MemberStatus> = PatchField.Absent,
    val membershipType: PatchField<MembershipType> = PatchField.Absent,
    val memberNumber: PatchField<Int> = PatchField.Absent,
    val joinedAt: PatchField<LocalDate> = PatchField.Absent,
    val leftAt: PatchField<LocalDate> = PatchField.Absent,
    val heightCm: PatchField<Int> = PatchField.Absent,
    val weightKg: PatchField<Int> = PatchField.Absent,
    val sizes: PatchField<UserSizes> = PatchField.Absent,
    val preferredLocale: PatchField<PreferredLocale> = PatchField.Absent,
    val emergencyContact: PatchField<EmergencyContact> = PatchField.Absent,
    val guardians: PatchField<List<UserGuardian>> = PatchField.Absent,
    val consent: PatchField<UserConsentPatch> = PatchField.Absent,
    val notes: PatchField<String> = PatchField.Absent,
    val groupId: PatchField<String> = PatchField.Absent,
)

@Serializable
data class UserPatchMe(
    val version: Int,
    val nickname: PatchField<String> = PatchField.Absent,
    val phoneNumber: PatchField<String> = PatchField.Absent,
    val aboutMe: PatchField<String> = PatchField.Absent,
    val address: PatchField<PostalAddress> = PatchField.Absent,
    val emergencyContact: PatchField<EmergencyContact> = PatchField.Absent,
    val sizes: PatchField<UserSizes> = PatchField.Absent,
    val preferredLocale: PatchField<PreferredLocale> = PatchField.Absent,
    val consent: PatchField<UserConsentPatch> = PatchField.Absent,
)

@Serializable
data class AccountCreate(
    val loginEmail: String,
    val role: AccountRole,
)

@Serializable
data class AccountPatch(
    val version: Int,
    val role: PatchField<AccountRole> = PatchField.Absent,
    val status: PatchField<AccountStatus> = PatchField.Absent,
    val loginEmail: PatchField<String> = PatchField.Absent,
)

@Serializable
data class AnonymizeRequest(
    val confirm: Boolean,
)
