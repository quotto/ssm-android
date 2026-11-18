package com.simplesubscriptionmanager.service

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.simplesubscriptionmanager.data.AppDatabase
import com.simplesubscriptionmanager.data.SharingCategorySnapshot
import com.simplesubscriptionmanager.data.SharingMemberSnapshot
import com.simplesubscriptionmanager.data.SharingRepository
import com.simplesubscriptionmanager.data.SharingRole
import com.simplesubscriptionmanager.data.SharingStateEntity
import com.simplesubscriptionmanager.data.SharingWorkspaceSnapshot
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SharingCoordinatorIntegrationTest {
    private lateinit var database: AppDatabase

    @Before
    fun setUp() {
        database =
            Room
                .inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext<Context>(),
                    AppDatabase::class.java,
                ).addCallback(AppDatabase.initialDataCallback)
                .allowMainThreadQueries()
                .build()
    }

    @After
    fun tearDown() = database.close()

    @Test
    fun coordinatorFetchesSnapshotAndAppliesItToRoomAtomically() =
        runBlocking {
            val workspaceId = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
            database.sharingDao().upsertState(
                SharingStateEntity(
                    workspace_id = workspaceId,
                    role = SharingRole.OWNER.name,
                    workspace_revision = 1,
                    lifecycle_state = "SHARED_OWNER",
                    self_membership_id = "00000000-0000-4000-8000-000000000001",
                ),
            )
            val categoryId = database.categoryDao().findByName("動画配信")!!.id
            val snapshot =
                SharingWorkspaceSnapshot(
                    id = workspaceId,
                    revision = 2,
                    role = SharingRole.OWNER,
                    selfMembershipId = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb",
                    members =
                        listOf(
                            SharingMemberSnapshot(
                                membershipId = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb",
                                role = SharingRole.OWNER,
                                label = "オーナー",
                            ),
                        ),
                    categories =
                        listOf(
                            SharingCategorySnapshot(
                                id = categoryId,
                                name = "動画配信",
                                color = "#EF5350",
                                revision = 2,
                                createdAt = 1_000,
                                updatedAt = 2_000,
                            ),
                        ),
                    subscriptions = emptyList(),
                )
            val api =
                object : com.simplesubscriptionmanager.network.SharingSnapshotApi {
                    override suspend fun getWorkspaceSnapshot(workspaceId: String?) = snapshot
                }

            val result = SharingCoordinator(api, SharingRepository(database)).synchronize()

            assertEquals(SharingSyncOutcome.SUCCESS, result.outcome)
            assertEquals(2L, database.sharingDao().getState()!!.workspace_revision)
            assertEquals(
                "オーナー",
                database
                    .sharingDao()
                    .getMembers()
                    .single()
                    .label,
            )
            assertEquals(
                2L,
                database
                    .categoryDao()
                    .findAllEntities()
                    .single()
                    .server_revision,
            )
            assertTrue(database.subscriptionDao().findAllEntities().isEmpty())
        }
}
