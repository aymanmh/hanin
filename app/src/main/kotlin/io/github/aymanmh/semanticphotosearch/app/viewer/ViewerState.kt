/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.viewer

import io.github.aymanmh.semanticphotosearch.data.media.MediaDetails
import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.MediaId

/** One immutable state for the Viewer screen. */
data class ViewerUiState(
    /** The snapshot token this state belongs to; -1 until [ViewerViewModel.start] ran. */
    val routeToken: Long = -1,
    val snapshot: List<ViewerItem> = emptyList(),
    val visible: List<ViewerItem> = emptyList(),
    val missing: Set<MediaId> = emptySet(),
    /** Videos that exist but whose player failed to open them (13.4 C). */
    val unplayable: Set<MediaId> = emptySet(),
    /** IDs whose image failed to load; kept across existence checks so they keep their placeholder. */
    val loadFailed: Set<MediaId> = emptySet(),
    val currentItem: ViewerItem? = null,
    val currentIndex: Int = 0,
    val initialized: Boolean = false,
    /** True/false once the index was checked for [currentItem]; null while checking. */
    val currentIndexed: Boolean? = null,
    /** A name-match video's earliest indexed frame; null for photos or a video with no frame. */
    val currentFirstFrameMs: Long? = null,
    val infoOpen: Boolean = false,
    val infoLoading: Boolean = false,
    val info: ViewerInfo? = null,
) {
    val currentId: MediaId? get() = currentItem?.id
}

data class ViewerInfo(
    val details: MediaDetails,
    val index: ViewerIndexInfo?,
    val runtimeVersion: String,
    /** A video's opened moment (the matching frame, or 0 for a name match); null for photos. */
    val openedAtMs: Long? = null,
    /** A video's kept frame count; null for photos or when the video is not indexed. */
    val framesIndexed: Int? = null,
)

data class ViewerIndexInfo(
    val modelId: String,
    val quantization: String,
    val visionTokens: Int,
    val backend: BackendKind,
)
