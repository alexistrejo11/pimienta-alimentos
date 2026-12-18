package io.github.alexistrejo.pimienta.pos.data.sync

// Persists device-local identity and pending rename state outside Room so reenrollment keeps publicId.
// Storage only: pendingDeviceName() returns the raw stored value, and callers normalize it.
// savePendingDeviceName() expects a name that has already been normalized.
interface DeviceConfigStore {
    fun publicId(): String?
    fun savePublicId(publicId: String)
    fun pendingDeviceName(): String?
    fun savePendingDeviceName(name: String)
    fun clearPendingDeviceName()
}
