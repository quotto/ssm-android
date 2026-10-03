package com.simplesubscriptionmanager.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.simplesubscriptionmanager.domain.Category
import com.simplesubscriptionmanager.domain.validateCategory

@Entity(
    tableName = "categories",
    indices = [Index(value = ["name"], unique = true)],
)
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val color: String,
    val server_revision: Long? = null,
    val created_at: Long? = null,
    val updated_at: Long? = null,
)

fun CategoryEntity.toDomain(): Result<Category> =
    validateCategory(Category(id = id, name = name, color = color))

fun Category.toEntity(id: String = this.id): CategoryEntity =
    validateCategory(this).getOrElse { throw it }.let { validated ->
        CategoryEntity(id = id, name = validated.name, color = validated.color)
    }
