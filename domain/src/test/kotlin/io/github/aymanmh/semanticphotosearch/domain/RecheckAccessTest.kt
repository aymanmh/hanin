/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import io.github.aymanmh.semanticphotosearch.domain.fake.FakeIndexingControl
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeModelFiles
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeSettingsRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** U-ACCESS (slice 9.4): the permission-result re-check runs app-wide, not from Home. */
class RecheckAccessTest {
    @Test
    fun aPermissionResultThatNeedsIndexingRequestsTheUpdate() =
        runTest {
            var rechecks = 0
            val reconcile =
                IndexReconciler {
                    rechecks++
                    ReconcileResult.Changed(removed = 0, purged = false, indexingNeeded = true)
                }
            val indexing = FakeIndexingControl()

            RecheckAccess(
                reconcile = reconcile,
                indexing = indexing,
                settings = FakeSettingsRepository(AppSettings(onboardingDone = true)),
                modelFiles = FakeModelFiles(),
            )()

            assertEquals(1, rechecks)
            assertEquals(listOf(IndexTrigger.APP_OPEN), indexing.requests)
        }

    @Test
    fun anUpToDateSelectionDoesNotStartASecondRun() =
        runTest {
            val reconcile = IndexReconciler { ReconcileResult.NoChange }
            val indexing = FakeIndexingControl()

            RecheckAccess(
                reconcile = reconcile,
                indexing = indexing,
                settings = FakeSettingsRepository(AppSettings(onboardingDone = true)),
                modelFiles = FakeModelFiles(),
            )()

            assertTrue(indexing.requests.isEmpty())
        }

    @Test
    fun anUnavailableCatalogLeavesEverythingAlone() =
        runTest {
            val reconcile = IndexReconciler { ReconcileResult.Unavailable }
            val indexing = FakeIndexingControl()

            RecheckAccess(
                reconcile = reconcile,
                indexing = indexing,
                settings = FakeSettingsRepository(AppSettings(onboardingDone = true)),
                modelFiles = FakeModelFiles(),
            )()

            assertTrue(indexing.requests.isEmpty())
        }
}
