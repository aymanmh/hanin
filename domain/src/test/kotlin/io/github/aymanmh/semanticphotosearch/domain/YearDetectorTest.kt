/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YearDetectorTest {
    @Test
    fun trailingYearIsFound() {
        assertEquals(
            YearSuggestion(year = 2023, queryWithoutYear = "beach"),
            YearDetector.detect("beach 2023"),
        )
    }

    @Test
    fun leadingYearIsFound() {
        assertEquals(
            YearSuggestion(year = 2023, queryWithoutYear = "beach"),
            YearDetector.detect("2023 beach"),
        )
    }

    @Test
    fun packedDatesAndEmbeddedYearsAreNotYears() {
        assertNull(YearDetector.detect("20230712"))
        assertNull(YearDetector.detect("in2023"))
    }

    @Test
    fun yearsOutside1900To2099AreNotYears() {
        assertNull(YearDetector.detect("1899"))
        assertNull(YearDetector.detect("2100"))
    }

    @Test
    fun yearRangeBoundariesAreYears() {
        assertEquals(YearSuggestion(1900, ""), YearDetector.detect("1900"))
        assertEquals(YearSuggestion(2099, ""), YearDetector.detect("2099"))
    }

    @Test
    fun onlyTheFirstYearIsDetected() {
        assertEquals(
            YearSuggestion(year = 2019, queryWithoutYear = "vs 2023"),
            YearDetector.detect("2019 vs 2023"),
        )
    }

    @Test
    fun whitespaceIsNormalised() {
        assertEquals(
            YearSuggestion(year = 2023, queryWithoutYear = "beach"),
            YearDetector.detect("  beach   2023  "),
        )
        assertEquals(
            YearSuggestion(year = 2023, queryWithoutYear = "beach sunset"),
            YearDetector.detect("beach\t2023   sunset"),
        )
    }

    @Test
    fun queryWithoutAYearHasNoSuggestion() {
        assertNull(YearDetector.detect(""))
        assertNull(YearDetector.detect("beach sunset"))
    }

    @Test
    fun underscoreAndHyphenAreStrippedAroundTheYear() {
        assertEquals(
            YearSuggestion(year = 2023, queryWithoutYear = "trip"),
            YearDetector.detect("2023_trip"),
        )
        assertEquals(
            YearSuggestion(year = 2019, queryWithoutYear = "summer 07"),
            YearDetector.detect("summer 2019-07"),
        )
    }

    @Test
    fun separatorsAroundTheYearAreStripped() {
        assertEquals(
            YearSuggestion(year = 2023, queryWithoutYear = "beach party"),
            YearDetector.detect("beach-2023-party"),
        )
        assertEquals(
            YearSuggestion(year = 2023, queryWithoutYear = ""),
            YearDetector.detect("2023"),
        )
    }
}
