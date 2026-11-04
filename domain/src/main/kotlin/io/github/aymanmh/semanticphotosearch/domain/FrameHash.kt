/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import java.lang.Long.bitCount

/** Near-duplicate frames, compared before embedding (rev. 4.0). */
object FrameHash {
    const val DEDUPE_MAX_DISTANCE = 6 // start value; set by D-20

    private const val WIDTH = 9
    private const val HEIGHT = 8
    private const val SIZE = WIDTH * HEIGHT

    /**
     * dHash: bit (r, c) = luma[r][c] > luma[r][c + 1], for 8 rows x 8 columns of a 9-wide x 8-high input.
     * Bytes are read as unsigned (0..255). Throws on a size other than 72.
     */
    fun dHash(luma: ByteArray): Long {
        require(luma.size == SIZE) { "FrameHash needs a 9x8 luma buffer" }
        var hash = 0L
        for (row in 0 until HEIGHT) {
            for (column in 0 until WIDTH - 1) {
                val left = luma[row * WIDTH + column].toInt() and 0xFF
                val right = luma[row * WIDTH + column + 1].toInt() and 0xFF
                if (left > right) {
                    hash = hash or (1L shl (row * 8 + column))
                }
            }
        }
        return hash
    }

    fun distance(
        a: Long,
        b: Long,
    ): Int = bitCount(a xor b)

    fun isNearDuplicate(
        a: Long,
        b: Long,
    ): Boolean = distance(a, b) <= DEDUPE_MAX_DISTANCE
}
