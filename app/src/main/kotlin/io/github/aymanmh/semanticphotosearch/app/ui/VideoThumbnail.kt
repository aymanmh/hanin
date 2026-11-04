/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.ui

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.util.Size
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.Options
import io.github.aymanmh.semanticphotosearch.domain.MediaId

/**
 * Coil data type for a video's system thumbnail (decision table, slice 12). The fetcher calls
 * `ContentResolver.loadThumbnail`; there is no `coil-video` dependency.
 */
data class VideoThumbnail(
    val id: MediaId,
    val volume: String? = null,
)

/** Read-only content URI for a video, on its own volume when the catalog knows it. */
internal fun videoUri(
    volume: String?,
    id: MediaId,
): Uri {
    val base =
        volume?.takeIf { it.isNotBlank() }?.let { MediaStore.Video.Media.getContentUri(it) }
            ?: MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    return ContentUris.withAppendedId(base, id.value)
}

internal class VideoThumbnailFetcher(
    private val context: Context,
    private val data: VideoThumbnail,
) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val bitmap =
            context.contentResolver.loadThumbnail(
                videoUri(data.volume, data.id),
                Size(THUMBNAIL_SIZE, THUMBNAIL_SIZE),
                null,
            )
        return ImageFetchResult(
            image = bitmap.asImage(),
            isSampled = false,
            dataSource = DataSource.DISK,
        )
    }

    class Factory(
        private val context: Context,
    ) : Fetcher.Factory<VideoThumbnail> {
        override fun create(
            data: VideoThumbnail,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher = VideoThumbnailFetcher(context, data)
    }

    private companion object {
        const val THUMBNAIL_SIZE = 512
    }
}
