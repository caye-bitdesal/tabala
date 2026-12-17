package com.bitdesal.tabala.events

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.files.FileFields
import com.bitdesal.tabala.files.FileOwnerTypes
import com.bitdesal.tabala.files.FileStorageService
import com.bitdesal.tabala.files.MAX_IMAGE_BYTES
import com.bitdesal.tabala.mapping.EventMapper
import com.bitdesal.tabala.mapping.EventNotFoundException
import com.bitdesal.tabala.mapping.EventRowContext
import com.bitdesal.tabala.mapping.toDbValue
import com.bitdesal.tabala.model.*
import com.bitdesal.tabala.model.enums.EventCategory
import com.bitdesal.tabala.model.enums.EventStatus
import com.bitdesal.tabala.model.enums.EventType
import com.bitdesal.tabala.users.conflict
import com.bitdesal.tabala.users.invalid
import com.bitdesal.tabala.users.missing
import com.bitdesal.tabala.users.mutate
import com.bitdesal.tabala.validation.EventValidator
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toKotlinLocalDate
import java.time.Clock
import java.time.ZoneId
import java.time.LocalDate as JavaLocalDate
import java.util.UUID
import kotlin.time.Instant

const val MAX_GALLERY_IMAGES = 50

private val MADRID = ZoneId.of("Europe/Madrid")

data class EventListFilter(
    val from: LocalDate? = null,
    val to: LocalDate? = null,
    val categories: List<EventCategory> = emptyList(),
    val status: EventStatus? = null,
    val published: Boolean? = null,
    val type: EventType? = null,
    val ownerId: String? = null,
    val sort: String = "date",
    val publishedOnly: Boolean = false,
) {
    init {
        if (sort.removePrefix("-") !in setOf("date")) invalid()
    }
}

enum class EventAudience { PUBLIC, MEMBER, STAFF, BOARD }

