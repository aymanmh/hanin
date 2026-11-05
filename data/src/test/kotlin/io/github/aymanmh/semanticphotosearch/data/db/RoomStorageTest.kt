/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.db

import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.execSQL
import androidx.room.useWriterConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.cash.turbine.test
import io.github.aymanmh.semanticphotosearch.data.fake.FakeSettingsRepository
import io.github.aymanmh.semanticphotosearch.data.index.FailureLogImpl
import io.github.aymanmh.semanticphotosearch.data.index.SearchHistoryImpl
import io.github.aymanmh.semanticphotosearch.data.index.VectorIndexImpl
import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.Clock
import io.github.aymanmh.semanticphotosearch.domain.Embedding
import io.github.aymanmh.semanticphotosearch.domain.FailureLog
import io.github.aymanmh.semanticphotosearch.domain.FailureReason
import io.github.aymanmh.semanticphotosearch.domain.IndexMetadata
import io.github.aymanmh.semanticphotosearch.domain.IndexedFrame
import io.github.aymanmh.semanticphotosearch.domain.IndexedPhoto
import io.github.aymanmh.semanticphotosearch.domain.IndexedVideo
import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
import io.github.aymanmh.semanticphotosearch.embedding.litert.ModelArtifact
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.math.abs

class RoomStorageTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var database: PhotoIndexDatabase
    private lateinit var vectorDao: PhotoVectorDao
    private lateinit var metadataDao: IndexMetadataDao
    private lateinit var failureDao: IndexFailureDao
    private lateinit var historyDao: SearchHistoryDao
    private lateinit var videoItemDao: VideoItemDao
    private lateinit var videoFrameDao: VideoFrameDao
    private lateinit var clock: FakeClock
    private lateinit var vectorIndex: VectorIndexImpl
    private lateinit var failureLog: FailureLogImpl
    private lateinit var settings: FakeSettingsRepository
    private lateinit var history: SearchHistoryImpl

    @Before
    fun setUp() {
        val root = temporaryFolder.newFolder()
        database =
            Room
                .inMemoryDatabaseBuilder(TestContext(root), PhotoIndexDatabase::class.java)
                .setDriver(BundledSQLiteDriver())
                .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
                .allowMainThreadQueries()
                .build()
        vectorDao = database.photoVectorDao()
        metadataDao = database.indexMetadataDao()
        failureDao = database.indexFailureDao()
        historyDao = database.searchHistoryDao()
        videoItemDao = database.videoItemDao()
        videoFrameDao = database.videoFrameDao()
        clock = FakeClock(1_234)
        vectorIndex =
            VectorIndexImpl(
                database,
                vectorDao,
                metadataDao,
                failureDao,
                videoItemDao,
                videoFrameDao,
                clock,
            )
        failureLog = FailureLogImpl(database, failureDao, clock)
        settings = FakeSettingsRepository()
        history = SearchHistoryImpl(database, historyDao, settings, clock)
    }

    @After
    fun tearDown() {
        if (::database.isInitialized) database.close()
    }

    @Test
    fun opensInMemoryDatabase() =
        runBlocking {
            assertEquals(0, vectorIndex.count())
        }

    @Test
    fun changesEmitsAfterUpsertDeleteAndResetFor() =
        runBlocking {
            vectorIndex.changes.test {
                delay(100)
                vectorIndex.upsert(listOf(indexedPhoto(1)))
                awaitItem()
                vectorIndex.delete(listOf(MediaId(1)))
                awaitItem()
                vectorIndex.resetFor(newMetadata())
                awaitItem()
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun upsertThenReadBackAllColumns() =
        runBlocking {
            val photo = indexedPhoto(id = 1)
            vectorIndex.upsert(listOf(photo))

            val entity = requireNotNull(vectorDao.get(1))
            assertEquals(1L, entity.mediaId)
            assertEquals("external_primary", entity.volume)
            assertArrayEquals(Float16Codec.encode(photo.embedding.values), entity.embedding)
            assertEquals("CPU", entity.backend)
            assertEquals(10L, entity.generationModified)
            assertEquals(2_000L, entity.dateTakenMs)
            assertEquals(7L, entity.bucketId)
            assertEquals("photo_1.jpg", entity.displayName)
            assertEquals(1_234L, entity.indexedAtMs)

            val loaded = requireNotNull(vectorIndex.get(MediaId(1)))
            assertEquals(photo.id, loaded.id)
            assertEquals(photo.volume, loaded.volume)
            assertEquals(photo.backend, loaded.backend)
            assertEquals(photo.generationModified, loaded.generationModified)
            assertEquals(photo.dateTakenMs, loaded.dateTakenMs)
            assertEquals(photo.bucketId, loaded.bucketId)
            assertEquals(photo.displayName, loaded.displayName)
            photo.embedding.values.zip(loaded.embedding.values).forEach { (expected, actual) ->
                assertTrue(abs(expected - actual) < 1e-3f)
            }
        }

    @Test
    fun upsertOfExistingIdReplacesTheRow() =
        runBlocking {
            vectorIndex.upsert(listOf(indexedPhoto(id = 1, generation = 10, name = "old.jpg")))
            clock.now = 9_999
            vectorIndex.upsert(listOf(indexedPhoto(id = 1, generation = 99, name = "new.jpg")))

            assertEquals(1, vectorIndex.count())
            val entity = requireNotNull(vectorDao.get(1))
            assertEquals(99L, entity.generationModified)
            assertEquals("new.jpg", entity.displayName)
            assertEquals(9_999L, entity.indexedAtMs)
        }

    @Test
    fun deleteRemovesOnlyTheGivenIds() =
        runBlocking {
            vectorIndex.upsert(listOf(indexedPhoto(1), indexedPhoto(2), indexedPhoto(3)))

            vectorIndex.delete(listOf(MediaId(1), MediaId(3)))

            assertEquals(1, vectorIndex.count())
            assertNull(vectorIndex.get(MediaId(1)))
            assertTrue(vectorIndex.get(MediaId(2)) != null)
            assertNull(vectorIndex.get(MediaId(3)))
        }

    @Test
    fun resetForClearsVectorsAndFailuresAndReplacesMetadata() =
        runBlocking {
            vectorIndex.upsert(listOf(indexedPhoto(1)))
            failureLog.recordFailure(MediaId(1), MediaKind.PHOTO, 10, FailureReason.DECODE)
            metadataDao.upsert(oldMetadata())

            vectorIndex.resetFor(newMetadata())

            assertEquals(0, vectorIndex.count())
            assertTrue(failureLog.skipped().isEmpty())
            val metadata = requireNotNull(metadataDao.get())
            assertEquals("new-key", metadata.indexKey)
            assertEquals(140, metadata.visionTokens)
            assertEquals("new-model", metadata.modelId)
        }

    @Test
    fun resetForRollsBackWhenTheMetadataInsertFails() =
        runBlocking {
            vectorIndex.upsert(listOf(indexedPhoto(1)))
            failureLog.recordFailure(MediaId(1), MediaKind.PHOTO, 10, FailureReason.EMBED)
            metadataDao.upsert(oldMetadata())
            database.useWriterConnection { transactor ->
                transactor.execSQL(
                    "CREATE TRIGGER fail_metadata_insert BEFORE INSERT ON index_metadata " +
                        "BEGIN SELECT RAISE(ABORT, 'fail'); END",
                )
            }

            var failed = false
            try {
                vectorIndex.resetFor(newMetadata())
            } catch (_: Exception) {
                failed = true
            }

            assertTrue("resetFor should have failed", failed)
            assertEquals(1, vectorIndex.count())
            assertTrue(vectorIndex.get(MediaId(1)) != null)
            assertEquals(1, requireNotNull(failureDao.get(1)).attempts)
            assertEquals("old-key", requireNotNull(metadataDao.get()).indexKey)
        }

    @Test
    fun indexedGenerationsAndVolumesReturnEveryRow() =
        runBlocking {
            vectorIndex.upsert(
                listOf(
                    indexedPhoto(1, generation = 10, volume = "external_primary"),
                    indexedPhoto(2, generation = 20, volume = "volume-1"),
                ),
            )

            assertEquals(
                mapOf(MediaId(1) to 10L, MediaId(2) to 20L),
                vectorIndex.indexedGenerations(),
            )
            assertEquals(
                mapOf(MediaId(1) to "external_primary", MediaId(2) to "volume-1"),
                vectorIndex.indexedVolumes(),
            )
        }

    @Test
    fun failureLogSkipsAfterThreeAttemptsAndUpsertClearsIt() =
        runBlocking {
            repeat(3) { failureLog.recordFailure(MediaId(1), MediaKind.PHOTO, 10, FailureReason.DECODE) }
            repeat(2) { failureLog.recordFailure(MediaId(2), MediaKind.PHOTO, 20, FailureReason.IO) }

            val skipped = failureLog.skipped()
            assertEquals(1, skipped.size)
            assertEquals(3, requireNotNull(skipped[MediaId(1)]).attempts)
            assertFalse(skipped.containsKey(MediaId(2)))

            failureLog.clear(MediaId(1))
            assertFalse(failureLog.skipped().containsKey(MediaId(1)))

            repeat(3) { failureLog.recordFailure(MediaId(1), MediaKind.PHOTO, 10, FailureReason.UNKNOWN) }
            vectorIndex.upsert(listOf(indexedPhoto(id = 1)))
            assertNull(failureDao.get(1))
        }

    @Test
    fun recordSkippedWritesAFinalVideoFailureInOneCall() =
        runBlocking {
            failureLog.recordSkipped(MediaId(9), MediaKind.VIDEO, 42, FailureReason.DECODE)

            val row = requireNotNull(failureDao.get(9))
            assertEquals(FailureLog.MAX_ATTEMPTS, row.attempts)
            assertEquals(MediaKind.VIDEO.name, row.kind)
            assertEquals(setOf(MediaId(9)), failureLog.skipped().keys)
        }

    @Test
    fun searchHistoryKeepsTwentyNewestDeduplicatesAndHonoursTheSetting() =
        runBlocking {
            repeat(21) { index ->
                clock.now = 1_000L + index
                history.add("query$index")
            }

            val recent = history.recent.first()
            assertEquals(20, recent.size)
            assertEquals("query20", recent.first())
            assertFalse(recent.contains("query0"))

            clock.now = 2_000
            history.add("query5")
            val moved = history.recent.first()
            assertEquals("query5", moved.first())
            assertEquals(20, moved.size)
            assertEquals(moved.distinct().size, moved.size)

            settings.update { it.copy(historyEnabled = false) }
            assertEquals(emptyList<String>(), history.recent.first())
            history.add("while-off")
            assertEquals(emptyList<String>(), history.recent.first())
            assertEquals(20, historyDao.recent().first().size)

            settings.update { it.copy(historyEnabled = true) }
            clock.now = 3_000
            history.add("  padded  ")
            assertEquals("padded", history.recent.first().first())

            history.remove("query5")
            assertFalse(history.recent.first().contains("query5"))

            history.clear()
            assertEquals(emptyList<String>(), history.recent.first())
        }

    @Test
    fun uDao9UpsertVideoThenGetVideoKeepsEveryFieldAndFrame() =
        runBlocking {
            val video = indexedVideo(id = 10)
            vectorIndex.upsertVideo(video)

            val loaded = requireNotNull(vectorIndex.getVideo(MediaId(10)))
            assertEquals(video.id, loaded.id)
            assertEquals(video.volume, loaded.volume)
            assertEquals(video.generationModified, loaded.generationModified)
            assertEquals(video.dateTakenMs, loaded.dateTakenMs)
            assertEquals(video.bucketId, loaded.bucketId)
            assertEquals(video.displayName, loaded.displayName)
            assertEquals(video.durationMs, loaded.durationMs)
            assertEquals(video.frames.map { it.timeMs }, loaded.frames.map { it.timeMs })
            assertEquals(video.frames.map { it.backend }, loaded.frames.map { it.backend })
            video.frames.zip(loaded.frames).forEach { (expected, actual) ->
                expected.embedding.values.zip(actual.embedding.values).forEach { (e, a) ->
                    assertTrue(abs(e - a) < 1e-3f)
                }
            }
        }

    @Test
    fun uDao10UpsertVideoReplacesFramesAndLeavesNoStaleOnes() =
        runBlocking {
            vectorIndex.upsertVideo(indexedVideo(id = 10, frameTimes = listOf(1_000, 3_000, 5_000)))
            vectorIndex.upsertVideo(indexedVideo(id = 10, frameTimes = listOf(2_000)))

            val loaded = requireNotNull(vectorIndex.getVideo(MediaId(10)))
            assertEquals(listOf(2_000L), loaded.frames.map { it.timeMs })
            assertEquals(1, videoFrameDao.frames(10).size)
            assertEquals(1, requireNotNull(videoItemDao.get(10)).frameCount)
        }

    @Test
    fun uDao11DeleteRemovesPhotosAndVideosAndGenerationsIncludeBoth() =
        runBlocking {
            vectorIndex.upsert(listOf(indexedPhoto(1, generation = 10, volume = "external_primary")))
            vectorIndex.upsertVideo(indexedVideo(id = 2, generation = 20, frameTimes = listOf(1_000, 2_000)))
            vectorIndex.upsertVideo(indexedVideo(id = 3, generation = 30, frameTimes = listOf(1_000)))

            assertEquals(
                mapOf(MediaId(1) to 10L, MediaId(2) to 20L, MediaId(3) to 30L),
                vectorIndex.indexedGenerations(),
            )
            assertEquals(
                mapOf(MediaId(1) to "external_primary", MediaId(2) to "external_primary", MediaId(3) to "external_primary"),
                vectorIndex.indexedVolumes(),
            )
            assertEquals(3, vectorIndex.count())

            vectorIndex.delete(listOf(MediaId(1), MediaId(2)))

            assertEquals(1, vectorIndex.count())
            assertNull(vectorIndex.get(MediaId(1)))
            assertNull(vectorIndex.getVideo(MediaId(2)))
            assertEquals(0, videoFrameDao.frames(2).size)
            assertTrue(videoFrameDao.frames(3).isNotEmpty())
        }

    @Test
    fun uDao12ResetForAndDeleteAllVideosEmptyTheVideoTablesAndDeleteAllVideosKeepsPhotos() =
        runBlocking {
            vectorIndex.upsert(listOf(indexedPhoto(1)))
            vectorIndex.upsertVideo(indexedVideo(id = 2))
            failureLog.recordFailure(MediaId(1), MediaKind.PHOTO, 10, FailureReason.DECODE)
            failureLog.recordFailure(MediaId(2), MediaKind.VIDEO, 20, FailureReason.EMBED)

            vectorIndex.deleteAllVideos()

            assertEquals(0, vectorIndex.videoCount())
            assertEquals(0, vectorIndex.frameCount())
            assertTrue(videoItemDao.all().isEmpty())
            assertTrue(videoFrameDao.frames(2).isEmpty())
            assertNotNull(vectorIndex.get(MediaId(1)))
            assertNotNull(failureDao.get(1))
            assertNull(failureDao.get(2))

            vectorIndex.upsertVideo(indexedVideo(id = 3))
            vectorIndex.resetFor(newMetadata())

            assertEquals(0, vectorIndex.count())
            assertEquals(0, vectorIndex.videoCount())
            assertEquals(0, vectorIndex.frameCount())
            assertTrue(failureLog.skipped().isEmpty())
        }

    @Test
    fun uDao13FrameReturnsExactNearestTieEarlierAndNullForUnknownVideo() =
        runBlocking {
            vectorIndex.upsertVideo(indexedVideo(id = 10, frameTimes = listOf(1_000, 3_000, 5_000)))

            assertEquals(3_000L, requireNotNull(vectorIndex.frame(MediaId(10), 3_000)).timeMs)
            assertEquals(3_000L, requireNotNull(vectorIndex.frame(MediaId(10), 2_600)).timeMs)
            assertEquals(1_000L, requireNotNull(vectorIndex.frame(MediaId(10), 2_000)).timeMs)
            assertEquals(3_000L, requireNotNull(vectorIndex.frame(MediaId(10), 4_000)).timeMs)
            assertNull(vectorIndex.frame(MediaId(99), 1_000))
        }

    @Test
    fun uDao14DeleteAllVideosRemovesAVideoFailureWithNoItemRow() =
        runBlocking {
            failureLog.recordFailure(MediaId(42), MediaKind.VIDEO, 20, FailureReason.DECODE)
            assertNotNull(failureDao.get(42))

            vectorIndex.deleteAllVideos()

            assertNull(failureDao.get(42))
        }

    @Test
    fun uDao15PhotoFailuresSurviveDeleteAllVideos() =
        runBlocking {
            failureLog.recordFailure(MediaId(1), MediaKind.PHOTO, 10, FailureReason.DECODE)
            failureLog.recordFailure(MediaId(2), MediaKind.VIDEO, 20, FailureReason.EMBED)

            vectorIndex.deleteAllVideos()

            assertEquals(MediaKind.PHOTO.name, requireNotNull(failureDao.get(1)).kind)
            assertNull(failureDao.get(2))
        }

    @Test
    fun uDao16APhotoDeleteLeavesVideoFailuresAlone() =
        runBlocking {
            vectorIndex.upsert(listOf(indexedPhoto(1)))
            failureLog.recordFailure(MediaId(1), MediaKind.PHOTO, 10, FailureReason.IO)
            failureLog.recordFailure(MediaId(2), MediaKind.VIDEO, 20, FailureReason.DECODE)
            failureLog.recordFailure(MediaId(3), MediaKind.VIDEO, 30, FailureReason.EMBED)

            vectorIndex.delete(listOf(MediaId(1)))

            assertNull(failureDao.get(1))
            assertEquals(MediaKind.VIDEO.name, requireNotNull(failureDao.get(2)).kind)
            assertEquals(MediaKind.VIDEO.name, requireNotNull(failureDao.get(3)).kind)
        }

    @Test
    fun uDao17DeleteRemovesAFailureOnlyId() =
        runBlocking {
            // An ID that only has an index_failure row has no vector row to classify it.
            failureLog.recordFailure(MediaId(5), MediaKind.VIDEO, 20, FailureReason.DECODE)
            failureLog.recordFailure(MediaId(6), MediaKind.PHOTO, 10, FailureReason.EMBED)

            vectorIndex.delete(listOf(MediaId(5)))

            assertNull(failureDao.get(5))
            assertNotNull(failureDao.get(6))
            assertEquals(0, vectorIndex.count())
        }

    private fun indexedVideo(
        id: Long,
        generation: Long = 10,
        frameTimes: List<Long> = listOf(1_000, 3_000),
    ): IndexedVideo =
        IndexedVideo(
            id = MediaId(id),
            volume = "external_primary",
            generationModified = generation,
            dateTakenMs = 2_000,
            bucketId = 7,
            displayName = "video_$id.mp4",
            durationMs = 10_000,
            frames =
                frameTimes.map { time ->
                    IndexedFrame(
                        timeMs = time,
                        embedding = Embedding.of(FloatArray(768) { if (it == 0) 1f else 0f }),
                        backend = BackendKind.CPU,
                    )
                },
        )

    private fun indexedPhoto(
        id: Long,
        generation: Long = 10,
        volume: String = "external_primary",
        dateTakenMs: Long = 2_000,
        bucketId: Long = 7,
        name: String = "photo_$id.jpg",
    ): IndexedPhoto =
        IndexedPhoto(
            id = MediaId(id),
            volume = volume,
            embedding = Embedding.of(FloatArray(768) { if (it == 0) 1f else 0f }),
            backend = BackendKind.CPU,
            generationModified = generation,
            dateTakenMs = dateTakenMs,
            bucketId = bucketId,
            displayName = name,
        )

    private fun oldMetadata(): IndexMetadataEntity =
        IndexMetadataEntity(
            indexKey = "old-key",
            modelId = "old-model",
            runtime = "litert-lm",
            quantization = "bundle-" + ModelArtifact.SHA256.take(12),
            visionTokens = 70,
            dims = 768,
            createdAtMs = 1,
        )

    private fun newMetadata(): IndexMetadata =
        IndexMetadata(
            indexKey = "new-key",
            modelId = "new-model",
            runtime = "litert-lm",
            quantization = "bundle-" + ModelArtifact.SHA256.take(12),
            visionTokens = 140,
            dims = 768,
            createdAtMs = 2,
        )

    private class FakeClock(
        var now: Long,
    ) : Clock {
        override fun nowMs(): Long = now
    }
}
