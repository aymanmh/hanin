/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileNameMatcherTest {
    @Test
    fun tokenizeDropsTheExtensionAndSplitsOnSeparators() {
        assertEquals(
            setOf("img", "20230712", "123456"),
            FileNameMatcher.tokenize("IMG_20230712_123456.jpg"),
        )
    }

    @Test
    fun tokenizeSplitsSpacesDashesAndDots() {
        assertEquals(
            setOf("screenshot", "2023", "07", "12", "at", "10", "15"),
            FileNameMatcher.tokenize("Screenshot 2023-07-12 at 10.15.png"),
        )
    }

    @Test
    fun tokenizeStripsOnlyTheLastExtension() {
        assertEquals(
            setOf("holiday", "beach"),
            FileNameMatcher.tokenize("Holiday.Beach.HEIC"),
        )
    }

    @Test
    fun queryYearMatchesADashSeparatedYearButNotAPackedDate() {
        val packedDate = FileNameMatcher.tokenize("IMG_20230712_123456.jpg")
        val dashedDate = FileNameMatcher.tokenize("Screenshot 2023-07-12 at 10.15.png")

        assertFalse(FileNameMatcher.matches(FileNameMatcher.tokenizeQuery("2023"), packedDate))
        assertTrue(FileNameMatcher.matches(FileNameMatcher.tokenizeQuery("2023"), dashedDate))
    }

    @Test
    fun everyQueryWordMustMatch() {
        val name = FileNameMatcher.tokenize("Holiday.Beach.HEIC")

        assertTrue(FileNameMatcher.matches(FileNameMatcher.tokenizeQuery("beach holiday"), name))
        assertFalse(FileNameMatcher.matches(FileNameMatcher.tokenizeQuery("beach sunset"), name))
    }

    @Test
    fun matchingIsCaseInsensitive() {
        val lower = FileNameMatcher.tokenize("Holiday.Beach.HEIC")
        val upper = FileNameMatcher.tokenize("HOLIDAY.BEACH.HEIC")

        assertEquals(lower, upper)
        assertTrue(FileNameMatcher.matches(FileNameMatcher.tokenizeQuery("BEACH"), lower))
    }

    @Test
    fun emptyQueryMatchesNothing() {
        val name = FileNameMatcher.tokenize("Holiday.Beach.HEIC")

        assertFalse(FileNameMatcher.matches(FileNameMatcher.tokenizeQuery(""), name))
        assertFalse(FileNameMatcher.matches(FileNameMatcher.tokenizeQuery("   "), name))
    }

    @Test
    fun queryImageExtensionIsDropped() {
        assertEquals(listOf("img", "1234"), FileNameMatcher.tokenizeQuery("IMG_1234.jpg"))
        assertEquals(listOf("holiday", "beach"), FileNameMatcher.tokenizeQuery("Holiday.Beach.HEIC"))

        val name = FileNameMatcher.tokenize("IMG_1234.JPG")
        assertTrue(FileNameMatcher.matches(FileNameMatcher.tokenizeQuery("IMG_1234.jpg"), name))
    }

    @Test
    fun queryWordWithoutLeadingDotIsKept() {
        assertEquals(listOf("beach", "jpg"), FileNameMatcher.tokenizeQuery("beach jpg"))
    }

    @Test
    fun uName9VideoExtensionIsDroppedFromTheQuery() {
        assertEquals(
            listOf("vid", "20240101", "120000"),
            FileNameMatcher.tokenizeQuery("VID_20240101_120000.mp4"),
        )
    }

    @Test
    fun uName10AWordThatLooksLikeAVideoExtensionIsKeptWithoutTheDot() {
        assertEquals(listOf("beach", "mp4"), FileNameMatcher.tokenizeQuery("beach mp4"))
    }
}
