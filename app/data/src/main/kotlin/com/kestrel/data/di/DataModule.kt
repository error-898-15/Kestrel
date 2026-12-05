// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.kestrel.data.local.KestrelDatabase
import com.kestrel.data.local.LibraryDao
import com.kestrel.data.local.MangaExtensionDao
import com.kestrel.data.local.MangaLibraryDao
import com.kestrel.data.local.MangaRepoDao
import com.kestrel.data.local.PluginDao
import com.kestrel.data.local.RepoDao
import com.kestrel.data.notifications.SmartNotificationManagerImpl
import com.kestrel.data.preferences.AppPreferences
import com.kestrel.data.repository.CatalogRepositoryImpl
import com.kestrel.data.repository.ExtensionRepositoryImpl
import com.kestrel.data.repository.IptvRepositoryImpl
import com.kestrel.data.repository.LibraryRepositoryImpl
import com.kestrel.data.repository.MangaRepositoryImpl
import com.kestrel.data.repository.UniversalScraperRepositoryImpl
import com.kestrel.data.update.AppUpdateManagerImpl
import com.kestrel.domain.repository.AppUpdateRepository
import com.kestrel.domain.repository.CatalogRepository
import com.kestrel.domain.repository.ExtensionRepository
import com.kestrel.domain.repository.IptvRepository
import com.kestrel.domain.repository.LibraryRepository
import com.kestrel.domain.repository.MangaRepository
import com.kestrel.domain.repository.SettingsRepository
import com.kestrel.domain.repository.SmartNotificationRepository
import com.kestrel.domain.repository.UniversalScraperRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DataBindModule {
    @Binds
    @Singleton
    abstract fun bindExtensionRepository(impl: ExtensionRepositoryImpl): ExtensionRepository

    @Binds
    @Singleton
    abstract fun bindCatalogRepository(impl: CatalogRepositoryImpl): CatalogRepository

    @Binds
    @Singleton
    abstract fun bindLibraryRepository(impl: LibraryRepositoryImpl): LibraryRepository

    @Binds
    @Singleton
    abstract fun bindSettingsRepository(impl: AppPreferences): SettingsRepository

    @Binds
    @Singleton
    abstract fun bindMangaRepository(impl: MangaRepositoryImpl): MangaRepository

    @Binds
    @Singleton
    abstract fun bindAppUpdateRepository(impl: AppUpdateManagerImpl): AppUpdateRepository

    @Binds
    @Singleton
    abstract fun bindSmartNotificationRepository(impl: SmartNotificationManagerImpl): SmartNotificationRepository

    @Binds
    @Singleton
    abstract fun bindUniversalScraperRepository(impl: UniversalScraperRepositoryImpl): UniversalScraperRepository

    @Binds
    @Singleton
    abstract fun bindIptvRepository(impl: IptvRepositoryImpl): IptvRepository
}

@Module
@InstallIn(SingletonComponent::class)
object DataProvideModule {

    private val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE repositories ADD COLUMN iconUrl TEXT")
        }
    }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): KestrelDatabase =
        Room.databaseBuilder(context, KestrelDatabase::class.java, "kestrel.db")
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .addMigrations(MIGRATION_3_4)
            .fallbackToDestructiveMigration()
            .build()

    @Provides
    fun provideRepoDao(db: KestrelDatabase): RepoDao = db.repoDao()

    @Provides
    fun providePluginDao(db: KestrelDatabase): PluginDao = db.pluginDao()

    @Provides
    fun provideLibraryDao(db: KestrelDatabase): LibraryDao = db.libraryDao()

    @Provides
    fun provideMangaRepoDao(db: KestrelDatabase): MangaRepoDao = db.mangaRepoDao()

    @Provides
    fun provideMangaExtensionDao(db: KestrelDatabase): MangaExtensionDao = db.mangaExtensionDao()

    @Provides
    fun provideMangaLibraryDao(db: KestrelDatabase): MangaLibraryDao = db.mangaLibraryDao()
}
