package io.github.alexistrejo.pimienta.pos.desktop.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.DeviceEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.LocalUserEntity
import kotlinx.coroutines.flow.Flow

// Manages locally verifiable POS users and the enrolled Desktop device record.
@Dao
interface UserAndDeviceDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUsers(users: List<LocalUserEntity>)

    // Bootstrap and operator deltas: same SQL as Mobile UserDao.clear/deleteById/count.
    @Query("DELETE FROM local_user")
    suspend fun clearUsers()

    @Query("DELETE FROM local_user WHERE id = :id")
    suspend fun deleteUserById(id: String)

    @Query("SELECT COUNT(*) FROM local_user")
    suspend fun countUsers(): Int

    @Query("SELECT * FROM local_user WHERE id = :id LIMIT 1")
    suspend fun findUserById(id: String): LocalUserEntity?

    @Query("SELECT * FROM local_user WHERE active = 1 ORDER BY displayName ASC")
    suspend fun listActiveUsers(): List<LocalUserEntity>

    @Query("SELECT * FROM local_user WHERE active = 1 ORDER BY displayName ASC")
    fun observeActiveUsers(): Flow<List<LocalUserEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDevice(device: DeviceEntity)

    @Query("SELECT * FROM device LIMIT 1")
    suspend fun currentDevice(): DeviceEntity?

    @Query("SELECT * FROM device LIMIT 1")
    fun observeDevice(): Flow<DeviceEntity?>

    @Query("UPDATE device SET nextEventSequence = :nextSequence WHERE id = :deviceId")
    suspend fun updateNextEventSequence(deviceId: String, nextSequence: Long)
}
