package com.simplesubscriptionmanager.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.simplesubscriptionmanager.domain.BillingCycle
import com.simplesubscriptionmanager.domain.Currency
import com.simplesubscriptionmanager.domain.Subscription
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PersistenceIntegrationTest {
    private lateinit var database: AppDatabase

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java,
        ).addCallback(AppDatabase.initialDataCallback).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() = database.close()

    @Test
    fun subscriptionCrudPersistsNormalizedValuesAndCategories() = runBlocking {
        val repository = SubscriptionRepository(database)
        val addResult = repository.add(
            Subscription("動画  ", BillingCycle.MONTHLY, 0, Currency.JPY, categoryName = "z  "),
        )
        assertTrue(addResult.isSuccess)
        assertTrue(
            repository.add(
                Subscription("音楽", BillingCycle.MONTHLY, 100, Currency.JPY, categoryName = "a"),
            ).isSuccess,
        )
        assertTrue(
            repository.add(
                Subscription("読書", BillingCycle.MONTHLY, 100, Currency.JPY, categoryName = "z"),
            ).isSuccess,
        )
        val stored = database.subscriptionDao().observeAll().first().first { it.service_name == "動画" }
        assertTrue(stored.id.matches(Regex("[0-9a-f-]{36}")))
        assertEquals("動画", stored.service_name)
        assertEquals(0L, stored.amount)
        assertTrue(stored.created_at > 0)
        assertEquals(stored.created_at, stored.updated_at)
        assertEquals((INITIAL_CATEGORIES.map { it.name } + listOf("a", "z")).sorted(), repository.categories.first())

        val updateResult = repository.update(stored.toDomain().getOrThrow().copy(serviceName = "音楽  ", categoryName = "音楽"))
        assertTrue(updateResult.isSuccess)
        val updated = database.subscriptionDao().findById(stored.id)
        assertEquals("音楽", updated?.service_name)
        assertEquals(stored.created_at, updated?.created_at)
        assertTrue(updated?.updated_at ?: 0L >= stored.updated_at)

        repository.delete(updated!!.toDomain().getOrThrow())
        assertEquals(2, database.subscriptionDao().observeAll().first().size)
    }

    @Test
    fun malformedRowsAreIgnoredFromSubscriptionsAndCategoriesFlows() = runBlocking {
        database.openHelper.writableDatabase.execSQL(
            "INSERT INTO categories(id,name,color) VALUES('valid-category','有効分類','#42A5F5')",
        )
        database.openHelper.writableDatabase.execSQL(
            "INSERT INTO categories(id,name,color) VALUES('invalid-category',char(1),'#42A5F5')",
        )
        database.openHelper.writableDatabase.execSQL(
            "INSERT INTO subscriptions(id,service_name,billing_cycle,amount,currency,category_id,status,created_at,updated_at) VALUES('550e8400-e29b-41d4-a716-446655440000','有効','MONTHLY',0,'JPY','valid-category','ACTIVE',1,1)",
        )
        database.openHelper.writableDatabase.execSQL(
            "INSERT INTO subscriptions(id,service_name,billing_cycle,amount,currency,category_id,status,created_at,updated_at) VALUES('bad-id','不正ID','MONTHLY',0,'JPY','valid-category','ACTIVE',1,1)",
        )
        database.openHelper.writableDatabase.execSQL(
            "INSERT INTO subscriptions(id,service_name,billing_cycle,amount,currency,category_id,status,created_at,updated_at) VALUES('550e8400-e29b-41d4-a716-446655440001','不正カテゴリ','MONTHLY',0,'JPY','invalid-category','ACTIVE',1,1)",
        )
        val repository = SubscriptionRepository(database)
        assertEquals(listOf("550e8400-e29b-41d4-a716-446655440000"), repository.subscriptions.first().map { it.id })
        assertTrue(repository.categories.first().contains("有効分類"))
        assertTrue(!repository.categories.first().contains("\u0001"))
    }

    @Test
    fun presetReplacementIsAtomicAndInvalidInputKeepsOldSnapshot() = runBlocking {
        val dao = database.presetDao()
        val repository = PresetRepository(database)
        val old = PresetEntity("svc", "basic", "動画", "基本", "娯楽", 100, null, "JPY")
        assertTrue(repository.replaceSnapshot(1, listOf(old)).isSuccess)
        assertEquals(1L, dao.currentVersion())

        val duplicate = old.copy(service_name = "別表示名")
        assertTrue(repository.replaceSnapshot(2, listOf(old, duplicate)).isFailure)
        assertEquals(1L, dao.currentVersion())
        assertEquals(listOf(old), dao.observeAll().first())
    }
}
