/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.indexing

import io.github.aymanmh.semanticphotosearch.domain.AppSettings
import io.github.aymanmh.semanticphotosearch.domain.IndexReconciler
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import io.github.aymanmh.semanticphotosearch.domain.IndexingControl
import io.github.aymanmh.semanticphotosearch.domain.ModelFiles
import io.github.aymanmh.semanticphotosearch.domain.ModelStatus
import io.github.aymanmh.semanticphotosearch.domain.RecheckAccess
import io.github.aymanmh.semanticphotosearch.domain.ReconcileResult
import io.github.aymanmh.semanticphotosearch.domain.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** U-ACCESS (slice 9.5): one activity-resume entry point, idempotent when nothing changed. */
class ResumeRecheckTest {
    @Test
    fun anActivityResumeRechecksAndRepeatedResumesWithoutChangesStartNothing() =
        runBlocking {
            var result: ReconcileResult =
                ReconcileResult.Changed(removed = 0, purged = false, indexingNeeded = true)
            val requests = mutableListOf<IndexTrigger>()
            val indexing =
                object : IndexingControl {
                    override fun request(trigger: IndexTrigger) {
                        requests += trigger
                    }

                    override suspend fun <T> withIndexingStopped(block: suspend () -> T): T = block()
                }
            val recheck =
                ResumeRecheck(
                    RecheckAccess(
                        IndexReconciler { result },
                        indexing,
                        object : SettingsRepository {
                            override val settings: Flow<AppSettings> = flowOf(AppSettings(onboardingDone = true))

                            override suspend fun update(transform: (AppSettings) -> AppSettings) = Unit
                        },
                        object : ModelFiles {
                            override fun status(): ModelStatus = ModelStatus.READY

                            override suspend fun verify(): Boolean = true
                        },
                    ),
                )

            recheck.onResume()
            result = ReconcileResult.NoChange
            recheck.onResume()
            recheck.onResume()

            assertEquals(listOf(IndexTrigger.APP_OPEN), requests)
        }
}
