package com.example.collabdraw.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        CachedBoardEntity::class,
        CachedBoardObjectEntity::class,
        PendingOperationEntity::class,
        LocalBoardEntity::class,
        SessionEntity::class,
        AppSettingsEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun cachedBoardDao(): CachedBoardDao
    abstract fun cachedBoardObjectDao(): CachedBoardObjectDao
    abstract fun pendingOperationDao(): PendingOperationDao
    abstract fun localBoardDao(): LocalBoardDao
    abstract fun sessionDao(): SessionDao
    abstract fun appSettingsDao(): AppSettingsDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "collabdraw.db"
                ).build().also { INSTANCE = it }
            }
    }
}
