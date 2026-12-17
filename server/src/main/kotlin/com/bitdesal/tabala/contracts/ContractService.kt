package com.bitdesal.tabala.contracts

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.MoneyCents
import com.bitdesal.tabala.api.PagedResponse
import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.events.EventService
import com.bitdesal.tabala.mapping.ContractMapper
import com.bitdesal.tabala.mapping.ContractNotFoundException
import com.bitdesal.tabala.mapping.hasData
import com.bitdesal.tabala.mapping.isOverdue
import com.bitdesal.tabala.mapping.toContractStatus
import com.bitdesal.tabala.mapping.toDbValue
import com.bitdesal.tabala.model.Contract
import com.bitdesal.tabala.model.ContractBilling
import com.bitdesal.tabala.model.ContractClient
import com.bitdesal.tabala.model.ContractContact
import com.bitdesal.tabala.model.ContractCreate
import com.bitdesal.tabala.model.ContractGrant
import com.bitdesal.tabala.model.ContractPatch
import com.bitdesal.tabala.model.ContractStatusSummary
import com.bitdesal.tabala.model.ContractSummary
import com.bitdesal.tabala.model.CreateEventFromContractRequest
import com.bitdesal.tabala.model.CreateEventFromContractResponse
import com.bitdesal.tabala.model.DipuCatalogSummary
import com.bitdesal.tabala.model.EventCreate
import com.bitdesal.tabala.model.enums.ContractStatus
import com.bitdesal.tabala.model.enums.ContractType
import com.bitdesal.tabala.model.enums.EventCategory
import com.bitdesal.tabala.model.enums.EventStatus
import com.bitdesal.tabala.users.conflict
import com.bitdesal.tabala.users.invalid
import com.bitdesal.tabala.users.missing
import com.bitdesal.tabala.users.mutate
import com.bitdesal.tabala.validation.ContractValidator
import io.ktor.http.HttpStatusCode
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toKotlinLocalDate
import kotlinx.serialization.json.encodeToJsonElement
import java.time.Clock
import java.time.ZoneId
import java.time.LocalDate as JavaLocalDate
import kotlin.time.Instant

private val MADRID = ZoneId.of("Europe/Madrid")
private val SORT_KEYS = setOf("updatedAt", "performanceDate", "nextActionAt", "amount", "title")
private val PIPELINE = listOf(
    ContractStatus.TO_CONTACT,
    ContractStatus.CONTACTED,
    ContractStatus.PROPOSAL_SENT,
    ContractStatus.NEGOTIATING,
    ContractStatus.CONFIRMED,
    ContractStatus.DONE,
    ContractStatus.INVOICED,
    ContractStatus.PAID,
)
private val CONFIRMED_OR_LATER = setOf(
    ContractStatus.CONFIRMED,
    ContractStatus.DONE,
    ContractStatus.INVOICED,
    ContractStatus.PAID,
)
private val OPEN_STATUSES = setOf(
    ContractStatus.TO_CONTACT,
    ContractStatus.CONTACTED,
    ContractStatus.PROPOSAL_SENT,
    ContractStatus.NEGOTIATING,
)

data class ContractListFilter(
    val page: Int = 1,
    val perPage: Int = 50,
    val type: String = "",
    val statuses: List<String> = emptyList(),
    val ownerId: String = "",
    val overdue: Boolean? = null,
    val archived: Boolean = false,
    val year: Int? = null,
    val q: String = "",
    val sort: String = "-updatedAt",
) {
    init {
        if (page < 1) badParameter("page")
        if (perPage !in 1..200) badParameter("perPage")
        if (sort.removePrefix("-") !in SORT_KEYS) badParameter("sort")
        val typeKey = type.trim()
        if (typeKey.isNotEmpty() && ContractType.entries.none { it.toDbValue() == typeKey }) badParameter("type")
        if (statuses.any { raw -> ContractStatus.entries.none { it.toDbValue() == raw.trim() } }) badParameter("status")
        if (year != null && year !in 1900..2200) badParameter("year")
    }
}

