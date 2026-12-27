package io.github.alexistrejo.pimienta.pos.desktop.app

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopDatabaseProvider
import io.github.alexistrejo.pimienta.pos.desktop.usecase.FixedRuntimeModeStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

class DesktopLocalStoresTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun modeDefaultsLikeMobileAndPersists() {
        val file = tempFolder.root.toPath().resolve("mode.properties")

        assertEquals(RuntimeMode.SANDBOX, DesktopRuntimeModeStore(file, isDebug = true).mode())
        assertEquals(RuntimeMode.PRODUCTION, DesktopRuntimeModeStore(file, isDebug = false).mode())

        DesktopRuntimeModeStore(file, isDebug = false).setMode(RuntimeMode.SANDBOX)
        assertEquals(RuntimeMode.SANDBOX, DesktopRuntimeModeStore(file, isDebug = false).mode())

        Files.writeString(file, "runtime.mode=BROKEN\n")
        assertEquals(RuntimeMode.PRODUCTION, DesktopRuntimeModeStore(file, isDebug = true).mode())
    }

    @Test
    fun localSettingsUseMobileDefaultsAndPersist() {
        val file = tempFolder.root.toPath().resolve("local.properties")
        val settings = DesktopLocalSettings(file)

        assertFalse(settings.kitchenTicketPrintFilterEnabled())
        assertFalse(settings.salesCardNamesUppercase())
        assertTrue(settings.salesCardShowSku())
        assertFalse(settings.managerMoneyHidden())

        settings.setKitchenTicketPrintFilterEnabled(true)
        settings.setSalesCardShowSku(false)
        settings.setManagerMoneyHidden(true)
        val reloaded = DesktopLocalSettings(file)
        assertTrue(reloaded.kitchenTicketPrintFilterEnabled())
        assertFalse(reloaded.salesCardShowSku())
        assertTrue(reloaded.managerMoneyHidden())
    }

    @Test
    fun trainingTemplateSeedsAndOnlyAddsMissingUsers() = runBlocking {
        val provider = DesktopDatabaseProvider(FixedRuntimeModeStore(RuntimeMode.SANDBOX), tempFolder.root.toPath())
        try {
            val runner = provider.transactionRunner(RuntimeMode.SANDBOX)
            val template = DesktopTrainingTemplate(now = { 42L })
            template.resetFromTemplate(runner)

            val db = runner.database
            assertEquals(129, db.catalogDao().listProducts().size)
            assertEquals("T1", db.userAndDeviceDao().currentDevice()?.visibleCode)
            assertNotNull(db.catalogDao().currentSite())
            assertTrue(db.catalogDao().currentPolicy()!!.allowNegativeStock)
            db.userAndDeviceDao().deleteUserById("user-debug-admin")
            db.userAndDeviceDao().upsertUsers(listOf(db.userAndDeviceDao().findUserById("user-debug-cashier")!!.copy(displayName = "Renombrado")))
            template.ensureTemplateUsers(runner)

            assertNotNull(db.userAndDeviceDao().findUserById("user-debug-admin"))
            assertEquals("Renombrado", db.userAndDeviceDao().findUserById("user-debug-cashier")?.displayName)
        } finally {
            provider.close()
        }
    }
}
