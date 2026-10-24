/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aymanmh.semanticphotosearch.domain.EncodedImage
import io.github.aymanmh.semanticphotosearch.domain.ImageDecodeException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ImagePreprocessor
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        suspend fun preprocess(file: File): EncodedImage =
            withContext(Dispatchers.IO) {
                val bytes =
                    try {
                        file.readBytes()
                    } catch (t: IOException) {
                        throw ImageErrorMapping.map(ImageOperation.OPEN, t)
                    }
                decodeAndCompress(bytes)
            }

        suspend fun preprocess(uri: Uri): EncodedImage =
            withContext(Dispatchers.IO) {
                val bytes =
                    try {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: throw IOException("Could not open image")
                    } catch (t: IOException) {
                        throw ImageErrorMapping.map(ImageOperation.OPEN, t)
                    }
                decodeAndCompress(bytes)
            }

        private fun decodeAndCompress(bytes: ByteArray): EncodedImage {
            val bitmap =
                try {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
                        val target = ImageSizing.targetSize(info.size.width, info.size.height)
                        decoder.setTargetSize(target.width, target.height)
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                } catch (t: Exception) {
                    throw ImageErrorMapping.map(ImageOperation.DECODE, t)
                }

            try {
                val output = ByteArrayOutputStream()
                try {
                    if (!bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)) {
                        throw ImageDecodeException("JPEG compression failed")
                    }
                } catch (t: Exception) {
                    throw ImageErrorMapping.map(ImageOperation.COMPRESS, t)
                }
                return EncodedImage(output.toByteArray(), "image/jpeg")
            } finally {
                bitmap.recycle()
            }
        }

        private companion object {
            const val JPEG_QUALITY = 90
        }
    }