class ContractService(
    private val access: DatabaseAccess,
    private val mapper: ContractMapper,
    private val events: EventService,
    private val dipuCatalogLimit: Int,
    private val clock: Clock = Clock.systemUTC(),
) {
    suspend fun list(filter: ContractListFilter): PagedResponse<Contract> = access.read { driver ->
        val db = TabalaDatabase(driver)
        val today = today()
        val bounds = filter.year?.let { yearBounds(it) }
        val ids = db.contractsQueries.listIds(
            type = filter.type.trim(),
            statuses = filter.statuses.toStatusFilter(),
            ownerId = filter.ownerId.trim(),
            overdue = filter.overdue.sqlFlag(),
            today = today.toString(),
            archived = if (filter.archived) 1L else 0L,
            applyYear = if (bounds == null) 0L else 1L,
            yearStart = bounds?.first.orEmpty(),
            yearEnd = bounds?.second.orEmpty(),
            search = filter.q.trim(),
            ordering = filter.sort,
        ).executeAsList()
        val offset = ((filter.page - 1L) * filter.perPage).coerceAtMost(ids.size.toLong()).toInt()
        val items = ids.subList(offset, minOf(offset + filter.perPage, ids.size)).map { mapper.load(db, it, today) }
        val totalPages = if (ids.isEmpty()) 0 else (ids.size + filter.perPage - 1) / filter.perPage
        PagedResponse(items, filter.page, filter.perPage, ids.size, totalPages)
    }

    suspend fun get(id: String): Contract = access.read { driver ->
        TabalaDatabase(driver).loadOrMissing(id)
    }

    suspend fun summary(year: Int?): ContractSummary = access.read { driver ->
        val resolvedYear = year ?: today().year
        if (resolvedYear !in 1900..2200) badParameter("year")
        val (start, end) = yearBounds(resolvedYear)
        val today = today()
        val rows = TabalaDatabase(driver).contractsQueries.rowsInYear(yearStart = start, yearEnd = end).executeAsList()
        val byStatus = ContractStatus.entries.associateWith { StatusAccumulator() }.toMutableMap()
        var confirmedIncome = 0L
        var openCount = 0
        var openAmount = 0L
        var pendingPayment = 0L
        var overdueCount = 0
        var dipuTotal = 0
        var dipuConfirmed = 0
        for (row in rows) {
            val status = row.status.toContractStatus()
            val amount = row.amount_cents ?: 0L
            byStatus.getValue(status).add(amount)
            if (status in CONFIRMED_OR_LATER) confirmedIncome = Math.addExact(confirmedIncome, amount)
            if (status in OPEN_STATUSES) {
                openCount++
                openAmount = Math.addExact(openAmount, amount)
            }
            if (status == ContractStatus.DONE || status == ContractStatus.INVOICED) {
                pendingPayment = Math.addExact(pendingPayment, amount)
            }
            if (isOverdue(row.next_action_at, status, archived = false, today)) overdueCount++
            if (row.type == ContractType.DIPU_CATALOG.toDbValue() && status != ContractStatus.DISCARDED) {
                dipuTotal++
                if (status in CONFIRMED_OR_LATER) dipuConfirmed++
            }
        }
        ContractSummary(
            confirmedIncome = MoneyCents(confirmedIncome),
            openCount = openCount,
            openAmount = MoneyCents(openAmount),
            pendingPaymentAmount = MoneyCents(pendingPayment),
            overdueCount = overdueCount,
            dipuCatalog = DipuCatalogSummary(
                confirmed = dipuConfirmed,
                limit = dipuCatalogLimit,
                total = dipuTotal,
            ),
            byStatus = byStatus.mapValues { (_, acc) -> ContractStatusSummary(acc.count, MoneyCents(acc.amount)) },
        )
    }

    suspend fun create(input: ContractCreate): Contract = access.mutate {
        val errors = ContractValidator.validateCreate(input).errors
        if (errors.isNotEmpty()) invalid(errors)
        val write = input.toWrite().withTransitionDates(previous = null, today = today())
        requireGrantMatchesType(write.type, write.grant)
        requireOwner(write.ownerId)
        val id = java.util.UUID.randomUUID().toString()
        val now = clock.instant().toString()
        insert(id, write, version = 1L, createdAt = now, updatedAt = now)
        mapper.load(this, id, today())
    }

    suspend fun patch(id: String, patch: ContractPatch): Contract = access.mutate {
        applyPatch(id, patch)
    }

    suspend fun advance(id: String, version: Int): Contract = access.mutate {
        val current = loadOrMissing(id)
        if (version != current.version) versionConflict(current)
        val next = nextStatus(current.status) ?: invalid(mapOf("status" to "final"))
        applyPatch(id, ContractPatch(version = version, status = PatchField.Value(next)))
    }

    suspend fun createEvent(id: String, request: CreateEventFromContractRequest): CreateEventFromContractResponse =
        access.mutate {
            val current = loadOrMissing(id)
            if (current.eventId != null) conflict(ErrorCodes.ALREADY_EXISTS, "Contract already has an event.")
            val date = current.performanceDate ?: request.date ?: invalid(mapOf("date" to "required"))
            val eventStatus = if (current.status in CONFIRMED_OR_LATER) EventStatus.CONFIRMED else EventStatus.PLANNED
            val inserted = events.insertInCurrentTransaction(
                db = this,
                input = EventCreate(
                    name = current.title,
                    date = date,
                    endDate = request.endDate,
                    allDay = request.allDay ?: false,
                    category = EventCategory.ACTUACIO,
                    status = eventStatus,
                    published = false,
                    locationName = current.client?.municipality,
                    address = current.client?.address,
                    ownerId = current.ownerId,
                ),
            )
            val linked = contractsQueries.linkEvent(
                eventId = inserted.id,
                updatedAt = clock.instant().toString(),
                id = id,
                expectedVersion = current.version.toLong(),
            ).executeAsOneOrNull()
            if (linked == null) versionConflict(current)
            CreateEventFromContractResponse(
                contract = mapper.load(this, id, today()),
                event = events.loadBoard(this, inserted.id),
            )
        }

    suspend fun archive(id: String) {
        access.mutate {
            contractsQueries.findById(id).executeAsOneOrNull() ?: missing()
            contractsQueries.archiveContract(updatedAt = clock.instant().toString(), id = id)
        }
    }

    suspend fun hardDelete(id: String) {
        access.mutate {
            val row = contractsQueries.findById(id).executeAsOneOrNull() ?: missing()
            contractsQueries.deleteContract(row.id)
        }
    }

    private fun TabalaDatabase.applyPatch(id: String, patch: ContractPatch): Contract {
        val current = loadOrMissing(id)
        if (patch.version != current.version) versionConflict(current)
        val merged = merge(current, patch).withTransitionDates(previous = current.status, today = today())
        val errors = ContractValidator.validatePatch(patch, merged.status, merged.discardReason).errors
        if (errors.isNotEmpty()) invalid(errors)
        requireGrantMatchesType(merged.type, merged.grant)
        requireOwner(merged.ownerId)
        replace(id, merged, current.version.toLong(), clock.instant().toString())
        return mapper.load(this, id, today())
    }

    private fun TabalaDatabase.loadOrMissing(id: String): Contract = try {
        mapper.load(this, id, today())
    } catch (_: ContractNotFoundException) {
        missing()
    }

    private fun TabalaDatabase.requireOwner(ownerId: String?) {
        if (ownerId != null && authQueries.findUserById(ownerId).executeAsOneOrNull() == null) {
            invalid(mapOf("ownerId" to "unknown"))
        }
    }

    private fun TabalaDatabase.insert(id: String, item: ContractWrite, version: Long, createdAt: String, updatedAt: String) {
        contractsQueries.insertContract(
            id = id,
            title = item.title,
            type = item.type.toDbValue(),
            status = item.status.toDbValue(),
            clientName = item.client?.name,
            clientTaxId = item.client?.taxId,
            clientMunicipality = item.client?.municipality,
            clientAddress = item.client?.address,
            contactName = item.contact?.name,
            contactPosition = item.contact?.position,
            contactPhone = item.contact?.phone,
            contactEmail = item.contact?.email,
            contactVerifiedAt = item.contact?.verifiedAt?.toString(),
            amountCents = item.amount?.cents,
            vatIncluded = item.vatIncluded.bit(),
            performanceDate = item.performanceDate?.toString(),
            nextActionAt = item.nextActionAt?.toString(),
            nextAction = item.nextAction,
            ownerId = item.ownerId,
            grantBody = item.grant?.body,
            grantCall = item.grant?.call,
            grantApplicationDeadline = item.grant?.applicationDeadline?.toString(),
            grantJustificationDeadline = item.grant?.justificationDeadline?.toString(),
            grantRequestedAmountCents = item.grant?.requestedAmount?.cents,
            grantGrantedAmountCents = item.grant?.grantedAmount?.cents,
            billingInvoiceNumber = item.billing?.invoiceNumber,
            billingInvoicedAt = item.billing?.invoicedAt?.toString(),
            billingPaidAt = item.billing?.paidAt?.toString(),
            billingPaymentMethod = item.billing?.paymentMethod?.toDbValue(),
            discardReason = item.discardReason,
            notes = item.notes,
            archived = item.archived.bit(),
            version = version,
            createdAt = createdAt,
            updatedAt = updatedAt,
        )
    }

    private fun TabalaDatabase.replace(id: String, item: ContractWrite, expectedVersion: Long, now: String) {
        val written = contractsQueries.updateContract(
            title = item.title,
            type = item.type.toDbValue(),
            status = item.status.toDbValue(),
            clientName = item.client?.name,
            clientTaxId = item.client?.taxId,
            clientMunicipality = item.client?.municipality,
            clientAddress = item.client?.address,
            contactName = item.contact?.name,
            contactPosition = item.contact?.position,
            contactPhone = item.contact?.phone,
            contactEmail = item.contact?.email,
            contactVerifiedAt = item.contact?.verifiedAt?.toString(),
            amountCents = item.amount?.cents,
            vatIncluded = item.vatIncluded.bit(),
            performanceDate = item.performanceDate?.toString(),
            nextActionAt = item.nextActionAt?.toString(),
            nextAction = item.nextAction,
            ownerId = item.ownerId,
            grantBody = item.grant?.body,
            grantCall = item.grant?.call,
            grantApplicationDeadline = item.grant?.applicationDeadline?.toString(),
            grantJustificationDeadline = item.grant?.justificationDeadline?.toString(),
            grantRequestedAmountCents = item.grant?.requestedAmount?.cents,
            grantGrantedAmountCents = item.grant?.grantedAmount?.cents,
            billingInvoiceNumber = item.billing?.invoiceNumber,
            billingInvoicedAt = item.billing?.invoicedAt?.toString(),
            billingPaidAt = item.billing?.paidAt?.toString(),
            billingPaymentMethod = item.billing?.paymentMethod?.toDbValue(),
            discardReason = item.discardReason,
            notes = item.notes,
            archived = item.archived.bit(),
            newVersion = expectedVersion + 1,
            updatedAt = now,
            id = id,
            expectedVersion = expectedVersion,
        ).executeAsOneOrNull()
        if (written == null) {
            val current = contractsQueries.findById(id).executeAsOneOrNull()?.let { mapper.toContract(it, today()) }
                ?: missing()
            versionConflict(current)
        }
    }

    private fun versionConflict(current: Contract): Nothing = throw AppException(
        HttpStatusCode.Conflict,
        ErrorCodes.VERSION_CONFLICT,
        "Contract changed.",
        current = TabalaJson.encodeToJsonElement(Contract.serializer(), current),
    )

    private fun today(): LocalDate = clock.instant().atZone(MADRID).toLocalDate().toKotlinLocalDate()

    private fun merge(current: Contract, patch: ContractPatch): ContractWrite = ContractWrite(
        title = patch.title.resolveRequired(current.title, "title").trim(),
        type = patch.type.resolve(current.type),
        status = patch.status.resolve(current.status),
        client = patch.client.resolveNullable(current.client).normalized(),
        contact = patch.contact.resolveNullable(current.contact).normalized(),
        amount = patch.amount.resolveNullable(current.amount),
        vatIncluded = patch.vatIncluded.resolve(current.vatIncluded),
        performanceDate = patch.performanceDate.resolveNullable(current.performanceDate),
        nextAction = patch.nextAction.resolveOptional(current.nextAction),
        nextActionAt = patch.nextActionAt.resolveNullable(current.nextActionAt),
        ownerId = patch.ownerId.resolveOptional(current.ownerId),
        grant = patch.grant.resolveNullable(current.grant).normalized(),
        billing = patch.billing.resolveNullable(current.billing).normalized(),
        discardReason = patch.discardReason.resolveOptional(current.discardReason),
        notes = patch.notes.resolveOptional(current.notes),
        archived = patch.archived.resolve(current.archived),
    )
}

