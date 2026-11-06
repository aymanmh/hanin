/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

/** The eligible catalog scope stored beside the index (13.4 A, unified in 13.6). */
internal data class CatalogEligibility(
    val counts: EligibleCounts,
    val excluded: Int,
    val access: PhotoAccess,
)

/** Counts the eligible photos/videos exactly as a diff does (excluded folders removed). */
internal fun catalogEligibility(
    media: List<MediaItem>,
    appSettings: AppSettings,
    access: PhotoAccess,
): CatalogEligibility =
    CatalogEligibility(
        counts =
            EligibleCounts(
                photos = media.count { it.kind == MediaKind.PHOTO && it.bucketId !in appSettings.excludedBucketIds },
                videos = media.count { it.kind == MediaKind.VIDEO && it.bucketId !in appSettings.excludedBucketIds },
            ),
        excluded = media.count { it.kind == MediaKind.PHOTO && it.bucketId in appSettings.excludedBucketIds },
        access = access,
    )

/** Writes only the values that changed, so a resume with no catalog change does not touch DataStore. */
internal suspend fun writeEligibility(
    runStore: IndexRunStore,
    eligibility: CatalogEligibility,
) {
    if (runStore.lastEligibleCounts() != eligibility.counts) runStore.setLastEligibleCounts(eligibility.counts)
    if (runStore.lastExcludedCount() != eligibility.excluded) runStore.setLastExcludedCount(eligibility.excluded)
    if (runStore.lastAccessLevel() != eligibility.access) runStore.setLastAccessLevel(eligibility.access)
}

/**
 * The one prune operation (13.6): delete the rows/frames/failure rows for IDs that are gone and
 * write the eligible scope in the same suspend call. Every path that drops index rows for missing
 * items uses this or [ReconcileIndex], so the indexed count and the pending scope cannot diverge.
 * The scope is written first: a cancellation between the two steps then leaves pending at 0
 * (clamped) instead of a stale positive, and the next reconcile deletes the orphan row.
 */
internal suspend fun pruneAndWriteEligibility(
    vectorIndex: VectorIndex,
    runStore: IndexRunStore,
    ids: Collection<MediaId>,
    eligibility: CatalogEligibility,
) {
    writeEligibility(runStore, eligibility)
    if (ids.isNotEmpty()) vectorIndex.delete(ids)
}
