/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.catalog

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.os.Build
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aymanmh.semanticphotosearch.data.image.ImagePreprocessor
import io.github.aymanmh.semanticphotosearch.domain.CatalogUnavailableException
import io.github.aymanmh.semanticphotosearch.domain.EncodedImage
import io.github.aymanmh.semanticphotosearch.domain.Folder
import io.github.aymanmh.semanticphotosearch.domain.MediaCatalog
import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.MediaItem
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaStorePhotoCatalog
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val preprocessor: ImagePreprocessor,
    ) : MediaCatalog {
        override suspend fun allMedia(): List<MediaItem> =
            withContext(Dispatchers.IO) {
                if (accessLevel() == PhotoAccess.NONE) {
                    throw CatalogUnavailableException("MediaItem access is not granted")
                }

                val uri = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
                try {
                    val cursor =
                        context.contentResolver.query(
                            uri,
                            PROJECTION,
                            SELECTION,
                            MIME_TYPES.toTypedArray(),
                            null,
                        ) ?: throw CatalogUnavailableException("MediaItem query returned no cursor")
                    cursor.use { readAllPhotos(it) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (unavailable: CatalogUnavailableException) {
                    throw unavailable
                } catch (error: Exception) {
                    throw CatalogUnavailableException("MediaItem query failed", error)
                }
            }

        override suspend fun folders(): List<Folder> =
            allMedia()
                .groupBy { it.bucketId }
                .map { (bucketId, photos) ->
                    Folder(
                        bucketId = bucketId,
                        name = photos.first().bucketName,
                        photoCount = photos.size,
                    )
                }.sortedWith(
                    compareBy<Folder> { it.name.lowercase() }.thenBy { it.bucketId },
                )

        override suspend fun readImage(id: MediaId): EncodedImage {
            val uri =
                ContentUris.withAppendedId(
                    MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL),
                    id.value,
                )
            return try {
                preprocessor.preprocess(uri)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: SecurityException) {
                throw IOException("Could not open image", error)
            }
        }

        override fun accessLevel(): PhotoAccess {
            if (context.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                return PhotoAccess.FULL
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                context.checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                return PhotoAccess.PARTIAL
            }
            return PhotoAccess.NONE
        }

        override fun mountedVolumes(): Set<String> = MediaStore.getExternalVolumeNames(context)

        override fun volumeVersions(): Map<String, String> =
            mountedVolumes().associateWith { volume -> MediaStore.getVersion(context, volume) }

        private fun readAllPhotos(cursor: Cursor): List<MediaItem> {
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val volumeColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.VOLUME_NAME)
            val displayNameColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val bucketIdColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_ID)
            val bucketNameColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            val dateTakenColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
            val dateAddedColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            val generationColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.GENERATION_MODIFIED)
            val mimeTypeColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
            val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val widthColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
            val heightColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)

            val photos = ArrayList<MediaItem>(cursor.count.coerceAtLeast(0))
            while (cursor.moveToNext()) {
                val dateTaken = cursor.getLong(dateTakenColumn)
                val dateAdded = cursor.getLong(dateAddedColumn)
                photos +=
                    MediaItem(
                        id = MediaId(cursor.getLong(idColumn)),
                        volume = cursor.getString(volumeColumn) ?: MediaStore.VOLUME_EXTERNAL,
                        displayName = cursor.getString(displayNameColumn) ?: "",
                        bucketId = cursor.getLong(bucketIdColumn),
                        bucketName = cursor.getString(bucketNameColumn) ?: "",
                        dateTakenMs = if (dateTaken > 0) dateTaken else dateAdded * 1_000L,
                        generationModified = cursor.getLong(generationColumn),
                        mimeType = cursor.getString(mimeTypeColumn) ?: "",
                        sizeBytes = cursor.getLong(sizeColumn),
                        width = cursor.getInt(widthColumn),
                        height = cursor.getInt(heightColumn),
                    )
            }
            return photos
        }

        private companion object {
            val MIME_TYPES =
                listOf(
                    "image/jpeg",
                    "image/png",
                    "image/webp",
                    "image/heic",
                    "image/heif",
                    "image/avif",
                    "image/gif",
                )
            val PROJECTION =
                arrayOf(
                    MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.VOLUME_NAME,
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.BUCKET_ID,
                    MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
                    MediaStore.MediaColumns.DATE_TAKEN,
                    MediaStore.MediaColumns.DATE_ADDED,
                    MediaStore.MediaColumns.GENERATION_MODIFIED,
                    MediaStore.MediaColumns.MIME_TYPE,
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.WIDTH,
                    MediaStore.MediaColumns.HEIGHT,
                )
            val SELECTION =
                "${MediaStore.MediaColumns.MIME_TYPE} IN (${MIME_TYPES.joinToString(", ") { "?" }})"
        }
    }
