package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ActiveSessionDao {
    @Query("SELECT * FROM active_session WHERE id = 1 LIMIT 1")
    fun observeSession(): Flow<ActiveSessionEntity?>

    @Query("SELECT * FROM active_session WHERE id = 1 LIMIT 1")
    suspend fun getSessionOnce(): ActiveSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSession(session: ActiveSessionEntity)

    @Query("DELETE FROM active_session")
    suspend fun clearSession()
}

@Dao
interface ConsumedKeyDao {
    @Query("SELECT EXISTS(SELECT 1 FROM consumed_keys WHERE keyHash = :keyHash)")
    suspend fun isKeyConsumed(keyHash: String): Boolean

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun markConsumed(entry: ConsumedKeyEntity)
}

@Dao
interface IssuedKeyDao {
    @Query("SELECT * FROM issued_keys ORDER BY createdAtMillis DESC")
    fun observeAllIssuedKeys(): Flow<List<IssuedKeyEntity>>

    @Query("SELECT * FROM issued_keys WHERE keyCode = :keyCode LIMIT 1")
    suspend fun findByKeyCode(keyCode: String): IssuedKeyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertKey(key: IssuedKeyEntity)

    @Query("UPDATE issued_keys SET status = :status WHERE keyCode = :keyCode")
    suspend fun updateStatus(keyCode: String, status: String)

    @Query("DELETE FROM issued_keys WHERE keyCode = :keyCode")
    suspend fun deleteKey(keyCode: String)

    @Query("SELECT EXISTS(SELECT 1 FROM issued_keys WHERE targetDeviceCode = :deviceCode AND status = 'BANNED')")
    suspend fun isDeviceBannedLocally(deviceCode: String): Boolean
}

@Dao
interface AppSettingsDao {
    @Query("SELECT * FROM app_settings WHERE id = 1 LIMIT 1")
    fun observeSettings(): Flow<AppSettingsEntity?>

    @Query("SELECT * FROM app_settings WHERE id = 1 LIMIT 1")
    suspend fun getSettingsOnce(): AppSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSettings(settings: AppSettingsEntity)
}