private data class ContractWrite(
    val title: String,
    val type: ContractType,
    val status: ContractStatus,
    val client: ContractClient?,
    val contact: ContractContact?,
    val amount: MoneyCents?,
    val vatIncluded: Boolean,
    val performanceDate: Instant?,
    val nextAction: String?,
    val nextActionAt: LocalDate?,
    val ownerId: String?,
    val grant: ContractGrant?,
    val billing: ContractBilling?,
    val discardReason: String?,
    val notes: String?,
    val archived: Boolean,
)

private class StatusAccumulator {
    var count: Int = 0
        private set
    var amount: Long = 0
        private set

    fun add(cents: Long) {
        count++
        amount = Math.addExact(amount, cents)
    }
}

private fun ContractCreate.toWrite(): ContractWrite = ContractWrite(
    title = title.trim(),
    type = type,
    status = status,
    client = client.normalized(),
    contact = contact.normalized(),
    amount = amount,
    vatIncluded = vatIncluded,
    performanceDate = performanceDate,
    nextAction = nextAction.blankToNull(),
    nextActionAt = nextActionAt,
    ownerId = ownerId.blankToNull(),
    grant = grant.normalized(),
    billing = billing.normalized(),
    discardReason = discardReason.blankToNull(),
    notes = notes.blankToNull(),
    archived = false,
)

