/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.BackendMode
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess
import org.junit.Assert.assertEquals
import org.junit.Test

/** E: the AUTO bulk/update rule and the per-run GPU fallback (patch 8.2). */
class BackendPolicyTest {
    @Test
    fun autoUsesTheGpuForBulkRuns() {
        assertEquals(
            BackendKind.GPU,
            backendDecision(BackendMode.AUTO, IndexTrigger.FIRST_INDEX, false, PhotoAccess.FULL, false).backend,
        )
        assertEquals(
            BackendKind.GPU,
            backendDecision(BackendMode.AUTO, IndexTrigger.REINDEX, false, PhotoAccess.FULL, false).backend,
        )
        // A service run is bulk whatever its trigger (a large escalation, or a resumed update).
        assertEquals(
            BackendKind.GPU,
            backendDecision(BackendMode.AUTO, IndexTrigger.APP_OPEN, true, PhotoAccess.FULL, false).backend,
        )
    }

    @Test
    fun autoUsesTheCpuForUpdateRuns() {
        assertEquals(
            BackendKind.CPU,
            backendDecision(BackendMode.AUTO, IndexTrigger.APP_OPEN, false, PhotoAccess.FULL, false).backend,
        )
        assertEquals(
            BackendKind.CPU,
            backendDecision(BackendMode.AUTO, IndexTrigger.PERIODIC, false, PhotoAccess.FULL, false).backend,
        )
        assertEquals(
            BackendKind.CPU,
            backendDecision(BackendMode.AUTO, IndexTrigger.RETRY_SKIPPED, false, PhotoAccess.FULL, false).backend,
        )
    }

    @Test
    fun forcedModesIgnoreTheTrigger() {
        assertEquals(
            BackendKind.GPU,
            backendDecision(BackendMode.GPU, IndexTrigger.APP_OPEN, false, PhotoAccess.FULL, false).backend,
        )
        assertEquals(
            BackendKind.CPU,
            backendDecision(BackendMode.CPU, IndexTrigger.FIRST_INDEX, true, PhotoAccess.FULL, false).backend,
        )
    }

    @Test
    fun theGpuFallbackAppliesOnlyToTheAttemptThatFailed() {
        // Inside one run: after ENGINE_FAILED the retry is CPU, with an explicit reason.
        val fallback =
            backendDecision(BackendMode.AUTO, IndexTrigger.FIRST_INDEX, false, PhotoAccess.FULL, gpuFailedBefore = true)
        assertEquals(BackendKind.CPU, fallback.backend)
        assertEquals("auto_after_gpu_failure", fallback.reason)

        // A new job is recomputed from scratch: a previous failure does not pin CPU.
        val nextJob =
            backendDecision(BackendMode.AUTO, IndexTrigger.FIRST_INDEX, false, PhotoAccess.FULL, gpuFailedBefore = false)
        assertEquals(BackendKind.GPU, nextJob.backend)
        assertEquals("auto_bulk_full", nextJob.reason)
    }

    @Test
    fun accessLevelIsCarriedIntoTheReasonButNotTheRule() {
        assertEquals(
            BackendKind.CPU,
            backendDecision(BackendMode.AUTO, IndexTrigger.APP_OPEN, false, PhotoAccess.PARTIAL, false).backend,
        )
        assertEquals(
            "auto_update_limited",
            backendDecision(BackendMode.AUTO, IndexTrigger.APP_OPEN, false, PhotoAccess.PARTIAL, false).reason,
        )
        assertEquals(
            "auto_update_full",
            backendDecision(BackendMode.AUTO, IndexTrigger.APP_OPEN, false, PhotoAccess.FULL, false).reason,
        )
    }
}
