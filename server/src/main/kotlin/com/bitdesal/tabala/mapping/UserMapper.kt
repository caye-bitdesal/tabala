package com.bitdesal.tabala.mapping

import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.files.buildFileRef
import com.bitdesal.tabala.model.OrgRoleSummary
import com.bitdesal.tabala.model.UserBoard
import com.bitdesal.tabala.model.UserPublic
import com.bitdesal.tabala.model.UserStaff
import kotlinx.datetime.LocalDate

class UserMapper(private val self: UserSelfMapper, private val publicBaseUrl: String) {
    fun publicMembers(db: TabalaDatabase, cutoff: String): List<UserPublic> =
        db.usersQueries.publicMembers(cutoff).executeAsList().map { u ->
            UserPublic(
                id = u.id, name = u.name, lastNames = u.last_names, nickname = u.nickname, aboutMe = u.about_me,
                avatar = u.avatar_file_id?.let { db.authQueries.findStoredFileById(it).executeAsOneOrNull() }
                    ?.let { buildFileRef(publicBaseUrl, it) },
                orgRoles = db.authQueries.findOrgRolesByUserId(u.id).executeAsList().map {
                    OrgRoleSummary(it.org_role_id, it.org_role_name, it.area_id, it.area_name)
                },
            )
        }

    fun staff(db: TabalaDatabase, id: String): UserStaff = with(self.readUserSelf(db, id)) {
        val row = db.authQueries.findUserById(id).executeAsOne()
        UserStaff(
            id = id, name = name, lastNames = lastNames, nickname = nickname, isMinor = isMinor,
            aboutMe = aboutMe, avatar = avatar, status = status, membershipType = membershipType,
            joinedAt = joinedAt, heightCm = heightCm, weightKg = row.weight_kg?.toInt(), emergencyContact = emergencyContact,
            groupId = groupId, orgRoles = orgRoles, positions = positions,
            version = version, createdAt = createdAt, updatedAt = updatedAt,
        )
    }

    fun board(db: TabalaDatabase, id: String): UserBoard = with(self.readUserSelf(db, id, includeAllGuardians = true)) {
        val row = db.authQueries.findUserById(id).executeAsOne()
        UserBoard(
            id = id, name = name, lastNames = lastNames, nickname = nickname, isMinor = isMinor,
            birthDate = row.birth_date?.let(LocalDate::parse), documentId = row.document_id,
            email = email, phoneNumber = phoneNumber, address = address, aboutMe = aboutMe, avatar = avatar,
            status = status, membershipType = membershipType, memberNumber = row.member_number?.toInt(),
            joinedAt = joinedAt, leftAt = row.left_at?.let(LocalDate::parse), heightCm = heightCm,
            weightKg = row.weight_kg?.toInt(), sizes = sizes,
            preferredLocale = preferredLocale, emergencyContact = emergencyContact, guardians = guardians,
            consent = consent, account = account, notes = notes, groupId = groupId, orgRoles = orgRoles,
            positions = positions, version = version, createdAt = createdAt, updatedAt = updatedAt,
        )
    }
}
