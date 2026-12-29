package io.github.alexistrejo.pimienta.pos.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductEditTest {
    @Test
    fun unchangedOfferNeedsNoCall() {
        assertFalse(offerChanged(1500, false, "Bebidas", 1500, false, "bebidas "))
        assertFalse(offerChanged(1500, false, "Bebidas", 1500, false, ""))
    }

    @Test
    fun priceStockOrCategoryChangeNeedsAnOfferCall() {
        assertTrue(offerChanged(1500, false, "Bebidas", 1800, false, "Bebidas"))
        assertTrue(offerChanged(1500, false, "Bebidas", 1500, true, "Bebidas"))
        assertTrue(offerChanged(1500, false, "Bebidas", 1500, false, "Snacks"))
    }

    @Test
    fun scanCodeFallsBackToSku() {
        assertEquals("SKU-1", scanCode(null, "SKU-1"))
        assertEquals("7501", scanCode(" 7501 ", "SKU-1"))
    }
}
