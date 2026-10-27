/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.model

import io.github.aymanmh.semanticphotosearch.embedding.litert.ModelArtifact
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** U-DL: the download decisions, with no server (`test-plan.md`, slice 8). */
class ModelDownloadPolicyTest {
    @Test
    fun uDl1NoPartRequestsWithoutRange() {
        assertEquals(PartRequest.NoRange, ModelDownloadPolicy.requestFor(0))
        assertNull(ModelDownloadPolicy.rangeHeader(PartRequest.NoRange))
    }

    @Test
    fun uDl2ExistingPartResumesAndA200Restarts() {
        val request = ModelDownloadPolicy.requestFor(1234)
        assertEquals(PartRequest.RangeFrom(1234), request)
        assertEquals("bytes=1234-", ModelDownloadPolicy.rangeHeader(request))

        assertEquals(
            ResponseDecision.Append(1234),
            ModelDownloadPolicy.responseDecision(
                request = request,
                responseCode = 206,
                totalBytes = ModelArtifact.SIZE_BYTES,
                restartAlreadyTried = false,
            ),
        )
        assertEquals(
            ResponseDecision.RestartFromZero,
            ModelDownloadPolicy.responseDecision(
                request = request,
                responseCode = 200,
                totalBytes = ModelArtifact.SIZE_BYTES,
                restartAlreadyTried = false,
            ),
        )
    }

    @Test
    fun uDl3BadRangeOrTotalRestartsOnceThenFails() {
        val request = ModelDownloadPolicy.requestFor(500)

        assertEquals(
            ResponseDecision.RestartDownloadOnce,
            ModelDownloadPolicy.responseDecision(request, 416, null, restartAlreadyTried = false),
        )
        assertEquals(
            ResponseDecision.Fail,
            ModelDownloadPolicy.responseDecision(request, 416, null, restartAlreadyTried = true),
        )

        assertEquals(
            ResponseDecision.RestartDownloadOnce,
            ModelDownloadPolicy.responseDecision(
                request,
                206,
                ModelArtifact.SIZE_BYTES - 1,
                restartAlreadyTried = false,
            ),
        )
        assertEquals(
            ResponseDecision.RestartDownloadOnce,
            ModelDownloadPolicy.responseDecision(
                PartRequest.NoRange,
                200,
                ModelArtifact.SIZE_BYTES + 1,
                restartAlreadyTried = false,
            ),
        )
        assertEquals(
            ResponseDecision.Fail,
            ModelDownloadPolicy.responseDecision(
                PartRequest.NoRange,
                200,
                ModelArtifact.SIZE_BYTES + 1,
                restartAlreadyTried = true,
            ),
        )
    }

    @Test
    fun uDl3TransientAndPermanentHttpErrorsAreDistinguished() {
        val request = ModelDownloadPolicy.requestFor(500)
        assertEquals(
            ResponseDecision.NetworkRetry,
            ModelDownloadPolicy.responseDecision(request, 503, null, restartAlreadyTried = false),
        )
        assertEquals(
            ResponseDecision.Fail,
            ModelDownloadPolicy.responseDecision(request, 404, null, restartAlreadyTried = false),
        )
    }

    @Test
    fun uDl4SpaceCheckRequiresTheModelPlusTheMargin() {
        val required = ModelArtifact.SIZE_BYTES + ModelDownloadPolicy.SPACE_MARGIN_BYTES
        assertTrue(ModelDownloadPolicy.spaceDecision(required) is SpaceDecision.Proceed)
        val insufficient = ModelDownloadPolicy.spaceDecision(required - 1)
        assertTrue(insufficient is SpaceDecision.Insufficient)
        assertEquals(1L, (insufficient as SpaceDecision.Insufficient).shortfallBytes)
    }

    @Test
    fun uDl5HashMismatchRetriesOnceThenFails() {
        assertEquals(HashDecision.Install, ModelDownloadPolicy.hashDecision(true, retryAlreadyTried = true))
        assertEquals(HashDecision.RetryOnce, ModelDownloadPolicy.hashDecision(false, retryAlreadyTried = false))
        assertEquals(HashDecision.Fail, ModelDownloadPolicy.hashDecision(false, retryAlreadyTried = true))
    }
}
