/*
 * Hanin
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.hanin.data.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Qualifier
import javax.inject.Singleton

/** The process-lifetime scope for state that must stay hot after `HaninApp.onCreate`. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ProcessScope

@Module
@InstallIn(SingletonComponent::class)
object ProcessScopeModule {
    @Provides
    @Singleton
    @ProcessScope
    fun provideProcessScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
}
