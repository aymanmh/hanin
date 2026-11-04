/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.media

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aymanmh.semanticphotosearch.domain.CatalogUnavailableException
import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads one photo's or video's details and checks a batch of IDs against MediaStore. Read-only,
 * uses the same Files URI and synthetic external volume as the catalog, and leaves
 * pending/trashed items to MediaStore's default matching.
 */
@Singleton
class MediaDetailsSourceImpl
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : MediaDetailsSource {
        private val resolver: ContentResolver = context.contentResolver

        override suspend fun details(id: MediaId): MediaDetails? =
            withContext(Dispatchers.IO) {
                val cursor =
                    query(
                        projection = DETAILS_PROJECTION,
                        selection = "${MediaStore.MediaColumns._ID} = ?",
                        args = arrayOf(id.value.toString()),
                    )
                cursor.use {
                    if (!it.moveToFirst()) return@withContext null
                    it.toDetails()
                }
            }

        override suspend fun existing(ids: Collection<MediaId>): Set<MediaId> =
            withContext(Dispatchers.IO) {
                if (ids.isEmpty()) return@withContext emptySet()

                val found = HashSet<MediaId>(ids.size)
                for (chunk in ids.toSet().chunked(MAX_IDS_PER_QUERY)) {
                    val selection =
                        "${MediaStore.MediaColumns._ID} IN (${chunk.joinToString(",") { "?" }})"
                    val cursor =
                        query(
                            projection = EXISTING_PROJECTION,
                            selection = selection,
                            args = chunk.map { it.value.toString() }.toTypedArray(),
                        )
                    cursor.use {
                        val idColumn = it.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                        while (it.moveToNext()) {
                            found += MediaId(it.getLong(idColumn))
                        }
                    }
                }
                found
            }

        private fun query(
            projection: Array<String>,
            selection: String,
            args: Array<String>,
        ): Cursor =
            try {
                resolver.query(FILES_URI, projection, selection, args, null)
                    ?: throw CatalogUnavailableException("MediaItem details query returned no cursor")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (unavailable: CatalogUnavailableException) {
                throw unavailable
            } catch (error: SecurityException) {
                throw CatalogUnavailableException("MediaItem details query failed", error)
            }

        private fun Cursor.toDetails(): MediaDetails {
            val dateTaken = getLong(getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN))
            val dateAdded = getLong(getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED))
            return MediaDetails(
                id = MediaId(getLong(getColumnIndexOrThrow(MediaStore.MediaColumns._ID))),
                displayName = getString(getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)) ?: "",
                relativePath = getString(getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)),
                volume = getString(getColumnIndexOrThrow(MediaStore.MediaColumns.VOLUME_NAME)).orEmpty(),
                dateTakenMs = if (dateTaken > 0) dateTaken else dateAdded * 1_000L,
                sizeBytes = getLong(getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)),
                width = getInt(getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)),
                height = getInt(getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)),
                orientation = getInt(getColumnIndexOrThrow(MediaStore.MediaColumns.ORIENTATION)),
                mimeType = getString(getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)) ?: "",
                kind =
                    if (getInt(getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)) ==
                        MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                    ) {
                        MediaKind.VIDEO
                    } else {
                        MediaKind.PHOTO
                    },
                durationMs = getLong(getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)),
            )
        }

        private companion object {
            const val MAX_IDS_PER_QUERY = 500

            val FILES_URI: Uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)

            val DETAILS_PROJECTION =
                arrayOf(
                    MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    MediaStore.MediaColumns.VOLUME_NAME,
                    MediaStore.MediaColumns.DATE_TAKEN,
                    MediaStore.MediaColumns.DATE_ADDED,
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.WIDTH,
                    MediaStore.MediaColumns.HEIGHT,
                    MediaStore.MediaColumns.ORIENTATION,
                    MediaStore.MediaColumns.MIME_TYPE,
                    MediaStore.Files.FileColumns.MEDIA_TYPE,
                    MediaStore.MediaColumns.DURATION,
                )
            val EXISTING_PROJECTION = arrayOf(MediaStore.MediaColumns._ID)
        }
    }
