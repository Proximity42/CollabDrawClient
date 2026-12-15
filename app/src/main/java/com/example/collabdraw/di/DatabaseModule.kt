package com.example.collabdraw.di

import android.content.Context
import androidx.room.Room
import com.example.collabdraw.data.local.AppDatabase
import com.example.collabdraw.data.local.CachedBoardDao
import com.example.collabdraw.data.local.CachedBoardObjectDao
import com.example.collabdraw.data.local.PendingOperationDao
import com.example.collabdraw.data.local.SessionDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context
    ): AppDatabase =
        Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            "collabdraw.db"
        ).build()

    @Provides
    fun provideCachedBoardDao(database: AppDatabase): CachedBoardDao =
        database.cachedBoardDao()

    @Provides
    fun provideCachedBoardObjectDao(database: AppDatabase): CachedBoardObjectDao =
        database.cachedBoardObjectDao()

    @Provides
    fun providePendingOperationDao(database: AppDatabase): PendingOperationDao =
        database.pendingOperationDao()

    @Provides
    fun provideSessionDao(database: AppDatabase): SessionDao =
        database.sessionDao()
}
