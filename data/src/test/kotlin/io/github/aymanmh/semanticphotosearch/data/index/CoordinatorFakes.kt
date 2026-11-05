/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.data.fake.FakeEmbedder
import io.github.aymanmh.semanticphotosearch.domain.AbortReason
import io.github.aymanmh.semanticphotosearch.domain.AppSettings
import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.ChargingState
import io.github.aymanmh.semanticphotosearch.domain.Clock
import io.github.aymanmh.semanticphotosearch.domain.EligibleCounts
import io.github.aymanmh.semanticphotosearch.domain.Embedder
import io.github.aymanmh.semanticphotosearch.domain.Engine
import io.github.aymanmh.semanticphotosearch.domain.EngineState
import io.github.aymanmh.semanticphotosearch.domain.Eta
import io.github.aymanmh.semanticphotosearch.domain.IndexPhase
import io.github.aymanmh.semanticphotosearch.domain.IndexProgress
import io.github.aymanmh.semanticphotosearch.domain.IndexRunStore
import io.github.aymanmh.semanticphotosearch.domain.IndexScope
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import io.github.aymanmh.semanticphotosearch.domain.ModelEngine
import io.github.aymanmh.semanticphotosearch.domain.PauseConditions
import io.github.aymanmh.semanticphotosearch.domain.PauseReason
import io.github.aymanmh.semanticphotosearch.domain.PendingMassRemoval
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess
import io.github.aymanmh.semanticphotosearch.domain.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update

internal data class RunCall(
    val trigger: IndexTrigger,
    val backend: BackendKind,
)

internal class FakeIndexingRunner : IndexingRunner {
    var pending: Int = 0
    var eligible: Int? = null
    var pendingItems: Int? = null
    var pendingHasVideos: Boolean = false
    var eligibleItems: Int? = null
    var eligibleHasVideos: Boolean = false
    var pendingFailure: Throwable? = null
    var pendingCalls: Int = 0
    var access: PhotoAccess = PhotoAccess.FULL
    val calls: MutableList<RunCall> = mutableListOf()
    var runFactory: (RunCall) -> Flow<IndexProgress> = { flowOf(done(it.backend)) }

    override suspend fun pendingScope(): IndexScope {
        pendingCalls++
        pendingFailure?.let { throw it }
        return IndexScope(
            units = pending,
            items = pendingItems ?: pending,
            hasVideos = pendingHasVideos,
        )
    }

    override suspend fun pendingCount(): Int = pendingScope().units

    override suspend fun eligibleScope(): IndexScope =
        IndexScope(
            units = eligible ?: pending,
            items = eligibleItems ?: eligible ?: pending,
            hasVideos = eligibleHasVideos,
        )

    override suspend fun eligibleCount(): Int = eligibleScope().units

    override fun accessLevel(): PhotoAccess = access

    override fun run(
        trigger: IndexTrigger,
        backend: BackendKind,
    ): Flow<IndexProgress> {
        val call = RunCall(trigger, backend)
        calls += call
        return runFactory(call)
    }
}

internal class FakeIndexRunStore : IndexRunStore {
    private val bulk = MutableStateFlow(false)
    private val bulkTrigger = MutableStateFlow("")
    private val paused = MutableStateFlow(false)

    var pendingRemoval: PendingMassRemoval? = null
    var versions: Map<String, String> = emptyMap()
    var access: PhotoAccess? = null
    var eligible: EligibleCounts = EligibleCounts()
    var excluded: Int = 0
    var lastUpdate: Long = 0

    override suspend fun pendingMassRemoval(): PendingMassRemoval? = pendingRemoval

    override suspend fun setPendingMassRemoval(value: PendingMassRemoval?) {
        pendingRemoval = value
    }

    override suspend fun mediaStoreVersions(): Map<String, String> = versions

    override suspend fun setMediaStoreVersions(versions: Map<String, String>) {
        this.versions = versions.toMap()
    }

