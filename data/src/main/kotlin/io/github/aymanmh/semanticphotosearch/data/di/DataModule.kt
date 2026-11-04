/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.aymanmh.semanticphotosearch.data.catalog.MediaStorePhotoCatalog
import io.github.aymanmh.semanticphotosearch.data.db.IndexFailureDao
import io.github.aymanmh.semanticphotosearch.data.db.IndexMetadataDao
import io.github.aymanmh.semanticphotosearch.data.db.PhotoIndexDatabase
import io.github.aymanmh.semanticphotosearch.data.db.PhotoVectorDao
import io.github.aymanmh.semanticphotosearch.data.db.SearchHistoryDao
import io.github.aymanmh.semanticphotosearch.data.db.VideoFrameDao
import io.github.aymanmh.semanticphotosearch.data.db.VideoItemDao
import io.github.aymanmh.semanticphotosearch.data.engine.ModelEngineImpl
import io.github.aymanmh.semanticphotosearch.data.index.AndroidIndexDiagnostics
import io.github.aymanmh.semanticphotosearch.data.index.ChargingStateImpl
import io.github.aymanmh.semanticphotosearch.data.index.FailureLogImpl
import io.github.aymanmh.semanticphotosearch.data.index.IndexDiagnostics
import io.github.aymanmh.semanticphotosearch.data.index.IndexStageStats
import io.github.aymanmh.semanticphotosearch.data.index.IndexingCoordinator
import io.github.aymanmh.semanticphotosearch.data.index.IndexingRunner
import io.github.aymanmh.semanticphotosearch.data.index.PauseConditionsImpl
import io.github.aymanmh.semanticphotosearch.data.index.RunIndexingRunner
import io.github.aymanmh.semanticphotosearch.data.index.SearchHistoryImpl
import io.github.aymanmh.semanticphotosearch.data.index.VectorIndexImpl
import io.github.aymanmh.semanticphotosearch.data.media.MediaDetailsSource
import io.github.aymanmh.semanticphotosearch.data.media.MediaDetailsSourceImpl
import io.github.aymanmh.semanticphotosearch.data.model.ModelFilesImpl
import io.github.aymanmh.semanticphotosearch.data.search.ScoringConfigProviderImpl
import io.github.aymanmh.semanticphotosearch.data.search.SearchCache
import io.github.aymanmh.semanticphotosearch.data.settings.IndexRunStoreImpl
import io.github.aymanmh.semanticphotosearch.data.settings.ModelDownloadPrefsImpl
import io.github.aymanmh.semanticphotosearch.data.settings.SettingsRepositoryImpl
import io.github.aymanmh.semanticphotosearch.data.settings.settingsDataStore
import io.github.aymanmh.semanticphotosearch.data.time.SystemClock
import io.github.aymanmh.semanticphotosearch.data.video.VideoFrameSourceImpl
import io.github.aymanmh.semanticphotosearch.domain.ChargingState
import io.github.aymanmh.semanticphotosearch.domain.Clock
import io.github.aymanmh.semanticphotosearch.domain.EmbedderFactory
import io.github.aymanmh.semanticphotosearch.domain.FailureLog
import io.github.aymanmh.semanticphotosearch.domain.IndexReconciler
import io.github.aymanmh.semanticphotosearch.domain.IndexRunStore
import io.github.aymanmh.semanticphotosearch.domain.IndexingControl
import io.github.aymanmh.semanticphotosearch.domain.MediaCatalog
import io.github.aymanmh.semanticphotosearch.domain.ModelDownloadPrefs
import io.github.aymanmh.semanticphotosearch.domain.ModelEngine
import io.github.aymanmh.semanticphotosearch.domain.ModelFiles
import io.github.aymanmh.semanticphotosearch.domain.PauseConditions
import io.github.aymanmh.semanticphotosearch.domain.ReconcileIndex
import io.github.aymanmh.semanticphotosearch.domain.ScoringConfigProvider
import io.github.aymanmh.semanticphotosearch.domain.SearchHistory
import io.github.aymanmh.semanticphotosearch.domain.SettingsRepository
import io.github.aymanmh.semanticphotosearch.domain.StageTimings
import io.github.aymanmh.semanticphotosearch.domain.VectorIndex
import io.github.aymanmh.semanticphotosearch.domain.VectorSearch
import io.github.aymanmh.semanticphotosearch.domain.VideoFrameSource
import io.github.aymanmh.semanticphotosearch.embedding.litert.LiteRtEmbedderFactory
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {
    @Binds
    @Singleton
    abstract fun bindModelEngine(impl: ModelEngineImpl): ModelEngine

    @Binds
    @Singleton
    abstract fun bindModelFiles(impl: ModelFilesImpl): ModelFiles

    @Binds
    @Singleton
    abstract fun bindIndexReconciler(impl: ReconcileIndex): IndexReconciler
}

