/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Ranking over the in-memory search cache (§3.5). Implemented by SearchCache in :data. */
interface VectorSearch {
    /** Best first, at most [k]. Rows outside [filters] or in [exclude] are never considered. */
    suspend fun topK(
        query: Embedding,
        filters: SearchFilters,
        k: Int,
        exclude: Set<MediaId> = emptySet(),
    ): List<ScoredItem>

    /** Items whose tokenized name matches every word (FileNameMatcher.matches); filtered (kinds included); newest first; at most [cap]. */
    suspend fun nameMatches(
        queryWords: List<String>,
        filters: SearchFilters,
        cap: Int,
    ): List<NameMatch>
}

enum class ModelStatus {
    READY,
    MISSING,
}

/** Model file on the device. Implemented by ModelFilesImpl in :data. */
interface ModelFiles {
    /** By file size against the pinned size. Cheap; never hashes. */
    fun status(): ModelStatus

    /** Full SHA-256 against the pinned hash (~1–2 s). Stores model_file_sha256 on success. */
    suspend fun verify(): Boolean
}

/** Indexing state that is not a user setting. Implemented over DataStore (§4) in :data. */
interface IndexRunStore {
    suspend fun pendingMassRemoval(): PendingMassRemoval?

    suspend fun setPendingMassRemoval(value: PendingMassRemoval?)

    /** Volume -> version. */
    suspend fun mediaStoreVersions(): Map<String, String>

    suspend fun setMediaStoreVersions(versions: Map<String, String>)

    suspend fun lastAccessLevel(): PhotoAccess?

    suspend fun setLastAccessLevel(access: PhotoAccess)

    /** Eligible items at the last diff, split by kind; both 0 before the first diff. */
    suspend fun lastEligibleCounts(): EligibleCounts

    suspend fun setLastEligibleCounts(counts: EligibleCounts)

    /** Catalog photos in excluded folders; written during DIFFING after a successful catalog read. */
    suspend fun lastExcludedCount(): Int

    suspend fun setLastExcludedCount(count: Int)

    /** 0 = never. */
    suspend fun lastUpdateCompletedMs(): Long

    suspend fun setLastUpdateCompletedMs(ms: Long)

    val bulkIndexInProgress: Flow<Boolean>

    /** Trigger of the interrupted bulk service run, "" when none. */
    val bulkIndexTrigger: Flow<String>

    /**
     * Sets the bulk flag and, when [value] is true, the persisted [trigger] in one write. When
     * [value] is false both the flag and the trigger are cleared.
     */
    suspend fun setBulkIndexInProgress(
        value: Boolean,
        trigger: IndexTrigger? = null,
    )

    val userPaused: Flow<Boolean>

    suspend fun setUserPaused(value: Boolean)
}

/**
 * Eligible items at the last diff, split by kind (patch 13.2, B2). The video scope can change
 * without an indexing run (turning **Search videos** off), so the pending count must be derivable
 * for the current scope from the stored scope rather than from a mixed total.
 */
data class EligibleCounts(
    val photos: Int = 0,
    val videos: Int = 0,
) {
    fun total(indexVideos: Boolean): Int = photos + if (indexVideos) videos else 0

    /** The banner's inactive pending rule; never below 0. */
    fun pending(
        indexVideos: Boolean,
        indexed: Int,
        skipped: Int,
    ): Int = (total(indexVideos) - indexed - skipped).coerceAtLeast(0)
}

data class PendingMassRemoval(
    val count: Int,
    val firstSeenMs: Long,
)

/** Active pause reasons. Slice 4 binds an always-empty implementation; slice 5 the real one. */
interface PauseConditions {
    val active: Flow<Set<PauseReason>>
}

/** Implemented by IndexingCoordinator in :data. */
interface IndexingControl {
    /** Drop/start rules of runtime-behaviour.md §1 apply. */
    fun request(trigger: IndexTrigger)

    /**
     * Stops any active run at the next photo boundary, waits for it to end, and runs [block]
     * while no run can start. Triggers arriving meanwhile are dropped.
     */
    suspend fun <T> withIndexingStopped(block: suspend () -> T): T
}

/** User's approval to download the model over mobile data (`code-contracts.md` §1.5a). */
interface ModelDownloadPrefs {
    val mobileDataAllowed: Flow<Boolean>

    suspend fun setMobileDataAllowed(value: Boolean)
}

/** Process-wide charging state, seeded at process start (slice 9.2). */
interface ChargingState {
    val charging: StateFlow<Boolean>
}
