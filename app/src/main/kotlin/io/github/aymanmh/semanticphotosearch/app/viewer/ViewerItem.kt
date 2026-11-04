/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.viewer

import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.MediaKind

/**
 * One entry in the Viewer's paging snapshot (slice 13): the media ID, its kind, and the video
 * frame the Viewer should open at. [frameMs] is null for photos and for a video opened from a
 * file-name match, which has no matching moment.
 */
data class ViewerItem(
    val id: MediaId,
    val kind: MediaKind,
    val frameMs: Long? = null,
)
