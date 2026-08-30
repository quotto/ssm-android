package com.simplesubscriptionmanager.data

import com.simplesubscriptionmanager.domain.BillingCycle
import com.simplesubscriptionmanager.domain.Currency
import com.simplesubscriptionmanager.domain.Status
import com.simplesubscriptionmanager.domain.Subscription
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class SubscriptionRepositoryTest {
    @Test
    fun `invalid subscription is rejected before Room insert`() = runTest {
        val dao = RecordingDao()
        val result = SubscriptionRepository(dao).add(Subscription("  ", BillingCycle.MONTHLY, 0, Currency.JPY))
        assertTrue(result.isFailure)
        assertEquals(null, dao.inserted)
    }

    @Test
    fun `repository persists normalized values at save boundary`() = runTest {
        val dao = RecordingDao()
        val result = SubscriptionRepository(dao).add(
            Subscription("動画  ", BillingCycle.MONTHLY, 0, Currency.JPY, categoryName = "  "),
        )
        assertTrue(result.isSuccess)
        assertEquals("動画", dao.inserted?.service_name)
        assertEquals(null, dao.inserted?.category_name)
    }

    @Test
    fun `repository update validates and normalizes before Room update`() = runTest {
        val dao = RecordingDao().apply {
            existing = SubscriptionEntity("id", "旧", "MONTHLY", 100, "JPY", "旧分類", "ACTIVE", 10, 20)
        }
        val result = SubscriptionRepository(dao).update(
            Subscription("動画  ", BillingCycle.MONTHLY, 0, Currency.JPY, categoryName = "  ", id = "id"),
        )
        assertTrue(result.isSuccess)
        assertEquals("動画", dao.updated?.service_name)
        assertEquals(null, dao.updated?.category_name)
        assertEquals(10L, dao.updated?.created_at)
    }

    @Test
    fun `repository update rejects invalid input without calling Room`() = runTest {
        val dao = RecordingDao().apply {
            existing = SubscriptionEntity("id", "旧", "MONTHLY", 100, "JPY", null, "ACTIVE", 10, 20)
        }
        val result = SubscriptionRepository(dao).update(
            Subscription("動画", BillingCycle.MONTHLY, -1, Currency.JPY, id = "id"),
        )
        assertTrue(result.isFailure)
        assertEquals(null, dao.updated)
    }

    @Test
    fun `repository returns DAO exception as failure`() = runTest {
        val dao = RecordingDao().apply { insertException = IOException("database unavailable") }
        val result = SubscriptionRepository(dao).add(Subscription("動画", BillingCycle.MONTHLY, 0, Currency.JPY))
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IOException)
    }

    @Test
    fun `one malformed database row does not crash subscriptions flow`() = runTest {
        val dao = RecordingDao().apply {
            rows = listOf(
                SubscriptionEntity("550e8400-e29b-41d4-a716-446655440000", "動画", "MONTHLY", 0, "JPY", null, "ACTIVE", 1, 1),
                SubscriptionEntity("invalid", "壊れた行", "WEEKLY", 0, "JPY", null, "ACTIVE", 1, 1),
            )
        }
        val subscriptions = SubscriptionRepository(dao).subscriptions.first()
        assertEquals(listOf("550e8400-e29b-41d4-a716-446655440000"), subscriptions.map { it.id })
    }

    private class RecordingDao : SubscriptionDao {
        var inserted: SubscriptionEntity? = null
        var updated: SubscriptionEntity? = null
        var existing: SubscriptionEntity? = null
        var insertException: Exception? = null
        var rows: List<SubscriptionEntity> = emptyList()
        override fun observeAll(): Flow<List<SubscriptionEntity>> = flowOf(rows)
        override suspend fun findById(id: String): SubscriptionEntity? = existing
        override fun observeCategories(): Flow<List<String>> = emptyFlow()
        override suspend fun insert(subscription: SubscriptionEntity) {
            insertException?.let { throw it }
            inserted = subscription
        }
        override suspend fun update(subscription: SubscriptionEntity) { updated = subscription }
        override suspend fun delete(subscription: SubscriptionEntity) = Unit
    }
}
