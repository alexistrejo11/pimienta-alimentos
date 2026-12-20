package io.github.alexistrejo.pimienta.pos.data.sync

import android.content.Context

// Android SharedPreferences implementation of DeviceConfigStore.
class AndroidDeviceConfigStore(context: Context) : DeviceConfigStore {
    private val prefs = context.applicationContext.getSharedPreferences(DEVICE_CONFIG_PREFS, Context.MODE_PRIVATE)

    override fun publicId(): String? = prefs.getString(PUBLIC_ID_KEY, null)

    override fun savePublicId(publicId: String) {
        prefs.edit().putString(PUBLIC_ID_KEY, publicId).apply()
    }

    // Returns the stored value as-is; ProvisioningRepository normalizes it.
    override fun pendingDeviceName(): String? = prefs.getString(PENDING_DEVICE_NAME_KEY, null)

    override fun savePendingDeviceName(name: String) {
        prefs.edit().putString(PENDING_DEVICE_NAME_KEY, name).apply()
    }

    override fun clearPendingDeviceName() {
        prefs.edit().remove(PENDING_DEVICE_NAME_KEY).apply()
    }

    private companion object {
        const val PUBLIC_ID_KEY = "publicId"
    }
}
