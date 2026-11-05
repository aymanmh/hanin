/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.domain.AbortReason
import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.BackendMode
import io.github.aymanmh.semanticphotosearch.domain.ChargingDecision
import io.github.aymanmh.semanticphotosearch.domain.ChargingState
import io.github.aymanmh.semanticphotosearch.domain.ChargingWaitMode
import io.github.aymanmh.semanticphotosearch.domain.Clock
import io.github.aymanmh.semanticphotosearch.domain.Engine
import io.github.aymanmh.semanticphotosearch.domain.EngineState
import io.github.aymanmh.semanticphotosearch.domain.IndexPhase
import io.github.aymanmh.semanticphotosearch.domain.IndexProgress
import io.github.aymanmh.semanticphotosearch.domain.IndexRunStore
import io.github.aymanmh.semanticphotosearch.domain.IndexScope
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import io.github.aymanmh.semanticphotosearch.domain.IndexingControl
import io.github.aymanmh.semanticphotosearch.domain.ModelEngine
import io.github.aymanmh.semanticphotosearch.domain.PauseConditions
import io.github.aymanmh.semanticphotosearch.domain.PauseReason
import io.github.aymanmh.semanticphotosearch.domain.SetUserPaused
import io.github.aymanmh.semanticphotosearch.domain.SettingsRepository
import io.github.aymanmh.semanticphotosearch.domain.chargingDecision
import io.github.aymanmh.semanticphotosearch.domain.chargingWaitMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/** Everything the dev tools (and, from slice 6, the banner) need to show about indexing. */
data class IndexingCoordinatorState(
    val active: Boolean = false,
    val trigger: IndexTrigger? = null,
    val backend: BackendKind? = null,
    val phase: IndexPhase? = null,
    val usingCpuFallback: Boolean = false,
    val escalationPostponed: Boolean = false,
    val samsungDelayHint: Boolean = false,
    /** A trigger deferred because a run held the slot; replayed when that run ends (8.3). */
    val queuedTrigger: IndexTrigger? = null,
    /** Slice 9.2: a run is waiting for the charger before its first photo. */
    val waitingForCharger: Boolean = false,
    val waitingTrigger: IndexTrigger? = null,
    /** Work units for the charging gate. */
    val waitingPending: Int = 0,
    /** Items for the waiting label; labels count items, never work units. */
    val waitingItems: Int = 0,
    val waitingHasVideos: Boolean = false,
)

/** Shared decision for the app-open check, used by `IndexingAppStartup` and a service restart. */
sealed interface AppOpenDecision {
    data class ResumeService(
        val trigger: IndexTrigger,
    ) : AppOpenDecision

    data object RequestAppOpen : AppOpenDecision

    data object RunActive : AppOpenDecision

    data object Stopped : AppOpenDecision
}

/**
 * The single owner of indexing runs (`runtime-behaviour.md` §1).
 *
 * [request] implements the drop/start rules for app-open, periodic and retry triggers.
 * [startServiceRun] is the service's entry point once Android has promoted the process.
 * App-open runs pause in place; worker-path `PERIODIC`/`RETRY_SKIPPED` runs end at the first
 * `PAUSED` emission and leave the checkpoint for the next trigger (D3).
 * `RunIndexing` ends at DONE; this class appends SWITCHING_BACKEND for GPU runs and performs
 * the switch (or release) because only it knows whether the UI still uses the engine.
 */
