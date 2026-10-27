/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.indexing

import android.content.Context
import android.os.PowerManager
import androidx.core.content.ContextCompat
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.aymanmh.semanticphotosearch.app.AppForegroundState
import io.github.aymanmh.semanticphotosearch.data.index.BackgroundIndexWait
import io.github.aymanmh.semanticphotosearch.data.index.ForegroundState
import io.github.aymanmh.semanticphotosearch.data.index.PauseSignalSource
import io.github.aymanmh.semanticphotosearch.data.index.ServiceStarter
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AndroidServiceStarter
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : ServiceStarter {
        override fun start(
            trigger: IndexTrigger,
            forceNow: Boolean,
        ) {
            ContextCompat.startForegroundService(
                context,
                IndexingService.startIntent(context, trigger, forceNow),
            )
        }

        override fun canStartFromBackground(): Boolean {
            val powerManager = context.getSystemService(PowerManager::class.java) ?: return false
            return powerManager.isIgnoringBatteryOptimizations(context.packageName)
        }
    }

@Module
@InstallIn(SingletonComponent::class)
abstract class IndexingModule {
    @Binds
    @Singleton
    abstract fun bindServiceStarter(impl: AndroidServiceStarter): ServiceStarter

    @Binds
    @Singleton
    abstract fun bindPauseSignalSource(impl: AndroidPauseSignalSource): PauseSignalSource

    @Binds
    @Singleton
    abstract fun bindForegroundState(impl: AppForegroundState): ForegroundState

    @Binds
    @Singleton
    abstract fun bindBackgroundIndexWait(impl: WorkManagerBackgroundIndexWait): BackgroundIndexWait
}
