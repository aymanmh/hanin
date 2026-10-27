/*
 * Semantic Photo Search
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
import org.junit.After
import org.junit.Assert.assertEquals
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

    private fun setLength(bytes: Long) {
        RandomAccessFile(modelFile, "rw").use { it.setLength(bytes) }
    }
}
