package com.bitdesal.tabala.mapping

import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.files.FileStorageService
import com.bitdesal.tabala.model.Figure
import com.bitdesal.tabala.model.FigurePublic
import com.bitdesal.tabala.model.Position
import com.bitdesal.tabala.model.PositionPublic
import com.bitdesal.tabala.model.PositionType
import com.bitdesal.tabala.model.enums.FigureStatus
import com.bitdesal.tabala.users.missing
import kotlinx.datetime.LocalDate
import migrations.Position_types
import java.time.Clock
import java.time.ZoneId
import kotlin.time.Instant

internal fun Position_types.toDto() = PositionType(
    id, name, version.toInt(), Instant.parse(created_at), Instant.parse(updated_at),
)

class FigureMapper(private val files: FileStorageService, private val clock: Clock = Clock.systemUTC()) {
    fun load(db: TabalaDatabase, id: String, publicOnly: Boolean = false): Figure {
        val row = db.figuresQueries.figureById(id).executeAsOneOrNull() ?: missing()
        val status = row.status?.let { FigureStatus.valueOf(it.uppercase()) }
        if (publicOnly && status == FigureStatus.RETIRED) missing()
        val cutoff = clock.instant().atZone(ZoneId.of("Europe/Madrid")).toLocalDate().minusYears(18).toString()
        val positions = db.figuresQueries.figurePositions(cutoff, id).executeAsList().map {
            Position(
                it.id, it.figure_id, it.position_type_id, if (publicOnly) it.public_user_id else it.user_id,
                it.x.toInt(), it.y.toInt(), it.z.toInt(), Instant.parse(it.created_at), Instant.parse(it.updated_at),
            )
        }
        return Figure(
            id = id, name = row.name, description = row.description, levels = row.levels?.toInt(),
            peopleRequired = row.people_required?.toInt(), difficulty = row.difficulty?.toInt(), status = status,
            firstPerformedAt = row.first_performed_at?.let { LocalDate.parse(it) },
            image = row.image_file_id?.let { db.authQueries.findStoredFileById(it).executeAsOneOrNull() }
                ?.let(files::toFileRef),
            videoUrl = row.video_url, positions = positions, version = row.version.toInt(),
            createdAt = Instant.parse(row.created_at), updatedAt = Instant.parse(row.updated_at),
        )
    }

    fun loadPublic(db: TabalaDatabase, id: String): FigurePublic = with(load(db, id, publicOnly = true)) {
        FigurePublic(
            id, name, description, levels, peopleRequired, difficulty, status, firstPerformedAt, image,
            positions.map { PositionPublic(it.id, id, it.positionTypeId, it.userId, it.x, it.y, it.z) },
        )
    }
}
