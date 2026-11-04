/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

import io.github.aymanmh.semanticphotosearch.domain.fake.FakeClock
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeDescriptors
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeEmbedder
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeEmbedderFactory
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeFailureLog
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeIndexRunStore
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeModelEngine
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeModelFiles
import io.github.aymanmh.semanticphotosearch.domain.fake.FakePauseConditions
import io.github.aymanmh.semanticphotosearch.domain.fake.FakePhotoCatalog
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeSettingsRepository
import io.github.aymanmh.semanticphotosearch.domain.fake.FakeVectorIndex
import kotlinx.coroutines.flow.toList

internal fun photo(
    id: Long,
    generationModified: Long = 1,
    dateTakenMs: Long = id * 1000,
    bucketId: Long = 1,
    volume: String = "external_primary",
) = MediaItem(
    id = MediaId(id),
    kind = MediaKind.PHOTO,
    volume = volume,
    displayName = "photo_$id.jpg",
    bucketId = bucketId,
    bucketName = "Camera",
    dateTakenMs = dateTakenMs,
    generationModified = generationModified,
    mimeType = "image/jpeg",
    sizeBytes = 100,
    width = 100,
    height = 100,
    durationMs = 0,
)

internal fun indexedPhoto(
    id: Long,
    generationModified: Long = 1,
    volume: String = "external_primary",
    dateTakenMs: Long = id * 1000,
    bucketId: Long = 1,
) = IndexedPhoto(
    id = MediaId(id),
    volume = volume,
    embedding = Embedding.of(floatArrayOf(1f, 0f)),
    backend = BackendKind.CPU,
    generationModified = generationModified,
    dateTakenMs = dateTakenMs,
    bucketId = bucketId,
    displayName = "photo_$id.jpg",
)

internal class Environment(
    val visionTokens: Int = 70,
    val clock: FakeClock = FakeClock(1_000),
    photos: List<MediaItem> = emptyList(),
    access: PhotoAccess = PhotoAccess.FULL,
    advanceMsPerEmbed: Long = 0,
) {
    val settings: FakeSettingsRepository = FakeSettingsRepository(AppSettings(visionTokens = visionTokens))
    val catalog: FakePhotoCatalog = FakePhotoCatalog(photos.toMutableList(), access)
    val index: FakeVectorIndex = FakeVectorIndex()
    val failureLog: FakeFailureLog = FakeFailureLog()
    val embedder: FakeEmbedder =
        FakeEmbedder(
            backend = BackendKind.CPU,
            descriptor = FakeDescriptors.forTokens(visionTokens),
            clock = clock,
            advancedPerEmbedMs = advanceMsPerEmbed,
        )
    val engine: FakeModelEngine = FakeModelEngine(embedder)
    val factory: FakeEmbedderFactory = FakeEmbedderFactory()
    val modelFiles: FakeModelFiles = FakeModelFiles()
    val runStore: FakeIndexRunStore = FakeIndexRunStore()
    val pauses: FakePauseConditions = FakePauseConditions()
    val runIndexing: RunIndexing =
        RunIndexing(
            catalog = catalog,
            vectorIndex = index,
            failureLog = failureLog,
            engine = engine,
            embedderFactory = factory,
            modelFiles = modelFiles,
            settings = settings,
            runStore = runStore,
            pauses = pauses,
            clock = clock,
        )

    fun seedIndexed(photo: IndexedPhoto) {
        index.seed(photo)
    }

    fun seedMatchingMetadata() {
        index.metadataValue = IndexMetadata.from(FakeDescriptors.forTokens(visionTokens), clock.nowMs())
    }

    fun row(id: Long): IndexedPhoto? = index.rows[MediaId(id)]
}

internal fun environment(
    visionTokens: Int = 70,
    clock: FakeClock = FakeClock(1_000),
    photos: List<MediaItem> = emptyList(),
    access: PhotoAccess = PhotoAccess.FULL,
    advanceMsPerEmbed: Long = 0,
): Environment =
    Environment(
        visionTokens = visionTokens,
        clock = clock,
        photos = photos,
        access = access,
        advanceMsPerEmbed = advanceMsPerEmbed,
    )

internal suspend fun Environment.runForTest(): List<IndexProgress> = runIndexing.run(IndexTrigger.FIRST_INDEX, BackendKind.CPU).toList()
