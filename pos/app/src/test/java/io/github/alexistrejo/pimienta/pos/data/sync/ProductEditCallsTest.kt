package io.github.alexistrejo.pimienta.pos.data.sync

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class ProductEditCallsTest {
    @Test
    fun nameOnlyPerformsASingleCall() = runBlocking {
        var renames = 0
        var offers = 0
        applyPlannedProductEdit(
            plan = ProductEditPlan(rename = true, offer = false),
            rename = {
                renames += 1
                sample("Horchata")
            },
            offer = {
                offers += 1
                sample("Agua")
            },
            persist = {},
        )
        assertEquals(1, renames)
        assertEquals(0, offers)
    }

    @Test
    fun bothSidesPersistInOrder() = runBlocking {
        val saved = mutableListOf<String>()
        applyPlannedProductEdit(
            plan = ProductEditPlan(rename = true, offer = true),
            rename = { sample("Horchata", 1500) },
            offer = { sample("Horchata", 1800) },
            persist = { saved += "${it.name}:${it.priceCentavos}" },
        )
        assertEquals(listOf("Horchata:1500", "Horchata:1800"), saved)
    }

    private fun sample(name: String, price: Long = 1500) = ProductDto(
        id = "9",
        sku = "INT-1",
        name = name,
        saleCategory = "Bebidas",
        unit = "PIECE",
        priceCentavos = price,
        costCentavos = 0,
        available = true,
        stockQuantity = 0,
        stockMinQuantity = 0,
        stockPolicy = "NOT_CONTROLLED",
    )
}
