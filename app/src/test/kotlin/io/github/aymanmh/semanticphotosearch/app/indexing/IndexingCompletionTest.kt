/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.indexing

import io.github.aymanmh.semanticphotosearch.domain.IndexPhase
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IndexingCompletionTest {
    @Test
    fun firstIndexDoneRequestsTheCompletionNotification() {
        assertTrue(shouldNotifyCompletion(IndexTrigger.FIRST_INDEX, IndexPhase.DONE))
    }

    @Test
    fun otherTriggersAndPhasesDoNotRequestIt() {
        assertFalse(shouldNotifyCompletion(IndexTrigger.APP_OPEN, IndexPhase.DONE))
        assertFalse(shouldNotifyCompletion(IndexTrigger.FIRST_INDEX, IndexPhase.ABORTED))
        assertFalse(shouldNotifyCompletion(IndexTrigger.FIRST_INDEX, IndexPhase.PAUSED))
    }
}