    override suspend fun lastAccessLevel(): PhotoAccess? = access

    override suspend fun setLastAccessLevel(access: PhotoAccess) {
        this.access = access
    }

    override suspend fun lastEligibleCounts(): EligibleCounts = eligible

    override suspend fun setLastEligibleCounts(counts: EligibleCounts) {
        eligible = counts
    }

    override suspend fun lastExcludedCount(): Int = excluded

    override suspend fun setLastExcludedCount(count: Int) {
        excluded = count
    }

    override suspend fun lastUpdateCompletedMs(): Long = lastUpdate

    override suspend fun setLastUpdateCompletedMs(ms: Long) {
        lastUpdate = ms
    }

    override val bulkIndexInProgress: Flow<Boolean> = bulk.asStateFlow()

    override val bulkIndexTrigger: Flow<String> = bulkTrigger.asStateFlow()

    suspend fun setBulk(value: Boolean) {
        setBulkIndexInProgress(value, IndexTrigger.APP_OPEN)
    }

    override suspend fun setBulkIndexInProgress(
        value: Boolean,
        trigger: IndexTrigger?,
    ) {
        bulk.value = value
        bulkTrigger.value = if (value) trigger?.name.orEmpty() else ""
    }

    override val userPaused: Flow<Boolean> = paused.asStateFlow()

    override suspend fun setUserPaused(value: Boolean) {
        paused.value = value
    }
}

internal class FakeCoordinatorPauses(
    initial: Set<PauseReason> = emptySet(),
) : PauseConditions {
    private val mutableActive = MutableStateFlow(initial)
    override val active: Flow<Set<PauseReason>> = mutableActive

    fun set(reasons: Set<PauseReason>) {
        mutableActive.value = reasons
    }
}

internal class FakeCoordinatorCharging(
    initial: Boolean = true,
) : ChargingState {
    private val mutable = MutableStateFlow(initial)
    override val charging: StateFlow<Boolean> = mutable

    fun set(value: Boolean) {
        mutable.value = value
    }
}

internal class FakeForegroundState(
    initial: Boolean = true,
) : ForegroundState {
    private val mutable = MutableStateFlow(initial)
    override val foreground: StateFlow<Boolean> = mutable

    fun set(value: Boolean) {
        mutable.value = value
    }
}

internal class FakeBackgroundIndexWait : BackgroundIndexWait {
    private val mutable = MutableStateFlow<BackgroundWait?>(null)
    override val pending: StateFlow<BackgroundWait?> = mutable
    private val mutableState = MutableStateFlow(BackgroundWorkState.NONE)
    override val state: StateFlow<BackgroundWorkState> = mutableState
    val scheduled: MutableList<BackgroundWait> = mutableListOf()
    var cancelCalls: Int = 0

    override fun schedule(
        trigger: IndexTrigger,
        pendingCount: Int,
    ) {
        val wait = BackgroundWait(trigger, pendingCount)
        scheduled += wait
        mutable.value = wait
        mutableState.value = BackgroundWorkState.WAITING
    }

    override fun cancel() {
        cancelCalls++
        mutable.value = null
        mutableState.value = BackgroundWorkState.NONE
    }

    override fun continueAfterCurrent(
        trigger: IndexTrigger,
        pendingCount: Int,
    ) {
        schedule(trigger, pendingCount)
    }

    fun setRunning() {
        mutableState.value = BackgroundWorkState.RUNNING
    }
}

internal class FakeCoordinatorSettings(
    initial: AppSettings = AppSettings(),
) : SettingsRepository {
    private val mutableSettings = MutableStateFlow(initial)
    override val settings: Flow<AppSettings> = mutableSettings

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        mutableSettings.update(transform)
    }

    fun set(value: AppSettings) {
        mutableSettings.value = value
    }
}

internal class FakeCoordinatorEngine : ModelEngine {
    private val mutableState = MutableStateFlow<EngineState>(EngineState.Unloaded)
    override val state = mutableState.asStateFlow()
    val released: MutableList<Engine> = mutableListOf()
    val switched: MutableList<BackendKind> = mutableListOf()

