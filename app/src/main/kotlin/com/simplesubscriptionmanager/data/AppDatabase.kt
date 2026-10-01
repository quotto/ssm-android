package com.simplesubscriptionmanager.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        SubscriptionEntity::class,
        CategoryEntity::class,
        PresetEntity::class,
        PresetSyncStateEntity::class,
        SharingStateEntity::class,
        SharingMemberEntity::class,
        SharingOperationEntity::class,
        SharingUploadCategoryEntity::class,
        SharingUploadSubscriptionEntity::class,
        SharingUploadChunkEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun subscriptionDao(): SubscriptionDao
    abstract fun categoryDao(): CategoryDao
    abstract fun presetDao(): PresetDao
    internal abstract fun presetWriteDao(): PresetWriteDao
    abstract fun sharingDao(): SharingDao

    companion object {
        internal val initialDataCallback = object : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                INITIAL_CATEGORIES.forEach { category ->
                    db.execSQL(
                        "INSERT INTO categories(id, name, color) VALUES(?, ?, ?)",
                        arrayOf(category.id, category.name, category.color),
                    )
                }
            }
        }

        @Volatile private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: builder(context, "subscription_manager.db").build()
                .also { instance = it }
        }

        internal fun builder(context: Context, name: String) =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, name)
                .addCallback(initialDataCallback)
    }
}