@Singleton
class IndexingCoordinator
    internal constructor(
        private val runner: IndexingRunner,
        private val runStore: IndexRunStore,
        private val settings: SettingsRepository,
        private val engine: ModelEngine,
        private val pauses: PauseConditions,
        private val serviceStarter: ServiceStarter,
        private val diagnostics: IndexDiagnostics,
        private val stageStats: IndexStageStats = IndexStageStats(),
        private val charging: ChargingState,
        private val foreground: ForegroundState,
        private val backgroundWait: BackgroundIndexWait,
        private val setUserPausedUseCase: SetUserPaused,
        private val clock: Clock,
        dispatcher: CoroutineDispatcher,
    ) : IndexingControl {
        /**
         * Production entry point. Tests pass a test-scheduler dispatcher through the internal
         * constructor so coordinator coroutines run on the test scheduler.
         */
        @Inject
        constructor(
            runner: IndexingRunner,
            runStore: IndexRunStore,
            settings: SettingsRepository,
            engine: ModelEngine,
            pauses: PauseConditions,
            serviceStarter: ServiceStarter,
            diagnostics: IndexDiagnostics,
            stageStats: IndexStageStats,
            charging: ChargingState,
            foreground: ForegroundState,
            backgroundWait: BackgroundIndexWait,
            setUserPausedUseCase: SetUserPaused,
            clock: Clock,
        ) : this(
            runner = runner,
            runStore = runStore,
            settings = settings,
            engine = engine,
            pauses = pauses,
            serviceStarter = serviceStarter,
            diagnostics = diagnostics,
            stageStats = stageStats,
            charging = charging,
            foreground = foreground,
            backgroundWait = backgroundWait,
            setUserPausedUseCase = setUserPausedUseCase,
            clock = clock,
            dispatcher = Dispatchers.Default,
        )

        internal val scope: CoroutineScope = CoroutineScope(SupervisorJob() + dispatcher)
        private val controlMutex = Mutex()
        private val backgroundStartMutex = Mutex()
        private val activeLock = Any()

        private var activeRun: ActiveRun? = null

        @Volatile
        private var stopped = false

        /** A trigger dropped because a run was active, replayed when that run ends (patch 8.2). */
        private var replayTrigger: IndexTrigger? = null

        /** Slice 9.2: one-shot override while a run waits for the charger. */
        private val indexNow = MutableStateFlow(false)

        private var runSequence = 0L

        private val mutableProgress = MutableStateFlow<IndexProgress?>(null)
        val progress: StateFlow<IndexProgress?> = mutableProgress.asStateFlow()

        private val mutableState = MutableStateFlow(IndexingCoordinatorState())
        val state: StateFlow<IndexingCoordinatorState> = mutableState.asStateFlow()

        val pauseReasons: StateFlow<Set<PauseReason>> =
            pauses.active.stateIn(scope, SharingStarted.Eagerly, emptySet())

        val userPaused: StateFlow<Boolean> =
            runStore.userPaused.stateIn(scope, SharingStarted.Eagerly, false)

        private var lastDiagnosticsAtMs: Long? = null

        init {
            scope.launch {
                backgroundWait.pending.collect { pending ->
                    if (stopped) return@collect
                    if (pending == null) {
                        mutableState.update {
                            if (it.active) {
                                it
                            } else {
                                it.copy(
                                    waitingForCharger = false,
                                    waitingTrigger = null,
                                    waitingPending = 0,
                                    waitingItems = 0,
                                    waitingHasVideos = false,
                                )
                            }
                        }
                    } else {
                        val label = if (!mutableState.value.active) waitingScopeFor(pending.trigger) else null
                        mutableState.update {
                            if (it.active) {
                                it
                            } else {
                                it.copy(
                                    waitingForCharger = true,
                                    waitingTrigger = pending.trigger,
                                    waitingPending = pending.pendingCount,
                                    waitingItems = label?.items ?: it.waitingItems,
                                    waitingHasVideos = label?.hasVideos ?: it.waitingHasVideos,
                                )
                            }
                        }
                        if (foreground.foreground.value && charging.charging.value) {
                            runPendingInApp()
                        }
                    }
                }
            }
            scope.launch {
                foreground.foreground.collect { inForeground ->
                    if (!inForeground) handOffWaitingRun()
                }
            }
            scope.launch {
                combine(foreground.foreground, charging.charging) { inForeground, charging -> inForeground && charging }
                    .distinctUntilChanged()
                    .collect { inAppCharging ->
                        if (inAppCharging) runPendingInApp()
                    }
            }
            scope.launch {
                settings.settings
                    .map { it.updatesOnlyWhileCharging }
                    .distinctUntilChanged()
                    .collect { enabled ->
                        if (!enabled && backgroundWait.pending.value != null) cancelBackgroundWait()
                    }
            }
        }

        override fun request(trigger: IndexTrigger) {
            if (stopped) {
                Timber.i("Indexing trigger: trigger=%s source=coordinator", trigger)
                Timber.i("Indexing trigger dropped: trigger=%s reason=with_indexing_stopped", trigger)
                return
            }
            scope.launch { dispatch(trigger, fromService = false) }
        }

        /**
         * The app-open check shared by `IndexingAppStartup` and a null-intent `IndexingService`
         * restart. It only decides; the caller runs a local service run or requests `APP_OPEN`.
         */
        suspend fun appOpenDecision(): AppOpenDecision {
            if (stopped) return AppOpenDecision.Stopped
            if (synchronized(activeLock) { activeRun } != null) return AppOpenDecision.RunActive
            if (!runStore.bulkIndexInProgress.first()) return AppOpenDecision.RequestAppOpen
            return AppOpenDecision.ResumeService(persistedBulkTrigger())
        }

        /**
         * Runs a trigger in the caller's coroutine and waits for it. The periodic worker uses this
         * so WorkManager cancellation stops the run; a service escalation still returns without a
         * local run.
         */
        suspend fun requestAndAwait(
            trigger: IndexTrigger,
            fromBackgroundWait: Boolean = false,
            runInWorker: Boolean = false,
        ): Boolean {
            val job =
                dispatch(
                    trigger,
                    fromService = false,
                    fromBackgroundWait = fromBackgroundWait,
                    runInWorker = runInWorker,
                ) ?: return false
            try {
                job.join()
            } finally {
                if (!job.isCompleted) job.cancel()
            }
            return true
        }

        /**
         * Entry point for [IndexingService]. Service runs always use the GPU in AUTO mode, because
         * the service exists for bulk work (first index, reindex, or an escalated update).
         * Returns false when another run is active, indexing is stopped, or the run was handed to
         * the charging-constrained background work.
         */
        suspend fun startServiceRun(
            trigger: IndexTrigger,
            forceNow: Boolean = false,
        ): Boolean = dispatch(trigger, fromService = true, forceNow = forceNow) != null

        /** User pause from the notification, banner or dev tools. Survives process death. */
        suspend fun setUserPaused(value: Boolean) {
            setUserPausedUseCase(value)
        }

        /** A state-driven notification flips the observed state through the same use case. */
        suspend fun toggleUserPaused(): Boolean = setUserPausedUseCase.toggle()

        fun pause() {
            scope.launch { setUserPausedUseCase(true) }
        }

        fun resume() {
            scope.launch { setUserPausedUseCase(false) }
        }

        /** Banner "Index now": start the waiting run immediately; the setting stays on. */
        fun indexNow() {
            val pending = backgroundWait.pending.value
            if (pending != null) {
                scope.launch {
                    backgroundStartMutex.withLock {
                        if (backgroundWait.pending.value == null) return@withLock
                        cancelBackgroundWait()
                        dispatch(
                            pending.trigger,
                            fromService = false,
                            forceNow = true,
                        )
                    }
                }
                return
            }
            if (mutableState.value.active && mutableState.value.waitingForCharger) indexNow.value = true
        }

        /** Stops the active run at its next checkpoint. Used when the service is destroyed. */
        fun cancelActive() {
            scope.launch {
                synchronized(activeLock) { activeRun }?.job?.cancelAndJoin()
            }
        }

        override suspend fun <T> withIndexingStopped(block: suspend () -> T): T =
            backgroundStartMutex.withLock {
                controlMutex.withLock {
                    stopped = true
                    indexNow.value = false
                    cancelBackgroundWait()
                    synchronized(activeLock) { activeRun }?.job?.cancelAndJoin()
                    synchronized(activeLock) { activeRun = null }
                    try {
                        block()
                    } finally {
                        stopped = false
                    }
                }
            }

        private fun cancelBackgroundWait() {
            backgroundWait.cancel()
            mutableState.update {
                if (it.active) {
                    it
                } else {
                    it.copy(
                        waitingForCharger = false,
                        waitingTrigger = null,
                        waitingPending = 0,
                        waitingItems = 0,
                        waitingHasVideos = false,
                    )
                }
            }
        }

        /**
         * Slice 9.3: the app left the foreground while an in-app wait held the slot. Release the
         * slot and hand the same trigger/pending scope to the charging-constrained one-shot.
         */
        private fun handOffWaitingRun() {
            scope.launch {
                controlMutex.withLock {
                    val run = synchronized(activeLock) { activeRun } ?: return@withLock
                    val snapshot = mutableState.value
                    if (!snapshot.waitingForCharger) return@withLock
                    val trigger = snapshot.waitingTrigger ?: return@withLock
                    val pending = snapshot.waitingPending
                    Timber.i(
                        "Indexing wait handed to charging work: trigger=%s pending=%d",
                        trigger,
                        pending,
                    )
                    run.job.cancelAndJoin()
                    synchronized(activeLock) { activeRun = null }
                    indexNow.value = false
                    mutableState.update {
                        it.copy(
                            active = false,
                            trigger = null,
                            backend = null,
                            phase = null,
                            waitingForCharger = false,
                            waitingTrigger = null,
                            waitingPending = 0,
                            waitingItems = 0,
                            waitingHasVideos = false,
                        )
                    }
                    if (!stopped) backgroundWait.schedule(trigger, pending)
                }
            }
        }

        /**
         * Slice 9.3: a pending background wait while the app is foreground and charging. Cancel
         * the one-shot and run here, so the visible app owns the work and the banner shows progress.
         */
        private suspend fun runPendingInApp() {
            backgroundStartMutex.withLock {
                val pending = backgroundWait.pending.value ?: return@withLock
                if (stopped || synchronized(activeLock) { activeRun } != null) return@withLock
                cancelBackgroundWait()
                Timber.i(
                    "Indexing background wait resumed in app: trigger=%s pending=%d",
                    pending.trigger,
                    pending.pendingCount,
                )
                dispatch(pending.trigger, fromService = false)
            }
        }

        private suspend fun dispatch(
            trigger: IndexTrigger,
            fromService: Boolean,
            forceNow: Boolean = false,
            fromBackgroundWait: Boolean = false,
            runInWorker: Boolean = false,
        ): Job? =
            controlMutex.withLock {
                Timber.i("Indexing trigger: trigger=%s source=%s", trigger, if (fromService) "service" else "coordinator")
                if (stopped) {
                    Timber.i("Indexing trigger dropped: trigger=%s reason=with_indexing_stopped", trigger)
                    return@withLock null
                }

                val current = synchronized(activeLock) { activeRun }
                if (current != null) {
                    if (!preempts(trigger, current)) {
                        if (trigger in UPDATE_TRIGGERS || trigger in SERVICE_TRIGGERS) {
                            // 8.2/8.3: a trigger that arrives while a run holds the slot is not
                            // lost; it is replayed once that run ends. A service trigger outranks
                            // a deferred update, so a first index cannot be displaced by an
                            // app-open update.
                            defer(trigger)
                            Timber.i(
                                "Indexing trigger deferred: trigger=%s reason=run_active active=%s",
                                trigger,
                                current.trigger,
                            )
                        }
                        Timber.i(
                            "Indexing trigger dropped: trigger=%s reason=run_active active=%s",
                            trigger,
                            current.trigger,
                        )
                        return@withLock null
                    }
                    Timber.i(
                        "Indexing trigger preempts run: trigger=%s active=%s",
                        trigger,
                        current.trigger,
                    )
                    current.job.cancelAndJoin()
                    synchronized(activeLock) { activeRun = null }
                }

                // Slice 9.3: an in-app run supersedes any charging one-shot. A run that is itself
                // the background work (fromBackgroundWait) must not cancel its own WorkManager job.
                if (!fromBackgroundWait && foreground.foreground.value && backgroundWait.pending.value != null) {
                    cancelBackgroundWait()
                }

                val serviceSemantics = fromService || (runInWorker && trigger in SERVICE_TRIGGERS)
                var updatePending: Int? = null
                var pendingScopeValue: IndexScope? = null
                if (serviceSemantics) {
                    runStore.setBulkIndexInProgress(true, trigger)
                } else {
                    if (!runInWorker &&
                        trigger == IndexTrigger.APP_OPEN &&
                        runStore.bulkIndexInProgress.first()
                    ) {
                        val resumeTrigger = persistedBulkTrigger()
                        Timber.i(
                            "Indexing trigger skipped: trigger=%s reason=bulk_index_in_progress resume=%s",
                            trigger,
                            resumeTrigger,
                        )
                        mutableState.update { it.copy(escalationPostponed = false) }
                        startService(resumeTrigger, forceNow)
                        return@withLock null
                    }

                    if (!runInWorker && trigger in SERVICE_TRIGGERS) {
                        Timber.i("Indexing trigger skipped: trigger=%s reason=service_trigger", trigger)
                        startService(trigger, forceNow)
                        return@withLock null
                    }

                    if (trigger in UPDATE_TRIGGERS) {
                        val updateScope = pendingScope()
                        val pending = updateScope.units
                        pendingScopeValue = updateScope
                        updatePending = pending
                        if (pending > ESCALATION_THRESHOLD && !runInWorker) {
                            if (trigger == IndexTrigger.PERIODIC && !serviceStarter.canStartFromBackground()) {
                                Timber.i(
                                    "Indexing trigger skipped: trigger=%s reason=escalation_postponed pending=%d",
                                    trigger,
                                    pending,
                                )
                                mutableState.update { it.copy(escalationPostponed = true) }
                            } else {
                                Timber.i(
                                    "Indexing trigger skipped: trigger=%s reason=escalated_to_service pending=%d",
                                    trigger,
                                    pending,
                                )
                                mutableState.update { it.copy(escalationPostponed = false) }
                                startService(trigger, forceNow)
                            }
                            return@withLock null
                        }
                        updateSamsungHint(pending)
                    }
                }

                // Slice 9.2: one policy for every run that actually starts here. Service runs
                // start through this same method, so FIRST_INDEX/REINDEX are covered too.
                val appSettings = settings.settings.first()
                val policyScope =
                    when {
                        !appSettings.updatesOnlyWhileCharging || charging.charging.value -> IndexScope(0, 0, false)
                        trigger in SERVICE_TRIGGERS -> eligibleScope()
                        pendingScopeValue != null -> pendingScopeValue
                        else -> pendingScope()
                    }
                val pendingForPolicy = policyScope.units
                val waitForCharger =
                    chargingDecision(
                        trigger = trigger,
                        pendingCount = pendingForPolicy,
                        updatesOnlyWhileCharging = appSettings.updatesOnlyWhileCharging,
                        charging = charging.charging.value,
                        indexNow = forceNow,
                    ) == ChargingDecision.WAIT_FOR_CHARGER

                mutableState.update { it.copy(escalationPostponed = false, usingCpuFallback = false) }
                if (waitForCharger &&
                    chargingWaitMode(foreground.foreground.value) == ChargingWaitMode.BACKGROUND
                ) {
                    // Slice 9.3: no visible UI. Do not take the slot or keep the service/worker
                    // alive; a charging-constrained one-shot re-enters through this same path.
                    mutableState.update {
                        it.copy(
                            active = false,
                            trigger = null,
                            backend = null,
                            phase = null,
                            waitingForCharger = true,
                            waitingTrigger = trigger,
                            waitingPending = pendingForPolicy,
                            waitingItems = policyScope.items,
                            waitingHasVideos = policyScope.hasVideos,
                        )
                    }
                    backgroundWait.schedule(trigger, pendingForPolicy)
                    Timber.i(
                        "Indexing wait handed to charging work: trigger=%s pending=%d",
                        trigger,
                        pendingForPolicy,
                    )
                    return@withLock null
                }
                startRun(
                    trigger = trigger,
                    decision = backendFor(trigger, serviceSemantics),
                    fromService = serviceSemantics,
                    fromWorker = runInWorker,
                    waitForCharging = waitForCharger,
                    waitingPending = pendingForPolicy,
                    waitingItems = policyScope.items,
                    waitingHasVideos = policyScope.hasVideos,
                )
            }

        private fun startService(
            trigger: IndexTrigger,
            forceNow: Boolean,
        ) {
            try {
                serviceStarter.start(trigger, forceNow)
            } catch (_: Exception) {
                Timber.w("Indexing trigger skipped: trigger=%s reason=service_start_failed", trigger)
                mutableState.update { it.copy(escalationPostponed = true) }
            }
        }

        private suspend fun eligibleScope(): IndexScope =
            try {
                runner.eligibleScope()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                IndexScope(units = 0, items = 0, hasVideos = false)
            }

        private suspend fun pendingScope(): IndexScope =
            try {
                runner.pendingScope()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A failed catalog read is reported by RunIndexing itself. Here the run is allowed
                // to start so it can emit the proper ABORTED(CATALOG_FAILED).
                IndexScope(units = 0, items = 0, hasVideos = false)
            }

        private suspend fun waitingScopeFor(trigger: IndexTrigger): IndexScope =
            if (trigger in SERVICE_TRIGGERS) eligibleScope() else pendingScope()

        private suspend fun persistedBulkTrigger(): IndexTrigger {
            val name = runStore.bulkIndexTrigger.first()
            val trigger = IndexTrigger.entries.firstOrNull { it.name == name }
            if (trigger == null) {
                Timber.w("Indexing bulk trigger missing or unknown; using APP_OPEN")
                return IndexTrigger.APP_OPEN
            }
            return trigger
        }

        private suspend fun updateSamsungHint(pending: Int) {
            val last = runStore.lastUpdateCompletedMs()
            val stale = last > 0 && clock.nowMs() - last > SAMSUNG_HINT_MS
            mutableState.update { it.copy(samsungDelayHint = pending > 0 && stale) }
        }

        /** Keeps one deferred trigger, service triggers first (patch 8.3, item D2). */
        private fun defer(trigger: IndexTrigger) {
            val existing = replayTrigger
            val next =
                when {
                    existing == null -> trigger
                    trigger in SERVICE_TRIGGERS -> trigger
                    existing in SERVICE_TRIGGERS -> existing
                    else -> trigger
                }
            replayTrigger = next
            mutableState.update { it.copy(queuedTrigger = next) }
        }

        private fun preempts(
            trigger: IndexTrigger,
            current: ActiveRun,
        ): Boolean =
            !current.fromWorker &&
                trigger in SERVICE_TRIGGERS &&
                current.backend == BackendKind.CPU &&
                current.trigger in UPDATE_TRIGGERS

        /**
         * Worker-path runs end at a pause instead of waiting in PAUSED (D3). Service escalations
         * and app-open runs still pause in place (D2).
         */
        private fun stopsForPause(
            trigger: IndexTrigger,
            fromService: Boolean,
        ): Boolean = !fromService && trigger in WORKER_TRIGGERS

        private suspend fun backendFor(
            trigger: IndexTrigger,
            fromService: Boolean,
        ): BackendDecision =
            backendDecision(
                mode = settings.settings.first().backendMode,
                trigger = trigger,
                fromService = fromService,
                access = runner.accessLevel(),
                gpuFailedBefore = false,
            )

        private fun startRun(
            trigger: IndexTrigger,
            decision: BackendDecision,
            fromService: Boolean,
            fromWorker: Boolean = false,
            waitForCharging: Boolean = false,
            waitingPending: Int = 0,
            waitingItems: Int = 0,
            waitingHasVideos: Boolean = false,
        ): Job {
            val backend = decision.backend
            val jobId = ++runSequence
            val job =
                scope.launch(start = CoroutineStart.LAZY) {
                    val pauseJob = launch { observePauses() }
                    try {
                        execute(
                            trigger,
                            backend,
                            fromService,
                            waitForCharging,
                            waitingPending,
                            waitingItems,
                            waitingHasVideos,
                        )
                    } finally {
                        pauseJob.cancel()
                    }
                }
            synchronized(activeLock) {
                activeRun =
                    ActiveRun(
                        job = job,
                        trigger = trigger,
                        backend = backend,
                        fromWorker = fromWorker,
                    )
            }
            lastDiagnosticsAtMs = null
            mutableState.update {
                it.copy(
                    active = true,
                    trigger = trigger,
                    backend = backend,
                    phase = if (waitForCharging) null else IndexPhase.DIFFING,
                    waitingForCharger = waitForCharging,
                    waitingTrigger = if (waitForCharging) trigger else null,
                    waitingPending = if (waitForCharging) waitingPending else 0,
                    waitingItems = if (waitForCharging) waitingItems else 0,
                    waitingHasVideos = if (waitForCharging) waitingHasVideos else false,
                )
            }
            Timber.i(
                "Indexing run start: job=%d trigger=%s backend=%s reason=%s access=%s source=%s",
                jobId,
                trigger,
                backend,
                decision.reason,
                runner.accessLevel(),
                if (fromService) "service" else "coordinator",
            )
            job.start()
            return job
        }

        private suspend fun execute(
            trigger: IndexTrigger,
            backend: BackendKind,
            fromService: Boolean,
            waitForCharging: Boolean,
            waitingPending: Int,
            waitingItems: Int,
            waitingHasVideos: Boolean,
        ) {
            var currentBackend = backend
            var backendHandled = false
            var stoppedForPause = false
            try {
                if (waitForCharging) {
                    mutableState.update {
                        it.copy(
                            waitingForCharger = true,
                            waitingTrigger = trigger,
                            waitingPending = waitingPending,
                            waitingItems = waitingItems,
                            waitingHasVideos = waitingHasVideos,
                            phase = null,
                        )
                    }
                    Timber.i("Indexing run waiting for charger: trigger=%s pending=%d", trigger, waitingPending)
                    try {
                        awaitChargingOrForced()
                    } finally {
                        indexNow.value = false
                        mutableState.update {
                            it.copy(
                                waitingForCharger = false,
                                waitingTrigger = null,
                                waitingPending = 0,
                                waitingItems = 0,
                                waitingHasVideos = false,
                                phase = IndexPhase.DIFFING,
                            )
                        }
                    }
                }
                while (true) {
                    // A run attempt starts a fresh minute for the stage medians.
                    stageStats.snapshotAndReset()
                    if (currentBackend == BackendKind.GPU) {
                        prepareGpuRun()
                    }
                    var done: IndexProgress? = null
                    runner
                        .run(trigger, currentBackend)
                        .collect { progress ->
                            mutableState.update {
                                it.copy(phase = progress.phase, backend = progress.backend ?: currentBackend)
                            }
                            if (progress.phase == IndexPhase.DONE || progress.phase == IndexPhase.ABORTED) {
                                done = progress
                            } else {
                                mutableProgress.value = progress
                                recordDiagnostics(progress)
                                if (progress.phase == IndexPhase.PAUSED && stopsForPause(trigger, fromService)) {
                                    stoppedForPause = true
                                    throw CancellationException("Worker-path run stops when a pause condition is active")
                                }
                            }
                        }

                    val finished = done ?: break
                    if (finished.phase == IndexPhase.ABORTED) {
                        mutableProgress.value = finished
                        if (finished.abort == AbortReason.ENGINE_FAILED &&
                            currentBackend == BackendKind.GPU &&
                            isAutoMode()
                        ) {
                            val fallback =
                                backendDecision(
                                    mode = BackendMode.AUTO,
                                    trigger = trigger,
                                    fromService = fromService,
                                    access = runner.accessLevel(),
                                    gpuFailedBefore = true,
                                )
                            Timber.w(
                                "Indexing backend fallback: trigger=%s backend=%s reason=%s",
                                trigger,
                                fallback.backend,
                                fallback.reason,
                            )
                            currentBackend = fallback.backend
                            mutableState.update { it.copy(usingCpuFallback = true) }
                            continue
                        }
                        if (fromService) runStore.setBulkIndexInProgress(false)
                        mutableState.update { it.copy(phase = finished.phase) }
                        break
                    }

                    if (currentBackend == BackendKind.GPU) {
                        mutableState.update { it.copy(phase = IndexPhase.SWITCHING_BACKEND) }
                        mutableProgress.value = finished.copy(phase = IndexPhase.SWITCHING_BACKEND)
                        switchBackend()
                        backendHandled = true
                    }
                    if (fromService) runStore.setBulkIndexInProgress(false)
                    mutableProgress.value = finished
                    mutableState.update { it.copy(phase = finished.phase) }
                    break
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } finally {
                // Every GPU attempt ends with the DONE rule too: CPU for the UI, otherwise no
                // INDEXER user. A cancelled or aborted run must not leave the GPU loaded. The
                // AUTO ENGINE_FAILED path continues into its CPU retry and skips this by backend.
                if (currentBackend == BackendKind.GPU && !backendHandled) {
                    withContext(NonCancellable) { switchBackend() }
                }
                val finalPhase = mutableState.value.phase
                synchronized(activeLock) { activeRun = null }
                indexNow.value = false
                Timber.i(
                    "Indexing run end: trigger=%s phase=%s stoppedForPause=%s",
                    trigger,
                    finalPhase,
                    stoppedForPause,
                )
                if (stoppedForPause) {
                    mutableProgress.value = null
                    mutableState.update {
                        it.copy(
                            active = false,
                            trigger = null,
                            backend = null,
                            phase = null,
                            waitingForCharger = false,
                            waitingTrigger = null,
                            waitingPending = 0,
                            waitingItems = 0,
                            waitingHasVideos = false,
                        )
                    }
                } else {
                    mutableState.update {
                        it.copy(
                            active = false,
                            waitingForCharger = false,
                            waitingTrigger = null,
                            waitingPending = 0,
                            waitingItems = 0,
                            waitingHasVideos = false,
                        )
                    }
                }
                val replay =
                    if (currentCoroutineContext().isActive && !stopped) {
                        replayTrigger?.also { replayTrigger = null }
                    } else {
                        null
                    }
                if (replay == null) {
                    replayTrigger = null
                    mutableState.update { it.copy(queuedTrigger = null) }
                } else {
                    mutableState.update { it.copy(queuedTrigger = null) }
                    if (replay in SERVICE_TRIGGERS) {
                        // A deferred FIRST_INDEX/REINDEX outlives this run: the ending service run
                        // clears the bulk flag, so re-arm it before the replay delay. A process
                        // death in the window then still resumes the first index on app start.
                        runStore.setBulkIndexInProgress(true, replay)
                    }
                    // Give the service/worker/ViewModel a moment to read the finished run's final
                    // progress and post its notification before the replayed run starts.
                    scope.launch {
                        delay(REPLAY_DELAY_MS)
                        if (!stopped) dispatch(replay, fromService = false)
                    }
                }
            }
        }

        private suspend fun isAutoMode(): Boolean = settings.settings.first().backendMode == BackendMode.AUTO

        /**
         * A GPU run must not embed on a CPU engine that the UI preloaded. Switch before the run
         * starts; `ModelEngine.use` deliberately prefers an already loaded backend. If the CPU
         * preload is still in flight, `switchTo` waits for its shared lease first. A failed switch
         * is left for the run attempt to surface as ABORTED(ENGINE_FAILED) (AUTO then retries CPU).
         */
        private suspend fun prepareGpuRun() {
            val current = engine.state.value
            if (current is EngineState.Ready && current.backend == BackendKind.GPU) return
            if (current is EngineState.Loading && current.backend == BackendKind.GPU) return
            try {
                engine.switchTo(BackendKind.GPU)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                // The run attempt reports ENGINE_FAILED; AUTO switches to the CPU retry.
                Timber.w(e, "Indexing GPU preparation failed: reason=%s", e.javaClass.simpleName)
            }
        }

        private suspend fun switchBackend() {
            val uiUsesEngine = (engine.state.value as? EngineState.Ready)?.users?.contains(Engine.UI) == true
            try {
                if (uiUsesEngine) {
                    engine.switchTo(BackendKind.CPU)
                } else {
                    engine.release(Engine.INDEXER)
                }
            } catch (_: Exception) {
                // Switching is best effort: the index run itself is already complete.
            }
        }

        /**
         * Waits until the charger is connected, the setting is turned off, or the user taps
         * "Index now". The waiting job keeps the run slot, so no second run can start; unplugging
         * after this point does not stop the run (only the start is gated).
         */
        private suspend fun awaitChargingOrForced() {
            combine(
                charging.charging,
                settings.settings.map { it.updatesOnlyWhileCharging },
                indexNow,
            ) { isCharging, setting, forced ->
                !setting || isCharging || forced
            }.first { it }
        }

        private suspend fun recordDiagnostics(progress: IndexProgress) {
            if (progress.phase != IndexPhase.INDEXING && progress.phase != IndexPhase.PAUSED) return
            val now = clock.nowMs()
            val last = lastDiagnosticsAtMs
            if (last != null && now - last < DIAGNOSTICS_INTERVAL_MS) return
            lastDiagnosticsAtMs = now
            try {
                diagnostics.record(progress)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Diagnostics must never break an index run.
            }
        }

        /**
         * Writes one diagnostics line per pause-set change while a run is active (patch 5.2). The
         * counts come from the latest progress emission; the set itself comes from `PauseConditions`,
         * so a second reason appearing while paused is logged even when progress does not change.
         */
        private suspend fun observePauses() {
            try {
                pauses.active.collect { reasons ->
                    val latest = mutableProgress.value
                    val done = latest?.done ?: 0
                    val total = latest?.total ?: 0
                    Timber.i("Indexing pause changed: reasons=%s done=%d total=%d", reasons, done, total)
                    try {
                        diagnostics.recordPause(
                            reasons = reasons,
                            done = done,
                            total = total,
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // Diagnostics must never break an index run.
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A failing pause source is the run's problem, not the diagnostics'.
            }
        }

        private data class ActiveRun(
            val job: Job,
            val trigger: IndexTrigger,
            val backend: BackendKind,
            val fromWorker: Boolean,
        )

        private companion object {
            const val ESCALATION_THRESHOLD = 500
            const val DIAGNOSTICS_INTERVAL_MS = 60_000L
            const val REPLAY_DELAY_MS = 1_000L
            const val SAMSUNG_HINT_MS = 48 * 60 * 60 * 1000L
            val SERVICE_TRIGGERS = setOf(IndexTrigger.FIRST_INDEX, IndexTrigger.REINDEX)
            val WORKER_TRIGGERS = setOf(IndexTrigger.PERIODIC, IndexTrigger.RETRY_SKIPPED)
            val UPDATE_TRIGGERS =
                setOf(
                    IndexTrigger.APP_OPEN,
                    IndexTrigger.PERIODIC,
                    IndexTrigger.RETRY_SKIPPED,
                )
        }
    }
