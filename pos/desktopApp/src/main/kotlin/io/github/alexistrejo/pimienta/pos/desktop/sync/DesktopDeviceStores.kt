package io.github.alexistrejo.pimienta.pos.desktop.sync

import io.github.alexistrejo.pimienta.pos.data.sync.DeviceConfigStore
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceTokenStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.nio.file.Path

// Device API tokens live only in the platform secret backend (DPAPI on Windows, libsecret on Linux).
// Both tokens share one secret entry so a save is all-or-nothing, like Mobile's single prefs commit():
// after a refresh rotation the server has already invalidated the old refresh token.
class DesktopDeviceTokenStore(private val secrets: DesktopSecretBackend) : DeviceTokenStore {
    override fun access(): String? = read(ACCESS_FIELD)

    override fun refresh(): String? = read(REFRESH_FIELD)

    override fun save(access: String, refresh: String) {
        val tokens = buildJsonObject {
            put(ACCESS_FIELD, access)
            put(REFRESH_FIELD, refresh)
        }
        secrets.write(TOKENS_KEY, tokens.toString())
    }

    override fun clear() = secrets.delete(TOKENS_KEY)

    private fun read(field: String): String? =
        secrets.read(TOKENS_KEY)?.let { Json.parseToJsonElement(it).jsonObject[field]?.jsonPrimitive?.content }

    internal companion object {
        const val TOKENS_KEY = "device.tokens"
        private const val ACCESS_FIELD = "access"
        private const val REFRESH_FIELD = "refresh"
    }
}

// Device identity is not secret; it is kept in a plain properties file next to the database.
class DesktopDeviceConfigStore(private val file: Path) : DeviceConfigStore {
    override fun publicId(): String? = read(PUBLIC_ID_KEY)

    override fun savePublicId(publicId: String) = updateProperties(file) { setProperty(PUBLIC_ID_KEY, publicId) }

    override fun pendingDeviceName(): String? = read(PENDING_NAME_KEY)

    override fun savePendingDeviceName(name: String) = updateProperties(file) { setProperty(PENDING_NAME_KEY, name) }

    override fun clearPendingDeviceName() = updateProperties(file) { remove(PENDING_NAME_KEY) }

    private fun read(key: String): String? = synchronized(propertiesFileLock) { loadProperties(file).getProperty(key) }

    private companion object {
        const val PUBLIC_ID_KEY = "publicId"
        const val PENDING_NAME_KEY = "pendingDeviceName"
    }
}
