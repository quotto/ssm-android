package com.simplesubscriptionmanager.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate

private val Context.appPreferences by preferencesDataStore(name = "app_preferences")

class PreferencesRepository(private val dataStore: DataStore<Preferences>) : PresetSyncStateStore {
    constructor(context: Context) : this(context.appPreferences)

    private val exchangeRateKey = longPreferencesKey("exchange_rate_jpy_per_usd")
    private val lastVersionCheckLocalDateKey =
        androidx.datastore.preferences.core.stringPreferencesKey("last_preset_version_check_local_date")
    val exchangeRate: Flow<Long> = dataStore.data.map { it[exchangeRateKey] ?: DEFAULT_EXCHANGE_RATE }
    val lastVersionCheckLocalDate: Flow<String?> =
        dataStore.data.map { it[lastVersionCheckLocalDateKey] }

    suspend fun setExchangeRate(rate: Long) {
        require(rate > 0)
        dataStore.edit { it[exchangeRateKey] = rate }
    }

    suspend fun markVersionCheckDate(date: LocalDate) {
        dataStore.edit { it[lastVersionCheckLocalDateKey] = date.toString() }
    }

    override suspend fun claimVersionCheckDate(date: LocalDate): Boolean {
        var claimed = false
        dataStore.edit { preferences ->
            if (preferences[lastVersionCheckLocalDateKey] != date.toString()) {
                preferences[lastVersionCheckLocalDateKey] = date.toString()
                claimed = true
            }
        }
        return claimed
    }

    suspend fun lastVersionCheckLocalDate(): String? = lastVersionCheckLocalDate.first()

    companion object { const val DEFAULT_EXCHANGE_RATE = 160L }
}

interface PresetSyncStateStore {
    suspend fun claimVersionCheckDate(date: LocalDate): Boolean
}