private fun requireGrantMatchesType(type: ContractType, grant: ContractGrant?) {
    if (type != ContractType.GRANT && grant != null && grant.hasData()) {
        invalid(mapOf("grant" to "only_when_type_grant"))
    }
}

private fun nextStatus(status: ContractStatus): ContractStatus? {
    val index = PIPELINE.indexOf(status)
    if (index < 0 || index == PIPELINE.lastIndex) return null
    return PIPELINE[index + 1]
}

private fun yearBounds(year: Int): Pair<String, String> {
    val start = JavaLocalDate.of(year, 1, 1).atStartOfDay(MADRID).toInstant().toEpochMilli()
    val end = JavaLocalDate.of(year + 1, 1, 1).atStartOfDay(MADRID).toInstant().toEpochMilli()
    return Instant.fromEpochMilliseconds(start).toString() to Instant.fromEpochMilliseconds(end).toString()
}

private fun List<String>.toStatusFilter(): String =
    if (isEmpty()) "" else joinToString(prefix = "|", postfix = "|", separator = "|") { it.trim() }

private fun Boolean?.sqlFlag(): Long = when (this) {
    null -> -1L
    true -> 1L
    false -> 0L
}

private fun badParameter(field: String): Nothing = throw AppException(
    HttpStatusCode.BadRequest,
    ErrorCodes.INVALID_PARAMETER,
    "Invalid parameter.",
    mapOf(field to "invalid"),
)

