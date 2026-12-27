package io.github.alexistrejo.pimienta.pos.desktop.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

// In-memory stand-in for a platform secret backend; the real ones are covered by DesktopSecretBackendTest.
internal class InMemorySecretBackend : DesktopSecretBackend {
    val values = mutableMapOf<String, String>()
    var writes = 0
    override fun read(key: String): String? = values[key]
    override fun write(key: String, value: String) {
        writes++
        values[key] = value
    }
    override fun delete(key: String) {
        values.remove(key)
    }
}

class DesktopDeviceStoresTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun tokenStoreSavesReadsAndClearsBothTokens() {
        val secrets = InMemorySecretBackend()
        val store = DesktopDeviceTokenStore(secrets)

        store.save(access = "acc-1", refresh = "ref-1")
        assertEquals("acc-1", store.access())
        assertEquals("ref-1", store.refresh())
        // One secret write: a rotated pair is never persisted half-way.
        assertEquals(1, secrets.writes)
        assertEquals(setOf(DesktopDeviceTokenStore.TOKENS_KEY), secrets.values.keys)

        store.save(access = "acc-2", refresh = "ref-2")
        assertEquals("acc-2", store.access())
        assertEquals("ref-2", store.refresh())

        store.clear()
        assertNull(store.access())
        assertNull(store.refresh())
        assertEquals(emptyMap<String, String>(), secrets.values)
    }

    @Test
    fun configStorePersistsPublicIdAcrossInstancesAndClearsPendingName() {
        val file = folder.root.toPath().resolve("device.properties")
        val first = DesktopDeviceConfigStore(file)
        assertNull(first.publicId())

        first.savePublicId("pub-1")
        first.savePendingDeviceName("Caja 1")
        first.clearPendingDeviceName()
        first.savePendingDeviceName("Caja 2")

        val reopened = DesktopDeviceConfigStore(file)
        assertEquals("pub-1", reopened.publicId())
        assertEquals("Caja 2", reopened.pendingDeviceName())

        reopened.clearPendingDeviceName()
        assertNull(DesktopDeviceConfigStore(file).pendingDeviceName())
    }
}
