/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.image

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageSizingTest {
    @Test
    fun targetSizeDownsamplesTheLongSide() {
        assertEquals(ImageSize(width = 1024, height = 768), ImageSizing.targetSize(4000, 3000))
        assertEquals(ImageSize(width = 768, height = 1024), ImageSizing.targetSize(3000, 4000))
        assertEquals(ImageSize(width = 800, height = 600), ImageSizing.targetSize(800, 600))
    }
}
