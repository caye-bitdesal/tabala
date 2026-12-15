package com.bitdesal.tabala.mapping

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.MeResponse
import com.bitdesal.tabala.api.permissionsForRole
import com.bitdesal.tabala.auth.accountRoleFromDbOrNull
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.model.EmergencyContact
import com.bitdesal.tabala.model.FileRef
import com.bitdesal.tabala.model.OrgRoleSummary
import com.bitdesal.tabala.model.PostalAddress
import com.bitdesal.tabala.model.UserAccount
import com.bitdesal.tabala.model.UserConsent
import com.bitdesal.tabala.model.UserGuardian
import com.bitdesal.tabala.model.UserPositionSummary
import com.bitdesal.tabala.model.UserSelf
import com.bitdesal.tabala.model.UserSizes
import com.bitdesal.tabala.model.enums.AccountStatus
import com.bitdesal.tabala.model.enums.MemberStatus
import com.bitdesal.tabala.model.enums.MembershipType
import com.bitdesal.tabala.model.enums.PreferredLocale
import com.bitdesal.tabala.model.enums.Relationship
import com.bitdesal.tabala.model.enums.ShirtSize
import com.bitdesal.tabala.routes.UserSelfLoader
import com.bitdesal.tabala.validation.FieldValidators
import io.ktor.http.HttpStatusCode
import io.ktor.http.encodeURLPathPart
import kotlinx.datetime.LocalDate
import java.time.Clock
import java.time.ZoneId
import kotlin.time.Instant

private val MADRID_ZONE: ZoneId = ZoneId.of("Europe/Madrid")

class UserSelfMapper(
    private val databaseAccess: DatabaseAccess,
    private val clock: Clock = Clock.systemUTC(),
) : UserSelfLoader {

    override suspend fun loadUserSelf(userId: String): UserSelf =
        databaseAccess.read { driver ->
            readUserSelf(TabalaDatabase(driver), userId)
        }

    suspend fun loadMeResponse(userId: String): MeResponse {
        val user = loadUserSelf(userId)
        val role = user.account?.role ?: throw AppException(
            httpStatus = HttpStatusCode.Unauthorized,
            errorCode = ErrorCodes.UNAUTHENTICATED,
            message = "Compte no trobat.",
        )
        return MeResponse(
            user = user,
            permissions = permissionsForRole(role).sorted(),
        )
    }

    internal fun readUserSelf(db: TabalaDatabase, userId: String): UserSelf {
        val q = db.authQueries
        val userRow = q.findUserById(userId).executeAsOneOrNull()
            ?: throw AppException(
                httpStatus = HttpStatusCode.NotFound,
                errorCode = ErrorCodes.NOT_FOUND,
                message = "Usuari no trobat.",
            )

        val accountRow = q.findAccountByUserId(userId).executeAsOneOrNull()
        val avatarFile = userRow.avatar_file_id?.let { q.findStoredFileById(it).executeAsOneOrNull() }
        val birthDate = userRow.birth_date?.let(LocalDate::parse)
        val madridToday = clock.instant().atZone(MADRID_ZONE).toLocalDate()
        val today = LocalDate(madridToday.year, madridToday.monthValue, madridToday.dayOfMonth)
        val isMinor = FieldValidators.isMinorOnDate(birthDate, today)

        val guardians = if (isMinor) {
            q.findGuardiansByUserId(userId).executeAsList().map { g ->
                UserGuardian(
                    name = g.name,
                    relationship = g.relationship?.let(::relationshipFromDb),
                    phone = g.phone,
                    email = g.email,
                    userId = g.guardian_user_id,
                )
            }
        } else {
            emptyList()
        }

        val orgRoles = q.findOrgRolesByUserId(userId).executeAsList().map { r ->
            OrgRoleSummary(
                orgRoleId = r.org_role_id,
                name = r.org_role_name,
                areaId = r.area_id,
                areaName = r.area_name,
            )
        }

        val positions = q.findPositionsByUserId(userId).executeAsList().map { p ->
            UserPositionSummary(
                positionId = p.position_id,
                figureId = p.figure_id,
                positionTypeId = p.position_type_id,
            )
        }

        val address = if (
            userRow.address_street != null ||
            userRow.address_postal_code != null ||
            userRow.address_city != null ||
            userRow.address_province != null
        ) {
            PostalAddress(
                street = userRow.address_street,
                postalCode = userRow.address_postal_code,
                city = userRow.address_city,
                province = userRow.address_province,
            )
        } else {
            null
        }

        val sizes = if (userRow.size_shirt != null || userRow.size_trousers != null) {
            UserSizes(
                shirt = userRow.size_shirt?.let(::shirtSizeFromDb),
                trousers = userRow.size_trousers,
            )
        } else {
            null
        }

        val emergencyContact = if (
            userRow.emergency_contact_name != null ||
            userRow.emergency_contact_relationship != null ||
            userRow.emergency_contact_phone != null
        ) {
            EmergencyContact(
                name = userRow.emergency_contact_name,
                relationship = userRow.emergency_contact_relationship?.let(::relationshipFromDb),
                phone = userRow.emergency_contact_phone,
            )
        } else {
            null
        }

        val avatar = avatarFile?.let { f ->
            val encodedName = f.original_name.encodeURLPathPart()
            FileRef(
                id = f.id,
                url = "/api/v1/files/${f.id}/$encodedName",
                thumbUrl = f.thumb_storage_key?.let { "/api/v1/files/${f.id}/thumb/$encodedName" },
                contentType = f.content_type,
                size = f.size,
            )
        }

        val consent = UserConsent(
            dataProcessing = userRow.consent_data_processing == 1L,
            publicProfile = userRow.consent_public_profile == 1L,
            imageRights = userRow.consent_image_rights == 1L,
            whatsapp = userRow.consent_whatsapp == 1L,
            signedAt = userRow.consent_signed_at?.let(Instant::parse),
            signedBy = userRow.consent_signed_by,
        )

        val account = accountRow?.let { a ->
            val role = accountRoleFromDbOrNull(a.role) ?: error("Unknown account role: ${a.role}")
            UserAccount(
                role = role,
                loginEmail = a.login_email,
                status = accountStatusFromDb(a.status),
                invitedAt = a.invited_at?.let(Instant::parse),
                lastLoginAt = a.last_login_at?.let(Instant::parse),
                googleLinked = a.google_sub != null,
            )
        }

        return UserSelf(
            id = userRow.id,
            name = userRow.name,
            lastNames = userRow.last_names,
            nickname = userRow.nickname,
            isMinor = isMinor,
            email = userRow.email,
            phoneNumber = userRow.phone_number,
            address = address,
            aboutMe = userRow.about_me,
            avatar = avatar,
            status = memberStatusFromDb(userRow.status),
            membershipType = userRow.membership_type?.let(::membershipTypeFromDb),
            joinedAt = userRow.joined_at?.let(LocalDate::parse),
            heightCm = userRow.height_cm?.toInt(),
            sizes = sizes,
            preferredLocale = preferredLocaleFromDb(userRow.preferred_locale),
            emergencyContact = emergencyContact,
            guardians = guardians,
            consent = consent,
            account = account,
            notes = userRow.notes,
            groupId = userRow.group_id,
            orgRoles = orgRoles,
            positions = positions,
            version = userRow.version.toInt(),
            createdAt = Instant.parse(userRow.created_at),
            updatedAt = Instant.parse(userRow.updated_at),
        )
    }
}

