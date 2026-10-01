package com.simplesubscriptionmanager.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.simplesubscriptionmanager.domain.BillingCycle
import com.simplesubscriptionmanager.domain.Category
import com.simplesubscriptionmanager.domain.Currency
import com.simplesubscriptionmanager.domain.Subscription
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

private val expectedInitialCategories = listOf(
    Triple("978d58ca-2c53-4b90-864c-fac219ffb756", "動画配信", "#EF5350"),
    Triple("2e6eb8c7-3e4d-4ef4-92cb-2014fa35c5d5", "音楽配信", "#EC407A"),
    Triple("fd57a7c8-1184-4ee2-b661-e55d3d0700c2", "ゲーム", "#AB47BC"),
    Triple("7f318d84-aede-4afb-9ed1-7bb2b58c43e5", "クラウドストレージ", "#5C6BC0"),
    Triple("a0c3edb4-121d-4ec0-b959-b3a37632ec59", "コミュニケーション", "#42A5F5"),
    Triple("57d44eac-e031-4394-a198-a42b2c1fd2f9", "電子書籍・オーディオブック", "#26C6DA"),
    Triple("982a18cf-30cf-4af5-9a6e-86db1d9f65bc", "教育", "#26A69A"),
    Triple("c84ff671-66dd-483b-a214-34ae047cfe22", "ニュース・雑誌", "#66BB6A"),
    Triple("13c69979-a4d4-4dc3-8dae-3e7b24d6ca22", "仕事・業務ツール", "#7E57C2"),
    Triple("5e0d01e8-2dbe-4c67-9a15-4d2f852a0aeb", "クリエイティブ制作", "#FFCA28"),
    Triple("9f366b86-c8b8-40de-8a46-d93483a4ac1b", "AIアシスタント", "#9CCC65"),
    Triple("cd243fcd-2ab6-4df1-8a7e-25cc3d1cb8e0", "セキュリティ・VPN", "#FFA726"),
    Triple("7db4e8c7-8f1d-4d0b-983a-862faa309b17", "健康・フィットネス", "#8D6E63"),
    Triple("a075bf9a-7b59-4ba6-a72d-bf1812537f3d", "ファイナンス", "#29B6F6"),
    Triple("5f6a52c6-8f4a-4900-a31c-0f02448d39c6", "開発者ツール", "#43A047"),
    Triple("df8ce960-f0e0-4c86-8fd4-9f1e1d07ee39", "その他", "#78909C"),
)

