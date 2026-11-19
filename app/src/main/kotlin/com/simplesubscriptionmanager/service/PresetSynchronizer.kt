package com.simplesubscriptionmanager.service

import android.util.Log
import com.simplesubscriptionmanager.BuildConfig
import com.simplesubscriptionmanager.data.PresetEntity
import com.simplesubscriptionmanager.data.PresetSnapshotStore
import com.simplesubscriptionmanager.data.PresetSyncStateStore
import com.simplesubscriptionmanager.data.validatePreset
import com.simplesubscriptionmanager.network.PresetApi
import com.simplesubscriptionmanager.network.PresetPayload
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import java.time.Clock
import java.time.LocalDate

enum class PresetSyncOutcome {
    SKIPPED_ALREADY_CHECKED,
    SKIPPED_IN_PROGRESS,
    UP_TO_DATE,
    UPDATED,
}

/** 成功した現地日付に基づく確認抑止と、プリセットの原子的な洗い替えを行う。 */
interface PresetSyncRunner {
    suspend fun synchronize(): Result<PresetSyncOutcome>
}

class PresetSynchronizer(
    private val api: PresetApi,
    private val snapshotStore: PresetSnapshotStore,
    private val syncStateStore: PresetSyncStateStore,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val onDateSaveFailure: (Exception) -> Unit = { error ->
        if (BuildConfig.DEBUG) {
            // 例外本文やスタックには内部データが含まれ得るため、種類だけを記録する。
            Log.d("PresetSynchronizer", "確認日の保存に失敗: ${error.javaClass.simpleName}")
        }
    },
) : PresetSyncRunner {
    override suspend fun synchronize(): Result<PresetSyncOutcome> {
        // 複数の起動元でも同期を重複させず、失敗直後の自動再試行も避ける。
        if (!syncMutex.tryLock()) return Result.success(PresetSyncOutcome.SKIPPED_IN_PROGRESS)
        return try {
            if (syncStateStore.lastVersionCheckLocalDate() == LocalDate.now(clock).toString()) {
                return Result.success(PresetSyncOutcome.SKIPPED_ALREADY_CHECKED)
            }

            val serverVersion = api.getPresetVersion().version
            require(serverVersion > 0) { "プリセット版が不正です" }
            val storedVersion = snapshotStore.currentVersion()
            val outcome =
                if (storedVersion != null && serverVersion <= storedVersion) {
                    PresetSyncOutcome.UP_TO_DATE
                } else {
                    val master = api.getPresets()
                    require(master.version >= serverVersion) { "プリセット版が確認済みの版より古いです" }
                    val entities = master.presets.map { it.toEntity() }
                    snapshotStore.replaceSnapshot(master.version, entities).getOrThrow()
                    PresetSyncOutcome.UPDATED
                }

            val completedDate = LocalDate.now(clock)
            try {
                syncStateStore.markVersionCheckDate(completedDate)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                // プリセットは利用できるため、確認日の保存失敗だけでは画面へ通知しない。
                onDateSaveFailure(error)
            }
            Result.success(outcome)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Result.failure(error)
        } finally {
            syncMutex.unlock()
        }
    }

    private companion object {
        // アプリの単一プリセット領域を、Synchronizerインスタンスをまたいで保護する。
        val syncMutex = Mutex()
    }

    private fun PresetPayload.toEntity(): PresetEntity {
        val entity =
            PresetEntity(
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
