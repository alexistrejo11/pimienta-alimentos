package io.github.alexistrejo.pimienta.pos.desktop.usecase

import io.github.alexistrejo.pimienta.pos.desktop.data.entity.CatalogCategoryEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.LocalUserEntity
import io.github.alexistrejo.pimienta.pos.domain.PaymentMethod
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopPosQueriesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun fixture() = DesktopUseCaseFixture(tempFolder.newFolder().toPath())

    @Test
    fun catalogIsOrderedByCategoryThenNameAndSubtractsUnsyncedSales() = runBlocking {
        fixture().use {
            it.seed()
            val shift = DesktopOpenShift(it.runner)("u-1", 0L)!!
            DesktopConfirmSale(it.runner, it.settings)(
                UUID.randomUUID().toString(), shift.id, listOf(it.catalogLine(it.agua, 2)), PaymentMethod.CASH, 3_000L,
            ).getOrThrow()

            val products = DesktopPosQueries(it.db).products()

            // Same ORDER BY as Mobile ProductDao.getAll: category, then name, both case-insensitive.
            assertEquals(listOf("prod-agua", "prod-sandwich", "prod-galleta", "prod-retirado"), products.map { p -> p.id })
            // Controlled stock is central stock plus the sale movement still waiting in the outbox.
            assertEquals(22.0, products.first { p -> p.id == "prod-agua" }.stock.toDouble(), 0.0)
            // Uncontrolled products keep their central stock.
            assertEquals(0.0, products.first { p -> p.id == "prod-sandwich" }.stock.toDouble(), 0.0)
        }
    }

    @Test
    fun findProductByCodeMatchesBarcodeOrSkuAfterTrimming() = runBlocking {
        fixture().use {
            it.seed()
            val queries = DesktopPosQueries(it.db)

            assertEquals("prod-agua", queries.findProductByCode(" 7501000000017 ")?.id)
            assertEquals("prod-sandwich", queries.findProductByCode("SAND01")?.id)
            assertNull(queries.findProductByCode("NOPE"))
        }
    }

    @Test
    fun storedSaleCategoriesComeFromTheCurrentSiteOnly() = runBlocking {
        fixture().use {
            it.seed()
            it.runner.write {
                catalogDao().upsertCategories(
                    listOf(
                        CatalogCategoryEntity("site-1", "Snacks"),
                        CatalogCategoryEntity("site-1", "Bebidas"),
                        CatalogCategoryEntity("site-2", "Otra sede"),
                    ),
                )
            }

            val catalog = it.db.catalogDao()
            val names = catalog.activeCategoriesForSite(catalog.currentSite()!!.id).map { c -> c.name }

            assertEquals(listOf("Bebidas", "Snacks"), names)
        }
    }

    @Test
    fun dailySummaryCountsTodaySalesWithdrawalsAndTopProducts() = runBlocking {
        fixture().use {
            it.seed()
            it.runner.write {
                userAndDeviceDao().upsertUsers(listOf(LocalUserEntity("m-1", "Gerente Demo", "MANAGER", "sandbox-hash", true)))
            }
            val shift = DesktopOpenShift(it.runner)("u-1", 0L)!!
            val confirm = DesktopConfirmSale(it.runner, it.settings)
            confirm(UUID.randomUUID().toString(), shift.id, listOf(it.catalogLine(it.agua, 2)), PaymentMethod.CASH, 3_000L).getOrThrow()
            confirm(UUID.randomUUID().toString(), shift.id, listOf(it.catalogLine(it.sandwich, 1)), PaymentMethod.EXTERNAL_CARD_MP, 3_500L).getOrThrow()
            val authenticate = DesktopAuthenticateUser(it.provider, it.mode)
            DesktopRecordCashWithdrawal(it.runner, authenticate)(shift, 1_000L, "m-1", "1234")!!

            val summary = DesktopPosQueries(it.db).dailySummary()

            assertEquals(2, summary.ticketCount)
            assertEquals(6_500L, summary.netCentavos)
            assertEquals(3_000L, summary.cashCollectedCentavos)
            assertEquals(1_000L, summary.withdrawalsCentavos)
            assertEquals(1, summary.withdrawalCount)
            assertEquals(listOf("Agua natural 600 ml", "Sándwich de jamón"), summary.topProducts.map { p -> p.name })
        }
    }

    @Test
    fun withdrawalDetailsJoinUsersAndPrintStatus() = runBlocking {
        fixture().use {
            it.seed()
            it.runner.write {
                userAndDeviceDao().upsertUsers(
                    listOf(
                        LocalUserEntity("u-1", "Cajera Demo", "CASHIER", "sandbox-hash", true),
                        LocalUserEntity("m-1", "Gerente Demo", "MANAGER", "sandbox-hash", true),
                    ),
                )
            }
            val shift = DesktopOpenShift(it.runner)("u-1", 0L)!!
            val authenticate = DesktopAuthenticateUser(it.provider, it.mode)
            DesktopRecordCashWithdrawal(it.runner, authenticate)(shift, 500L, "m-1", "1234")!!

            val detail = DesktopPosQueries(it.db).withdrawalDetails(shift.id).single()

            assertEquals("Cajera Demo", detail.cashier?.displayName)
            assertEquals("Gerente Demo", detail.authorizer?.displayName)
            assertEquals("PENDING", detail.printStatus)
            assertEquals("PENDING", detail.syncStatus)
        }
    }
}
