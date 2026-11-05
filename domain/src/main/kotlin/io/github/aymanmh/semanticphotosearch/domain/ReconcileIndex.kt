/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * What one reconcile pass has to change. Pure: computed from what the index holds and what
 * MediaStore currently exposes (patch 8.2, item D).
 */
internal data class ReconcilePlan(
    val removed: Set<MediaId>,
    val indexingNeeded: Boolean,
    val purgeAll: Boolean,
) {
    val indexChanged: Boolean get() = purgeAll || removed.isNotEmpty()
    val noChange: Boolean get() = !indexChanged && !indexingNeeded
}

/**
 * Compares the index with the exposed catalog in both directions.
 *
 * - `NONE` access is a revoke: the index and its embeddings are purged.
 * - Rows no longer exposed are pruned, except photos on an unmounted volume (the §4.4 guard: an
 *   SD card that is out must not wipe its vectors).
 * - Photos the catalog exposes but the index lacks (or whose generation changed) need a run.
 *   Photos in excluded folders are not expected in the index and never trigger that run (slice
 *   9.2: they caused a no-op APP_OPEN on every resume).
 */
internal fun reconcilePlan(
    access: PhotoAccess,
    indexed: Map<MediaId, Long>,
    exposed: Map<MediaId, Long>,
    indexedVolumes: Map<MediaId, String>,
    mountedVolumes: Set<String>,
    excludedIds: Set<MediaId> = emptySet(),
): ReconcilePlan {
    if (access == PhotoAccess.NONE) {
        return ReconcilePlan(removed = emptySet(), indexingNeeded = false, purgeAll = true)
    }
    val removed =
        (indexed.keys - exposed.keys)
            .filterNot { id -> indexedVolumes[id]?.let { it !in mountedVolumes } == true }
            .toSet()
    val needsIndexing =
        exposed.any { (id, generation) -> id !in excludedIds && indexed[id] != generation }
    return ReconcilePlan(removed = removed, indexingNeeded = needsIndexing, purgeAll = false)
}

/** Testable seam for the permission-result re-check (slice 9.4). */
fun interface IndexReconciler {
    suspend operator fun invoke(): ReconcileResult
}

/** Outcome of [ReconcileIndex]; `Unavailable` leaves everything untouched after a failed query. */
sealed interface ReconcileResult {
    data object NoChange : ReconcileResult

    /** The catalog could not be read; nothing was deleted (never wipe on a failed query). */
    data object Unavailable : ReconcileResult

    /**
     * The exposure looked like a rescan (empty or far smaller than the index) and was not pruned on
     * the first pass; the next reconcile re-checks, and the pass prunes only after
     * [ReconcileIndex.PRUNE_CONFIRM_MS].
     */
    data class PruneDeferred(
        val wouldRemove: Int,
    ) : ReconcileResult

    data class Changed(
        val removed: Int,
        val purged: Boolean,
        val indexingNeeded: Boolean,
    ) : ReconcileResult {
        val indexChanged: Boolean get() = removed > 0 || purged
    }
}

/**
 * The first pass after a reboot or an OS update can see an empty or partly rescanned MediaStore.
 * Defers the prune when the exposed set is empty or below half the index (patch 8.3, item D1).
 */
internal fun exposureLooksRescanned(
    indexedCount: Int,
    exposedCount: Int,
): Boolean = indexedCount > 0 && exposedCount * 2 < indexedCount

/**
 * True while the suspicious exposure is still unconfirmed. [firstSuspiciousAtMs] is set on the first
 * suspicious pass; pruning happens only after [confirmMs] and only if the exposure is still
 * suspicious. [exposedCount] == 0 always defers until the window passes.
 */
internal fun deferPrune(
    indexedCount: Int,
    exposedCount: Int,
    firstSuspiciousAtMs: Long?,
    nowMs: Long,
    confirmMs: Long,
): Boolean {
    if (!exposureLooksRescanned(indexedCount, exposedCount)) return false
    if (firstSuspiciousAtMs == null) return true
    return nowMs - firstSuspiciousAtMs < confirmMs
}

/**
 * Reconciles the index with the catalog on every app start and resume (patch 8.2, item D):
 * a revoke purges, a narrowed selection prunes, and added photos ask for a run. The caller runs it
 * off the main thread; the pure decision is [reconcilePlan].
 */
