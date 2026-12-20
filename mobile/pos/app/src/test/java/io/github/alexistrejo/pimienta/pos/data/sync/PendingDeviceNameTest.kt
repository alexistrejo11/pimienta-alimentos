package io.github.alexistrejo.pimienta.pos.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// Rule ProvisioningRepository applies to whatever DeviceConfigStore returns for a pending rename.
class PendingDeviceNameTest {

    @Test
    fun missingValueStaysNull() {
        assertNull(normalizePendingDeviceName(null))
    }

    @Test
    fun emptyOrBlankValueBecomesNull() {
        assertNull(normalizePendingDeviceName(""))
        assertNull(normalizePendingDeviceName("   "))
        assertNull(normalizePendingDeviceName("\t \n"))
    }

    @Test
    fun surroundingWhitespaceIsTrimmed() {
        assertEquals("Caja 1", normalizePendingDeviceName("  Caja 1\t"))
    }

    @Test
    fun alreadyCleanValueIsUnchanged() {
        assertEquals("Caja 1", normalizePendingDeviceName("Caja 1"))
    }

    @Test
    fun longerThanSaveLimitIsKeptBecauseSaveAlreadyValidated() {
        // Length is enforced when the name is saved, not when it is read back. Reads must not drop a pending rename.
        val longName = "x".repeat(DEVICE_NAME_MAX_LENGTH + 5)
        assertEquals(longName, normalizePendingDeviceName(longName))
    }
}
