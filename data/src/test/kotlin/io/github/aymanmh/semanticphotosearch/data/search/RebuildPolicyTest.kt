/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.search

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RebuildPolicyTest {
    private val policy = RebuildPolicy()

    @Test
    fun rebuildsImmediatelyWithoutSnapshotOrOutsideBulkMode() {
        assertTrue(policy.shouldRebuild(1_000, 0, bulk = true, hasSnapshot = false))
        assertTrue(policy.shouldRebuild(1_000, 0, bulk = false, hasSnapshot = true))
        assertTrue(policy.shouldRebuild(1_000, 0, bulk = true, hasSnapshot = true))
    }

    @Test
    fun bulkModeAllowsOnlyOneRebuildPerTwentySeconds() {
        val last = 1_000L

        assertFalse(policy.shouldRebuild(5_000, last, bulk = true, hasSnapshot = true))
        assertFalse(policy.shouldRebuild(20_999, last, bulk = true, hasSnapshot = true))
        assertTrue(policy.shouldRebuild(21_000, last, bulk = true, hasSnapshot = true))
    }
}
