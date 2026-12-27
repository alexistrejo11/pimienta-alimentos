package io.github.alexistrejo.pimienta.pos.desktop.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

// Stores a locally verifiable POS user snapshot; never stores a plaintext PIN.
@Entity(tableName = "local_user")
data class LocalUserEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val role: String,
    val pinHash: String,
    val active: Boolean,
)

// Stores the enrolled Desktop device identity and its monotonic local event sequence.
@Entity(tableName = "device")
data class DeviceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val visibleCode: String,
    val nextEventSequence: Long,
    val siteId: String? = null,
    val status: String = "SANDBOX",
    val minAppVersion: String? = null,
    val schemaVersionsJson: String? = null,
)