@RunWith(AndroidJUnit4::class)
class CategoryPersistenceIntegrationTest {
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
    fun initialDatabaseContainsSeedsExactlyOnceAcrossReopen() = runBlocking {
        database.close()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "category-seed-${UUID.randomUUID()}.db"
        fun open() = AppDatabase.builder(context, name).allowMainThreadQueries().build()

        try {
            database = open()
            assertEquals(expectedInitialCategories, INITIAL_CATEGORIES.map { Triple(it.id, it.name, it.color) })
            assertEquals(expectedInitialCategories.toSet(), database.categoryDao().observeAll().first().map { Triple(it.id, it.name, it.color) }.toSet())
            database.close()

            database = open()
            assertEquals(16, database.categoryDao().observeAll().first().size)
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun duplicateNameIsRejectedButDuplicateColorAndCaseDistinctNameAreAllowed() = runBlocking {
        val repository = CategoryRepository(database.categoryDao())

        assertTrue(repository.add(Category(name = "仕事", color = "#42A5F5")).isSuccess)
        assertTrue(repository.add(Category(name = "仕事", color = "#EF5350")).isFailure)
        assertTrue(repository.add(Category(name = "仕事  ", color = "#EF5350")).isFailure)
        assertTrue(repository.add(Category(name = "仕事用", color = "#42A5F5")).isSuccess)
        assertTrue(repository.add(Category(name = "仕事", color = "#42A5F5")).isFailure)
        assertTrue(repository.add(Category(name = "仕事", color = "#42a5f5")).isFailure)
        assertTrue(repository.add(Category(name = "仕事", color = "#123456")).isFailure)
        assertTrue(repository.add(Category(name = "WORK", color = "#42A5F5")).isSuccess)
        val lowerCase = repository.add(Category(name = "work", color = "#42A5F5")).getOrThrow()
        assertTrue(repository.update(lowerCase.copy(name = "WORK")).isFailure)
        assertTrue(repository.add(Category(name = "é", color = "#42A5F5")).isSuccess)
        assertTrue(repository.add(Category(name = "e\u0301", color = "#42A5F5")).isSuccess)
    }

    @Test
    fun updateAndDeleteMissingCategoryReturnFailure() = runBlocking {
        val repository = CategoryRepository(database.categoryDao())
        val missing = Category(id = "missing", name = "存在しない", color = "#42A5F5")

        assertTrue(repository.update(missing).isFailure)
        assertTrue(repository.delete(missing).isFailure)
    }

    @Test
    fun joinedSubscriptionReflectsCategoryEditWithoutSubscriptionRewrite() = runBlocking {
        val categories = CategoryRepository(database.categoryDao())
        val category = categories.add(Category(name = "仕事", color = "#42A5F5")).getOrThrow()
        val subscriptions = SubscriptionRepository(database)
        assertTrue(
            subscriptions.add(
                Subscription("IDE", BillingCycle.MONTHLY, 1_000, Currency.JPY, categoryId = category.id),
            ).isSuccess,
        )
        val before = subscriptions.subscriptions.first().single()
        val storedBefore = database.subscriptionDao().findById(before.id)

        assertTrue(categories.update(category.copy(name = "開発", color = "#26A69A")).isSuccess)

        val after = subscriptions.subscriptions.first().single()
        assertEquals(before.id, after.id)
        assertEquals("開発", after.categoryName)
        assertEquals("#26A69A", after.categoryColor)
        assertEquals(storedBefore, database.subscriptionDao().findById(before.id))
    }

    @Test
    fun deletingCategorySetsForeignKeyToNullAndKeepsSubscription() = runBlocking {
        val categories = CategoryRepository(database.categoryDao())
        val category = categories.add(Category(name = "仕事", color = "#42A5F5")).getOrThrow()
        val subscriptions = SubscriptionRepository(database)
        assertTrue(
            subscriptions.add(
                Subscription("IDE", BillingCycle.MONTHLY, 1_000, Currency.JPY, categoryId = category.id),
            ).isSuccess,
        )

        assertTrue(categories.delete(category).isSuccess)

        val remaining = subscriptions.subscriptions.first().single()
        assertNull(remaining.categoryId)
        assertNull(remaining.categoryName)
        assertNull(remaining.categoryColor)
    }

    @Test
    fun findOrCreateAndSubscriptionInsertRollBackTogetherWhenInsertFails() = runBlocking {
        val duplicateId = "550e8400-e29b-41d4-a716-446655440000"
        val subscriptions = SubscriptionRepository(database, idGenerator = { duplicateId })
        assertTrue(subscriptions.add(Subscription("既存", BillingCycle.MONTHLY, 100, Currency.JPY)).isSuccess)

        val failed = subscriptions.addWithCategory(
            Subscription("失敗", BillingCycle.MONTHLY, 200, Currency.JPY),
            Category(name = "rollback対象", color = "#42A5F5"),
        )

        assertTrue(failed.isFailure)
        assertNull(database.categoryDao().findByName("rollback対象"))
        assertEquals(listOf("既存"), subscriptions.subscriptions.first().map { it.serviceName })
    }

    @Test
    fun findOrCreateReusesExactNameWithoutChangingExistingColor() = runBlocking {
        val subscriptions = SubscriptionRepository(database)
        assertTrue(
            subscriptions.addWithCategory(
                Subscription("最初", BillingCycle.MONTHLY, 100, Currency.JPY),
                Category(name = "仕事", color = "#42A5F5"),
            ).isSuccess,
        )
        assertTrue(
            subscriptions.addWithCategory(
                Subscription("次", BillingCycle.MONTHLY, 200, Currency.JPY),
                Category(name = "仕事", color = "#EF5350"),
            ).isSuccess,
        )

        val categories = database.categoryDao().observeAll().first().filter { it.name == "仕事" }
        assertEquals(1, categories.size)
        assertEquals("#42A5F5", categories.single().color)
        assertEquals(2, subscriptions.subscriptions.first().count { it.categoryId == categories.single().id })
    }

    @Test
    fun concurrentFindOrCreateReusesOneExactNameCategory() = runBlocking {
        val start = CompletableDeferred<Unit>()
        val first = async(Dispatchers.Default) {
            start.await()
            SubscriptionRepository(database).addWithCategory(
                Subscription("最初", BillingCycle.MONTHLY, 100, Currency.JPY),
                Category(name = "並行カテゴリ", color = "#42A5F5"),
            )
        }
        val second = async(Dispatchers.Default) {
            start.await()
            SubscriptionRepository(database).addWithCategory(
                Subscription("次", BillingCycle.MONTHLY, 200, Currency.JPY),
                Category(name = "並行カテゴリ", color = "#EF5350"),
            )
        }

        start.complete(Unit)

        assertTrue(first.await().isSuccess)
        assertTrue(second.await().isSuccess)
        val categories = database.categoryDao().observeAll().first().filter { it.name == "並行カテゴリ" }
        assertEquals(1, categories.size)
        assertEquals(2, SubscriptionRepository(database).subscriptions.first().count { it.categoryId == categories.single().id })
    }

    @Test
    fun activeSubscriptionFlowReemitsWhenJoinedCategoryChanges() = runBlocking {
        val categories = CategoryRepository(database.categoryDao())
        val category = categories.add(Category(name = "変更前", color = "#42A5F5")).getOrThrow()
        val subscriptions = SubscriptionRepository(database)
        assertTrue(
            subscriptions.add(
                Subscription("IDE", BillingCycle.MONTHLY, 1_000, Currency.JPY, categoryId = category.id),
            ).isSuccess,
        )
        val firstEmission = CompletableDeferred<Unit>()
        val collector = async {
            subscriptions.subscriptions
                .onEach { firstEmission.complete(Unit) }
                .take(2)
                .toList()
        }
        firstEmission.await()

        assertTrue(categories.update(category.copy(name = "変更後", color = "#26A69A")).isSuccess)

        val emissions = collector.await()
        assertEquals(listOf("変更前", "変更後"), emissions.map { it.single().categoryName })
        assertEquals(listOf("#42A5F5", "#26A69A"), emissions.map { it.single().categoryColor })
    }

    @Test
    fun updateFailureRollsBackCategoryCreationAndKeepsSubscription() = runBlocking {
        val subscriptions = SubscriptionRepository(database)
        assertTrue(subscriptions.add(Subscription("既存", BillingCycle.MONTHLY, 100, Currency.JPY)).isSuccess)
        val existing = subscriptions.subscriptions.first().single()
        database.openHelper.writableDatabase.execSQL(
            """CREATE TRIGGER delete_subscription_before_update
                BEFORE UPDATE ON subscriptions
                BEGIN
                    DELETE FROM subscriptions WHERE id = OLD.id;
                END""",
        )

        val result = subscriptions.update(existing.copy(categoryName = "rollback更新"))

        assertTrue(result.isFailure)
        assertNull(database.categoryDao().findByName("rollback更新"))
        assertEquals(listOf("既存"), subscriptions.subscriptions.first().map { it.serviceName })
    }

}
