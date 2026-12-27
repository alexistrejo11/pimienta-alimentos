package io.github.alexistrejo.pimienta.pos.data.sync

/**
 * Platform port for the device's API session tokens. [DeviceSession] depends on this
 * contract, not on a particular storage.
 *
 * Android implements it with [DeviceCredentials] (Android Keystore). There is no JVM
 * implementation yet; a desktop host must provide its own secure one. DeviceSessionTest
 * uses an in-memory implementation.
 */
interface DeviceTokenStore {
    fun access(): String?
    fun refresh(): String?
    fun save(access: String, refresh: String)
    fun clear()
}
