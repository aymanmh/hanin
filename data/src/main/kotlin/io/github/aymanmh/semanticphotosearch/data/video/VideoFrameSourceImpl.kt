/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.video

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aymanmh.semanticphotosearch.data.image.ImageEncoding
import io.github.aymanmh.semanticphotosearch.domain.ImageDecodeException
import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.VideoFrame
import io.github.aymanmh.semanticphotosearch.domain.VideoFrameReader
import io.github.aymanmh.semanticphotosearch.domain.VideoFrameSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/**
 * Opens one MediaMetadataRetriever per video. D-20 (S22, 2026-11-04) confirmed that the retriever
 * returns upright frames (portrait 576x1024, screen recording upright), so no rotation is applied.
 */
@Singleton
class VideoFrameSourceImpl
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : VideoFrameSource {
        override suspend fun open(id: MediaId): VideoFrameReader =
            withContext(Dispatchers.IO) {
                val retriever = MediaMetadataRetriever()
                val uri =
                    ContentUris.withAppendedId(
                        MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL),
                        id.value,
                    )
                try {
                    retriever.setDataSource(context, uri)
                } catch (cancelled: CancellationException) {
                    retriever.release()
                    throw cancelled
                } catch (io: IOException) {
                    retriever.release()
                    throw io
                } catch (error: Exception) {
                    retriever.release()
                    throw IOException("Could not open video", error)
                }

                val hasVideo =
                    try {
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
                    } catch (cancelled: CancellationException) {
                        retriever.release()
                        throw cancelled
                    } catch (error: Exception) {
                        retriever.release()
                        throw ImageDecodeException("Could not read video metadata", error)
                    }
                if (!hasVideo) {
                    retriever.release()
                    throw ImageDecodeException("Video has no decodable video track")
                }
                RetrieverFrameReader(retriever)
            }

        private class RetrieverFrameReader(
            private val retriever: MediaMetadataRetriever,
        ) : VideoFrameReader {
            override suspend fun frameAt(timeMs: Long): VideoFrame =
                withContext(Dispatchers.IO) {
                    val bitmap =
                        try {
                            retriever.getScaledFrameAtTime(
                                timeMs * 1_000L,
                                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                                FRAME_SIZE,
                                FRAME_SIZE,
                            )
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            throw ImageDecodeException("Frame extraction failed", error)
                        } ?: throw ImageDecodeException("No frame at the requested time")

                    try {
                        val luma =
                            try {
                                lumaOf(bitmap)
                            } catch (error: Exception) {
                                throw ImageDecodeException("Frame scaling failed", error)
                            }
                        VideoFrame(image = ImageEncoding.encodeJpeg(bitmap), luma = luma)
                    } finally {
                        bitmap.recycle()
                    }
                }

            override fun close() {
                retriever.release()
            }
        }

        private companion object {
            const val FRAME_SIZE = 1_024
            const val LUMA_WIDTH = 9
            const val LUMA_HEIGHT = 8

            /** Fixed by the FrameHash calibration (`code-contracts.md` §3.3b); do not change alone. */
            fun lumaOf(bitmap: Bitmap): ByteArray {
                val scaled = Bitmap.createScaledBitmap(bitmap, LUMA_WIDTH, LUMA_HEIGHT, true)
                try {
                    val pixels = IntArray(LUMA_WIDTH * LUMA_HEIGHT)
                    scaled.getPixels(pixels, 0, LUMA_WIDTH, 0, 0, LUMA_WIDTH, LUMA_HEIGHT)
                    return ByteArray(pixels.size) { index ->
                        val pixel = pixels[index]
                        val red = (pixel shr 16) and 0xFF
                        val green = (pixel shr 8) and 0xFF
                        val blue = pixel and 0xFF
                        (0.299f * red + 0.587f * green + 0.114f * blue).roundToInt().toByte()
                    }
                } finally {
                    scaled.recycle()
                }
            }
        }
    }
