/*
 * Hanin
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.devtools

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aymanmh.semanticphotosearch.data.image.ImagePreprocessor
import io.github.aymanmh.semanticphotosearch.data.model.ModelFilesImpl
import io.github.aymanmh.semanticphotosearch.data.model.ModelInstallResult
import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.Embedding
import io.github.aymanmh.semanticphotosearch.domain.Engine
import io.github.aymanmh.semanticphotosearch.domain.EngineState
import io.github.aymanmh.semanticphotosearch.domain.IndexRunStore
import io.github.aymanmh.semanticphotosearch.domain.ModelDownloadPrefs
import io.github.aymanmh.semanticphotosearch.domain.ModelEngine
import io.github.aymanmh.semanticphotosearch.domain.ModelStatus
import io.github.aymanmh.semanticphotosearch.domain.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import kotlin.math.ceil
import kotlin.math.sqrt

data class DevToolsUiState(
    val modelStatus: ModelStatus = ModelStatus.MISSING,
    val installingModel: Boolean = false,
    val installResult: ModelInstallResult? = null,
    val verifyingModel: Boolean = false,
    val modelVerified: Boolean? = null,
    val engineState: EngineState = EngineState.Unloaded,
    val busy: Boolean = false,
    val loadMs: Long? = null,
    val query: String = "",
    val textEmbedding: EmbeddingInfo? = null,
    val imageEmbedding: EmbeddingInfo? = null,
    val error: DevToolsError? = null,
    val eval: EvalUiState = EvalUiState(),
)

data class EmbeddingInfo(
    val firstValues: List<Float>,
    val norm: Float,
    val ms: Long,
)

data class EvalUiState(
    val running: Boolean = false,
    val backend: BackendKind? = null,
    val imagesDone: Int = 0,
    val imagesTotal: Int = 0,
    val queriesDone: Int = 0,
    val queriesTotal: Int = 0,
    val evaluatedQueries: Int = 0,
    val recallAt10: Double? = null,
    val mrr: Double? = null,
    val medianMs: Double? = null,
    val p95Ms: Double? = null,
    val resultWritten: Boolean = false,
)

sealed interface DevToolsError {
    data object NoEvalData : DevToolsError

    data object NoEvalImages : DevToolsError

    data object EvalWriteFailed : DevToolsError

    data class Failure(
        val message: String?,
    ) : DevToolsError
}

private class NoEvalDataException : Exception()

private class NoEvalImagesException : Exception()

private data class EvalData(
    val images: List<File>,
    val queries: List<EvalQuery>,
)

private data class EvalQuery(
    val id: String,
    val text: String,
    val relevant: Set<String>,
)

private data class Quality(
    val recallAt10: Double,
    val mrr: Double,
    val evaluatedQueries: Int,
)

@HiltViewModel
class DevToolsViewModel
    @Inject
    constructor(
        private val modelFiles: ModelFilesImpl,
        private val engine: ModelEngine,
        private val preprocessor: ImagePreprocessor,
        private val settings: SettingsRepository,
        private val downloadPrefs: ModelDownloadPrefs,
        private val runStore: IndexRunStore,
        @ApplicationContext private val context: Context,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow(DevToolsUiState(modelStatus = modelFiles.status()))
        val state: StateFlow<DevToolsUiState> = mutableState.asStateFlow()

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        init {
            scope.launch {
                engine.state.collect { engineState ->
                    mutableState.update { it.copy(engineState = engineState) }
                }
            }
            scope.launch(Dispatchers.IO) {
                prepareExternalDirs()
            }
        }

        fun refreshModel() {
            mutableState.update { it.copy(modelStatus = modelFiles.status()) }
        }

        /** Development shortcut: show the onboarding flow again straight away. */
        fun resetOnboarding() {
            scope.launch {
                // The app switches to onboarding as soon as onboardingDone flips, so finish the
                // other resets first: the reset must stay all-or-nothing from the user's view.
                downloadPrefs.setMobileDataAllowed(false)
                // Item I: drop the FIRST_INDEX that 8.1 recorded, so the reset does not leave a
                // pending first index behind for the next app start.
                runStore.setBulkIndexInProgress(false)
                settings.update {
                    it.copy(onboardingDone = false, batteryExemptionAsked = false, onboardingStep = null)
                }
            }
        }

        fun installModel() {
            val engineState = engine.state.value
            if (mutableState.value.installingModel ||
                mutableState.value.eval.running ||
                engineState is EngineState.Loading ||
                engineState is EngineState.Ready
            ) {
                return
            }
            scope.launch {
                mutableState.update {
                    it.copy(installingModel = true, installResult = null, error = null)
                }
                val result = modelFiles.installFromExternal()
                mutableState.update {
                    it.copy(
                        installingModel = false,
                        installResult = result,
                        modelStatus = modelFiles.status(),
                    )
                }
            }
        }

        fun verifyModel() {
            if (mutableState.value.verifyingModel) return
            scope.launch {
                mutableState.update { it.copy(verifyingModel = true, modelVerified = null, error = null) }
                val verified = modelFiles.verify()
                mutableState.update {
                    it.copy(
                        verifyingModel = false,
                        modelVerified = verified,
                        modelStatus = modelFiles.status(),
                    )
                }
            }
        }

        fun load(backend: BackendKind) {
            if (mutableState.value.busy || mutableState.value.eval.running) return
            scope.launch {
                mutableState.update { it.copy(busy = true, loadMs = null, error = null) }
                try {
                    val start = SystemClock.elapsedRealtimeNanos()
                    engine.switchTo(backend)
                    val ms = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000
                    mutableState.update { it.copy(busy = false, loadMs = ms) }
                } catch (t: Throwable) {
                    mutableState.update {
                        it.copy(busy = false, error = DevToolsError.Failure(t.message))
                    }
                }
            }
        }

        fun unload() {
            if (mutableState.value.busy || mutableState.value.eval.running) return
            scope.launch {
                mutableState.update { it.copy(busy = true, error = null) }
                try {
                    engine.unload()
                    mutableState.update { it.copy(busy = false, loadMs = null) }
                } catch (t: Throwable) {
                    mutableState.update {
                        it.copy(busy = false, error = DevToolsError.Failure(t.message))
                    }
                }
            }
        }

        fun setQuery(value: String) {
            mutableState.update { it.copy(query = value) }
        }

        fun embedText() {
            val query = mutableState.value.query
            if (query.isBlank() || mutableState.value.busy || mutableState.value.eval.running) return
            scope.launch {
                mutableState.update { it.copy(busy = true, error = null) }
                try {
                    val start = SystemClock.elapsedRealtimeNanos()
                    val embedding = engine.use(Engine.UI, BackendKind.CPU) { it.embedText(query) }
                    val ms = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000
                    mutableState.update {
                        it.copy(busy = false, textEmbedding = embedding.toInfo(ms))
                    }
                } catch (t: Throwable) {
                    mutableState.update {
                        it.copy(busy = false, error = DevToolsError.Failure(t.message))
                    }
                }
            }
        }

        fun embedSampleImage() {
            if (mutableState.value.busy || mutableState.value.eval.running) return
            scope.launch {
                mutableState.update { it.copy(busy = true, error = null) }
                try {
                    val file =
                        evalImagesDir().listFiles()?.filter { it.isFile }?.minByOrNull { it.name }
                            ?: throw NoEvalImagesException()
                    val start = SystemClock.elapsedRealtimeNanos()
                    val encoded = preprocessor.preprocess(file)
                    val embedding = engine.use(Engine.UI, BackendKind.CPU) { it.embedImage(encoded) }
                    val ms = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000
                    mutableState.update {
                        it.copy(busy = false, imageEmbedding = embedding.toInfo(ms))
                    }
                } catch (_: NoEvalImagesException) {
                    mutableState.update { it.copy(busy = false, error = DevToolsError.NoEvalImages) }
                } catch (t: Throwable) {
                    mutableState.update {
                        it.copy(busy = false, error = DevToolsError.Failure(t.message))
                    }
                }
            }
        }

        fun runEval(backend: BackendKind) {
            if (mutableState.value.eval.running || mutableState.value.installingModel) return
            scope.launch {
                mutableState.update {
                    it.copy(
                        error = null,
                        eval = EvalUiState(running = true, backend = backend),
                    )
                }
                try {
                    val data = withContext(Dispatchers.IO) { readEvalData() }
                    mutableState.update {
                        it.copy(
                            eval =
                                it.eval.copy(
                                    imagesTotal = data.images.size,
                                    queriesTotal = data.queries.size,
                                ),
                        )
                    }

                    engine.switchTo(backend)
                    engine.use(Engine.UI, backend) { embedder ->
                        val imageVectors = LinkedHashMap<String, Embedding>()
                        val timings = mutableListOf<Double>()

                        for ((index, file) in data.images.withIndex()) {
                            val start = SystemClock.elapsedRealtimeNanos()
                            val encoded = preprocessor.preprocess(file)
                            val embedding = embedder.embedImage(encoded)
                            timings += (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000.0
                            imageVectors[file.nameWithoutExtension] = embedding
                            mutableState.update {
                                it.copy(eval = it.eval.copy(imagesDone = index + 1))
                            }
                        }

                        val queryVectors = LinkedHashMap<String, Embedding>()
                        for ((index, query) in data.queries.withIndex()) {
                            queryVectors[query.id] = embedder.embedText(query.text)
                            mutableState.update {
                                it.copy(eval = it.eval.copy(queriesDone = index + 1))
                            }
                        }

                        val quality = evaluate(data.queries, imageVectors, queryVectors)
                        val sortedTimings = timings.sorted()
                        val median = medianOf(sortedTimings)
                        val p95 = percentileOf(sortedTimings, 0.95)
                        val written =
                            withContext(Dispatchers.IO) {
                                writeResult(
                                    backend = backend,
                                    descriptor = embedder.descriptor,
                                    data = data,
                                    quality = quality,
                                    medianMs = median,
                                    p95Ms = p95,
                                )
                            }

                        mutableState.update {
                            it.copy(
                                eval =
                                    it.eval.copy(
                                        running = false,
                                        evaluatedQueries = quality.evaluatedQueries,
                                        recallAt10 = quality.recallAt10,
                                        mrr = quality.mrr,
                                        medianMs = median,
                                        p95Ms = p95,
                                        resultWritten = written,
                                    ),
                                error = if (written) null else DevToolsError.EvalWriteFailed,
                            )
                        }
                    }
                } catch (_: NoEvalDataException) {
                    mutableState.update {
                        it.copy(
                            error = DevToolsError.NoEvalData,
                            eval = it.eval.copy(running = false),
                        )
                    }
                } catch (t: Throwable) {
                    mutableState.update {
                        it.copy(
                            error = DevToolsError.Failure(t.message),
                            eval = it.eval.copy(running = false),
                        )
                    }
                }
            }
        }

        override fun onCleared() {
            engine.release(Engine.UI)
            scope.cancel()
        }

        private fun Embedding.toInfo(ms: Long): EmbeddingInfo =
            EmbeddingInfo(
                firstValues = values.take(5).toList(),
                norm = sqrt(dot(this)),
                ms = ms,
            )

        private fun evalRoot(): File = File(context.getExternalFilesDir(null) ?: context.filesDir, "eval")

        private fun evalImagesDir(): File = File(evalRoot(), "images")

        private fun prepareExternalDirs() {
            val root = context.getExternalFilesDir(null) ?: return
            File(root, "models").mkdirs()
            File(File(root, "eval"), "images").mkdirs()
        }

        private fun readEvalData(): EvalData {
            val imagesDir = evalImagesDir()
            val queriesFile = File(evalRoot(), "queries.json")
            val images =
                imagesDir
                    .listFiles()
                    ?.filter { it.isFile }
                    ?.sortedBy { it.name }
                    .orEmpty()
            if (images.isEmpty() || !queriesFile.isFile) throw NoEvalDataException()

            val array = JSONArray(queriesFile.readText())
            val queries =
                buildList {
                    for (index in 0 until array.length()) {
                        val item = array.optJSONObject(index) ?: continue
                        val id = item.optInt("id", index + 1).toString()
                        val text = item.optString("query", "").trim()
                        if (text.isEmpty()) continue
                        val relevant = mutableSetOf<String>()
                        val relevantArray = item.optJSONArray("relevant")
                        if (relevantArray != null) {
                            for (relevantIndex in 0 until relevantArray.length()) {
                                val value = relevantArray.optString(relevantIndex, "").trim()
                                if (value.isNotEmpty()) relevant += value
                            }
                        }
                        add(EvalQuery(id = id, text = text, relevant = relevant))
                    }
                }
            if (queries.isEmpty()) throw NoEvalDataException()
            return EvalData(images = images, queries = queries)
        }

        private fun evaluate(
            queries: List<EvalQuery>,
            images: Map<String, Embedding>,
            queryVectors: Map<String, Embedding>,
        ): Quality {
            var recallSum = 0.0
            var mrrSum = 0.0
            var evaluated = 0

            for (query in queries) {
                if (query.relevant.isEmpty()) continue
                val queryVector = queryVectors[query.id] ?: continue
                // The eval file may carry full file names or extensions; the image map is keyed
                // by nameWithoutExtension. Accept both forms.
                val relevantKeys =
                    query.relevant.flatMapTo(mutableSetOf()) {
                        listOf(it, File(it).nameWithoutExtension)
                    }
                val scored =
                    images.entries
                        .map { (name, vector) -> name to (queryVector dot vector) }
                        .sortedByDescending { it.second }
                val top = scored.take(10).map { it.first }
                val hits = top.count { it in relevantKeys }
                recallSum += hits.toDouble() / query.relevant.size
                val firstRank = scored.indexOfFirst { it.first in relevantKeys }
                mrrSum += if (firstRank >= 0) 1.0 / (firstRank + 1) else 0.0
                evaluated++
            }

            return if (evaluated == 0) {
                Quality(recallAt10 = 0.0, mrr = 0.0, evaluatedQueries = 0)
            } else {
                Quality(
                    recallAt10 = recallSum / evaluated,
                    mrr = mrrSum / evaluated,
                    evaluatedQueries = evaluated,
                )
            }
        }

        private fun medianOf(sorted: List<Double>): Double {
            if (sorted.isEmpty()) return 0.0
            val middle = sorted.size / 2
            return if (sorted.size % 2 == 0) {
                (sorted[middle - 1] + sorted[middle]) / 2.0
            } else {
                sorted[middle]
            }
        }

        private fun percentileOf(
            sorted: List<Double>,
            fraction: Double,
        ): Double {
            if (sorted.isEmpty()) return 0.0
            val index =
                ceil((sorted.size - 1) * fraction).toInt().coerceIn(0, sorted.lastIndex)
            return sorted[index]
        }

        // Dev-tools only (debug/benchmark, never release): the eval JSON lives in the app's
        // external files dir and is made group/other-readable so the human can `adb pull` it.
        // It contains backend/timing data only, never photo content, paths or names.
        @SuppressLint("SetWorldReadable")
        private fun writeResult(
            backend: BackendKind,
            descriptor: io.github.aymanmh.semanticphotosearch.domain.EmbedderDescriptor,
            data: EvalData,
            quality: Quality,
            medianMs: Double,
            p95Ms: Double,
        ): Boolean {
            val root = evalRoot()
            if (!root.isDirectory && !root.mkdirs()) return false
            val timestamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            val file =
                File(root, "results-${backend.name.lowercase(Locale.US)}-$timestamp.json")
            val json =
                JSONObject().apply {
                    put("timestamp", System.currentTimeMillis())
                    put("backend", backend.name)
                    put(
                        "device",
                        JSONObject().apply {
                            put("manufacturer", Build.MANUFACTURER)
                            put("model", Build.MODEL)
                            put("sdk", Build.VERSION.SDK_INT)
                        },
                    )
                    put(
                        "descriptor",
                        JSONObject().apply {
                            put("modelId", descriptor.modelId)
                            put("runtime", descriptor.runtime)
                            put("runtimeVersion", descriptor.runtimeVersion)
                            put("quantization", descriptor.quantization)
                            put("visionTokens", descriptor.visionTokens)
                            put("dims", descriptor.dims)
                        },
                    )
                    put("images", data.images.size)
                    put("queries", data.queries.size)
                    put("evaluated_queries", quality.evaluatedQueries)
                    put("recall@10", quality.recallAt10)
                    put("mrr", quality.mrr)
                    put("median_ms_per_photo", medianMs)
                    put("p95_ms_per_photo", p95Ms)
                }

            return try {
                file.writeText(json.toString(2))
                runCatching { file.setReadable(true, false) }
                true
            } catch (_: IOException) {
                false
            }
        }
    }