class ReconcileIndex
    @Inject
    constructor(
        private val catalog: MediaCatalog,
        private val vectorIndex: VectorIndex,
        private val failureLog: FailureLog,
        private val embedderFactory: EmbedderFactory,
        private val settings: SettingsRepository,
        private val runStore: IndexRunStore,
        private val clock: Clock,
    ) : IndexReconciler {
        /** One suspicious exposure is not enough; a rescan usually settles within this window. */
        private var firstSuspiciousAtMs: Long? = null

        override suspend operator fun invoke(): ReconcileResult {
            val access = catalog.accessLevel()
            val appSettings = settings.settings.first()
            val indexed = vectorIndex.indexedGenerations()
            val failures = failureLog.failureKinds()
            if (access == PhotoAccess.NONE) {
                // A revoke also drops the stored eligible scope: nothing is exposed, so pending
                // must not keep counting the old library (13.4 A).
                recordScope(EligibleCounts(), excluded = 0, access = access)
                // Nothing indexed means nothing to purge; this also makes repeated resumes cheap.
                if (indexed.isEmpty() && failures.isEmpty()) return ReconcileResult.NoChange
                val hadItems = indexed.size + failures.keys.count { it !in indexed }
                val visionTokens = appSettings.visionTokens
                vectorIndex.resetFor(
                    IndexMetadata.from(
                        d = embedderFactory.descriptorFor(visionTokens),
                        createdAtMs = clock.nowMs(),
                    ),
                )
                return ReconcileResult.Changed(removed = hadItems, purged = true, indexingNeeded = false)
            }
            val excludedBucketIds = appSettings.excludedBucketIds
            val includeVideos = appSettings.indexVideos && catalog.videoAccess()
            val media =
                try {
                    catalog.allMedia(includeVideos = includeVideos)
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    return ReconcileResult.Unavailable
                }
            val exposed = media.associate { it.id to it.generationModified }
            // Rev. 4.0: with indexVideos on but no video permission, video rows are left out of the
            // comparison entirely: never pruned and never a run request.
            val comparableIndexed =
                if (appSettings.indexVideos && !includeVideos) {
                    val missing = indexed.keys - exposed.keys
                    val videoIds = missing.filterTo(mutableSetOf()) { vectorIndex.getVideo(it) != null }
                    indexed - videoIds
                } else {
                    indexed
                }
            // Failure-only rows: an ID with an index_failure row and no vector row is invisible to
            // indexedGenerations(), so it would otherwise never be pruned. Video failure rows obey
            // the video rule above.
            val failureOnly =
                failures.filter { (id, kind) ->
                    id !in indexed &&
                        !(appSettings.indexVideos && !includeVideos && kind == MediaKind.VIDEO)
                }
            val excludedIds =
                if (excludedBucketIds.isEmpty()) {
                    emptySet()
                } else {
                    media.filter { it.bucketId in excludedBucketIds }.mapTo(mutableSetOf()) { it.id }
                }
            // An empty catalog with full access is the documented "failed read" case, never a
            // reason to wipe the index (§4.4 rule 1).
            if (access == PhotoAccess.FULL && exposed.isEmpty() && comparableIndexed.isNotEmpty()) {
                return ReconcileResult.Unavailable
            }
            val plan =
                reconcilePlan(
                    access = access,
                    indexed = comparableIndexed,
                    exposed = exposed,
                    indexedVolumes = vectorIndex.indexedVolumes(),
                    mountedVolumes = catalog.mountedVolumes(),
                    excludedIds = excludedIds,
                )
            val failureRemovals = failureOnly.keys.filter { it !in exposed }
            // A successful catalog read is the current eligible scope, even when the prune is
            // deferred. Refreshing it here is what keeps `pending` at 0 after a deletion or a
            // revocation without waiting for an indexing run (13.4 A).
            recordScope(media, appSettings, access)
            // D1: never prune on the first suspicious pass after a reboot/rescan. The arm is
            // process-local, so a process restart re-arms and cannot wipe the index by accident.
            if (deferPrune(
                    indexedCount = comparableIndexed.size + failureOnly.size,
                    exposedCount = exposed.size,
                    firstSuspiciousAtMs = firstSuspiciousAtMs,
                    nowMs = clock.nowMs(),
                    confirmMs = PRUNE_CONFIRM_MS,
                )
            ) {
                if (firstSuspiciousAtMs == null) firstSuspiciousAtMs = clock.nowMs()
                return ReconcileResult.PruneDeferred(
                    wouldRemove = plan.removed.size + failureRemovals.size,
                )
            }
            firstSuspiciousAtMs = null
            val removed = plan.removed + failureRemovals
            if (removed.isNotEmpty()) vectorIndex.delete(removed)
            return if (plan.noChange && failureRemovals.isEmpty()) {
                ReconcileResult.NoChange
            } else {
                ReconcileResult.Changed(
                    removed = removed.size,
                    purged = false,
                    indexingNeeded = plan.indexingNeeded,
                )
            }
        }

        /**
         * Writes the eligible scope exactly as `RunIndexing` would after a successful diff. Only the
         * values that changed are written, so a resume with no catalog change does not touch
         * DataStore. The video count follows what the catalog exposed for this pass: with video
         * indexing on but no video access the exposed set has no videos, so the eligible video
         * count is 0 while their rows are kept (rev. 4.0 rule).
         */
        private suspend fun recordScope(
            media: List<MediaItem>,
            appSettings: AppSettings,
            access: PhotoAccess,
        ) {
            val counts =
                EligibleCounts(
                    photos = media.count { it.kind == MediaKind.PHOTO && it.bucketId !in appSettings.excludedBucketIds },
                    videos = media.count { it.kind == MediaKind.VIDEO && it.bucketId !in appSettings.excludedBucketIds },
                )
            val excluded =
                media.count { it.kind == MediaKind.PHOTO && it.bucketId in appSettings.excludedBucketIds }
            recordScope(counts, excluded, access)
        }

        private suspend fun recordScope(
            counts: EligibleCounts,
            excluded: Int,
            access: PhotoAccess,
        ) {
            if (runStore.lastEligibleCounts() != counts) runStore.setLastEligibleCounts(counts)
            if (runStore.lastExcludedCount() != excluded) runStore.setLastExcludedCount(excluded)
            if (runStore.lastAccessLevel() != access) runStore.setLastAccessLevel(access)
        }

        internal companion object {
            /** Two minutes: long enough for a reboot rescan to settle. */
            const val PRUNE_CONFIRM_MS: Long = 2 * 60 * 1000L
        }
    }
