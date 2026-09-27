package com.simplesubscriptionmanager.data

import androidx.room.Entity
import androidx.room.Index

@Entity(tableName = "sharing_state")
data class SharingStateEntity(
    @androidx.room.PrimaryKey val state_id: Int = 1,
    val workspace_id: String,
    val role: String,
    val workspace_revision: Long,
    val lifecycle_state: String,
    val self_membership_id: String,
    val last_sync_succeeded_at: Long? = null,
)

@Entity(tableName = "sharing_members")
data class SharingMemberEntity(
    @androidx.room.PrimaryKey val membership_id: String,
    val role: String,
    val label: String?,
)

@Entity(tableName = "sharing_operation")
data class SharingOperationEntity(
    @androidx.room.PrimaryKey val operation_id: Int = 1,
    val operation_type: String,
    val create_mutation_id: String? = null,
    val workspace_id: String? = null,
    val upload_id: String? = null,
    val expires_at: Long? = null,
    val checksum: String? = null,
    val category_chunk_count: Int? = null,
    val subscription_chunk_count: Int? = null,
    val activate_mutation_id: String? = null,
    val expected_workspace_revision: Long? = null,
    val delete_mutation_id: String? = null,
    val target_item_id: String? = null,
    val item_mutation_id: String? = null,
    val expected_item_revision: Long? = null,
    val request_body: String? = null,
    val created_at: Long,
)

@Entity(tableName = "sharing_upload_categories")
data class SharingUploadCategoryEntity(
    @androidx.room.PrimaryKey val id: String,
    val name: String,
    val color: String,
    val server_revision: Long? = null,
    val created_at: Long? = null,
    val updated_at: Long? = null,
)

@Entity(tableName = "sharing_upload_subscriptions", indices = [Index("category_id")])
data class SharingUploadSubscriptionEntity(
    @androidx.room.PrimaryKey val id: String,
    val service_name: String,
    val billing_cycle: String,
    val amount: Long,
    val currency: String,
    val category_id: String?,
    val status: String,
    val created_at: Long,
    val updated_at: Long,
    val server_revision: Long? = null,
)

@Entity(
    tableName = "sharing_upload_chunks",
    primaryKeys = ["kind", "chunk_index"],
)
data class SharingUploadChunkEntity(
    val kind: String,
    val chunk_index: Int,
    val mutation_id: String,
    val state: String,
)
