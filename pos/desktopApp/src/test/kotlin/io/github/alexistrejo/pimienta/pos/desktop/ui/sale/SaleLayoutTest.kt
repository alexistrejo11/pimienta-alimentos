package io.github.alexistrejo.pimienta.pos.desktop.ui.sale

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

// Window sizes are the usable area left by the title bar and taskbar.
class SaleLayoutTest {
    @Test
    fun laptopsKeepTheCompactLayout() {
        assertEquals(LaptopSaleLayout, saleLayoutFor(1366.dp, 696.dp))
        assertEquals(LaptopSaleLayout, saleLayoutFor(1536.dp, 790.dp))
        assertEquals(LaptopSaleLayout, saleLayoutFor(1600.dp, 830.dp))
        // A wide but short window has no room to grow.
        assertEquals(LaptopSaleLayout, saleLayoutFor(1920.dp, 600.dp))
    }

    @Test
    fun largeMonitorsGetRoomierTiers() {
        assertEquals(LargeSaleLayout, saleLayoutFor(1920.dp, 1000.dp))
        assertEquals(LargeSaleLayout, saleLayoutFor(1080.dp, 1840.dp))
        assertEquals(ExtraLargeSaleLayout, saleLayoutFor(2560.dp, 1360.dp))
    }
}
