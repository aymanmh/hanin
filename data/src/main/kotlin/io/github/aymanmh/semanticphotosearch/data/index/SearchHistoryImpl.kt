/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import io.github.aymanmh.semanticphotosearch.data.db.PhotoIndexDatabase
import io.github.aymanmh.semanticphotosearch.data.db.SearchHistoryDao
import io.github.aymanmh.semanticphotosearch.data.db.SearchHistoryEntity
import io.github.aymanmh.semanticphotosearch.domain.Clock
import io.github.aymanmh.semanticphotosearch.domain.SearchHistory
import io.github.aymanmh.semanticphotosearch.domain.SettingsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class SearchHistoryImpl
    @Inject
    constructor(
        private val database: PhotoIndexDatabase,
        private val historyDao: SearchHistoryDao,
        private val settings: SettingsRepository,
        private val clock: Clock,
    ) : SearchHistory {
        override val recent: Flow<List<String>> =
            settings.settings
                .map { it.historyEnabled }
                .distinctUntilChanged()
                .flatMapLatest { enabled ->
                    if (enabled) {
                        historyDao.recent().map { rows -> rows.map { it.query } }
                    } else {
                        flowOf(emptyList())
                    }
                }

        override suspend fun add(query: String) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return
            if (!settings.settings.first().historyEnabled) return
            inTransaction {
                historyDao.upsert(SearchHistoryEntity(query = trimmed, usedAtMs = clock.nowMs()))
                historyDao.trimToTwenty()
            }
        }

        override suspend fun remove(query: String) {
            historyDao.delete(query.trim())
        }

        override suspend fun clear() {
            historyDao.clear()
        }

        private suspend fun <T> inTransaction(block: suspend () -> T): T =
            database.useWriterConnection { transactor ->
                transactor.immediateTransaction { block() }
            }
    }
