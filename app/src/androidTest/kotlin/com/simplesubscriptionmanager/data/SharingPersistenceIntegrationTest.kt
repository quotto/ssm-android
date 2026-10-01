package com.simplesubscriptionmanager.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.simplesubscriptionmanager.domain.BillingCycle
import com.simplesubscriptionmanager.domain.Category
import com.simplesubscriptionmanager.domain.Currency
import com.simplesubscriptionmanager.domain.Status
import com.simplesubscriptionmanager.domain.Subscription
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class SharingPersistenceIntegrationTest {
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
    fun snapshotApplyIsAtomicAndRollbackKeepsPreviousData() = runBlocking {
        assertTrue(SubscriptionRepository(database).add(
            Subscription("旧登録", BillingCycle.MONTHLY, 100, Currency.JPY),
        ).isSuccess)
        val categoryId = database.categoryDao().findByName("動画配信")!!.id
        val repository = SharingRepository(database)
        val good = SharingWorkspaceSnapshot(
            id = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
            revision = 2,
            role = SharingRole.OWNER,
            selfMembershipId = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb",
            members = listOf(SharingMemberSnapshot("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb", SharingRole.OWNER, "オーナー")),
            categories = listOf(SharingCategorySnapshot(categoryId, "動画配信", "#EF5350", createdAt = 1_000, updatedAt = 2_000)),
            subscriptions = listOf(
                SharingSubscriptionSnapshot(
                    id = "22222222-2222-4222-8222-222222222222",
                    serviceName = "共有登録",
                    billingCycle = BillingCycle.MONTHLY,
                    amount = 980,
                    currency = Currency.JPY,
                    categoryId = categoryId,
                    status = Status.ACTIVE,
                    createdAt = 1_000,
                    updatedAt = 2_000,
                ),
            ),
        )
        assertTrue(repository.applySnapshot(good).isSuccess)
        assertEquals("共有登録", database.subscriptionDao().findAllEntities().single().service_name)
        assertEquals("オーナー", database.sharingDao().getMembers().single().label)
        assertEquals(good.selfMembershipId, repository.currentState()?.self_membership_id)

        assertTrue(repository.applySnapshot(good.copy(selfMembershipId = "cccccccc-cccc-4ccc-8ccc-cccccccccccc")).isFailure)
        assertEquals(good.selfMembershipId, repository.currentState()?.self_membership_id)

        val invalid = good.copy(
            subscriptions = listOf(good.subscriptions.single().copy(categoryId = "33333333-3333-4333-8333-333333333333")),
        )
        assertTrue(repository.applySnapshot(invalid).isFailure)
        assertEquals("共有登録", database.subscriptionDao().findAllEntities().single().service_name)
        assertEquals(1L, database.subscriptionDao().findAllEntities().single().server_revision)
    }

    @Test
    fun olderSnapshotCannotOverwriteNewerStateOrCompletePendingCrud() = runBlocking {
        val repository = SharingRepository(database) { "11111111-1111-4111-8111-111111111111" }
        val base = SharingWorkspaceSnapshot(
            id = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
            revision = 3,
            role = SharingRole.OWNER,
            selfMembershipId = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb",
            members = listOf(SharingMemberSnapshot("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb", SharingRole.OWNER)),
            categories = emptyList(),
            subscriptions = listOf(
                SharingSubscriptionSnapshot(
                    id = "cccccccc-cccc-4ccc-8ccc-cccccccccccc",
                    serviceName = "最新版", billingCycle = BillingCycle.MONTHLY, amount = 100,
                    currency = Currency.JPY, revision = 3, createdAt = 1, updatedAt = 3,
                ),
            ),
        )
        assertTrue(repository.applySnapshot(base).isSuccess)

        val older = base.copy(
            revision = 2,
            subscriptions = listOf(base.subscriptions.single().copy(serviceName = "旧版", revision = 2, updatedAt = 2)),
        )
        assertTrue(repository.applySnapshot(older).isSuccess)
        assertEquals("最新版", database.subscriptionDao().findAllEntities().single().service_name)
        assertEquals(3L, repository.currentState()?.workspace_revision)

        assertTrue(repository.beginCrudOperation(
            SharingOperationType.CRUD_SUBSCRIPTION_UPDATE,
            base.subscriptions.single().id,
            3,
            "{}",
        ).isSuccess)
        assertTrue(repository.applySnapshot(older, completedOperation = true).isFailure)
        assertNotNull(repository.pendingCrudOperation())
        assertEquals("最新版", database.subscriptionDao().findAllEntities().single().service_name)
    }

    @Test
    fun explicitRevocationResetsOnlySharedDataAndRestoresInitialCategories() = runBlocking {
        val repository = SharingRepository(database)
        database.presetWriteDao().replaceSnapshot(42, listOf(PresetEntity(
            "service", "plan", "サービス", "プラン", "カテゴリ", 100, null, Currency.JPY.name,
        )))
        val shared = SharingWorkspaceSnapshot(
            id = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa", revision = 3, role = SharingRole.MEMBER,
            selfMembershipId = "cccccccc-cccc-4ccc-8ccc-cccccccccccc",
            members = listOf(
                SharingMemberSnapshot("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb", SharingRole.OWNER),
                SharingMemberSnapshot("cccccccc-cccc-4ccc-8ccc-cccccccccccc", SharingRole.MEMBER),
            ),
            categories = listOf(SharingCategorySnapshot("dddddddd-dddd-4ddd-8ddd-dddddddddddd", "共有", "#42A5F5", 1, 1, 1)),
            subscriptions = listOf(SharingSubscriptionSnapshot(
                "eeeeeeee-eeee-4eee-8eee-eeeeeeeeeeee", "共有登録", BillingCycle.MONTHLY, 100,
                Currency.JPY, "dddddddd-dddd-4ddd-8ddd-dddddddddddd", Status.ACTIVE, 1, 1, 1,
            )),
        )
        assertTrue(repository.applySnapshot(shared).isSuccess)

        assertTrue(repository.resetSharedDataAfterRevocation().isSuccess)

        assertNull(repository.currentState())
        assertTrue(database.subscriptionDao().findAllEntities().isEmpty())
        assertEquals(
            INITIAL_CATEGORIES.map { Triple(it.id, it.name, it.color) }.toSet(),
            database.categoryDao().findAllEntities().map { Triple(it.id, it.name, it.color) }.toSet(),
        )
        assertEquals(42L, database.presetDao().currentVersion())
        assertEquals("サービス", database.presetDao().search("サービス").single().service_name)
    }

    @Test
    fun ownerCloudDeleteKeepsLocalItemsAndOnlyRemovesSharingMetadata() = runBlocking {
        val repository = SharingRepository(database)
        val snapshot = SharingWorkspaceSnapshot(
            id = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa", revision = 3, role = SharingRole.OWNER,
            selfMembershipId = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb",
            members = listOf(SharingMemberSnapshot("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb", SharingRole.OWNER)),
            categories = listOf(SharingCategorySnapshot(
                "dddddddd-dddd-4ddd-8ddd-dddddddddddd", "保持カテゴリ", "#42A5F5", 1, 1, 1,
            )),
            subscriptions = listOf(SharingSubscriptionSnapshot(
                "eeeeeeee-eeee-4eee-8eee-eeeeeeeeeeee", "保持対象", BillingCycle.MONTHLY, 100,
                Currency.JPY, "dddddddd-dddd-4ddd-8ddd-dddddddddddd", Status.ACTIVE, 1, 1, 1,
            )),
        )
        assertTrue(repository.applySnapshot(snapshot).isSuccess)
        assertTrue(repository.beginLifecycleOperation(SharingOperationType.CLOUD_DELETE.name, null, 3).isSuccess)

        assertTrue(repository.returnOwnerToLocalOnly().isSuccess)

        assertNull(repository.currentState())
        assertNull(repository.pendingLifecycleOperation())
        val kept = database.subscriptionDao().findAllEntities().single()
        assertEquals("保持対象", kept.service_name)
        assertNull(kept.server_revision)
        assertNull(database.categoryDao().findByName("保持カテゴリ")!!.server_revision)
    }

    @Test
    fun validSnapshotWriteFailureRollsBackAllTablesAndPendingOperation() = runBlocking {
        val oldCategory = database.categoryDao().findByName("動画配信")!!
        assertTrue(SubscriptionRepository(database).add(
            Subscription("旧登録", BillingCycle.MONTHLY, 100, Currency.JPY, categoryId = oldCategory.id),
        ).isSuccess)
        database.sharingDao().upsertState(
            SharingStateEntity(
                workspace_id = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
                role = SharingRole.OWNER.name,
                workspace_revision = 4,
                lifecycle_state = SharingLifecycleState.SHARED_OWNER.name, self_membership_id = "00000000-0000-4000-8000-000000000001",
            ),
        )
        database.sharingDao().upsertOperation(
            SharingOperationEntity(
                operation_type = SharingOperationType.JOIN.name,
                created_at = 1,
            ),
        )
        database.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_snapshot_category BEFORE INSERT ON categories WHEN NEW.name = '書込失敗' BEGIN SELECT RAISE(ABORT, 'forced rollback'); END",
        )
        val snapshot = SharingWorkspaceSnapshot(
            id = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb",
            revision = 5,
            role = SharingRole.MEMBER,
            selfMembershipId = "dddddddd-dddd-4ddd-8ddd-dddddddddddd",
            members = listOf(
                SharingMemberSnapshot("cccccccc-cccc-4ccc-8ccc-cccccccccccc", SharingRole.OWNER, "オーナー"),
                SharingMemberSnapshot("dddddddd-dddd-4ddd-8ddd-dddddddddddd", SharingRole.MEMBER, "参加者"),
            ),
            categories = listOf(
                SharingCategorySnapshot(
                    id = "eeeeeeee-eeee-4eee-8eee-eeeeeeeeeeee",
                    name = "書込失敗",
                    color = "#42A5F5",
                    createdAt = 10,
                    updatedAt = 20,
                ),
            ),
            subscriptions = listOf(
                SharingSubscriptionSnapshot(
                    id = "ffffffff-ffff-4fff-8fff-ffffffffffff",
                    serviceName = "新登録",
                    billingCycle = BillingCycle.MONTHLY,
                    amount = 100,
                    currency = Currency.JPY,
                    categoryId = "eeeeeeee-eeee-4eee-8eee-eeeeeeeeeeee",
                    status = Status.ACTIVE,
                    createdAt = 10,
                    updatedAt = 20,
                ),
            ),
        )
        assertTrue(SharingRepository(database).applySnapshot(snapshot).isFailure)
        assertEquals("旧登録", database.subscriptionDao().findAllEntities().single().service_name)
        assertEquals("動画配信", database.categoryDao().findAllEntities().single { it.id == oldCategory.id }.name)
        assertEquals(4L, database.sharingDao().getState()!!.workspace_revision)
        assertEquals(SharingOperationType.JOIN.name, database.sharingDao().getOperation()!!.operation_type)
    }

    @Test
    fun startUploadStoresFixedSnapshotAndChunkPlan() = runBlocking {
        val category = CategoryRepository(database.categoryDao()).add(Category("共有", "#42A5F5")).getOrThrow()
        assertTrue(SubscriptionRepository(database).addWithCategory(
            Subscription("固定", BillingCycle.MONTHLY, 100, Currency.JPY, categoryId = category.id),
            category,
        ).isSuccess)
        val repository = SharingRepository(database)
        val operation = repository.beginStartUpload(
            createMutationId = "11111111-1111-4111-8111-111111111111",
        ).getOrThrow()
        assertEquals(SharingOperationType.START_UPLOAD.name, operation.operation_type)
        assertNull(operation.upload_id)
        assertEquals(1, operation.category_chunk_count)
        assertEquals(1, operation.subscription_chunk_count)
        assertEquals(2, repository.uploadChunks().size)
        assertNotNull(operation.activate_mutation_id)
        assertNotNull(operation.checksum)
        assertNull(repository.currentState())
        assertTrue(repository.markUploadChunk(SharingUploadKind.CATEGORY.name, 0, SharingUploadChunkState.ACCEPTED).isSuccess)
        assertEquals(SharingUploadChunkState.ACCEPTED.name, SharingRepository(database).uploadChunks().first { it.kind == SharingUploadKind.CATEGORY.name }.state)
        assertTrue(
            repository.recordStartUploadResponse(
                "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
                "22222222-2222-4222-8222-222222222222",
                1_790_000_000_000,
            ).isSuccess,
        )
        val updatedOperation = repository.pendingOperation()!!
        assertEquals("22222222-2222-4222-8222-222222222222", updatedOperation.upload_id)
        assertEquals(1_790_000_000_000, updatedOperation.expires_at)
        assertTrue(repository.clearExpiredStartUpload(operation.create_mutation_id!!).isSuccess)
        assertNull(repository.pendingOperation())
        assertTrue(repository.uploadChunks().isEmpty())
        assertTrue(database.subscriptionDao().findAllEntities().any { it.service_name == "固定" })
    }

    @Test
    fun joinRecoveryPersistsMutationWithoutTokenAndSnapshotApplyClearsOperation() = runBlocking {
        val repository = SharingRepository(database) { "11111111-1111-4111-8111-111111111111" }
        val operation = repository.beginJoin().getOrThrow()
        assertEquals(SharingOperationType.JOIN.name, operation.operation_type)
        assertEquals("11111111-1111-4111-8111-111111111111", operation.item_mutation_id)
        assertNull(operation.request_body)

        val snapshot = SharingWorkspaceSnapshot(
            id = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
            revision = 1,
            role = SharingRole.MEMBER,
            selfMembershipId = "cccccccc-cccc-4ccc-8ccc-cccccccccccc",
            members = listOf(
                SharingMemberSnapshot("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb", SharingRole.OWNER, "所有者"),
                SharingMemberSnapshot("cccccccc-cccc-4ccc-8ccc-cccccccccccc", SharingRole.MEMBER, "家族"),
            ),
            categories = emptyList(),
            subscriptions = emptyList(),
        )
        assertTrue(repository.applySnapshot(snapshot, completedOperation = true).isSuccess)
        assertNull(repository.pendingJoinOperation())
        assertEquals(SharingRole.MEMBER.name, repository.currentState()?.role)
    }

    @Test
    fun localRepositoriesEnforceLimitsAndAllowAddAfterDelete() = runBlocking {
        val categoryDao = database.categoryDao()
        val existingCategories = categoryDao.findAllEntities()
        categoryDao.insertAll((existingCategories.size until MAX_SHARED_CATEGORIES).map { index ->
            CategoryEntity(UUID.randomUUID().toString(), "カテゴリ$index", "#42A5F5")
        })
        val categories = CategoryRepository(categoryDao)
        assertTrue(categories.add(Category("上限超過", "#42A5F5")).isFailure)
        val removableCategory = categoryDao.findByName("カテゴリ${existingCategories.size}")!!
        assertEquals(1, categoryDao.delete(removableCategory))
        assertTrue(categories.add(Category("上限内", "#42A5F5")).isSuccess)
        val categoryLimitRepository = SubscriptionRepository(database)
        assertTrue(categoryLimitRepository.add(
            Subscription("カテゴリ上限確認", BillingCycle.MONTHLY, 0, Currency.JPY),
        ).isSuccess)
        val categoryLimitSubscription = database.subscriptionDao().findAllEntities().single { it.service_name == "カテゴリ上限確認" }
            .toDomain().getOrThrow()
        assertTrue(
            SubscriptionRepository(database).updateWithCategory(
                categoryLimitSubscription,
                Category("更新時の新規カテゴリ", "#42A5F5"),
            ).isFailure,
        )

        val subscriptionDao = database.subscriptionDao()
        subscriptionDao.deleteAll()
        subscriptionDao.insertAll((0 until MAX_SHARED_SUBSCRIPTIONS).map { index ->
            SubscriptionEntity(
                id = UUID.randomUUID().toString(),
                service_name = "登録$index",
                billing_cycle = BillingCycle.MONTHLY.name,
                amount = 0,
                currency = Currency.JPY.name,
                category_id = null,
                status = Status.ACTIVE.name,
                created_at = index.toLong(),
                updated_at = index.toLong(),
            )
        })
        val subscriptions = SubscriptionRepository(database)
        assertTrue(subscriptions.add(Subscription("上限超過", BillingCycle.MONTHLY, 0, Currency.JPY)).isFailure)
        val removableSubscription = subscriptionDao.findAllEntities().first()
        subscriptionDao.delete(removableSubscription)
        assertTrue(subscriptions.add(Subscription("上限内", BillingCycle.MONTHLY, 0, Currency.JPY)).isSuccess)
    }

    @Test
    fun concurrentSubscriptionAddsCannotExceedTheLimit() = runBlocking {
        val subscriptionDao = database.subscriptionDao()
        subscriptionDao.insertAll((0 until MAX_SHARED_SUBSCRIPTIONS - 1).map { index ->
            SubscriptionEntity(
                id = UUID.randomUUID().toString(),
                service_name = "既存$index",
                billing_cycle = BillingCycle.MONTHLY.name,
                amount = 0,
                currency = Currency.JPY.name,
                category_id = null,
                status = Status.ACTIVE.name,
                created_at = index.toLong(),
                updated_at = index.toLong(),
            )
        })
        val repository = SubscriptionRepository(database)
        val results = coroutineScope {
            listOf(
                async(Dispatchers.Default) { repository.add(Subscription("同時A", BillingCycle.MONTHLY, 0, Currency.JPY)) },
                async(Dispatchers.Default) { repository.add(Subscription("同時B", BillingCycle.MONTHLY, 0, Currency.JPY)) },
            ).map { it.await() }
        }
        assertEquals(1, results.count { it.isSuccess })
        assertEquals(1, results.count { it.isFailure })
        assertEquals(MAX_SHARED_SUBSCRIPTIONS, subscriptionDao.count())
    }

    @Test
    fun crudOperationIsPersistedBeforeSendAndClearedOnlyWithSnapshot() = runBlocking {
        val repository = SharingRepository(database) { "00000000-0000-4000-8000-000000000020" }
        val snapshot = SharingWorkspaceSnapshot(
            id = "00000000-0000-4000-8000-000000000010",
            revision = 3,
            role = SharingRole.OWNER,
            selfMembershipId = "00000000-0000-4000-8000-000000000011",
            members = listOf(SharingMemberSnapshot("00000000-0000-4000-8000-000000000011", SharingRole.OWNER)),
            categories = listOf(SharingCategorySnapshot("00000000-0000-4000-8000-000000000030", "Food", "#EF5350", 2, 1, 2)),
            subscriptions = emptyList(),
        )
        assertTrue(repository.applySnapshot(snapshot).isSuccess)

        val body = "{\"expectedRevision\":2,\"name\":\"Meals\",\"color\":\"#EF5350\"}"
        val operation = repository.beginCrudOperation(
            SharingOperationType.CRUD_CATEGORY_UPDATE,
            "00000000-0000-4000-8000-000000000030",
            2,
            body,
        ).getOrThrow()
        assertEquals(body, operation.request_body)
        assertEquals(2L, operation.expected_item_revision)
        assertEquals("00000000-0000-4000-8000-000000000020", operation.item_mutation_id)
        assertEquals(operation, repository.pendingCrudOperation())

        val updated = snapshot.copy(
            revision = 4,
            categories = listOf(snapshot.categories.single().copy(name = "Meals", revision = 3, updatedAt = 3)),
        )
        assertTrue(repository.applySnapshot(updated, completedOperation = true).isSuccess)
        assertNull(repository.pendingCrudOperation())
        assertEquals("Meals", repository.currentCategorySnapshot("00000000-0000-4000-8000-000000000030")?.name)
    }
}
