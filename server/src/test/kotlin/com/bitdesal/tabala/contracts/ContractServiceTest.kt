package com.bitdesal.tabala.contracts

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.MoneyCents
import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.database.openDatabaseAccess
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.events.EventService
import com.bitdesal.tabala.files.FileStorageService
import com.bitdesal.tabala.files.ImagePipeline
import com.bitdesal.tabala.mapping.ContractMapper
import com.bitdesal.tabala.mapping.EventMapper
import com.bitdesal.tabala.model.ContractBilling
import com.bitdesal.tabala.model.ContractClient
import com.bitdesal.tabala.model.ContractCreate
import com.bitdesal.tabala.model.ContractGrant
import com.bitdesal.tabala.model.ContractPatch
import com.bitdesal.tabala.model.CreateEventFromContractRequest
import com.bitdesal.tabala.model.enums.ContractStatus
import com.bitdesal.tabala.model.enums.ContractType
import com.bitdesal.tabala.model.enums.EventCategory
import com.bitdesal.tabala.model.enums.EventStatus
import com.bitdesal.tabala.model.enums.EventType
import com.bitdesal.tabala.testEnvConfig
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant as KotlinInstant

class ContractServiceTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `discarded without reason is 422 and invoiced or paid fill Madrid dates`() = runBlocking {
        val service = service()
        val missingReason = assertFailsWith<AppException> {
            service.create(contract(status = ContractStatus.DISCARDED))
        }
        assertEquals(HttpStatusCode.UnprocessableEntity, missingReason.httpStatus)
        assertEquals(ErrorCodes.VALIDATION_FAILED, missingReason.errorCode)
        assertEquals("required_when_discarded", missingReason.fields?.get("discardReason"))

        val invoiced = service.create(contract(status = ContractStatus.INVOICED, title = "Factura"))
        assertEquals(LocalDate.parse("2026-06-16"), invoiced.billing?.invoicedAt)
        assertNull(invoiced.billing?.paidAt)

        val paid = service.create(
            contract(
                status = ContractStatus.PAID,
                title = "Cobrada",
                billing = ContractBilling(invoicedAt = LocalDate.parse("2026-05-01")),
            ),
        )
        assertEquals(LocalDate.parse("2026-05-01"), paid.billing?.invoicedAt)
        assertEquals(LocalDate.parse("2026-06-16"), paid.billing?.paidAt)

        val kept = service.create(
            contract(
                status = ContractStatus.INVOICED,
                title = "Data pròpia",
                billing = ContractBilling(invoicedAt = LocalDate.parse("2026-04-02")),
            ),
        )
        assertEquals(LocalDate.parse("2026-04-02"), kept.billing?.invoicedAt)

        val advanced = service.advance(
            service.create(contract(title = "Avança", status = ContractStatus.DONE)).id,
            version = 1,
        )
        assertEquals(ContractStatus.INVOICED, advanced.status)
        assertEquals(LocalDate.parse("2026-06-16"), advanced.billing?.invoicedAt)

