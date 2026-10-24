/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.image

import io.github.aymanmh.semanticphotosearch.domain.ImageDecodeException

enum class ImageOperation {
    OPEN,
    DECODE,
    COMPRESS,
}

object ImageErrorMapping {
    /** Decode/compress failures become [ImageDecodeException]; open/read failures stay as they are. */
    fun map(
        operation: ImageOperation,
        error: Exception,
    ): Exception =
        when (operation) {
            ImageOperation.OPEN -> {
                error
            }

            ImageOperation.DECODE, ImageOperation.COMPRESS -> {
                if (error is ImageDecodeException) {
                    error
                } else {
                    ImageDecodeException("Image processing failed", error)
                }
            }
        }
}
