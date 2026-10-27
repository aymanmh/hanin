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
 */
internal fun reconcilePlan(
    access: PhotoAccess,
    indexed: Map<MediaId, Long>,
    exposed: Map<MediaId, Long>,
    indexedVolumes: Map<MediaId, String>,
    mountedVolumes: Set<String>,
): ReconcilePlan {
    if (access == PhotoAccess.NONE) {
        return ReconcilePlan(removed = emptySet(), indexingNeeded = false, purgeAll = true)
    }
    val removed =
        (indexed.keys - exposed.keys)
            .filterNot { id -> indexedVolumes[id]?.let { it !in mountedVolumes } == true }
            .toSet()
    val needsIndexing = exposed.any { (id, generation) -> indexed[id] != generation }
    return ReconcilePlan(removed = removed, indexingNeeded = needsIndexing, purgeAll = false)
}

/** Outcome of [ReconcileIndex]; `Unavailable` leaves everything untouched after a failed query. */
sealed interface ReconcileResult {
    data object NoChange : ReconcileResult

    /** The catalog could not be read; nothing was deleted (never wipe on a failed query). */
    data object Unavailable : ReconcileResult

    data class Changed(
        val removed: Int,
        val purged: Boolean,
        val indexingNeeded: Boolean,
    ) : ReconcileResult {
        val indexChanged: Boolean get() = removed > 0 || purged
    }
}

/**
 * Reconciles the index with the catalog on every app start and resume (patch 8.2, item D):
 * a revoke purges, a narrowed selection prunes, and added photos ask for a run. The caller runs it
 * off the main thread; the pure decision is [reconcilePlan].
 */
class ReconcileIndex
    @Inject
    constructor(
        private val catalog: PhotoCatalog,
        private val vectorIndex: VectorIndex,
        private val embedderFactory: EmbedderFactory,
        private val settings: SettingsRepository,
        private val clock: Clock,
    ) {
        suspend operator fun invoke(): ReconcileResult {
            val access = catalog.accessLevel()
            val indexed = vectorIndex.indexedGenerations()
            if (access == PhotoAccess.NONE) {
                // Nothing indexed means nothing to purge; this also makes repeated resumes cheap.
                if (indexed.isEmpty()) return ReconcileResult.NoChange
                val hadVectors = indexed.size
                val visionTokens = settings.settings.first().visionTokens
                vectorIndex.resetFor(
                    IndexMetadata.from(
                        d = embedderFactory.descriptorFor(visionTokens),
                        createdAtMs = clock.nowMs(),
                    ),
                )
                return ReconcileResult.Changed(removed = hadVectors, purged = true, indexingNeeded = false)
            }
            val exposed =
                try {
                    catalog.allPhotos().associate { it.id to it.generationModified }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    return ReconcileResult.Unavailable
                }
            val plan =
                reconcilePlan(
                    access = access,
                    indexed = indexed,
                    exposed = exposed,
                    indexedVolumes = vectorIndex.indexedVolumes(),
                    mountedVolumes = catalog.mountedVolumes(),
                )
            if (plan.removed.isNotEmpty()) vectorIndex.delete(plan.removed)
            return if (plan.noChange) {
                ReconcileResult.NoChange
            } else {
                ReconcileResult.Changed(
                    removed = plan.removed.size,
                    purged = false,
                    indexingNeeded = plan.indexingNeeded,
                )
            }
        }
    }