        val rejected = assertFailsWith<AppException> {
            service.patch(invoiced.id, ContractPatch(version = invoiced.version, status = PatchField.Value(ContractStatus.DISCARDED)))
        }
        assertEquals(HttpStatusCode.UnprocessableEntity, rejected.httpStatus)
        assertEquals("required_when_discarded", rejected.fields?.get("discardReason"))
    }

    @Test
    fun `createEvent uses performanceDate or body date and rejects a second link`() = runBlocking {
        val service = service()
        val dated = service.create(
            contract(
                title = "Novelda",
                performanceDate = KotlinInstant.parse("2026-07-01T18:00:00Z"),
                client = ContractClient(municipality = "Novelda", address = "Plaça Major"),
                status = ContractStatus.CONFIRMED,
            ),
        )
        val created = service.createEvent(dated.id, CreateEventFromContractRequest())
        assertEquals(dated.id, created.contract.id)
        assertEquals(created.event.id, created.contract.eventId)
        assertEquals(dated.id, created.event.contractId)
        assertEquals("Novelda", created.event.name)
        assertEquals(EventCategory.ACTUACIO, created.event.category)
        assertEquals(EventType.ACTUACIO, created.event.type)
        assertEquals(EventStatus.CONFIRMED, created.event.status)
        assertFalse(created.event.published)
        assertEquals("Novelda", created.event.locationName)
        assertEquals("Plaça Major", created.event.address)
        assertEquals(KotlinInstant.parse("2026-07-01T18:00:00Z"), created.event.date)
        assertEquals(dated.version + 1, created.contract.version)

        val again = assertFailsWith<AppException> {
            service.createEvent(dated.id, CreateEventFromContractRequest())
        }
        assertEquals(HttpStatusCode.Conflict, again.httpStatus)
        assertEquals(ErrorCodes.ALREADY_EXISTS, again.errorCode)

        val undated = service.create(contract(title = "Sense data"))
        val missing = assertFailsWith<AppException> {
            service.createEvent(undated.id, CreateEventFromContractRequest())
        }
        assertEquals(HttpStatusCode.UnprocessableEntity, missing.httpStatus)
        assertEquals("required", missing.fields?.get("date"))

        val fallback = KotlinInstant.parse("2026-08-15T10:00:00Z")
        val withBody = service.createEvent(undated.id, CreateEventFromContractRequest(date = fallback, allDay = true))
        assertEquals(fallback, withBody.event.date)
        assertTrue(withBody.event.allDay)
        assertEquals(EventStatus.PLANNED, withBody.event.status)
    }

    @Test
    fun `summary counts the Madrid year and does not block the Diputacio limit`() = runBlocking {
        val service = service()
        service.create(
            contract(
                title = "Any anterior",
                type = ContractType.DIPU_CATALOG,
                status = ContractStatus.CONFIRMED,
                amount = MoneyCents(1_000),
                performanceDate = KotlinInstant.parse("2025-12-31T22:30:00Z"),
            ),
        )
        service.create(
            contract(
                title = "Cap d'any",
                type = ContractType.DIPU_CATALOG,
                status = ContractStatus.CONFIRMED,
                amount = MoneyCents(2_000),
                performanceDate = KotlinInstant.parse("2025-12-31T23:30:00Z"),
            ),
        )
        service.create(
            contract(
                title = "Oberta",
                amount = MoneyCents(500),
                nextActionAt = LocalDate.parse("2026-06-15"),
            ),
        )
        service.create(
            contract(
                title = "Descartada",
                type = ContractType.DIPU_CATALOG,
                status = ContractStatus.DISCARDED,
                discardReason = "No encaixen",
                performanceDate = KotlinInstant.parse("2026-03-01T12:00:00Z"),
            ),
        )
        val grantOnDirect = assertFailsWith<AppException> {
            service.create(contract(type = ContractType.DIRECT, grant = ContractGrant(body = "Dipu")))
        }
        assertEquals("only_when_type_grant", grantOnDirect.fields?.get("grant"))

        val summary = service.summary(2026)
        assertEquals(MoneyCents(2_000), summary.confirmedIncome)
        assertEquals(1, summary.openCount)
        assertEquals(MoneyCents(500), summary.openAmount)
        assertEquals(1, summary.overdueCount)
        assertEquals(1, summary.dipuCatalog.confirmed)
        assertEquals(1, summary.dipuCatalog.total)
        assertEquals(5, summary.dipuCatalog.limit)
        assertEquals(1, summary.byStatus.getValue(ContractStatus.CONFIRMED).count)
        assertEquals(1, service.summary(2025).dipuCatalog.confirmed)
    }

    private fun service(): ContractService {
        val config = testEnvConfig(dbPath = temp.root.resolve("contracts.db").path, filesDir = temp.newFolder("files").path)
        val db = openDatabaseAccess(config.dbPath)
        val clock = Clock.fixed(Instant.parse("2026-06-15T22:30:00Z"), ZoneOffset.UTC)
        val events = EventService(db, EventMapper(config.publicBaseUrl), FileStorageService(config, db, ImagePipeline(), clock), clock)
        return ContractService(db, ContractMapper(), events, config.dipuCatalogLimit, clock)
    }

    private fun contract(
        title: String = "Ajuntament",
        type: ContractType = ContractType.DIRECT,
        status: ContractStatus = ContractStatus.TO_CONTACT,
        amount: MoneyCents? = null,
        performanceDate: KotlinInstant? = null,
        nextActionAt: LocalDate? = null,
        client: ContractClient? = null,
        grant: ContractGrant? = null,
        billing: ContractBilling? = null,
        discardReason: String? = null,
    ) = ContractCreate(
        title = title,
        type = type,
        status = status,
        amount = amount,
        performanceDate = performanceDate,
        nextActionAt = nextActionAt,
        client = client,
        grant = grant,
        billing = billing,
        discardReason = discardReason,
    )
}
