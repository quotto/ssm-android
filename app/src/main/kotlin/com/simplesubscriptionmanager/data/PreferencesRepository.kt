package com.simplesubscriptionmanager.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate

private val Context.appPreferences by preferencesDataStore(name = "app_preferences")

class PreferencesRepository(
    private val dataStore: DataStore<Preferences>,
) : PresetSyncStateStore {
    constructor(context: Context) : this(context.appPreferences)

    private val exchangeRateKey = longPreferencesKey("exchange_rate_jpy_per_usd")
    private val sharingConsentVersionKey =
        androidx.datastore.preferences.core
            .stringPreferencesKey("sharing_consent_version")
    private val sharingConsentAtKey = longPreferencesKey("sharing_consent_at_epoch_millis")
    private val lastVersionCheckLocalDateKey =
        androidx.datastore.preferences.core
            .stringPreferencesKey("last_preset_version_check_local_date")
    val exchangeRate: Flow<Long> = dataStore.data.map { it[exchangeRateKey] ?: DEFAULT_EXCHANGE_RATE }
    val lastVersionCheckLocalDate: Flow<String?> =
        dataStore.data.map { it[lastVersionCheckLocalDateKey] }

    suspend fun setExchangeRate(rate: Long) {
        require(rate > 0)
        dataStore.edit { it[exchangeRateKey] = rate }
    }

    suspend fun recordSharingConsent(
        version: String,
        atEpochMillis: Long,
    ) {
        require(version == "sharing-consent-v1" && atEpochMillis > 0)
        dataStore.edit {
            it[sharingConsentVersionKey] = version
            it[sharingConsentAtKey] = atEpochMillis
        }
    }

    suspend fun latestSharingConsent(): com.simplesubscriptionmanager.service.SharingConsent? {
        val values = dataStore.data.first()
        val version = values[sharingConsentVersionKey] ?: return null
        val at = values[sharingConsentAtKey] ?: return null
        return com.simplesubscriptionmanager.service.SharingConsent(version, at)
    }

    override suspend fun markVersionCheckDate(date: LocalDate) {
        dataStore.edit { it[lastVersionCheckLocalDateKey] = date.toString() }
    }

    override suspend fun lastVersionCheckLocalDate(): String? = lastVersionCheckLocalDate.first()

    companion object {
        const val DEFAULT_EXCHANGE_RATE = 160L
    }
}

interface PresetSyncStateStore {
    suspend fun lastVersionCheckLocalDate(): String?

    suspend fun markVersionCheckDate(date: LocalDate)
}
