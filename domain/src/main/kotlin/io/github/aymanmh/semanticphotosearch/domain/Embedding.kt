/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import kotlin.math.sqrt

/**
 * Unit-length embedding. Construct only through [of], which normalises.
 * [of] throws IllegalArgumentException for an empty, all-zero or non-finite (NaN/Inf) vector.
 * [dot] throws IllegalArgumentException when the dimensions differ.
 */
class Embedding private constructor(
    val values: FloatArray,
) {
    val dims: Int
        get() = values.size

    /** Cosine similarity, because both embeddings are unit length. */
    infix fun dot(other: Embedding): Float {
        require(dims == other.dims) {
            "Embedding dimensions differ: $dims and ${other.dims}"
        }
        var sum = 0f
        for (index in values.indices) {
            sum += values[index] * other.values[index]
        }
        return sum
    }

    companion object {
        /** L2-normalises [raw]; throws when the vector is empty, all zero or not finite. */
        fun of(raw: FloatArray): Embedding {
            val copy = raw.copyOf()
            var sumSquares = 0.0
            for (value in copy) {
                require(value.isFinite()) { "Embedding contains a non-finite value" }
                sumSquares += value.toDouble() * value.toDouble()
            }
            val norm = sqrt(sumSquares)
            require(norm > 0.0) { "Embedding must not be all zero" }
            for (index in copy.indices) {
                copy[index] = (copy[index] / norm).toFloat()
            }
            return Embedding(copy)
        }
    }
}