@Module
@InstallIn(SingletonComponent::class)
abstract class StorageModule {
    @Binds
    @Singleton
    abstract fun bindSettingsRepository(impl: SettingsRepositoryImpl): SettingsRepository

    @Binds
    @Singleton
    abstract fun bindIndexRunStore(impl: IndexRunStoreImpl): IndexRunStore

    @Binds
    @Singleton
    abstract fun bindModelDownloadPrefs(impl: ModelDownloadPrefsImpl): ModelDownloadPrefs

    @Binds
    @Singleton
    abstract fun bindVectorIndex(impl: VectorIndexImpl): VectorIndex

    @Binds
    @Singleton
    abstract fun bindFailureLog(impl: FailureLogImpl): FailureLog

    @Binds
    @Singleton
    abstract fun bindSearchHistory(impl: SearchHistoryImpl): SearchHistory

    @Binds
    @Singleton
    abstract fun bindVectorSearch(impl: SearchCache): VectorSearch

    @Binds
    @Singleton
    abstract fun bindPhotoCatalog(impl: MediaStorePhotoCatalog): MediaCatalog

    @Binds
    @Singleton
    abstract fun bindMediaDetailsSource(impl: MediaDetailsSourceImpl): MediaDetailsSource

    @Binds
    @Singleton
    abstract fun bindVideoFrameSource(impl: VideoFrameSourceImpl): VideoFrameSource

    @Binds
    @Singleton
    abstract fun bindPauseConditions(impl: PauseConditionsImpl): PauseConditions

    @Binds
    @Singleton
    abstract fun bindChargingState(impl: ChargingStateImpl): ChargingState

    @Binds
    @Singleton
    abstract fun bindIndexingRunner(impl: RunIndexingRunner): IndexingRunner

    @Binds
    @Singleton
    abstract fun bindIndexingControl(impl: IndexingCoordinator): IndexingControl

    @Binds
    @Singleton
    abstract fun bindIndexDiagnostics(impl: AndroidIndexDiagnostics): IndexDiagnostics

    @Binds
    @Singleton
    abstract fun bindStageTimings(impl: IndexStageStats): StageTimings

    @Binds
    @Singleton
    abstract fun bindScoringConfigProvider(impl: ScoringConfigProviderImpl): ScoringConfigProvider

    @Binds
    @Singleton
    abstract fun bindClock(impl: SystemClock): Clock
}

@Module
@InstallIn(SingletonComponent::class)
object StorageProviders {
    @Provides
    @Singleton
    fun provideDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> = context.settingsDataStore

    @Provides
    @Singleton
    fun providePhotoIndexDatabase(
        @ApplicationContext context: Context,
    ): PhotoIndexDatabase = Room.databaseBuilder(context, PhotoIndexDatabase::class.java, "photo_index.db").build()

    @Provides
    fun providePhotoVectorDao(database: PhotoIndexDatabase): PhotoVectorDao = database.photoVectorDao()

    @Provides
    fun provideIndexMetadataDao(database: PhotoIndexDatabase): IndexMetadataDao = database.indexMetadataDao()

    @Provides
    fun provideIndexFailureDao(database: PhotoIndexDatabase): IndexFailureDao = database.indexFailureDao()

    @Provides
    fun provideSearchHistoryDao(database: PhotoIndexDatabase): SearchHistoryDao = database.searchHistoryDao()

    @Provides
    fun provideVideoItemDao(database: PhotoIndexDatabase): VideoItemDao = database.videoItemDao()

    @Provides
    fun provideVideoFrameDao(database: PhotoIndexDatabase): VideoFrameDao = database.videoFrameDao()
}

@Module
@InstallIn(SingletonComponent::class)
object EmbedderModule {
    @Provides
    @Singleton
    fun provideEmbedderFactory(
        modelFiles: ModelFilesImpl,
        @ApplicationContext context: Context,
    ): EmbedderFactory =
        LiteRtEmbedderFactory(
            modelFile = modelFiles.modelFile,
            cacheRoot = context.cacheDir,
        )
}
