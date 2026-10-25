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
    val snapshot: List<MediaId> = emptyList(),
    val visible: List<MediaId> = emptyList(),
    val missing: Set<MediaId> = emptySet(),
    /** IDs whose image failed to load; kept across existence checks so they keep their placeholder. */
    val loadFailed: Set<MediaId> = emptySet(),
    val currentId: MediaId? = null,
    val currentIndex: Int = 0,
    val initialized: Boolean = false,
    /** True/false once `VectorIndex.get` was checked for [currentId]; null while checking. */
    val currentIndexed: Boolean? = null,
    val infoOpen: Boolean = false,
    val infoLoading: Boolean = false,
    val info: ViewerInfo? = null,
)

data class ViewerInfo(
    val details: MediaDetails,
    val index: ViewerIndexInfo?,
    val runtimeVersion: String,
)

data class ViewerIndexInfo(
    val modelId: String,
    val quantization: String,
    val visionTokens: Int,
    val backend: BackendKind,
)