class EventService(
    private val access: DatabaseAccess,
    private val mapper: EventMapper,
    private val files: FileStorageService,
    private val clock: Clock = Clock.systemUTC(),
) {
    fun madridRangeStart(day: LocalDate): String =
        JavaLocalDate.parse(day.toString()).atStartOfDay(MADRID).toInstant().toString()

    fun madridRangeEndExclusive(day: LocalDate): String =
        JavaLocalDate.parse(day.toString()).plusDays(1).atStartOfDay(MADRID).toInstant().toString()

    fun deriveType(category: EventCategory): EventType = when (category) {
        EventCategory.ASSAIG -> EventType.ASSAIG
        EventCategory.ACTUACIO, EventCategory.TALLER, EventCategory.DIADA, EventCategory.TROBADA -> EventType.ACTUACIO
        else -> EventType.ALTRE
    }

    fun normalizePublished(category: EventCategory, published: Boolean): Boolean =
        if (category in setOf(EventCategory.REUNIO, EventCategory.TERMINI)) false else published

    suspend fun list(filter: EventListFilter, audience: EventAudience): List<Any> = access.read { driver ->
        val db = TabalaDatabase(driver)
        val rangeStart = filter.from?.let { madridRangeStart(it) } ?: "1970-01-01T00:00:00Z"
        val rangeEnd = filter.to?.let { madridRangeEndExclusive(it) } ?: "2100-01-01T00:00:00Z"
        val categories = if (filter.categories.isEmpty()) {
            ""
        } else {
            filter.categories.joinToString(prefix = "|", postfix = "|") { it.toDbValue() }
        }
        val ids = db.eventsQueries.listIds(
            rangeStart = rangeStart,
            rangeEndExclusive = rangeEnd,
            publishedOnly = if (filter.publishedOnly) 1L else 0L,
            status = filter.status?.toDbValue().orEmpty(),
            ownerId = filter.ownerId.orEmpty(),
            type = filter.type?.toDbValue().orEmpty(),
            categories = categories,
            publishedFilter = filter.published?.let { if (it) 1L else 0L } ?: -1L,
            ordering = filter.sort,
        ).executeAsList()
        ids.map { id -> mapAudience(mapper.loadContext(db, id), audience) }
    }

    suspend fun get(id: String, audience: EventAudience, requirePublished: Boolean = false): Any = access.read { driver ->
        val db = TabalaDatabase(driver)
        val ctx = mapper.loadContext(db, id)
        if (requirePublished && ctx.row.published == 0L) missing()
        mapAudience(ctx, audience)
    }

    suspend fun create(input: EventCreate): Event = access.mutate {
        val errors = EventValidator.validateCreate(input).errors
        if (errors.isNotEmpty()) invalid(errors)
        validateRefs(input.figureIds, input.groupIds, input.ownerId)
        val id = UUID.randomUUID().toString()
        val now = clock.instant().toString()
        val category = input.category
        val type = deriveType(category)
        val published = normalizePublished(category, input.published)
        insertRow(
            id = id,
            name = input.name.trim(),
            date = input.date.toString(),
            endDate = input.endDate?.toString(),
            allDay = input.allDay,
            type = type,
            category = category,
            status = input.status,
            published = published,
            description = input.description,
            link = input.link,
            location = input.location,
            locationName = input.locationName,
            address = input.address,
            meetingTime = input.meetingTime?.toString(),
            meetingPoint = input.meetingPoint,
            dressCode = input.dressCode,
            ownerId = input.ownerId,
            attendanceOpen = input.attendanceOpen,
            notes = input.notes,
            version = 1L,
            createdAt = now,
            updatedAt = now,
            figureIds = input.figureIds,
            groupIds = input.groupIds,
        )
        mapper.board(mapper.loadContext(this, id))
    }

    /**
     * Inserts an event on the caller's open transaction.
     * Contract create-event uses this so the event row and `contracts.event_id` commit together.
     */
    fun insertInCurrentTransaction(db: TabalaDatabase, input: EventCreate): Event {
        val errors = EventValidator.validateCreate(input).errors
        if (errors.isNotEmpty()) invalid(errors)
        val id = UUID.randomUUID().toString()
        val now = clock.instant().toString()
        val category = input.category
        db.insertRow(
            id = id,
            name = input.name.trim(),
            date = input.date.toString(),
            endDate = input.endDate?.toString(),
            allDay = input.allDay,
            type = deriveType(category),
            category = category,
            status = input.status,
            published = normalizePublished(category, input.published),
            description = input.description,
            link = input.link,
            location = input.location,
            locationName = input.locationName,
            address = input.address,
            meetingTime = input.meetingTime?.toString(),
            meetingPoint = input.meetingPoint,
            dressCode = input.dressCode,
            ownerId = input.ownerId,
            attendanceOpen = input.attendanceOpen,
            notes = input.notes,
            version = 1L,
            createdAt = now,
            updatedAt = now,
            figureIds = input.figureIds,
            groupIds = input.groupIds,
        )
        return loadBoard(db, id)
    }

    fun loadBoard(db: TabalaDatabase, id: String): Event = mapper.board(mapper.loadContext(db, id))

    suspend fun patch(id: String, patch: EventPatch): Event = access.mutate {
        val currentCtx = try {
            mapper.loadContext(this, id)
        } catch (_: EventNotFoundException) {
            missing()
        }
        val current = mapper.board(currentCtx)
        if (patch.version != current.version) {
            throw AppException(
                HttpStatusCode.Conflict,
                ErrorCodes.VERSION_CONFLICT,
                "Event changed.",
                current = TabalaJson.encodeToJsonElement(Event.serializer(), current),
            )
        }
        val categoryField = patch.category
        val category = when (categoryField) {
            PatchField.Absent -> current.category
            PatchField.Null -> invalid()
            is PatchField.Value -> categoryField.value
        }
        val dateField = patch.date
        val effectiveDate = when (dateField) {
            PatchField.Absent -> current.date
            PatchField.Null -> invalid()
            is PatchField.Value -> dateField.value
        }
        val endDateField = patch.endDate
        val effectiveEnd = when (endDateField) {
            PatchField.Absent -> current.endDate
            PatchField.Null -> null
            is PatchField.Value -> endDateField.value
        }
        val merged = EventCreate(
            name = patch.name.resolveRequired(current.name, "name"),
            date = effectiveDate,
            endDate = effectiveEnd,
            allDay = patch.allDay.resolve(current.allDay),
            category = category,
            status = patch.status.resolve(current.status),
            published = normalizePublished(category, patch.published.resolve(current.published)),
            description = patch.description.resolveNullable(current.description),
            link = patch.link.resolveNullable(current.link),
            location = patch.location.resolveNullable(current.location),
            locationName = patch.locationName.resolveNullable(current.locationName),
            address = patch.address.resolveNullable(current.address),
            figureIds = patch.figureIds.resolve(current.figureIds),
            groupIds = patch.groupIds.resolve(current.groupIds),
            meetingTime = patch.meetingTime.resolveNullable(current.meetingTime),
            meetingPoint = patch.meetingPoint.resolveNullable(current.meetingPoint),
            dressCode = patch.dressCode.resolveNullable(current.dressCode),
            ownerId = patch.ownerId.resolveNullable(current.ownerId),
            attendanceOpen = patch.attendanceOpen.resolve(current.attendanceOpen),
            notes = patch.notes.resolveNullable(current.notes),
        )
        val errors = EventValidator.validatePatch(patch, effectiveDate, effectiveEnd).errors
        if (errors.isNotEmpty()) invalid(errors)
        validateRefs(merged.figureIds, merged.groupIds, merged.ownerId)
        val type = deriveType(category)
        val now = clock.instant().toString()
        eventsQueries.updateEvent(
            name = merged.name,
            date = merged.date.toString(),
            endDate = merged.endDate?.toString(),
            allDay = if (merged.allDay) 1L else 0L,
            type = type.toDbValue(),
            category = category.toDbValue(),
            status = merged.status.toDbValue(),
            published = if (merged.published) 1L else 0L,
            description = merged.description,
            link = merged.link,
            latitude = merged.location?.latitude,
            longitude = merged.location?.longitude,
            locationName = merged.locationName,
            address = merged.address,
            meetingTime = merged.meetingTime?.toString(),
            meetingPoint = merged.meetingPoint,
            dressCode = merged.dressCode?.toDbValue(),
            ownerId = merged.ownerId,
            attendanceOpen = if (merged.attendanceOpen) 1L else 0L,
            notes = merged.notes,
            newVersion = current.version + 1L,
            updatedAt = now,
            id = id,
            expectedVersion = current.version.toLong(),
        )
        if (eventsQueries.findById(id).executeAsOne().version != current.version + 1L) {
            throw AppException(
                HttpStatusCode.Conflict,
                ErrorCodes.VERSION_CONFLICT,
                "Event changed.",
                current = TabalaJson.encodeToJsonElement(Event.serializer(), mapper.board(mapper.loadContext(this, id))),
            )
        }
        eventsQueries.clearFigures(id)
        merged.figureIds.forEach { eventsQueries.addFigure(id, it) }
        eventsQueries.clearGroups(id)
        merged.groupIds.forEach { eventsQueries.addGroup(id, it) }
        mapper.board(mapper.loadContext(this, id))
    }

    suspend fun delete(id: String) {
        val fileIds = access.mutate {
            if (eventsQueries.findById(id).executeAsOneOrNull() == null) missing()
            if (eventsQueries.linkedDocuments(id).executeAsOne() > 0) {
                conflict(ErrorCodes.IN_USE, "Documents attached.")
            }
            val ids = eventsQueries.collectFileIds(id).executeAsList()
            eventsQueries.deleteEvent(id)
            ids
        }
        fileIds.forEach { files.deleteStoredFile(it) }
    }

    suspend fun uploadImage(eventId: String, part: PartData.FileItem): FileRef {
        access.read { driver ->
            if (TabalaDatabase(driver).eventsQueries.findById(eventId).executeAsOneOrNull() == null) missing()
        }
        return files.storeImage(
            ownerType = FileOwnerTypes.EVENT,
            ownerId = eventId,
            field = FileFields.IMAGE,
            maxBytes = MAX_IMAGE_BYTES,
            part = part,
            attachInTransaction = { db, file ->
                val previous = db.eventsQueries.findById(eventId).executeAsOne().image_file_id
                db.eventsQueries.updateImageFileId(file.id, clock.instant().toString(), eventId)
                previous
            },
        )
    }

    suspend fun deleteImage(eventId: String) {
        val removed = access.mutate {
            val row = eventsQueries.findById(eventId).executeAsOneOrNull() ?: missing()
            val previous = row.image_file_id ?: return@mutate null
            eventsQueries.updateImageFileId(null, clock.instant().toString(), eventId)
            previous
        }
        removed?.let { files.deleteStoredFile(it) }
    }

    suspend fun uploadGallery(eventId: String, parts: List<PartData.FileItem>): List<FileRef> {
        val refs = mutableListOf<FileRef>()
        for (part in parts) {
            val sortOrder = access.mutate {
                eventsQueries.findById(eventId).executeAsOneOrNull() ?: missing()
                val count = eventsQueries.galleryCount(eventId).executeAsOne()
                if (count >= MAX_GALLERY_IMAGES) {
                    invalid(mapOf("gallery" to "max_50"))
                }
                count
            }
            refs += files.storeImage(
                ownerType = FileOwnerTypes.EVENT,
                ownerId = eventId,
                field = FileFields.GALLERY,
                maxBytes = MAX_IMAGE_BYTES,
                part = part,
                attachInTransaction = { db, file ->
                    db.eventsQueries.insertGalleryItem(eventId, sortOrder, file.id)
                    db.eventsQueries.touchVersion(clock.instant().toString(), eventId)
                    null
                },
            )
        }
        return refs
    }

    suspend fun deleteGalleryImage(eventId: String, fileId: String) {
        access.mutate {
            eventsQueries.findById(eventId).executeAsOneOrNull() ?: missing()
            val deleted = eventsQueries.deleteGalleryItem(eventId, fileId).value
            if (deleted == 0L) missing()
            eventsQueries.touchVersion(clock.instant().toString(), eventId)
        }
        files.deleteStoredFile(fileId)
    }

    suspend fun export(filter: EventListFilter, format: String): ByteArray {
        val events = list(
            filter.copy(publishedOnly = false),
            EventAudience.MEMBER,
        ).filterIsInstance<EventMember>()
        val public = events.map { member ->
            EventPublic(
                id = member.id,
                name = member.name,
                date = member.date,
                endDate = member.endDate,
                allDay = member.allDay,
                type = member.type,
                category = member.category,
                status = member.status,
                description = member.description,
                image = member.image,
                gallery = member.gallery,
                link = member.link,
                location = member.location,
                locationName = member.locationName,
                address = member.address,
                figureIds = member.figureIds,
                groupIds = member.groupIds,
            )
        }
        return when (format.lowercase()) {
            "json" -> TabalaJson.encodeToString(
                kotlinx.serialization.builtins.ListSerializer(EventPublic.serializer()),
                public,
            ).encodeToByteArray()
            "ics" -> IcsGenerator.calendar(public)
            else -> invalid(mapOf("format" to "invalid"))
        }
    }

    suspend fun publicFeedIcs(): ByteArray {
        val now = clock.instant().atZone(MADRID).toLocalDate()
        val from = now.minusMonths(2).toKotlinLocalDate()
        val to = now.plusMonths(12).toKotlinLocalDate()
        val events = list(
            EventListFilter(from = from, to = to, publishedOnly = true, sort = "date"),
            EventAudience.PUBLIC,
        ).filterIsInstance<EventPublic>()
        return IcsGenerator.calendar(events)
    }

    private fun mapAudience(ctx: EventRowContext, audience: EventAudience): Any = when (audience) {
        EventAudience.PUBLIC -> {
            if (ctx.row.published == 0L) missing()
            mapper.public(ctx)
        }
        EventAudience.MEMBER -> mapper.member(ctx)
        EventAudience.STAFF -> mapper.staff(ctx)
        EventAudience.BOARD -> mapper.board(ctx)
    }

    private fun TabalaDatabase.validateRefs(figureIds: List<String>, groupIds: List<String>, ownerId: String?) {
        val errors = mutableMapOf<String, String>()
        if (figureIds.any { eventsQueries.figureExists(it).executeAsOne() == 0L }) {
            errors["figureIds"] = "invalid_reference"
        }
        if (groupIds.any { eventsQueries.groupExists(it).executeAsOne() == 0L }) {
            errors["groupIds"] = "invalid_reference"
        }
        if (ownerId != null && eventsQueries.ownerExists(ownerId).executeAsOne() == 0L) {
            errors["ownerId"] = "invalid_reference"
        }
        if (errors.isNotEmpty()) invalid(errors)
    }

    private fun TabalaDatabase.insertRow(
        id: String,
        name: String,
        date: String,
        endDate: String?,
        allDay: Boolean,
        type: EventType,
        category: EventCategory,
        status: EventStatus,
        published: Boolean,
        description: String?,
        link: String?,
        location: GeoPoint?,
        locationName: String?,
        address: String?,
        meetingTime: String?,
        meetingPoint: String?,
        dressCode: com.bitdesal.tabala.model.enums.DressCode?,
        ownerId: String?,
        attendanceOpen: Boolean,
        notes: String?,
        version: Long,
        createdAt: String,
        updatedAt: String,
        figureIds: List<String>,
        groupIds: List<String>,
    ) {
        validateRefs(figureIds, groupIds, ownerId)
        eventsQueries.insertEvent(
            id = id,
            name = name,
            date = date,
            endDate = endDate,
            allDay = if (allDay) 1L else 0L,
            type = type.toDbValue(),
            category = category.toDbValue(),
            status = status.toDbValue(),
            published = if (published) 1L else 0L,
            description = description,
            imageFileId = null,
            link = link,
            latitude = location?.latitude,
            longitude = location?.longitude,
            locationName = locationName,
            address = address,
            meetingTime = meetingTime,
            meetingPoint = meetingPoint,
            dressCode = dressCode?.toDbValue(),
            ownerId = ownerId,
            attendanceOpen = if (attendanceOpen) 1L else 0L,
            notes = notes,
            version = version,
            createdAt = createdAt,
            updatedAt = updatedAt,
        )
        figureIds.forEach { eventsQueries.addFigure(id, it) }
        groupIds.forEach { eventsQueries.addGroup(id, it) }
    }
}

private fun <T> PatchField<T>.resolve(current: T): T = when (this) {
    PatchField.Absent -> current
    PatchField.Null -> invalid()
    is PatchField.Value -> value
}

private fun <T> PatchField<T>.resolveNullable(current: T?): T? = when (this) {
    PatchField.Absent -> current
    PatchField.Null -> null
    is PatchField.Value -> value
}

private fun PatchField<String>.resolveRequired(current: String, field: String): String = when (this) {
    PatchField.Absent -> current
    PatchField.Null -> invalid(mapOf(field to "required"))
    is PatchField.Value -> value
}