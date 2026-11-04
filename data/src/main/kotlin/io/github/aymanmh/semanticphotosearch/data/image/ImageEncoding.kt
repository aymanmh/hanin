/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.image

import android.graphics.Bitmap
import io.github.aymanmh.semanticphotosearch.domain.EncodedImage
import io.github.aymanmh.semanticphotosearch.domain.ImageDecodeException
import java.io.ByteArrayOutputStream

/** The one JPEG encoder for photos and video frames (`code-contracts.md` §0.1). */
object ImageEncoding {
    const val JPEG_QUALITY = 90

    fun encodeJpeg(bitmap: Bitmap): EncodedImage {
        val output = ByteArrayOutputStream()
        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)) {
            throw ImageDecodeException("JPEG compression failed")
        }
        return EncodedImage(output.toByteArray(), "image/jpeg")
    }
}