internal fun memberStatusFromDb(value: String): MemberStatus = when (value) {
    "active" -> MemberStatus.ACTIVE
    "inactive" -> MemberStatus.INACTIVE
    "on_leave" -> MemberStatus.ON_LEAVE
    "deleted" -> MemberStatus.DELETED
    else -> error("Unknown MemberStatus: $value")
}

internal fun membershipTypeFromDb(value: String): MembershipType = when (value) {
    "member" -> MembershipType.MEMBER
    "collaborator" -> MembershipType.COLLABORATOR
    "honorary" -> MembershipType.HONORARY
    else -> error("Unknown MembershipType: $value")
}

internal fun accountStatusFromDb(value: String): AccountStatus = when (value) {
    "invited" -> AccountStatus.INVITED
    "active" -> AccountStatus.ACTIVE
    "disabled" -> AccountStatus.DISABLED
    else -> error("Unknown AccountStatus: $value")
}

internal fun relationshipFromDb(value: String): Relationship = when (value) {
    "mother" -> Relationship.MOTHER
    "father" -> Relationship.FATHER
    "legal_guardian" -> Relationship.LEGAL_GUARDIAN
    "partner" -> Relationship.PARTNER
    "sibling" -> Relationship.SIBLING
    "grandparent" -> Relationship.GRANDPARENT
    "friend" -> Relationship.FRIEND
    "other" -> Relationship.OTHER
    else -> error("Unknown Relationship: $value")
}

internal fun Relationship.toDbValue(): String = when (this) {
    Relationship.MOTHER -> "mother"
    Relationship.FATHER -> "father"
    Relationship.LEGAL_GUARDIAN -> "legal_guardian"
    Relationship.PARTNER -> "partner"
    Relationship.SIBLING -> "sibling"
    Relationship.GRANDPARENT -> "grandparent"
    Relationship.FRIEND -> "friend"
    Relationship.OTHER -> "other"
}

internal fun shirtSizeFromDb(value: String): ShirtSize = when (value) {
    "xs" -> ShirtSize.XS
    "s" -> ShirtSize.S
    "m" -> ShirtSize.M
    "l" -> ShirtSize.L
    "xl" -> ShirtSize.XL
    "xxl" -> ShirtSize.XXL
    "xxxl" -> ShirtSize.XXXL
    "kids_4" -> ShirtSize.KIDS_4
    "kids_6" -> ShirtSize.KIDS_6
    "kids_8" -> ShirtSize.KIDS_8
    "kids_10" -> ShirtSize.KIDS_10
    "kids_12" -> ShirtSize.KIDS_12
    "kids_14" -> ShirtSize.KIDS_14
    else -> error("Unknown ShirtSize: $value")
}

internal fun ShirtSize.toDbValue(): String = when (this) {
    ShirtSize.XS -> "xs"
    ShirtSize.S -> "s"
    ShirtSize.M -> "m"
    ShirtSize.L -> "l"
    ShirtSize.XL -> "xl"
    ShirtSize.XXL -> "xxl"
    ShirtSize.XXXL -> "xxxl"
    ShirtSize.KIDS_4 -> "kids_4"
    ShirtSize.KIDS_6 -> "kids_6"
    ShirtSize.KIDS_8 -> "kids_8"
    ShirtSize.KIDS_10 -> "kids_10"
    ShirtSize.KIDS_12 -> "kids_12"
    ShirtSize.KIDS_14 -> "kids_14"
}

internal fun preferredLocaleFromDb(value: String): PreferredLocale = when (value) {
    "ca" -> PreferredLocale.CA
    "es" -> PreferredLocale.ES
    "en" -> PreferredLocale.EN
    else -> error("Unknown PreferredLocale: $value")
}

internal fun PreferredLocale.toDbValue(): String = when (this) {
    PreferredLocale.CA -> "ca"
    PreferredLocale.ES -> "es"
    PreferredLocale.EN -> "en"
}
