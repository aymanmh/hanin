/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import io.github.aymanmh.semanticphotosearch.data.db.IndexFailureDao
import io.github.aymanmh.semanticphotosearch.data.db.IndexFailureEntity
import io.github.aymanmh.semanticphotosearch.data.db.PhotoIndexDatabase
import io.github.aymanmh.semanticphotosearch.domain.Clock
import io.github.aymanmh.semanticphotosearch.domain.FailureLog
import io.github.aymanmh.semanticphotosearch.domain.FailureReason
import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
import io.github.aymanmh.semanticphotosearch.domain.SkippedPhoto
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FailureLogImpl
    @Inject
    constructor(
        private val database: PhotoIndexDatabase,
        private val failureDao: IndexFailureDao,
        private val clock: Clock,
    ) : FailureLog {
        override suspend fun recordFailure(
            id: MediaId,
            kind: MediaKind,
            generationModified: Long,
            reason: FailureReason,
        ) {
            inTransaction {
                val attempts = (failureDao.get(id.value)?.attempts ?: 0) + 1
                failureDao.upsert(
                    IndexFailureEntity(
                        mediaId = id.value,
                        attempts = attempts,
                        kind = kind.name,
                        reason = reason.name,
                        generationModified = generationModified,
                        lastAttemptMs = clock.nowMs(),
                    ),
                )
            }
        }

        override suspend fun recordSkipped(
            id: MediaId,
            kind: MediaKind,
            generationModified: Long,
            reason: FailureReason,
        ) {
            inTransaction {
                val attempts = maxOf(failureDao.get(id.value)?.attempts ?: 0, FailureLog.MAX_ATTEMPTS)
                failureDao.upsert(
                    IndexFailureEntity(
                        mediaId = id.value,
                        attempts = attempts,
                        kind = kind.name,
                        reason = reason.name,
                        generationModified = generationModified,
                        lastAttemptMs = clock.nowMs(),
                    ),
                )
            }
        }

        override suspend fun skipped(): Map<MediaId, SkippedPhoto> =
            failureDao
                .skipped()
                .associate { entity ->
                    MediaId(entity.mediaId) to
                        SkippedPhoto(
                            id = MediaId(entity.mediaId),
                            attempts = entity.attempts,
                            reason =
                                FailureReason.entries.firstOrNull { it.name == entity.reason }
                                    ?: FailureReason.UNKNOWN,
                            generationModified = entity.generationModified,
                        )
                }

        override suspend fun failureKinds(): Map<MediaId, MediaKind> =
            failureDao
                .failureKinds()
                .associate { row ->
                    MediaId(row.mediaId) to
                        (MediaKind.entries.firstOrNull { it.name == row.kind } ?: MediaKind.PHOTO)
                }

        override suspend fun clear(id: MediaId) {
            inTransaction {
                failureDao.delete(listOf(id.value), MediaKind.PHOTO.name)
                failureDao.delete(listOf(id.value), MediaKind.VIDEO.name)
            }
        }

        override suspend fun clearAll() {
            failureDao.clearAll()
        }

        private suspend fun <T> inTransaction(block: suspend () -> T): T =
            database.useWriterConnection { transactor ->
                transactor.immediateTransaction { block() }
            }
    }
