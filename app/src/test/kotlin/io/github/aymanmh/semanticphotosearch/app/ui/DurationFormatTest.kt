/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** U-DUR: the shared duration/range collapse rule (patch 13.2, B8). */
class DurationFormatTest {
    @Test
    fun uDur1EqualBoundsBecomeOneValue() {
        assertEquals(
            DurationRangeText.Single(DurationValue(DurationUnit.MINUTES, minutes = 5)),
            durationRange(5 * MINUTE_MS, 5 * MINUTE_MS),
        )
        // Rounded bounds that land on the same minute collapse too ("about 5 minutes").
        assertEquals(
            DurationRangeText.Single(DurationValue(DurationUnit.MINUTES, minutes = 5)),
            durationRange(5 * MINUTE_MS + 10_000, 5 * MINUTE_MS + 20_000),
        )
    }

    @Test
    fun uDur2BothUnderAMinuteBecomeOneLessThanAMinute() {
        val less = DurationValue(DurationUnit.LESS_THAN_MINUTE)
        assertEquals(DurationRangeText.Single(less), durationRange(1_000, 30_000))
        assertEquals(DurationRangeText.Single(less), durationRange(10_000, 59_999))
        // The exact device symptom: 2 short videos, both bounds under a minute.
        assertEquals(DurationRangeText.Single(less), durationRange(5_400, 10_800))
    }

    @Test
    fun uDur3ARealRangeStaysARange() {
        assertEquals(
            DurationRangeText.Minutes(min = 5, max = 10),
            durationRange(5 * MINUTE_MS, 10 * MINUTE_MS),
        )
        assertEquals(
            DurationRangeText.Minutes(min = 18, max = 36),
            durationRange(18 * MINUTE_MS, 36 * MINUTE_MS),
        )
    }

    @Test
    fun uDur4PluralBoundariesAreCarriedByTheMaxQuantity() {
        // A single minute/hour formats as one unit; two as the plural unit.
        assertEquals(DurationValue(DurationUnit.MINUTES, minutes = 1), durationValue(MINUTE_MS))
        assertEquals(DurationValue(DurationUnit.MINUTES, minutes = 2), durationValue(2 * MINUTE_MS))
        assertEquals(DurationValue(DurationUnit.HOURS, hours = 1), durationValue(60 * MINUTE_MS))
        assertEquals(DurationValue(DurationUnit.HOURS, hours = 2), durationValue(120 * MINUTE_MS))
        // The range's plural quantity comes from the upper bound: 1–2 minutes / 1–2 hours.
        assertEquals(DurationRangeText.Minutes(1, 2), durationRange(MINUTE_MS, 2 * MINUTE_MS))
        assertEquals(
            DurationRangeText.Hours(1, 2),
            durationRange(60 * MINUTE_MS, 120 * MINUTE_MS),
        )
    }

    @Test
    fun uDur5HoursAndMinutesKeepTheirOwnText() {
        assertEquals(
            DurationValue(DurationUnit.HOURS_MINUTES, hours = 1, minutes = 30),
            durationValue(90 * MINUTE_MS),
        )
        assertEquals(
            DurationRangeText.Mixed(
                DurationValue(DurationUnit.HOURS_MINUTES, hours = 1, minutes = 30),
                DurationValue(DurationUnit.HOURS_MINUTES, hours = 2, minutes = 10),
            ),
            durationRange(90 * MINUTE_MS, 130 * MINUTE_MS),
        )
        // Crossing a unit boundary is a mixed range, never a broken single-unit string.
        assertEquals(
            DurationRangeText.Mixed(
                DurationValue(DurationUnit.LESS_THAN_MINUTE),
                DurationValue(DurationUnit.MINUTES, minutes = 1),
            ),
            durationRange(30_000, MINUTE_MS),
        )
    }
}
