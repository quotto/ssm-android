package com.simplesubscriptionmanager.data

import androidx.room.Entity
import androidx.room.Index
import com.simplesubscriptionmanager.domain.validateCurrency
import com.simplesubscriptionmanager.domain.validateName
import com.simplesubscriptionmanager.domain.validateStoredAmount

private const val MAX_PRESET_ID_CODE_POINTS = 64
private const val MAX_PRESET_PLAN_NAME_CODE_POINTS = 100
private const val MAX_PRESET_CATEGORY_CODE_POINTS = 50

private fun validatePresetText(value: String, maxCodePoints: Int, field: String): Result<Unit> {
    if (value.codePoints().anyMatch { Character.isISOControl(it) }) {
        return Result.failure(IllegalArgumentException("${field}に制御文字は使用できません"))
    }
    if (value.codePointCount(0, value.length) > maxCodePoints) {
        return Result.failure(IllegalArgumentException("${field}が長すぎます"))
    }
    return Result.success(Unit)
}

fun validatePreset(preset: PresetEntity): Result<PresetEntity> {
    if (preset.service_id.isEmpty() || preset.service_id.codePointCount(0, preset.service_id.length) > MAX_PRESET_ID_CODE_POINTS) {
        return Result.failure(IllegalArgumentException("service_idが不正です"))
    }
    if (preset.plan_id.isEmpty() || preset.plan_id.codePointCount(0, preset.plan_id.length) > MAX_PRESET_ID_CODE_POINTS) {
        return Result.failure(IllegalArgumentException("plan_idが不正です"))
    }
    validatePresetText(preset.service_id, MAX_PRESET_ID_CODE_POINTS, "service_id").getOrElse { return Result.failure(it) }
    validatePresetText(preset.plan_id, MAX_PRESET_ID_CODE_POINTS, "plan_id").getOrElse { return Result.failure(it) }
    validateName(preset.service_name).getOrElse { return Result.failure(it) }
    validatePresetText(preset.plan_name, MAX_PRESET_PLAN_NAME_CODE_POINTS, "plan_name").getOrElse { return Result.failure(it) }
    validatePresetText(preset.category, MAX_PRESET_CATEGORY_CODE_POINTS, "category").getOrElse { return Result.failure(it) }
    if (preset.category.isEmpty()) return Result.failure(IllegalArgumentException("categoryが不正です"))
    if (preset.monthly_price == null && preset.annual_price == null) {
        return Result.failure(IllegalArgumentException("月額または年額が必要です"))
    }
    val currency = validateCurrency(preset.currency).getOrElse { return Result.failure(it) }
    preset.monthly_price?.let { validateStoredAmount(it, currency).getOrElse { return Result.failure(it) } }
    preset.annual_price?.let { validateStoredAmount(it, currency).getOrElse { return Result.failure(it) } }
    return Result.success(preset)
}

@Entity(
    tableName = "presets",
    primaryKeys = ["service_id", "plan_id"],
    indices = [Index("service_name"), Index("plan_name"), Index("category")],
)
data class PresetEntity(
    val service_id: String,
    val plan_id: String,
    val service_name: String,
    val plan_name: String,
    val category: String,
    val monthly_price: Long?,
    val annual_price: Long?,
    val currency: String,
)

@Entity(tableName = "preset_sync_state")
data class PresetSyncStateEntity(
    @androidx.room.PrimaryKey val state_id: Int = 1,
    val preset_version: Long,
)
