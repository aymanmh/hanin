/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

object IndexDiff {
    data class Plan(
        val toIndex: List<MediaId>, // newest first
        val toRemove: Set<MediaId>,
        val toReindex: List<MediaId>, // generation changed, newest first
    )

    /**
     * eligible = catalog - excluded folders; toIndex = eligible - indexed - skipped;
     * toRemove = indexed - eligible; toReindex = indexed with a higher catalog generation.
     * A skipped photo whose generation changed is moved back into toIndex.
     * For photos on a volume in [rebuiltVolumes] (MediaStore version changed), an indexed photo is
     * reindexed when its catalog generation != the stored one (not only when higher).
     * Must only be called with a successful catalog read (MediaCatalog throws otherwise).
     */
    fun plan(
        catalog: List<MediaItem>,
        excludedBucketIds: Set<Long>,
        indexed: Map<MediaId, Long>,
        skipped: Map<MediaId, SkippedPhoto>,
        rebuiltVolumes: Set<String> = emptySet(),
    ): Plan {
        val eligible = catalog.filter { it.bucketId !in excludedBucketIds }
        val eligibleIds = eligible.mapTo(mutableSetOf()) { it.id }

        val toIndex = mutableListOf<MediaItem>()
        val toReindex = mutableListOf<MediaItem>()
        for (photo in eligible) {
            val indexedGeneration = indexed[photo.id]
            if (indexedGeneration != null) {
                val generationChanged = photo.generationModified != indexedGeneration
                val shouldReindex =
                    if (photo.volume in rebuiltVolumes) {
                        generationChanged
                    } else {
                        photo.generationModified > indexedGeneration
                    }
                if (shouldReindex) {
                    toReindex += photo
                }
            } else {
                val skippedPhoto = skipped[photo.id]
                val stillSkipped =
                    skippedPhoto != null && skippedPhoto.generationModified == photo.generationModified
                if (!stillSkipped) {
                    toIndex += photo
                }
            }
        }

        return Plan(
            toIndex = toIndex.sortedWith(NEWEST_FIRST).map { it.id },
            toRemove = indexed.keys.filterNotTo(mutableSetOf()) { it in eligibleIds },
            toReindex = toReindex.sortedWith(NEWEST_FIRST).map { it.id },
        )
    }

    private val NEWEST_FIRST: Comparator<MediaItem> =
        compareByDescending<MediaItem> { it.dateTakenMs }.thenByDescending { it.id.value }
}
