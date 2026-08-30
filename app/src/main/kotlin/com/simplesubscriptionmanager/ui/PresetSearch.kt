package com.simplesubscriptionmanager.ui

import com.simplesubscriptionmanager.data.PresetEntity
import com.simplesubscriptionmanager.domain.BillingCycle
import com.simplesubscriptionmanager.domain.buildPresetServiceName

fun filterPresets(
    presets: List<PresetEntity>,
    query: String,
    category: String?,
): List<PresetEntity> = presets.filter { preset ->
    val textMatches = query.isBlank() || listOf(preset.service_name, preset.plan_name, preset.category)
        .any { it.contains(query, ignoreCase = true) }
    val categoryMatches = category == null || preset.category == category
    textMatches && categoryMatches
}

fun availablePresetCycles(preset: PresetEntity): List<BillingCycle> = buildList {
    if (preset.monthly_price != null) add(BillingCycle.MONTHLY)
    if (preset.annual_price != null) add(BillingCycle.ANNUAL)
}

fun presetPrice(preset: PresetEntity, cycle: BillingCycle): Long? = when (cycle) {
    BillingCycle.MONTHLY -> preset.monthly_price
    BillingCycle.ANNUAL -> preset.annual_price
}

fun composePresetServiceName(preset: PresetEntity): String = buildPresetServiceName(preset.service_name, preset.plan_name)
