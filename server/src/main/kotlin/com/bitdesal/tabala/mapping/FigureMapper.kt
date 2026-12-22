package com.bitdesal.tabala.mapping

import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.files.FileStorageService
import com.bitdesal.tabala.model.Figure
import com.bitdesal.tabala.model.FigurePublic
import com.bitdesal.tabala.model.FigureTemplate
import com.bitdesal.tabala.model.FigureTemplatePublic
import com.bitdesal.tabala.model.Lineup
import com.bitdesal.tabala.model.LineupPosition
import com.bitdesal.tabala.model.PositionType
import com.bitdesal.tabala.model.TemplateSlot
import com.bitdesal.tabala.model.enums.FigureStatus
import com.bitdesal.tabala.users.missing
import kotlinx.datetime.LocalDate
import migrations.Position_types
import kotlin.time.Instant

internal fun Position_types.toDto() = PositionType(
    id, name, version.toInt(), Instant.parse(created_at), Instant.parse(updated_at),
)

class FigureMapper(private val files: FileStorageService) {
    fun loadTemplate(db: TabalaDatabase, id: String): FigureTemplate {
        val row = db.figuresQueries.templateById(id).executeAsOneOrNull() ?: missing()
        val slots = db.figuresQueries.templateSlots(id).executeAsList().map {
            TemplateSlot(it.id, it.template_id, it.position_type_id, it.x.toInt(), it.y.toInt(), it.z.toInt())
        }
        return FigureTemplate(
            id = id, name = row.name, description = row.description, levels = row.levels?.toInt(),
            peopleRequired = row.people_required?.toInt(), difficulty = row.difficulty?.toInt(),
            image = row.image_file_id?.let { db.authQueries.findStoredFileById(it).executeAsOneOrNull() }
                ?.let(files::toFileRef),
            slots = slots, version = row.version.toInt(),
            createdAt = Instant.parse(row.created_at), updatedAt = Instant.parse(row.updated_at),
        )
    }

    fun loadTemplatePublic(db: TabalaDatabase, id: String): FigureTemplatePublic = with(loadTemplate(db, id)) {
        FigureTemplatePublic(id, name, levels, peopleRequired, difficulty, slots)
    }

    fun load(db: TabalaDatabase, id: String, publicOnly: Boolean = false): Figure {
        val row = db.figuresQueries.figureById(id).executeAsOneOrNull() ?: missing()
        val status = row.status?.let { FigureStatus.valueOf(it.uppercase()) }
        if (publicOnly && status == FigureStatus.RETIRED) missing()
        val template = row.default_template_id?.let { loadTemplate(db, it) }
        return Figure(
            id = id, name = row.name, description = row.description,
            defaultTemplateId = row.default_template_id, defaultTemplate = template, status = status,
            firstPerformedAt = row.first_performed_at?.let { LocalDate.parse(it) },
            image = row.image_file_id?.let { db.authQueries.findStoredFileById(it).executeAsOneOrNull() }
                ?.let(files::toFileRef),
            videoUrl = if (publicOnly) null else row.video_url, version = row.version.toInt(),
            createdAt = Instant.parse(row.created_at), updatedAt = Instant.parse(row.updated_at),
        )
    }

    fun loadPublic(db: TabalaDatabase, id: String): FigurePublic = with(load(db, id, publicOnly = true)) {
        FigurePublic(
            id, name, description,
            defaultTemplate?.let {
                FigureTemplatePublic(it.id, it.name, it.levels, it.peopleRequired, it.difficulty, it.slots)
            },
            status, firstPerformedAt, image,
        )
    }

    fun loadLineup(db: TabalaDatabase, id: String): Lineup {
        val row = db.figuresQueries.lineupById(id).executeAsOneOrNull() ?: missing()
        val positions = db.figuresQueries.lineupPositions(id).executeAsList().map {
            LineupPosition(
                it.id, it.lineup_id, it.template_slot_id, it.position_type_id, it.user_id,
                it.x.toInt(), it.y.toInt(), it.z.toInt(), assigned = it.user_id != null,
            )
        }
        return Lineup(
            id = row.id, eventId = row.event_id, figureId = row.figure_id, templateId = row.template_id,
            name = row.name, figureName = row.figure_name, positions = positions, version = row.version.toInt(),
            createdAt = Instant.parse(row.created_at), updatedAt = Instant.parse(row.updated_at),
        )
    }
}
