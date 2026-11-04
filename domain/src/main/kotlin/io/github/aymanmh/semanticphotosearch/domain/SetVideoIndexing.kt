/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import javax.inject.Inject

/**
 * Turns video indexing on or off (`code-contracts.md` §1.9, rev. 4.0).
 *
 * Enabling writes the setting and requests the normal update path. Disabling deletes the video
 * index with indexing stopped, so the diff and the large-drop guard never see it, and no trigger
 * is requested.
 */
class SetVideoIndexing
    @Inject
    constructor(
        private val vectorIndex: VectorIndex,
        private val settings: SettingsRepository,
        private val indexing: IndexingControl,
    ) {
        suspend operator fun invoke(enabled: Boolean) {
            if (enabled) {
                settings.update { it.copy(indexVideos = true) }
                indexing.request(IndexTrigger.APP_OPEN)
            } else {
                indexing.withIndexingStopped {
                    vectorIndex.deleteAllVideos()
                    settings.update { it.copy(indexVideos = false) }
                }
            }
        }
    }
