/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** U-IMPORT (13.5 E): the one observed model-load state and its no-op second tap. */
class ModelLoadStateTest {
    @Test
    fun uImport1StartingALoadFromIdleIsTheOnlyTransitionIntoLoading() {
        val loading = ModelLoadReducer.start(ModelLoadState())
        assertEquals(ModelLoadPhase.LOADING, loading?.phase)
        assertNull(ModelLoadReducer.start(loading!!))
        assertEquals(false, loading.failed)
        assertTrue(loading.loading)
    }

    @Test
    fun uImport2ProgressAndSuccessReturnToTheNormalState() {
        val loading = ModelLoadReducer.start(ModelLoadState())!!
        val half = ModelLoadReducer.progress(loading, copied = 500, total = 1_000)
        assertEquals(500L, half.bytesCopied)
        assertEquals(0.5f, half.progress)

        val ready = ModelLoadReducer.finish(half, ModelImportResult.INSTALLED)
        assertEquals(ModelLoadPhase.READY, ready.phase)
        assertEquals(ModelImportResult.INSTALLED, ready.result)
        assertNull(ready.progress)
    }

    @Test
    fun uImport3AFailureKeepsTheFailureAndResetReturnsToIdle() {
        val loading = ModelLoadReducer.start(ModelLoadState())!!
        val failed = ModelLoadReducer.finish(loading, ModelImportResult.HASH_MISMATCH)

        assertEquals(ModelLoadPhase.FAILED, failed.phase)
        assertEquals(ModelImportResult.HASH_MISMATCH, failed.result)
        // A failed load can be retried; the installed file was never replaced by the importer.
        assertEquals(ModelLoadPhase.LOADING, ModelLoadReducer.start(failed)?.phase)
        assertEquals(ModelLoadPhase.IDLE, ModelLoadReducer.reset().phase)
    }
}