private fun Boolean.bit(): Long = if (this) 1L else 0L

private fun String?.blankToNull(): String? = this?.trim()?.ifEmpty { null }

private fun String?.emailOrNull(): String? = blankToNull()?.lowercase()

private fun ContractClient?.normalized(): ContractClient? {
    if (this == null) return null
    val next = copy(
        name = name.blankToNull(),
        taxId = taxId.blankToNull(),
        municipality = municipality.blankToNull(),
        address = address.blankToNull(),
    )
    return next.takeUnless { it.name == null && it.taxId == null && it.municipality == null && it.address == null }
}

private fun ContractContact?.normalized(): ContractContact? {
    if (this == null) return null
    val next = copy(
        name = name.blankToNull(),
        position = position.blankToNull(),
        phone = phone.blankToNull(),
        email = email.emailOrNull(),
        verifiedAt = verifiedAt,
    )
    val empty = next.name == null && next.position == null && next.phone == null &&
        next.email == null && next.verifiedAt == null
    return next.takeUnless { empty }
}

private fun ContractGrant?.normalized(): ContractGrant? {
    if (this == null) return null
    val next = copy(
        body = body.blankToNull(),
        call = call.blankToNull(),
        requestedAmount = requestedAmount,
        grantedAmount = grantedAmount,
    )
    return next.takeUnless { !it.hasData() }
}

private fun ContractBilling?.normalized(): ContractBilling? {
    if (this == null) return null
    val next = copy(invoiceNumber = invoiceNumber.blankToNull())
    val empty = next.invoiceNumber == null && next.invoicedAt == null && next.paidAt == null && next.paymentMethod == null
    return next.takeUnless { empty }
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

private fun PatchField<String>.resolveOptional(current: String?): String? = when (this) {
    PatchField.Absent -> current
    PatchField.Null -> null
    is PatchField.Value -> value.blankToNull()
}

private fun ContractWrite.withTransitionDates(previous: ContractStatus?, today: LocalDate): ContractWrite {
    var billing = this.billing
    if (status == ContractStatus.INVOICED && previous != ContractStatus.INVOICED && billing?.invoicedAt == null) {
        billing = (billing ?: ContractBilling()).copy(invoicedAt = today)
    }
    if (status == ContractStatus.PAID && previous != ContractStatus.PAID && billing?.paidAt == null) {
        billing = (billing ?: ContractBilling()).copy(paidAt = today)
    }
    return copy(billing = billing.normalized())
}
