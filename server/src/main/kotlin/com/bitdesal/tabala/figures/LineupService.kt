package com.bitdesal.tabala.figures

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.mapping.FigureMapper
import com.bitdesal.tabala.model.Lineup
import com.bitdesal.tabala.model.LineupCreate
import com.bitdesal.tabala.model.PutLineupAssignmentsRequest
import com.bitdesal.tabala.users.conflict
import com.bitdesal.tabala.users.invalid
import com.bitdesal.tabala.users.missing
import com.bitdesal.tabala.users.mutate
import com.bitdesal.tabala.validation.FigureValidator
import java.time.Clock
import kotlin.uuid.Uuid

class LineupService(
    private val access: DatabaseAccess,
    private val mapper: FigureMapper,
    private val clock: Clock = Clock.systemUTC(),
) {
    suspend fun listForEvent(eventId: String): List<Lineup> = access.read { driver ->
        val db = TabalaDatabase(driver)
        db.transactionWithResult {
            db.figuresQueries.eventExists(eventId).executeAsOneOrNull() ?: missing()
            db.figuresQueries.listLineupIdsForEvent(eventId).executeAsList().map { mapper.loadLineup(db, it) }
        }
    }

    suspend fun get(id: String) = access.read { driver ->
        val db = TabalaDatabase(driver)
        db.transactionWithResult { mapper.loadLineup(db, id) }
    }

    suspend fun create(eventId: String, input: LineupCreate): Lineup = access.mutate {
        FigureValidator.validateLineupCreate(input).requireValid()
        figuresQueries.eventExists(eventId).executeAsOneOrNull() ?: missing()
        val figure = figuresQueries.figureById(input.figureId).executeAsOneOrNull()
            ?: invalid(mapOf("figureId" to "not_found"))
        val templateId = input.templateId ?: figure.default_template_id
            ?: invalid(mapOf("templateId" to "required"))
        figuresQueries.templateById(templateId).executeAsOneOrNull()
            ?: invalid(mapOf("templateId" to "not_found"))
        val now = clock.instant().toString()
        val id = Uuid.generateV7().toString()
        figuresQueries.insertLineup(id, eventId, figure.id, templateId, input.name?.trim()?.ifEmpty { null }, now)
        figuresQueries.templateSlots(templateId).executeAsList().forEach { slot ->
            figuresQueries.insertLineupPosition(
                Uuid.generateV7().toString(), id, slot.id, slot.position_type_id, null,
                slot.x, slot.y, slot.z, now,
            )
        }
        if (figuresQueries.eventHasFigure(eventId, figure.id).executeAsOneOrNull() == null) {
            figuresQueries.addEventFigure(eventId, figure.id)
        }
        mapper.loadLineup(this, id)
    }

    suspend fun replaceAssignments(id: String, request: PutLineupAssignmentsRequest): Lineup = access.mutate {
        val old = mapper.loadLineup(this, id)
        if (request.version != old.version) stale(old)
        FigureValidator.validatePutAssignments(request).requireValid()
        val owned = old.positions.associateBy { it.id }
        val people = request.assignments.mapNotNull { it.userId?.trim()?.ifEmpty { null } }.toSet()
        val validPeople = people.chunked(500).flatMap { figuresQueries.assignableIds(it).executeAsList() }.toSet()
        val now = clock.instant().toString()
        figuresQueries.bumpLineupVersion(now, id, request.version.toLong()).executeAsOneOrNull()
            ?: stale(mapper.loadLineup(this, id))
        figuresQueries.clearLineupAssignments(now, id)
        request.assignments.forEachIndexed { index, assignment ->
            if (assignment.slotId !in owned) invalid(mapOf("assignments[$index].slotId" to "not_found"))
            val userId = assignment.userId?.trim()?.ifEmpty { null }
            if (userId != null && userId !in validPeople) {
                invalid(mapOf("assignments[$index].userId" to "not_found"))
            }
            figuresQueries.updateLineupAssignment(userId, now, assignment.slotId, id)
        }
        val assigned = mapper.loadLineup(this, id).positions.mapNotNull { it.userId }
        if (assigned.size != assigned.toSet().size) conflict(ErrorCodes.DUPLICATE, "Member already assigned.")
        mapper.loadLineup(this, id)
    }

    suspend fun delete(id: String) {
        access.mutate {
            figuresQueries.lineupById(id).executeAsOneOrNull() ?: missing()
            figuresQueries.deleteLineup(id)
        }
    }
}
