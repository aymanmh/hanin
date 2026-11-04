/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/** U-WORK (slice 9.2): the one charging policy for every indexing start. */
class ChargingPolicyTest {
    @Test
    fun theSettingOffAlwaysRuns() {
        for (trigger in IndexTrigger.entries) {
            assertEquals(
                ChargingDecision.RUN_NOW,
                chargingDecision(trigger, pendingCount = 10_000, updatesOnlyWhileCharging = false, charging = false),
            )
        }
    }

    @Test
    fun chargingAlwaysRuns() {
        for (trigger in IndexTrigger.entries) {
            assertEquals(
                ChargingDecision.RUN_NOW,
                chargingDecision(trigger, pendingCount = 10_000, updatesOnlyWhileCharging = true, charging = true),
            )
        }
    }

    @Test
    fun firstIndexAndReindexUseTheSizeBasedRule() {
        for (trigger in listOf(IndexTrigger.FIRST_INDEX, IndexTrigger.REINDEX)) {
            assertEquals(
                "trigger $trigger at 5",
                ChargingDecision.RUN_NOW,
                chargingDecision(trigger, 5, updatesOnlyWhileCharging = true, charging = false),
            )
            assertEquals(
                "trigger $trigger at the threshold",
                ChargingDecision.RUN_NOW,
                chargingDecision(trigger, CHARGING_THRESHOLD, updatesOnlyWhileCharging = true, charging = false),
            )
            assertEquals(
                "trigger $trigger above the threshold",
                ChargingDecision.WAIT_FOR_CHARGER,
                chargingDecision(trigger, CHARGING_THRESHOLD + 1, updatesOnlyWhileCharging = true, charging = false),
            )
        }
    }

    @Test
    fun everyTriggerUsesTheSameSizeThreshold() {
        for (trigger in IndexTrigger.entries) {
            assertEquals(
                "trigger $trigger at the threshold",
                ChargingDecision.RUN_NOW,
                chargingDecision(trigger, CHARGING_THRESHOLD, updatesOnlyWhileCharging = true, charging = false),
            )
            assertEquals(
                "trigger $trigger above the threshold",
                ChargingDecision.WAIT_FOR_CHARGER,
                chargingDecision(trigger, CHARGING_THRESHOLD + 1, updatesOnlyWhileCharging = true, charging = false),
            )
        }
    }

    @Test
    fun zeroPendingStillRunsAnUpdate() {
        assertEquals(
            ChargingDecision.RUN_NOW,
            chargingDecision(IndexTrigger.APP_OPEN, 0, updatesOnlyWhileCharging = true, charging = false),
        )
    }

    @Test
    fun indexNowOverridesTheWait() {
        for (trigger in listOf(IndexTrigger.FIRST_INDEX, IndexTrigger.REINDEX, IndexTrigger.PERIODIC)) {
            assertEquals(
                ChargingDecision.RUN_NOW,
                chargingDecision(
                    trigger,
                    pendingCount = 10_000,
                    updatesOnlyWhileCharging = true,
                    charging = false,
                    indexNow = true,
                ),
            )
        }
    }

    @Test
    fun uWork6TheChargingGateComparesWorkUnits() {
        val photos = List(90) { photo() }
        val video = video(durationMs = 60_000)
        val photosOnly = photos.sumOf { WorkUnits.of(it) }
        val withVideo = photosOnly + WorkUnits.of(video)

        assertEquals(90, photosOnly)
        assertEquals(102, withVideo)
        assertEquals(
            ChargingDecision.RUN_NOW,
            chargingDecision(IndexTrigger.APP_OPEN, photosOnly, updatesOnlyWhileCharging = true, charging = false),
        )
        assertEquals(
            ChargingDecision.WAIT_FOR_CHARGER,
            chargingDecision(IndexTrigger.APP_OPEN, withVideo, updatesOnlyWhileCharging = true, charging = false),
        )
    }

    @Test
    fun theWaitStaysInAppOnlyWhenTheAppIsInTheForeground() {
        assertEquals(ChargingWaitMode.IN_APP, chargingWaitMode(inForeground = true))
        assertEquals(ChargingWaitMode.BACKGROUND, chargingWaitMode(inForeground = false))
    }

    private fun photo() =
        MediaItem(
            id = MediaId(1),
            kind = MediaKind.PHOTO,
            volume = "external_primary",
            displayName = "photo.jpg",
            bucketId = 1,
            bucketName = "Camera",
            dateTakenMs = 0,
            generationModified = 1,
            mimeType = "image/jpeg",
            sizeBytes = 1,
            width = 1,
            height = 1,
            durationMs = 0,
        )

    private fun video(durationMs: Long) =
        MediaItem(
            id = MediaId(2),
            kind = MediaKind.VIDEO,
            volume = "external_primary",
            displayName = "video.mp4",
            bucketId = 1,
            bucketName = "Camera",
            dateTakenMs = 0,
            generationModified = 1,
            mimeType = "video/mp4",
            sizeBytes = 1,
            width = 1,
            height = 1,
            durationMs = durationMs,
        )
}
