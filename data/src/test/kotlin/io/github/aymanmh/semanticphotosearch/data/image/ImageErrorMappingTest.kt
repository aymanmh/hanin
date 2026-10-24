/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.image

import io.github.aymanmh.semanticphotosearch.domain.ImageDecodeException
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ImageErrorMappingTest {
    @Test
    fun decoderIOExceptionBecomesImageDecodeException() {
        val error = FakeDecodeException()

        val mapped = ImageErrorMapping.map(ImageOperation.DECODE, error)

        assertTrue(mapped is ImageDecodeException)
        assertSame(error, mapped.cause)
    }

    @Test
    fun openIOExceptionIsLeftUnchanged() {
        val error = IOException("open failed")

        assertSame(error, ImageErrorMapping.map(ImageOperation.OPEN, error))
    }

    private class FakeDecodeException : IOException("decode failed")
}
