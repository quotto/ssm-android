package com.simplesubscriptionmanager.ui

import com.simplesubscriptionmanager.data.PresetEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetSearchTest {
    private val presets = listOf(
        PresetEntity("video", "standard", "StreamBox", "Standard", "動画", 1_200, 12_000, "JPY"),
        PresetEntity("video", "free", "StreamBox", "Free", "動画", 0, null, "JPY"),
        PresetEntity("music", "family", "SoundTown", "Family", "音楽", null, 24_000, "JPY"),
    )

    @Test
    fun `text search is case insensitive partial match across service plan and category`() {
        assertEquals(listOf("video"), filterPresets(presets, "BOX", null).map { it.service_id }.distinct())
        assertEquals(listOf("music"), filterPresets(presets, "family", null).map { it.service_id }.distinct())
        assertEquals(listOf("music"), filterPresets(presets, "音楽", "音楽").map { it.service_id }.distinct())
    }

    @Test
    fun `category filter is independent and combined with text search`() {
        assertEquals(2, filterPresets(presets, "", "動画").size)
        assertEquals(1, filterPresets(presets, "free", "動画").size)
        assertEquals(3, filterPresets(presets, "", null).size)
    }

    @Test
    fun `preset selection uses only available price and composes service name`() {
        val free = presets[1]
        assertEquals(listOf(com.simplesubscriptionmanager.domain.BillingCycle.MONTHLY), availablePresetCycles(free))
        assertEquals("StreamBox（Free）", composePresetServiceName(free))
        assertTrue(composePresetServiceName(free).isNotEmpty())
    }
}
