package com.simplesubscriptionmanager.sync

import com.simplesubscriptionmanager.data.PresetEntity
import com.simplesubscriptionmanager.data.PresetSnapshotStore
import com.simplesubscriptionmanager.data.PresetSyncStateStore
import com.simplesubscriptionmanager.data.validatePreset
import com.simplesubscriptionmanager.network.PresetApi
import com.simplesubscriptionmanager.network.PresetPayload
import kotlinx.coroutines.CancellationException
import java.time.Clock
import java.time.LocalDate

enum class PresetSyncOutcome {
    SKIPPED_ALREADY_CHECKED,
    UP_TO_DATE,
    UPDATED,
}

/** Coordinates the once-per-local-day version check and atomic master replacement. */
interface PresetSyncRunner {
    suspend fun synchronize(): Result<PresetSyncOutcome>
}

class PresetSynchronizer(
    private val api: PresetApi,
    private val snapshotStore: PresetSnapshotStore,
    private val syncStateStore: PresetSyncStateStore,
    private val clock: Clock = Clock.systemDefaultZone(),
) : PresetSyncRunner {
    override suspend fun synchronize(): Result<PresetSyncOutcome> = synchronize(LocalDate.now(clock))

    suspend fun synchronize(today: LocalDate): Result<PresetSyncOutcome> {
        return try {
            if (!syncStateStore.claimVersionCheckDate(today)) {
                return Result.success(PresetSyncOutcome.SKIPPED_ALREADY_CHECKED)
            }

            val serverVersion = api.getPresetVersion().version
            require(serverVersion > 0) { "プリセット版が不正です" }
            val storedVersion = snapshotStore.currentVersion()
            if (storedVersion != null && serverVersion <= storedVersion) {
                return Result.success(PresetSyncOutcome.UP_TO_DATE)
            }

            val master = api.getPresets()
            require(master.version > 0) { "プリセット版が不正です" }
            val entities = master.presets.map { it.toEntity() }
            snapshotStore.replaceSnapshot(master.version, entities).getOrThrow()
            Result.success(PresetSyncOutcome.UPDATED)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    private fun PresetPayload.toEntity(): PresetEntity {
        val entity = PresetEntity(
            service_id = serviceId,
            plan_id = planId,
            service_name = serviceName,
            plan_name = planName,
            category = category,
            monthly_price = monthlyPrice,
            annual_price = annualPrice,
            currency = currency,
        )
        validatePreset(entity).getOrElse { throw it }
        return entity
    }
}
