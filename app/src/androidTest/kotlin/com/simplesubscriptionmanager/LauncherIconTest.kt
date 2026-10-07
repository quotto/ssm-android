package com.simplesubscriptionmanager

import android.graphics.drawable.AdaptiveIconDrawable
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherIconTest {
    @Test
    fun applicationAndRoundIconsAreAdaptiveIcons() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val applicationInfo = context.applicationInfo

        listOf(
            applicationInfo.icon,
            R.mipmap.ic_launcher,
            context.resources.getIdentifier("ic_launcher_round", "mipmap", context.packageName),
        ).forEach { iconResourceId ->
            assertTrue(iconResourceId != 0)
            assertTrue(context.getDrawable(iconResourceId) is AdaptiveIconDrawable)
        }
    }
}
