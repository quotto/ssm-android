package com.simplesubscriptionmanager.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

/** Internal Room writer; callers should use [PresetRepository]. */
@Dao
internal interface PresetWriteDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(presets: List<PresetEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSyncState(state: PresetSyncStateEntity)

    @Query("DELETE FROM presets")
    suspend fun deleteAll()

    @Query("DELETE FROM preset_sync_state")
    suspend fun deleteSyncState()

    @Transaction
    suspend fun replaceSnapshot(version: Long, presets: List<PresetEntity>) {
        require(version >= 0) { "プリセット版は0以上で指定してください" }
        presets.forEach { validatePreset(it).getOrElse { error -> throw error } }
        deleteAll()
        deleteSyncState()
        insertAll(presets)
        insertSyncState(PresetSyncStateEntity(preset_version = version))
    }
}
