package com.bitdesal.tabala.figures

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.PagedResponse
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.files.FileFields
import com.bitdesal.tabala.files.FileOwnerTypes
import com.bitdesal.tabala.files.FileStorageService
import com.bitdesal.tabala.files.MAX_IMAGE_BYTES
import com.bitdesal.tabala.groups.paginate
import com.bitdesal.tabala.mapping.FigureMapper
import com.bitdesal.tabala.model.FigureTemplate
import com.bitdesal.tabala.model.FigureTemplateCreate
import com.bitdesal.tabala.model.FigureTemplatePatch
import com.bitdesal.tabala.model.FileRef
import com.bitdesal.tabala.model.PutTemplateSlotsRequest
import com.bitdesal.tabala.model.TemplateSlot
import com.bitdesal.tabala.users.conflict
import com.bitdesal.tabala.users.invalid
import com.bitdesal.tabala.users.missing
import com.bitdesal.tabala.users.mutate
import com.bitdesal.tabala.validation.FigureValidator
import io.ktor.http.content.PartData
import java.time.Clock
import kotlin.uuid.Uuid

class FigureTemplateService(
    private val access: DatabaseAccess,
    private val mapper: FigureMapper,
    private val files: FileStorageService,
    private val clock: Clock = Clock.systemUTC(),
) {
    suspend fun list(filter: TemplateFilter): PagedResponse<FigureTemplate> = access.read { driver ->
        val db = TabalaDatabase(driver)
        db.transactionWithResult {
            val ids = db.figuresQueries.listTemplateIds(filter.q.trim()).executeAsList()
            paginate(ids, filter.page, filter.perPage) { mapper.loadTemplate(db, it) }
        }
    }

    suspend fun get(id: String) = access.read { driver ->
        val db = TabalaDatabase(driver)
        db.transactionWithResult { mapper.loadTemplate(db, id) }
    }

    suspend fun slots(id: String): List<TemplateSlot> = get(id).slots

    private fun TabalaDatabase.uniqueName(name: String, id: String? = null): String {
        val trimmed = name.trim()
        val owner = figuresQueries.templateIdByName(trimmed).executeAsOneOrNull()
        if (owner != null && owner != id) conflict(ErrorCodes.DUPLICATE, "Template name already exists.")
        return trimmed
    }

    suspend fun create(input: FigureTemplateCreate): FigureTemplate = access.mutate {
        FigureValidator.validateTemplateCreate(input).requireValid()
        val id = Uuid.generateV7().toString()
        figuresQueries.insertTemplate(
            id, uniqueName(input.name), input.description, input.levels?.toLong(), input.peopleRequired?.toLong(),
            input.difficulty?.toLong(), clock.instant().toString(),
        )
        mapper.loadTemplate(this, id)
    }

    suspend fun patch(id: String, patch: FigureTemplatePatch): FigureTemplate = access.mutate {
        val old = mapper.loadTemplate(this, id)
        if (patch.version != old.version) stale(old)
        FigureValidator.validateTemplatePatch(patch).requireValid()
        figuresQueries.updateTemplate(
            uniqueName(patch.name.resolve(old.name) ?: invalid(), id), patch.description.resolve(old.description),
            patch.levels.resolve(old.levels)?.toLong(), patch.peopleRequired.resolve(old.peopleRequired)?.toLong(),
            patch.difficulty.resolve(old.difficulty)?.toLong(), clock.instant().toString(), id, old.version.toLong(),
        ).executeAsOneOrNull() ?: stale(mapper.loadTemplate(this, id))
        mapper.loadTemplate(this, id)
    }

    suspend fun replaceSlots(id: String, request: PutTemplateSlotsRequest): FigureTemplate = access.mutate {
        val old = mapper.loadTemplate(this, id)
        if (request.version != old.version) stale(old)
        FigureValidator.validatePutSlots(request).requireValid()
        val types = figuresQueries.allPositionTypes().executeAsList().mapTo(hashSetOf()) { it.id }
        val previous = old.slots.associateBy { it.id }
        val seen = hashSetOf<String>()
        val now = clock.instant().toString()
        figuresQueries.bumpTemplateVersion(now, id, request.version.toLong()).executeAsOneOrNull()
            ?: stale(mapper.loadTemplate(this, id))
        figuresQueries.clearTemplateSlots(id)
        request.slots.forEachIndexed { index, slot ->
            if (slot.positionTypeId !in types) invalid(mapOf("slots[$index].positionTypeId" to "not_found"))
            val existing = slot.id?.let { previous[it] }
            if (existing != null && !seen.add(existing.id)) invalid(mapOf("slots[$index].id" to "duplicate"))
            figuresQueries.insertTemplateSlot(
                existing?.id ?: Uuid.generateV7().toString(), id, slot.positionTypeId,
                slot.x.toLong(), slot.y.toLong(), slot.z.toLong(), now, now,
            )
        }
        mapper.loadTemplate(this, id)
    }

    suspend fun uploadImage(id: String, part: PartData.FileItem): FileRef {
        access.read { TabalaDatabase(it).figuresQueries.templateById(id).executeAsOneOrNull() ?: missing() }
        return files.storeImage(
            ownerType = FileOwnerTypes.FIGURE_TEMPLATE, ownerId = id, field = FileFields.IMAGE,
            maxBytes = MAX_IMAGE_BYTES, part = part, protectedFlag = false,
            attachInTransaction = { db, file ->
                val row = db.figuresQueries.templateById(id).executeAsOneOrNull() ?: missing()
                db.figuresQueries.updateTemplateImage(file.id, clock.instant().toString(), id)
                row.image_file_id
            },
        )
    }

    suspend fun deleteImage(id: String) {
        val removed = access.mutate {
            val row = figuresQueries.templateById(id).executeAsOneOrNull() ?: missing()
            if (row.image_file_id != null) figuresQueries.updateTemplateImage(null, clock.instant().toString(), id)
            row.image_file_id
        }
        if (removed != null) files.deleteStoredFile(removed)
    }

    suspend fun delete(id: String) {
        val removed = access.mutate {
            val row = figuresQueries.templateById(id).executeAsOneOrNull() ?: missing()
            if (figuresQueries.templateUsage(id).executeAsOne() > 0) {
                conflict(ErrorCodes.IN_USE, "Template is in use.")
            }
            figuresQueries.deleteTemplate(id)
            row.image_file_id
        }
        if (removed != null) files.deleteStoredFile(removed)
    }
}
