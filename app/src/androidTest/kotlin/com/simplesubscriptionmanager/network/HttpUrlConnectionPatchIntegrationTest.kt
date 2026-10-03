package com.simplesubscriptionmanager.network

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.net.HttpURLConnection
import java.net.URL
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HttpUrlConnectionPatchIntegrationTest {
    @Test
    fun api31HttpUrlConnectionAcceptsPatchMethod() {
        val connection = URL("https://example.test/").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "PATCH"
            assertEquals("PATCH", connection.requestMethod)
        } finally {
            connection.disconnect()
        }
    }
}
