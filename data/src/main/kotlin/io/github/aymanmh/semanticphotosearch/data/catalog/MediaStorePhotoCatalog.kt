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
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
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
        override suspend fun allMedia(includeVideos: Boolean): List<MediaItem> =
            withContext(Dispatchers.IO) {
                if (accessLevel() == PhotoAccess.NONE) {
                    throw CatalogUnavailableException("Photo access is not granted")
                }

                val uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
                val (selection, selectionArgs) = selection(includeVideos)
                try {
                    val cursor =
                        context.contentResolver.query(
                            uri,
                            PROJECTION,
                            selection,
                            selectionArgs,
                            null,
                        ) ?: throw CatalogUnavailableException("Media query returned no cursor")
                    cursor.use { readAllMedia(it) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (unavailable: CatalogUnavailableException) {
                    throw unavailable
                } catch (error: Exception) {
                    throw CatalogUnavailableException("Media query failed", error)
                }
            }

        override suspend fun folders(includeVideos: Boolean): List<Folder> =
            allMedia(includeVideos)
                .groupBy { it.bucketId }
                .map { (bucketId, items) ->
                    Folder(
                        bucketId = bucketId,
                        name = items.first().bucketName,
                        photoCount = items.count { it.kind == MediaKind.PHOTO },
                        videoCount = items.count { it.kind == MediaKind.VIDEO },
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

        override fun videoAccess(): Boolean {
            if (context.checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                return true
            }
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                context.checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) ==
                PackageManager.PERMISSION_GRANTED
        }

        override fun mountedVolumes(): Set<String> = MediaStore.getExternalVolumeNames(context)

        override fun volumeVersions(): Map<String, String> =
            mountedVolumes().associateWith { volume -> MediaStore.getVersion(context, volume) }

        private fun readAllMedia(cursor: Cursor): List<MediaItem> {
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val mediaTypeColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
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
            val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)

            val items = ArrayList<MediaItem>(cursor.count.coerceAtLeast(0))
            while (cursor.moveToNext()) {
                val dateTaken = cursor.getLong(dateTakenColumn)
                val dateAdded = cursor.getLong(dateAddedColumn)
                items +=
                    MediaItem(
                        id = MediaId(cursor.getLong(idColumn)),
                        kind =
                            if (cursor.getInt(mediaTypeColumn) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO) {
                                MediaKind.VIDEO
                            } else {
                                MediaKind.PHOTO
                            },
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
                        durationMs = cursor.getLong(durationColumn),
                    )
            }
            return items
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
                    MediaStore.Files.FileColumns.MEDIA_TYPE,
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
                    MediaStore.MediaColumns.DURATION,
                )

            fun selection(includeVideos: Boolean): Pair<String, Array<String>> {
                val images =
                    "(${MediaStore.Files.FileColumns.MEDIA_TYPE} = " +
                        "${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE} AND " +
                        "${MediaStore.MediaColumns.MIME_TYPE} IN (${MIME_TYPES.joinToString(", ") { "?" }}))"
                if (!includeVideos) return images to MIME_TYPES.toTypedArray()
                val videos =
                    "(${MediaStore.Files.FileColumns.MEDIA_TYPE} = " +
                        "${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO} AND " +
                        "${MediaStore.MediaColumns.MIME_TYPE} LIKE 'video/%')"
                return "$images OR $videos" to MIME_TYPES.toTypedArray()
            }
        }
    }
