package io.github.alexistrejo.pimienta.pos.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductEditTest {
    @Test
    fun unchangedSidesAreSkipped() {
        val plan = planProductEdit("Agua", 1500, false, null, "SKU-1", "Agua", 1500, false, "SKU-1")
        assertFalse(plan.rename)
        assertFalse(plan.offer)
    }

    @Test
    fun nameOnlySkipsOffer() {
        val plan = planProductEdit("Agua", 1500, false, null, "SKU-1", "Horchata", 1500, false, "")
        assertTrue(plan.rename)
        assertFalse(plan.offer)
    }

    @Test
    fun categoryChangeSendsOffer() {
        val plan = planProductEdit(
            "Agua", 1500, false, null, "SKU-1", "Agua", 1500, false, "SKU-1", "Bebidas", "Snacks",
        )
        assertFalse(plan.rename)
        assertTrue(plan.offer)
    }

    @Test
    fun priceOrStockSkipsRename() {
        val price = planProductEdit("Agua", 1500, false, "7501", "SKU-1", "Agua", 1800, false, "7501")
        assertFalse(price.rename)
        assertTrue(price.offer)
        val stock = planProductEdit("Agua", 1500, false, null, "SKU-1", "Agua", 1500, true, "SKU-1")
        assertFalse(stock.rename)
        assertTrue(stock.offer)
    }

    @Test
    fun barcodeChangeSkipsOffer() {
        val plan = planProductEdit("Agua", 1500, false, null, "SKU-1", "Agua", 1500, false, "750999")
        assertTrue(plan.rename)
        assertFalse(plan.offer)
        assertEquals("750999", catalogBarcode("750999", "SKU-1"))
        assertEquals(null, catalogBarcode("SKU-1", "SKU-1"))
        assertEquals("SKU-1", scanCode(null, "SKU-1"))
    }
}
