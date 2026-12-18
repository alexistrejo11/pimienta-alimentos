package io.github.alexistrejo.pimienta.pos.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Covers role normalization, labels and barcode rules carried by the persistence-free DTOs.
class DomainModelsTest {
    private val sandboxPinHash = "3383b6e47c9df8a2ff5f39fc976ddf7ae2591fa84434bb58594eef7a45981354"

    private fun user(role: String, pinHash: String = "hash") =
        LocalUser(id = "1", displayName = "Laura", role = role, pinHash = pinHash, active = true)

    private fun product(sku: String, barcode: String?) = Product(
        id = "p1",
        sku = sku,
        barcode = barcode,
        name = "Item",
        saleCategory = "Bebidas",
        unit = "PZA",
        price = "10.00",
        cost = "0",
        available = true,
        stock = "0",
        stockMin = "0",
        stockPolicy = "NOT_CONTROLLED",
        negativeStockLimit = null,
    )

    @Test
    fun normalizeRole_mapsLegacyAndLowercaseRoles() {
        assertEquals(LocalUser.ROLE_ADMIN, LocalUser.normalizeRole("SUPERADMIN"))
        assertEquals(LocalUser.ROLE_ADMIN, LocalUser.normalizeRole(" admin "))
        assertEquals(LocalUser.ROLE_MANAGER, LocalUser.normalizeRole("manager"))
        assertEquals(LocalUser.ROLE_CASHIER, LocalUser.normalizeRole("Cashier"))
        assertEquals("AUDITOR", LocalUser.normalizeRole(" AUDITOR "))
    }

    @Test
    fun roleHelpers_followNormalizedRole() {
        val admin = user("superadmin")
        assertTrue(admin.isAdmin)
        assertTrue(admin.isManagerOrAdmin)
        assertFalse(admin.isCashier)

        val manager = user("MANAGER")
        assertTrue(manager.isManager)
        assertTrue(manager.isManagerOrAdmin)

        val cashier = user("cashier")
        assertTrue(cashier.isCashier)
        assertFalse(cashier.isManagerOrAdmin)
    }

    @Test
    fun spanishRoleLabel_passesUnknownRolesThrough() {
        assertEquals("Administrador", user("ADMIN").spanishRoleLabel)
        assertEquals("Gerente", LocalUser.spanishRoleLabel("manager"))
        assertEquals("Cajero", LocalUser.spanishRoleLabel("CASHIER"))
        assertEquals("AUDITOR", LocalUser.spanishRoleLabel("AUDITOR"))
    }

    @Test
    fun displayTitle_showsTrainingPinHintOnlyForSandboxUsers() {
        assertEquals("Laura", user("CASHIER").displayTitle())
        assertEquals("Laura (PIN: 1234)", user("CASHIER").displayTitle(isTraining = true))
        assertEquals("Laura (PIN: 1234)", user("CASHIER", pinHash = sandboxPinHash).displayTitle())
    }

    @Test
    fun hasDistinctBarcode_ignoresBlankAndSkuEchoes() {
        assertTrue(product(sku = "INT-1", barcode = "750111").hasDistinctBarcode())
        assertFalse(product(sku = "INT-1", barcode = null).hasDistinctBarcode())
        assertFalse(product(sku = "INT-1", barcode = "  ").hasDistinctBarcode())
        assertFalse(product(sku = "same", barcode = " SAME ").hasDistinctBarcode())
    }
}
