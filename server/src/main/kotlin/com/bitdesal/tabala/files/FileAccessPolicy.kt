package com.bitdesal.tabala.files

import com.bitdesal.tabala.auth.AuthPrincipal
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.validation.FieldValidators
import kotlinx.datetime.LocalDate
import migrations.Stored_files
import java.time.Clock
import java.time.ZoneId

private val MADRID_ZONE: ZoneId = ZoneId.of("Europe/Madrid")

private val STAFF_OR_HIGHER_ROLES = setOf(
    AccountRole.TECHNICAL,
    AccountRole.BOARD,
    AccountRole.ADMIN,
)

private val BOARD_OR_ADMIN_ROLES = setOf(
    AccountRole.BOARD,
    AccountRole.ADMIN,
)

sealed interface FileAccessDecision {
    data object Public : FileAccessDecision
    data class PrivateAllowed(val attachment: Boolean) : FileAccessDecision
    data object Denied : FileAccessDecision
}

/**
 * Evaluates live owner-based RGPD visibility for a [Stored_files] row (§6.9).
 *
 * Visibility is derived dynamically from the owning entity's current SQLite state so
 * unpublishing an event or revoking `consent.publicProfile` immediately hides its files.
 */
class FileAccessPolicy(
    private val databaseAccess: DatabaseAccess,
    private val clock: Clock = Clock.systemUTC(),
) {

    suspend fun evaluate(
        storedFile: Stored_files,
        principal: AuthPrincipal?,
    ): FileAccessDecision = databaseAccess.read { driver ->
        evaluateWithDb(TabalaDatabase(driver), storedFile, principal)
    }

    internal fun evaluateWithDb(
        db: TabalaDatabase,
        storedFile: Stored_files,
        principal: AuthPrincipal?,
    ): FileAccessDecision = when (storedFile.owner_type) {
        FileOwnerTypes.USER -> evaluateUserFile(db, storedFile, principal)
        FileOwnerTypes.EVENT -> evaluateEventFile(db, storedFile, principal)
        FileOwnerTypes.GROUP -> evaluateGroupFile(db, storedFile)
        FileOwnerTypes.ACHIEVEMENT -> evaluateAchievementFile(db, storedFile)
        FileOwnerTypes.FIGURE -> evaluateFigureFile(db, storedFile, principal)
        FileOwnerTypes.FIGURE_TEMPLATE -> evaluateTemplateFile(db, storedFile)
        FileOwnerTypes.INVENTORY_ITEM -> evaluateInventoryItemFile(db, storedFile, principal)
        FileOwnerTypes.DOCUMENT -> evaluateDocumentFile(db, storedFile, principal)
        else -> FileAccessDecision.Denied
    }

    private fun evaluateUserFile(
        db: TabalaDatabase,
        storedFile: Stored_files,
        principal: AuthPrincipal?,
    ): FileAccessDecision {
        if (storedFile.field_ != FileFields.AVATAR) return FileAccessDecision.Denied

        val user = db.filesQueries.findUserAvatarVisibility(storedFile.owner_id).executeAsOneOrNull()
            ?: return FileAccessDecision.Denied
        if (user.avatar_file_id != storedFile.id) return FileAccessDecision.Denied

        val birthDate = user.birth_date?.let(LocalDate::parse)
        val madridToday = clock.instant().atZone(MADRID_ZONE).toLocalDate()
        val today = LocalDate(madridToday.year, madridToday.monthValue, madridToday.dayOfMonth)
        val isMinor = FieldValidators.isMinorOnDate(birthDate, today)

        val isPublic = user.status == "active" &&
            user.consent_public_profile == 1L &&
            !isMinor
        if (isPublic) return FileAccessDecision.Public

        if (principal == null) return FileAccessDecision.Denied

        val allowed = principal.userId == storedFile.owner_id ||
            principal.role in STAFF_OR_HIGHER_ROLES ||
            (
                principal.role == AccountRole.MEMBER &&
                    db.filesQueries.countUserOrgRoles(storedFile.owner_id).executeAsOne() > 0L
                )

        return if (allowed) {
            FileAccessDecision.PrivateAllowed(attachment = false)
        } else {
            FileAccessDecision.Denied
        }
    }

    private fun evaluateEventFile(
        db: TabalaDatabase,
        storedFile: Stored_files,
        principal: AuthPrincipal?,
    ): FileAccessDecision {
        val event = db.filesQueries.findEventVisibility(storedFile.owner_id).executeAsOneOrNull()
            ?: return FileAccessDecision.Denied

        val isLinked = when (storedFile.field_) {
            FileFields.IMAGE -> event.image_file_id == storedFile.id
            FileFields.GALLERY -> db.filesQueries.existsEventGalleryFile(
                eventId = storedFile.owner_id,
                fileId = storedFile.id,
            ).executeAsOne() > 0L
            else -> false
        }
        if (!isLinked) return FileAccessDecision.Denied

        if (event.published == 1L) return FileAccessDecision.Public
        return if (principal != null) {
            FileAccessDecision.PrivateAllowed(attachment = false)
        } else {
            FileAccessDecision.Denied
        }
    }

    private fun evaluateGroupFile(
        db: TabalaDatabase,
        storedFile: Stored_files,
    ): FileAccessDecision {
        val group = db.filesQueries.findGroupFileRefs(storedFile.owner_id).executeAsOneOrNull()
            ?: return FileAccessDecision.Denied
        val isLinked = when (storedFile.field_) {
            FileFields.LOGO -> group.logo_file_id == storedFile.id
            FileFields.IMAGE -> group.image_file_id == storedFile.id
            else -> false
        }
        return if (isLinked) FileAccessDecision.Public else FileAccessDecision.Denied
    }

    private fun evaluateAchievementFile(
        db: TabalaDatabase,
        storedFile: Stored_files,
    ): FileAccessDecision {
        if (storedFile.field_ != FileFields.LOGO) return FileAccessDecision.Denied
        val achievement = db.filesQueries.findAchievementFileRef(storedFile.owner_id).executeAsOneOrNull()
            ?: return FileAccessDecision.Denied
        return if (achievement.logo_file_id == storedFile.id) {
            FileAccessDecision.Public
        } else {
            FileAccessDecision.Denied
        }
    }

    private fun evaluateFigureFile(
        db: TabalaDatabase,
        storedFile: Stored_files,
        principal: AuthPrincipal?,
    ): FileAccessDecision {
        if (storedFile.field_ != FileFields.IMAGE) return FileAccessDecision.Denied
        val figure = db.filesQueries.findFigureVisibility(storedFile.owner_id).executeAsOneOrNull()
            ?: return FileAccessDecision.Denied
        if (figure.image_file_id != storedFile.id) return FileAccessDecision.Denied

        if (figure.status != "retired") return FileAccessDecision.Public
        return if (principal != null) {
            FileAccessDecision.PrivateAllowed(attachment = false)
        } else {
            FileAccessDecision.Denied
        }
    }

    private fun evaluateTemplateFile(
        db: TabalaDatabase,
        storedFile: Stored_files,
    ): FileAccessDecision {
        if (storedFile.field_ != FileFields.IMAGE) return FileAccessDecision.Denied
        val template = db.filesQueries.findTemplateFileRef(storedFile.owner_id).executeAsOneOrNull()
            ?: return FileAccessDecision.Denied
        return if (template.image_file_id == storedFile.id) FileAccessDecision.Public else FileAccessDecision.Denied
    }

    private fun evaluateInventoryItemFile(
        db: TabalaDatabase,
        storedFile: Stored_files,
        principal: AuthPrincipal?,
    ): FileAccessDecision {
        if (storedFile.field_ != FileFields.IMAGE) return FileAccessDecision.Denied
        val item = db.filesQueries.findInventoryItemFileRef(storedFile.owner_id).executeAsOneOrNull()
            ?: return FileAccessDecision.Denied
        if (item.image_file_id != storedFile.id) return FileAccessDecision.Denied

        return if (principal != null && principal.role in BOARD_OR_ADMIN_ROLES) {
            FileAccessDecision.PrivateAllowed(attachment = false)
        } else {
            FileAccessDecision.Denied
        }
    }

    private fun evaluateDocumentFile(
        db: TabalaDatabase,
        storedFile: Stored_files,
        principal: AuthPrincipal?,
    ): FileAccessDecision {
        if (storedFile.field_ != FileFields.FILE) return FileAccessDecision.Denied
        val doc = db.filesQueries.findDocumentFileRef(storedFile.owner_id).executeAsOneOrNull()
            ?: return FileAccessDecision.Denied
        if (doc.file_id != storedFile.id) return FileAccessDecision.Denied

        return if (principal != null && principal.role in BOARD_OR_ADMIN_ROLES) {
            FileAccessDecision.PrivateAllowed(attachment = true)
        } else {
            FileAccessDecision.Denied
        }
    }
}
