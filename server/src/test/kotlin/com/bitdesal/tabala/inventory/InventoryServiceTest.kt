package com.bitdesal.tabala.inventory

import com.bitdesal.tabala.api.MoneyCents
import com.bitdesal.tabala.database.openDatabaseAccess
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.files.FileStorageService
import com.bitdesal.tabala.files.ImagePipeline
import com.bitdesal.tabala.mapping.InventoryMapper
import com.bitdesal.tabala.model.InventoryAdjustRequest
import com.bitdesal.tabala.model.InventoryItemCreate
import com.bitdesal.tabala.model.InventorySellRequest
import com.bitdesal.tabala.model.InventoryVariant
import com.bitdesal.tabala.model.enums.InventoryCategory
import com.bitdesal.tabala.testEnvConfig
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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

class InventoryServiceTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `negative adjustment and insufficient sale return 422 without changing stock`() = runBlocking {
        val service = service()
        val created = service.create(item(variants = listOf(InventoryVariant("M", quantity = 1, minStock = 0))))

        val adjust = assertFailsWith<AppException> {
            service.adjust(created.id, InventoryAdjustRequest(variant = "M", delta = -2))
        }
        assertEquals(HttpStatusCode.UnprocessableEntity, adjust.httpStatus)
        assertEquals("negative_stock", adjust.fields?.get("delta"))

        val sale = assertFailsWith<AppException> {
            service.sell(created.id, InventorySellRequest(variant = "M", quantity = 2))
        }
        assertEquals(HttpStatusCode.UnprocessableEntity, sale.httpStatus)
        assertEquals("insufficient_stock", sale.fields?.get("quantity"))

        val stored = service.get(created.id)
        assertEquals(1, stored.variants.single().quantity)
        assertEquals(0, stored.unitsSold)
        assertEquals(MoneyCents.ZERO, stored.revenue)
    }

    @Test
    fun `sell rejects items that are not for sale and records stock revenue atomically`() = runBlocking {
        val service = service()
        val hidden = service.create(
            item(name = "Rope", forSale = false, salePrice = null, variants = listOf(InventoryVariant("única", 3, 0))),
        )
        val rejected = assertFailsWith<AppException> {
            service.sell(hidden.id, InventorySellRequest(variant = "única"))
        }
        assertEquals(HttpStatusCode.UnprocessableEntity, rejected.httpStatus)
        assertEquals("not_for_sale", rejected.fields?.get("forSale"))
        assertEquals(3, service.get(hidden.id).variants.single().quantity)

        val shirt = service.create(
            item(
                variants = listOf(InventoryVariant("S", quantity = 4, minStock = 1)),
                salePrice = MoneyCents(1_000),
            ),
        )
        val sold = service.sell(shirt.id, InventorySellRequest(variant = "s", quantity = 2))
        assertEquals(2, sold.variants.single().quantity)
        assertEquals(2, sold.unitsSold)
        assertEquals(MoneyCents(2_000), sold.revenue)

        val priced = service.sell(shirt.id, InventorySellRequest(variant = "S", quantity = 1, unitPrice = MoneyCents(300)))
        assertEquals(1, priced.variants.single().quantity)
        assertEquals(3, priced.unitsSold)
        assertEquals(MoneyCents(2_300), priced.revenue)
    }

    @Test
    fun `duplicate variant labels are rejected`() = runBlocking {
        val service = service()
        val ex = assertFailsWith<AppException> {
            service.create(
                item(
                    variants = listOf(
                        InventoryVariant("S", 1, 0),
                        InventoryVariant(" s ", 2, 0),
                    ),
                ),
            )
        }
        assertEquals(HttpStatusCode.UnprocessableEntity, ex.httpStatus)
        assertEquals("duplicate_label", ex.fields?.get("variants"))
        assertEquals(0, service.summary().itemCount)
    }

    @Test
    fun `summary counts active items and ignores archived stock`() = runBlocking {
        val service = service()
        service.create(
            item(
                name = "Shirt",
                variants = listOf(InventoryVariant("única", quantity = 4, minStock = 1)),
                salePrice = MoneyCents(1_000),
                lastCountedAt = LocalDate.parse("2026-01-02"),
            ),
        )
        service.create(
            item(
                name = "Cap",
                variants = listOf(InventoryVariant("S", quantity = 1, minStock = 2)),
                salePrice = MoneyCents(500),
                lastCountedAt = null,
            ),
        )
        service.create(
            item(
                name = "Helmet",
                category = InventoryCategory.CLOTHING,
                forSale = false,
                salePrice = null,
                variants = listOf(InventoryVariant("única", quantity = 9, minStock = 0)),
                lastCountedAt = null,
            ),
        )
        val archived = service.create(
            item(
                name = "Old poster",
                variants = listOf(InventoryVariant("única", quantity = 100, minStock = 0)),
                salePrice = MoneyCents(10_000),
                lastCountedAt = null,
            ),
        )
        service.archive(archived.id)

        val summary = service.summary()
        assertEquals(3, summary.itemCount)
        assertEquals(5, summary.merchUnits)
        assertEquals(MoneyCents(4_500), summary.merchSaleValue)
        assertEquals(1, summary.lowStockCount)
        assertEquals(2, summary.uncountedCount)
    }

    @Test
    fun `concurrent adjusts stop at zero`() = runBlocking {
        val service = service()
        val created = service.create(item(variants = listOf(InventoryVariant("M", quantity = 5, minStock = 0))))
        val results = List(8) {
            async(Dispatchers.Default) {
                runCatching { service.adjust(created.id, InventoryAdjustRequest(variant = "M", delta = -1)) }
            }
        }.awaitAll()
        assertEquals(5, results.count { it.isSuccess })
        assertEquals(0, service.get(created.id).variants.single().quantity)
    }

    private fun service(): InventoryService {
        val config = testEnvConfig(dbPath = temp.root.resolve("inventory.db").path, filesDir = temp.newFolder("f").path)
        val db = openDatabaseAccess(config.dbPath)
        val clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC)
        return InventoryService(db, InventoryMapper(config.publicBaseUrl), FileStorageService(config, db, ImagePipeline(), clock), clock)
    }

    private fun item(
        name: String = "Shirt",
        category: InventoryCategory = InventoryCategory.MERCH,
        variants: List<InventoryVariant>,
        forSale: Boolean = true,
        salePrice: MoneyCents? = MoneyCents(1_000),
        lastCountedAt: LocalDate? = LocalDate.parse("2026-01-01"),
    ) = InventoryItemCreate(
        name = name,
        category = category,
        variants = variants,
        forSale = forSale,
        salePrice = salePrice,
        lastCountedAt = lastCountedAt,
    )
}
