/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * The number of photos search can currently find: indexed rows ∩ currently eligible photos
 * (patch 8.3, item C). Eligibility is the same rule the diff uses: the access level's catalog minus
 * the excluded folders. Vectors of an excluded folder survive until a run removes them, so the raw
 * row count is not the searchable count.
 *
 * [exposed] lets a caller pass a catalog it already holds; null reads the catalog.
 */
internal fun searchableCount(
    indexed: Set<MediaId>,
    exposed: Collection<MediaItem>,
    excludedBucketIds: Set<Long>,
    access: PhotoAccess,
): Int {
    if (access == PhotoAccess.NONE || indexed.isEmpty()) return 0
    return exposed.count { it.id in indexed && it.bucketId !in excludedBucketIds }
}

/** Shared by the banner and the completion notification; the only searchable-count logic. */
class SearchableCount
    @Inject
    constructor(
        private val catalog: MediaCatalog,
        private val vectorIndex: VectorIndex,
        private val settings: SettingsRepository,
    ) {
        /** Returns null when the catalog cannot be read (callers keep their previous value). */
        suspend operator fun invoke(exposed: Collection<MediaItem>? = null): Int? {
            val access = catalog.accessLevel()
            if (access == PhotoAccess.NONE) return 0
            val indexed = vectorIndex.indexedGenerations().keys
            if (indexed.isEmpty()) return 0
            val appSettings = settings.settings.first()
            val media =
                exposed ?: try {
                    catalog.allMedia(includeVideos = appSettings.indexVideos && catalog.videoAccess())
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    return null
                }
            return searchableCount(indexed, media, appSettings.excludedBucketIds, access)
        }
    }
