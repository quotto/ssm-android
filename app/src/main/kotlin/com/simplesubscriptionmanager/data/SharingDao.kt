package com.simplesubscriptionmanager.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface SharingDao {
    @Query("SELECT * FROM sharing_state WHERE state_id = 1 LIMIT 1")
    suspend fun getState(): SharingStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertState(state: SharingStateEntity)

    @Query("DELETE FROM sharing_state")
    suspend fun deleteState()

    @Query("SELECT * FROM sharing_members ORDER BY membership_id")
    suspend fun getMembers(): List<SharingMemberEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMembers(members: List<SharingMemberEntity>)

    @Query("DELETE FROM sharing_members")
    suspend fun deleteMembers()

    @Query("SELECT * FROM sharing_operation WHERE operation_id = 1 LIMIT 1")
    suspend fun getOperation(): SharingOperationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOperation(operation: SharingOperationEntity)

    @Query("UPDATE sharing_operation SET workspace_id = :workspaceId, upload_id = :uploadId, expires_at = :expiresAt WHERE operation_id = 1")
    suspend fun updateStartUploadResponse(workspaceId: String, uploadId: String, expiresAt: Long): Int

    @Query("DELETE FROM sharing_operation")
    suspend fun deleteOperation()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertUploadCategories(rows: List<SharingUploadCategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertUploadSubscriptions(rows: List<SharingUploadSubscriptionEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertUploadChunks(rows: List<SharingUploadChunkEntity>)

    @Query("SELECT * FROM sharing_upload_categories ORDER BY id")
    suspend fun getUploadCategories(): List<SharingUploadCategoryEntity>

    @Query("SELECT * FROM sharing_upload_subscriptions ORDER BY id")
    suspend fun getUploadSubscriptions(): List<SharingUploadSubscriptionEntity>

    @Query("SELECT * FROM sharing_upload_chunks ORDER BY kind, chunk_index")
    suspend fun getUploadChunks(): List<SharingUploadChunkEntity>

    @Query("UPDATE sharing_upload_chunks SET state = :state WHERE kind = :kind AND chunk_index = :index")
    suspend fun updateUploadChunkState(kind: String, index: Int, state: String): Int

    @Query("DELETE FROM sharing_upload_categories")
    suspend fun deleteUploadCategories()

    @Query("DELETE FROM sharing_upload_subscriptions")
    suspend fun deleteUploadSubscriptions()

    @Query("DELETE FROM sharing_upload_chunks")
    suspend fun deleteUploadChunks()

    @androidx.room.Transaction
    suspend fun clearOperationAndUploads() {
        deleteOperation()
        deleteUploadCategories()
        deleteUploadSubscriptions()
        deleteUploadChunks()
    }
}
