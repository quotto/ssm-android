package com.simplesubscriptionmanager

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.simplesubscriptionmanager.data.PreferencesRepository
import kotlinx.coroutines.runBlocking
import org.junit.rules.ExternalResource
import java.time.LocalDate

/** 画面操作試験が、外部通信と非同期の同期失敗通知に左右されないようにする。 */
class PresetSyncIsolationRule : ExternalResource() {
    override fun before() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            PreferencesRepository(context).markVersionCheckDate(LocalDate.now())
        }
    }
}
