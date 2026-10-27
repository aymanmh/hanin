/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.indexing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** U-WORK: the pure periodic-worker constraint and update decision. */
class UpdateScheduleTest {
    @Test
    fun chargingOnlyControlsChargingAndIdleRequirements() {
        val charging = updateSchedule(previousCharging = null, nextCharging = true)
        assertTrue(charging.requiresCharging)
        assertTrue(charging.requiresDeviceIdle)

        val anyTime = updateSchedule(previousCharging = null, nextCharging = false)
        assertFalse(anyTime.requiresCharging)
        assertFalse(anyTime.requiresDeviceIdle)
    }

    @Test
    fun onlyAChangedSettingReenqueuesWithUpdate() {
        assertEquals(UpdateWorkPolicy.UPDATE, updateSchedule(previousCharging = true, nextCharging = false).policy)
        assertEquals(UpdateWorkPolicy.UPDATE, updateSchedule(previousCharging = false, nextCharging = true).policy)

        assertEquals(UpdateWorkPolicy.KEEP, updateSchedule(previousCharging = true, nextCharging = true).policy)
        assertEquals(UpdateWorkPolicy.KEEP, updateSchedule(previousCharging = false, nextCharging = false).policy)
        assertEquals(UpdateWorkPolicy.KEEP, updateSchedule(previousCharging = null, nextCharging = true).policy)
    }
}
