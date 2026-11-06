/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.domain.IndexReconciler
import io.github.aymanmh.semanticphotosearch.domain.ReconcileResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** U-OBS (13.6 A): the foreground MediaStore observer's debounced reconcile. */
@OptIn(ExperimentalCoroutinesApi::class)
class ForegroundCatalogReconcilerTest {
    private class FakeReconciler : IndexReconciler {
        var calls = 0

        override suspend fun invoke(): ReconcileResult {
            calls++
            return ReconcileResult.NoChange
        }
    }

    @Test
    fun uObs1ABurstOfChangesProducesOneReconcileAfterTheDebounce() =
        runTest {
            val fake = FakeReconciler()
            val reconciler = ForegroundCatalogReconciler(fake, this)
            reconciler.setForeground(true)

            repeat(5) { reconciler.onCatalogChanged() }
            advanceTimeBy(ForegroundCatalogReconciler.DEBOUNCE_MS - 1)
            runCurrent()
            assertEquals(0, fake.calls)

            advanceTimeBy(1)
            runCurrent()
            assertEquals(1, fake.calls)
            assertEquals(1L, reconciler.revision.value)
        }

    @Test
    fun uObs2NoReconcileRunsWhileBackgroundedAndAStopCancelsAPendingOne() =
        runTest {
            val fake = FakeReconciler()
            val reconciler = ForegroundCatalogReconciler(fake, this)

            reconciler.onCatalogChanged()
            advanceTimeBy(ForegroundCatalogReconciler.DEBOUNCE_MS)
            runCurrent()
            assertEquals(0, fake.calls)

            reconciler.setForeground(true)
            reconciler.onCatalogChanged()
            advanceTimeBy(ForegroundCatalogReconciler.DEBOUNCE_MS - 100)
            reconciler.setForeground(false)
            advanceTimeBy(1_000)
            runCurrent()
            assertEquals(0, fake.calls)
        }

    @Test
    fun uObs3TheRevisionOnlyAdvancesAfterAReconcile() =
        runTest {
            val fake = FakeReconciler()
            val reconciler = ForegroundCatalogReconciler(fake, this)
            reconciler.setForeground(true)

            assertEquals(0L, reconciler.revision.value)
            reconciler.onCatalogChanged()
            advanceTimeBy(ForegroundCatalogReconciler.DEBOUNCE_MS)
            runCurrent()

            assertEquals(1, fake.calls)
            assertEquals(1L, reconciler.revision.value)
        }
}
