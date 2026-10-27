/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.search

import io.github.aymanmh.semanticphotosearch.domain.EmbedderFactory
import io.github.aymanmh.semanticphotosearch.domain.ScoringConfig
import io.github.aymanmh.semanticphotosearch.domain.ScoringConfigProvider
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Per-index-key scoring thresholds (`spec.md` §5.4), including the minimum score floor. Only the
 * 70-token key is calibrated; 140
 * tokens stays uncalibrated until E-2 (§10 rule 6). Any other key gets the defaults with a warning
 * that names the index key and nothing else, so a model change cannot silently reuse stale numbers.
 */
@Singleton
class ScoringConfigProviderImpl
    @Inject
    constructor(
        embedderFactory: EmbedderFactory,
    ) : ScoringConfigProvider {
        private val calibratedKey: String = embedderFactory.descriptorFor(CALIBRATED_VISION_TOKENS).indexKey

        override fun forIndex(indexKey: String): ScoringConfig {
            if (indexKey == calibratedKey) return ScoringConfig.DEFAULT
            Timber.w("No calibrated scoring config for index key %s; using the defaults", indexKey)
            return ScoringConfig.DEFAULT
        }

        private companion object {
            /** The only calibrated budget: 70 tokens (`spec.md` §3.4, §5.4). 140 waits for E-2. */
            const val CALIBRATED_VISION_TOKENS = 70
        }
    }
