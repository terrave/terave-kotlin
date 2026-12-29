package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TerraveDao {
    // Key-value JSON snapshots (session, unit types, templates, species, assignments)
    @Query("SELECT json FROM cached_blobs WHERE `key` = :key LIMIT 1")
    suspend fun getBlob(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putBlob(entity: CachedBlobEntity)

    @Query("DELETE FROM cached_blobs")
    suspend fun clearBlobs()

    // Cached Units
    @Query("SELECT * FROM cached_units WHERE id = :id LIMIT 1")
    suspend fun getUnit(id: String): CachedUnitEntity?

    @Query("SELECT * FROM cached_units WHERE parentId = :parentId ORDER BY code ASC")
    suspend fun getChildUnits(parentId: String): List<CachedUnitEntity>

    @Query("SELECT * FROM cached_units")
    suspend fun getAllUnits(): List<CachedUnitEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUnit(entity: CachedUnitEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUnits(entities: List<CachedUnitEntity>)

    @Query("DELETE FROM cached_units WHERE id = :id")
    suspend fun deleteUnit(id: String)

    @Query("DELETE FROM cached_units")
    suspend fun clearUnits()

    // Cached Gardens
    @Query("SELECT * FROM cached_gardens WHERE id = :id LIMIT 1")
    suspend fun getGarden(id: String): CachedGardenEntity?

    @Query("SELECT * FROM cached_gardens WHERE unitId = :unitId ORDER BY gardenCode ASC")
    suspend fun getGardensForUnit(unitId: String): List<CachedGardenEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGarden(entity: CachedGardenEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGardens(entities: List<CachedGardenEntity>)

    @Query("DELETE FROM cached_gardens WHERE id = :id")
    suspend fun deleteGarden(id: String)

    @Query("DELETE FROM cached_gardens")
    suspend fun clearGardens()

    // Offline Sync Outbox
    @Query("SELECT * FROM sync_outbox ORDER BY id ASC")
    fun observeOutbox(): Flow<List<OutboxEntity>>

    @Query("SELECT COUNT(*) FROM sync_outbox WHERE status != 'synced'")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM cached_units")
    fun observeCachedUnitsCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM cached_gardens")
    fun observeCachedGardensCount(): Flow<Int>

    @Query("SELECT * FROM sync_outbox WHERE status != 'synced' ORDER BY id ASC")
    suspend fun getPendingOutbox(): List<OutboxEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueueOutbox(item: OutboxEntity): Long

    @Query("UPDATE sync_outbox SET status = :status, attempts = attempts + 1, lastError = :error WHERE id = :id")
    suspend fun markOutboxStatus(id: Long, status: String, error: String?)

    @Query("UPDATE sync_outbox SET status = 'pending', lastError = NULL WHERE status = 'failed'")
    suspend fun resetFailedOutbox()

    @Query("DELETE FROM sync_outbox WHERE id = :id")
    suspend fun deleteOutboxItem(id: Long)

    @Query("DELETE FROM sync_outbox")
    suspend fun clearOutbox()
}
