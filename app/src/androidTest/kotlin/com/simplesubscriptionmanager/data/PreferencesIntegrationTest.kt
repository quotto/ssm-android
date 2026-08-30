package com.simplesubscriptionmanager.data

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PreferencesIntegrationTest {
    private lateinit var file: File
    private lateinit var scope: CoroutineScope
    private lateinit var preferences: PreferencesRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        file = File(context.cacheDir, "preferences-test-${UUID.randomUUID()}.preferences_pb")
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        preferences = PreferencesRepository(dataStore)
    }

    @After
    fun tearDown() {
        scope.cancel()
        file.delete()
    }

    @Test
    fun isolatedDataStorePersistsDefaultsDateAndMaximumRate() = runBlocking {
        assertEquals(160L, preferences.exchangeRate.first())
        assertEquals(null, preferences.lastVersionCheckLocalDate.first())
        preferences.markVersionCheckDate(LocalDate.of(2026, 8, 28))
        assertEquals("2026-08-28", preferences.lastVersionCheckLocalDate.first())
        preferences.setExchangeRate(Long.MAX_VALUE)
        assertEquals(Long.MAX_VALUE, preferences.exchangeRate.first())
    }
}
