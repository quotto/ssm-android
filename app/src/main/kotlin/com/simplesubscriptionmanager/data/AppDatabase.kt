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
        private const val VIDEO_CATEGORY_ID = "978d58ca-2c53-4b90-864c-fac219ffb756"
        private const val AI_CATEGORY_ID = "9f366b86-c8b8-40de-8a46-d93483a4ac1b"

        internal val initialDataCallback = object : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                db.execSQL(
                    "INSERT INTO categories(id, name, color) VALUES(?, ?, ?)",
                    arrayOf(VIDEO_CATEGORY_ID, "動画配信", "#EF5350"),
                )
                db.execSQL(
                    "INSERT INTO categories(id, name, color) VALUES(?, ?, ?)",
                    arrayOf(AI_CATEGORY_ID, "AIアシスタント", "#9CCC65"),
                )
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
