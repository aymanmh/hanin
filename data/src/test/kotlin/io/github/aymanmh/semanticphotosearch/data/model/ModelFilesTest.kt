/*
 * Hanin
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.model

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import io.github.aymanmh.semanticphotosearch.domain.ModelStatus
import io.github.aymanmh.semanticphotosearch.embedding.litert.ModelArtifact
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile

/** U-MODEL: the cheap start-up model check (`test-plan.md`, slice 8). */
class ModelFilesTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var scope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var modelFile: File
    private lateinit var modelFiles: ModelFilesImpl

    @Before
    fun setUp() {
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore =
            PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(temporaryFolder.root, "settings.preferences_pb") },
            )
        modelFile = File(File(temporaryFolder.root, "models"), ModelArtifact.FILE)
        modelFile.parentFile?.mkdirs()
        modelFiles = ModelFilesImpl(modelFile = modelFile, dataStore = dataStore)
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun uModel1StatusReadsOnlyTheFileSize() {
        assertEquals(ModelStatus.MISSING, modelFiles.status())

        modelFile.writeBytes(ByteArray(16))
        assertEquals(ModelStatus.MISSING, modelFiles.status())

        setLength(ModelArtifact.SIZE_BYTES)
        assertEquals(ModelStatus.READY, modelFiles.status())

        setLength(ModelArtifact.SIZE_BYTES - 1)
        assertEquals(ModelStatus.MISSING, modelFiles.status())

        // ModelFilesImpl has no VectorIndex dependency: the status path cannot write index rows.
        // The missing-model state is reported to the UI, which disables search and indexing.
        assertEquals(ModelStatus.MISSING, modelFiles.status())
    }

    @Test
    fun uDl6AnInterruptedImportIsNeverTheDownloadPart() =
        runTest {
            // The import writes its own temporary file (runtime-behaviour.md §5.3), so a partial
            // import cannot be found by the download worker and resumed with a Range request.
            assertEquals("${ModelArtifact.FILE}.import.part", modelFiles.importPartFile.name)
            assertNotEquals(modelFiles.partFile, modelFiles.importPartFile)

            modelFiles.importPartFile.writeBytes(ByteArray(16))
            assertFalse(modelFiles.partFile.exists())
            assertEquals(ModelStatus.MISSING, modelFiles.status())

            // A download can only install its own part; an import part of the full size is ignored.
            setLengthOf(modelFiles.importPartFile, ModelArtifact.SIZE_BYTES)
            assertFalse(modelFiles.installVerifiedPart(ModelArtifact.SHA256))
            assertTrue(modelFiles.importPartFile.exists())
            assertEquals(ModelStatus.MISSING, modelFiles.status())
        }

    @Test
    fun uDl6AVerifiedImportInstallsFromTheImportPart() =
        runTest {
            setLengthOf(modelFiles.importPartFile, ModelArtifact.SIZE_BYTES)
            assertTrue(modelFiles.installVerifiedImport(ModelArtifact.SHA256))

            assertEquals(ModelStatus.READY, modelFiles.status())
            assertFalse(modelFiles.importPartFile.exists())
            assertFalse(modelFiles.partFile.exists())
        }

    @Test
    fun uDl5ANonPinnedHashNeverReplacesTheInstalledModel() =
        runTest {
            // Slice 14.3: the pinned SHA-256 is part of the install contract, not only the
            // worker's caller check. A mismatch deletes the part and keeps the model.
            setLength(ModelArtifact.SIZE_BYTES)
            RandomAccessFile(modelFile, "rw").use {
                it.seek(0)
                it.write(42)
            }
            modelFiles.partFile.writeBytes(ByteArray(1))
            setLengthOf(modelFiles.partFile, ModelArtifact.SIZE_BYTES)

            assertFalse(modelFiles.installVerifiedPart("0".repeat(64)))

            assertFalse(modelFiles.partFile.exists())
            assertEquals(
                42,
                RandomAccessFile(modelFile, "rw").use {
                    it.seek(0)
                    it.read()
                },
            )
            assertEquals(ModelStatus.READY, modelFiles.status())
        }

    @Test
    fun iAStaleImportPartIsRemovedOnlyWhenNoImportIsRunning() {
        assertFalse(shouldDeleteStaleImportPart(importPartExists = false, importRunning = false))
        assertTrue(shouldDeleteStaleImportPart(importPartExists = true, importRunning = false))
        assertFalse(shouldDeleteStaleImportPart(importPartExists = true, importRunning = true))

        modelFiles.importPartFile.writeBytes(ByteArray(16))
        modelFiles.deleteStaleImportPart(importRunning = true)
        assertTrue(modelFiles.importPartFile.exists())
        modelFiles.deleteStaleImportPart(importRunning = false)
        assertFalse(modelFiles.importPartFile.exists())
    }

    @Test
    fun iASuccessfulInstallRemovesTheOtherTemporaryFile() =
        runTest {
            modelFiles.partFile.writeBytes(ByteArray(16))
            setLengthOf(modelFiles.importPartFile, ModelArtifact.SIZE_BYTES)

            assertTrue(modelFiles.installVerifiedImport(ModelArtifact.SHA256))

            assertFalse(modelFiles.importPartFile.exists())
            assertFalse(modelFiles.partFile.exists())
        }

    private fun setLength(bytes: Long) {
        setLengthOf(modelFile, bytes)
    }

    private fun setLengthOf(
        file: File,
        bytes: Long,
    ) {
        RandomAccessFile(file, "rw").use { it.setLength(bytes) }
    }
}
