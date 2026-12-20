package com.bitdesal.tabala.figures

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.mapping.toDto
import com.bitdesal.tabala.model.PositionType
import com.bitdesal.tabala.model.PositionTypeCreate
import com.bitdesal.tabala.model.PositionTypePatch
import com.bitdesal.tabala.model.PositionTypePublic
import com.bitdesal.tabala.users.conflict
import com.bitdesal.tabala.users.invalid
import com.bitdesal.tabala.users.missing
import com.bitdesal.tabala.users.mutate
import com.bitdesal.tabala.validation.OrgAndRepertoireValidator
import java.time.Clock
import kotlin.uuid.Uuid

class PositionTypeService(private val access: DatabaseAccess, private val clock: Clock = Clock.systemUTC()) {
    suspend fun list(): List<PositionType> = access.read { driver ->
        TabalaDatabase(driver).figuresQueries.allPositionTypes().executeAsList().map { it.toDto() }
    }

    suspend fun listPublic() = list().map { PositionTypePublic(it.id, it.name) }

    private fun TabalaDatabase.load(id: String) =
        figuresQueries.positionTypeById(id).executeAsOneOrNull()?.toDto() ?: missing()

    private fun TabalaDatabase.uniqueName(name: String, id: String? = null): String {
        val trimmed = name.trim()
        val owner = figuresQueries.positionTypeIdByName(trimmed).executeAsOneOrNull()
        if (owner != null && owner != id) conflict(ErrorCodes.DUPLICATE, "Position type already exists.")
        return trimmed
    }

    suspend fun create(input: PositionTypeCreate): PositionType = access.mutate {
        OrgAndRepertoireValidator.validatePositionTypeCreate(input).requireValid()
        val id = Uuid.generateV7().toString()
        figuresQueries.insertPositionType(id, uniqueName(input.name), clock.instant().toString())
        load(id)
    }

    suspend fun patch(id: String, patch: PositionTypePatch): PositionType = access.mutate {
        val old = load(id)
        if (patch.version != old.version) stale(old)
        OrgAndRepertoireValidator.validatePositionTypePatch(patch).requireValid()
        val name = uniqueName(patch.name.resolve(old.name) ?: invalid(), id)
        figuresQueries.updatePositionType(name, clock.instant().toString(), id, old.version.toLong())
            .executeAsOneOrNull() ?: stale(load(id))
        load(id)
    }

    suspend fun delete(id: String) {
        access.mutate {
            load(id)
            if (figuresQueries.positionTypeUsage(id).executeAsOne() > 0) {
                conflict(ErrorCodes.IN_USE, "Position type is in use.")
            }
            figuresQueries.deletePositionType(id)
        }
    }
}
