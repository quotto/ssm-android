package com.simplesubscriptionmanager.data

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PresetDao {
    @Query("SELECT * FROM presets ORDER BY service_name COLLATE NOCASE, plan_name COLLATE NOCASE")
    fun observeAll(): Flow<List<PresetEntity>>

    @Query("SELECT DISTINCT category FROM presets ORDER BY category COLLATE NOCASE")
    fun observeCategories(): Flow<List<String>>

    @Query("SELECT * FROM presets WHERE service_name LIKE '%' || :query || '%' OR plan_name LIKE '%' || :query || '%' OR category LIKE '%' || :query || '%' ORDER BY service_name COLLATE NOCASE")
    suspend fun search(query: String): List<PresetEntity>

    @Query("SELECT preset_version FROM preset_sync_state WHERE state_id = 1 LIMIT 1")
    suspend fun currentVersion(): Long?

}
