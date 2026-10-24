/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.image

import kotlin.math.roundToInt

data class ImageSize(
    val width: Int,
    val height: Int,
)

object ImageSizing {
    const val MAX_LONG_SIDE = 1024

    /** Downsamples so the long side is at most [MAX_LONG_SIDE]; never upscales. */
    fun targetSize(
        width: Int,
        height: Int,
    ): ImageSize {
        require(width > 0 && height > 0) { "Invalid image size" }
        val longSide = maxOf(width, height)
        if (longSide <= MAX_LONG_SIDE) return ImageSize(width, height)

        val scale = MAX_LONG_SIDE.toDouble() / longSide
        return ImageSize(
            width = (width * scale).roundToInt().coerceAtLeast(1),
            height = (height * scale).roundToInt().coerceAtLeast(1),
        )
    }
}
