package com.simplesubscriptionmanager.data

import kotlinx.coroutines.flow.Flow

/** Public gateway for validated, atomic preset snapshot updates. */
class PresetRepository(database: AppDatabase) : PresetSnapshotStore, PresetReader {
    private val dao = database.presetDao()
    private val writeDao = database.presetWriteDao()
    override val presets: Flow<List<PresetEntity>> = dao.observeAll()
    val categories: Flow<List<String>> = dao.observeCategories()

    override suspend fun replaceSnapshot(version: Long, presets: List<PresetEntity>): Result<Unit> =
        runCatching { writeDao.replaceSnapshot(version, presets) }

    override suspend fun currentVersion(): Long? = dao.currentVersion()
}

interface PresetSnapshotStore {
    suspend fun currentVersion(): Long?
    suspend fun replaceSnapshot(version: Long, presets: List<PresetEntity>): Result<Unit>
}

interface PresetReader {
    val presets: Flow<List<PresetEntity>>
}