    fun setUiUser(backend: BackendKind = BackendKind.GPU) {
        mutableState.value = EngineState.Ready(backend, setOf(Engine.UI))
    }

    fun setLoading(backend: BackendKind) {
        mutableState.value = EngineState.Loading(backend)
    }

    /** Lets U-COORD 12 serve a different backend than the loaded one. */
    var servedBackendOverride: BackendKind? = null

    override suspend fun <T> use(
        who: Engine,
        preferred: BackendKind,
        block: suspend (Embedder) -> T,
    ): T {
        val backend =
            servedBackendOverride ?: when (val current = mutableState.value) {
                is EngineState.Ready -> current.backend
                is EngineState.Loading -> current.backend
                is EngineState.Failed -> current.backend
                EngineState.Unloaded -> preferred
            }
        return block(FakeEmbedder(backend, visionTokens = 70))
    }

    override fun release(who: Engine) {
        released += who
        mutableState.value = EngineState.Unloaded
    }

    override suspend fun switchTo(backend: BackendKind) {
        switched += backend
        val users = (mutableState.value as? EngineState.Ready)?.users.orEmpty()
        mutableState.value = EngineState.Ready(backend, users)
    }

    override suspend fun unload() {
        mutableState.value = EngineState.Unloaded
    }
}

internal class FakeServiceStarter : ServiceStarter {
    val starts = MutableStateFlow<List<IndexTrigger>>(emptyList())
    val forceNow = mutableListOf<Boolean>()
    var canStart = true

    override fun start(
        trigger: IndexTrigger,
        forceNow: Boolean,
    ) {
        starts.update { it + trigger }
        this.forceNow += forceNow
    }

    override fun canStartFromBackground(): Boolean = canStart

    suspend fun awaitStart(): IndexTrigger = starts.first { it.isNotEmpty() }.last()
}

internal class FakeIndexDiagnostics : IndexDiagnostics {
    data class PauseRecord(
        val reasons: Set<PauseReason>,
        val done: Int,
        val total: Int,
    )

    val recorded: MutableList<IndexProgress> = mutableListOf()
    val pauses: MutableList<PauseRecord> = mutableListOf()

    override suspend fun record(progress: IndexProgress) {
        recorded += progress
    }

    override suspend fun recordPause(
        reasons: Set<PauseReason>,
        done: Int,
        total: Int,
    ) {
        pauses += PauseRecord(reasons, done, total)
    }

    override suspend fun recentLines(limit: Int): List<String> = emptyList()

    override suspend fun exportFile() = null
}

internal class FakeCoordinatorClock(
    var nowMs: Long = 1_000L,
) : Clock {
    override fun nowMs(): Long = nowMs
}

internal fun indexProgress(
    phase: IndexPhase,
    backend: BackendKind?,
    done: Int = 0,
    total: Int = 0,
    skipped: Int = 0,
    abort: AbortReason? = null,
): IndexProgress =
    IndexProgress(
        phase = phase,
        done = done,
        total = total,
        skipped = skipped,
        backend = backend,
        msPerPhoto = null,
        eta = Eta.Unknown,
        pause = null,
        abort = abort,
    )

internal fun indexingProgress(
    backend: BackendKind,
    done: Int = 1,
    total: Int = 10,
): IndexProgress = indexProgress(IndexPhase.INDEXING, backend, done = done, total = total)

internal fun done(backend: BackendKind): IndexProgress = indexProgress(IndexPhase.DONE, backend)

internal fun paused(
    backend: BackendKind,
    reason: PauseReason,
): IndexProgress =
    indexProgress(IndexPhase.PAUSED, backend)
        .copy(pause = reason)

internal fun aborted(
    backend: BackendKind,
    reason: AbortReason,
): IndexProgress = indexProgress(IndexPhase.ABORTED, backend, abort = reason)
