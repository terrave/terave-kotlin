package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

object SyncState {
    const val SYNCED = "synced"
    const val PENDING = "pending"
    const val FAILED = "failed"
}

object OutboxOpType {
    const val CREATE_UNIT = "CREATE_UNIT"
    const val UPDATE_UNIT = "UPDATE_UNIT"
    const val CREATE_GARDEN = "CREATE_GARDEN"
    const val UPDATE_GARDEN = "UPDATE_GARDEN"
    const val SUBMIT_POLYGON = "SUBMIT_POLYGON"
    const val RESUBMIT_POLYGON = "RESUBMIT_POLYGON"
    const val CREATE_PLANTING = "CREATE_PLANTING"
    const val COUNT_UPDATE = "COUNT_UPDATE"
    const val CREATE_VISIT = "CREATE_VISIT"
    const val CREATE_MONITORING = "CREATE_MONITORING"
}

@Entity(tableName = "cached_blobs")
data class CachedBlobEntity(
    @PrimaryKey val key: String,
    val json: String,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "cached_units")
data class CachedUnitEntity(
    @PrimaryKey val id: String,
    val parentId: String?,
    val unitTypeId: String,
    val code: String,
    val name: String,
    val path: String,
    val listItemJson: String,
    val detailJson: String,
    val syncState: String = SyncState.SYNCED,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "cached_gardens")
data class CachedGardenEntity(
    @PrimaryKey val id: String,
    val unitId: String,
    val gardenCode: String,
    val summaryJson: String,
    val detailJson: String,
    val syncState: String = SyncState.SYNCED,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "sync_outbox")
data class OutboxEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val opType: String,
    val entityId: String,
    val label: String,
    val payloadJson: String,
    val status: String = SyncState.PENDING,
    val attempts: Int = 0,
    val lastError: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)
