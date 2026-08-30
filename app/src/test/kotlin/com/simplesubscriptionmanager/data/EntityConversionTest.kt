package com.simplesubscriptionmanager.data

import org.junit.Assert.assertTrue
import org.junit.Test

class EntityConversionTest {
    @Test
    fun `invalid enum in database row is returned as failure`() {
        val row = SubscriptionEntity("id", "動画", "WEEKLY", 0, "JPY", null, "ACTIVE", 1, 1)
        assertTrue(row.toDomain().isFailure)
    }
}
