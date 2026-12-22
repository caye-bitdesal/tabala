package com.bitdesal.tabala.figures

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.PagedResponse
import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.files.FileFields
import com.bitdesal.tabala.files.FileOwnerTypes
import com.bitdesal.tabala.files.FileStorageService
import com.bitdesal.tabala.files.MAX_IMAGE_BYTES
import com.bitdesal.tabala.groups.paginate
import com.bitdesal.tabala.mapping.FigureMapper
import com.bitdesal.tabala.model.Figure
import com.bitdesal.tabala.model.FigureCreate
import com.bitdesal.tabala.model.FigurePatch
import com.bitdesal.tabala.model.FigurePublic
import com.bitdesal.tabala.model.FileRef
import com.bitdesal.tabala.model.enums.FigureStatus
import com.bitdesal.tabala.users.conflict
import com.bitdesal.tabala.users.invalid
import com.bitdesal.tabala.users.missing
import com.bitdesal.tabala.users.mutate
import com.bitdesal.tabala.validation.FigureValidator
import com.bitdesal.tabala.validation.ValidationResult
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import kotlinx.serialization.json.encodeToJsonElement
import java.net.URI
import java.time.Clock
import kotlin.uuid.Uuid

internal fun ValidationResult.requireValid() {
    if (errors.isNotEmpty()) invalid(errors)
}

internal fun <T> PatchField<T>.resolve(old: T?): T? = when (this) {
    PatchField.Absent -> old
    PatchField.Null -> null
    is PatchField.Value -> value
}

internal inline fun <reified T> stale(current: T): Nothing = throw AppException(
    HttpStatusCode.Conflict, ErrorCodes.VERSION_CONFLICT, "Resource changed.",
    current = TabalaJson.encodeToJsonElement(current),
)

internal fun video(value: String?): String? {
    val url = value?.trim()?.ifEmpty { null } ?: return null
    val uri = runCatching { URI(url) }.getOrNull()
    if (uri?.host == null || uri.scheme?.lowercase() !in setOf("http", "https")) {
        invalid(mapOf("videoUrl" to "invalid_url"))
    }
    return url
}

data class FigureFilter(val status: String = "", val q: String = "", val page: Int = 1, val perPage: Int = 50) {
    init {
        if (page < 1 || perPage !in 1..200 ||
            status.isNotEmpty() && FigureStatus.entries.none { it.name.lowercase() == status }
        ) invalid()
    }
}

data class TemplateFilter(val q: String = "", val page: Int = 1, val perPage: Int = 50) {
    init {
        if (page < 1 || perPage !in 1..200) invalid()
    }
}

class FigureService(
    private val access: DatabaseAccess,
    private val mapper: FigureMapper,
    private val files: FileStorageService,
    private val clock: Clock = Clock.systemUTC(),
) {
    suspend fun list(filter: FigureFilter): PagedResponse<Figure> = page(filter, false) { db, id -> mapper.load(db, id) }

    suspend fun listPublic(filter: FigureFilter): PagedResponse<FigurePublic> = page(filter, true, mapper::loadPublic)

    private suspend fun <T> page(filter: FigureFilter, public: Boolean, load: (TabalaDatabase, String) -> T) =
        access.read { driver ->
            val db = TabalaDatabase(driver)
            db.transactionWithResult {
                val ids = db.figuresQueries.listFigureIds(filter.status, if (public) 1L else 0L, filter.q.trim())
                    .executeAsList()
                paginate(ids, filter.page, filter.perPage) { load(db, it) }
            }
        }

    suspend fun get(id: String) = access.read { driver ->
        val db = TabalaDatabase(driver)
        db.transactionWithResult { mapper.load(db, id) }
    }

    suspend fun getPublic(id: String) = access.read { driver ->
        val db = TabalaDatabase(driver)
        db.transactionWithResult { mapper.loadPublic(db, id) }
    }

    private fun TabalaDatabase.uniqueName(name: String, id: String? = null): String {
        val trimmed = name.trim()
        val owner = figuresQueries.figureIdByName(trimmed).executeAsOneOrNull()
        if (owner != null && owner != id) conflict(ErrorCodes.DUPLICATE, "Figure name already exists.")
        return trimmed
    }

    private fun TabalaDatabase.requireTemplate(id: String?) {
        if (id != null && figuresQueries.templateById(id).executeAsOneOrNull() == null) {
            invalid(mapOf("defaultTemplateId" to "not_found"))
        }
    }

    suspend fun create(input: FigureCreate): Figure = access.mutate {
        FigureValidator.validateCreate(input).requireValid()
        requireTemplate(input.defaultTemplateId)
        val id = Uuid.generateV7().toString()
        figuresQueries.insertFigure(
            id, uniqueName(input.name), input.description, input.defaultTemplateId,
            input.status?.name?.lowercase(), input.firstPerformedAt?.toString(),
            video(input.videoUrl), clock.instant().toString(),
        )
        mapper.load(this, id)
    }

    suspend fun patch(id: String, patch: FigurePatch): Figure = access.mutate {
        val old = mapper.load(this, id)
        if (patch.version != old.version) stale(old)
        FigureValidator.validatePatch(patch).requireValid()
        val templateId = patch.defaultTemplateId.resolve(old.defaultTemplateId)
        requireTemplate(templateId)
        figuresQueries.updateFigure(
            uniqueName(patch.name.resolve(old.name) ?: invalid(), id), patch.description.resolve(old.description),
            templateId, patch.status.resolve(old.status)?.name?.lowercase(),
            patch.firstPerformedAt.resolve(old.firstPerformedAt)?.toString(), video(patch.videoUrl.resolve(old.videoUrl)),
            clock.instant().toString(), id, old.version.toLong(),
        ).executeAsOneOrNull() ?: stale(mapper.load(this, id))
        mapper.load(this, id)
    }

    suspend fun uploadImage(id: String, part: PartData.FileItem): FileRef {
        access.read { TabalaDatabase(it).figuresQueries.figureById(id).executeAsOneOrNull() ?: missing() }
        return files.storeImage(
            ownerType = FileOwnerTypes.FIGURE, ownerId = id, field = FileFields.IMAGE,
            maxBytes = MAX_IMAGE_BYTES, part = part, protectedFlag = false,
            attachInTransaction = { db, file ->
                val row = db.figuresQueries.figureById(id).executeAsOneOrNull() ?: missing()
                db.figuresQueries.updateFigureImage(file.id, clock.instant().toString(), id)
                row.image_file_id
            },
        )
    }

    suspend fun deleteImage(id: String) {
        val removed = access.mutate {
            val row = figuresQueries.figureById(id).executeAsOneOrNull() ?: missing()
            if (row.image_file_id != null) figuresQueries.updateFigureImage(null, clock.instant().toString(), id)
            row.image_file_id
        }
        if (removed != null) files.deleteStoredFile(removed)
    }

    suspend fun delete(id: String) {
        val removed = access.mutate {
            val row = figuresQueries.figureById(id).executeAsOneOrNull() ?: missing()
            figuresQueries.deleteFigure(id)
            row.image_file_id
        }
        if (removed != null) files.deleteStoredFile(removed)
    }
}
