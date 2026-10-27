/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.engine

import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.Embedder
import io.github.aymanmh.semanticphotosearch.domain.EmbedderFactory
import io.github.aymanmh.semanticphotosearch.domain.Engine
import io.github.aymanmh.semanticphotosearch.domain.EngineState
import io.github.aymanmh.semanticphotosearch.domain.ModelEngine
import io.github.aymanmh.semanticphotosearch.domain.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ModelEngineImpl
    @Inject
    constructor(
        private val factory: EmbedderFactory,
        private val settings: SettingsRepository,
    ) : ModelEngine {
        private val mutableState = MutableStateFlow<EngineState>(EngineState.Unloaded)
        override val state: StateFlow<EngineState> = mutableState.asStateFlow()

        private val gate = Mutex()
        private val writerMutex = Mutex()
        private val loadMutex = Mutex()
        private val userLock = Any()

        private var activeUses = 0
        private var exclusive = false
        private var idle = CompletableDeferred<Unit>().apply { complete(Unit) }
        private var exclusiveDone: CompletableDeferred<Unit>? = null

        @Volatile
        private var loaded: Embedder? = null

        private val users = mutableSetOf<Engine>()
        private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        /**
         * Test seam for U-ENG 9: lets the release-triggered unload run on a controlled scope, so
         * the re-added-user check can be observed before the exclusive lease is acquired.
         */
        internal constructor(
            factory: EmbedderFactory,
            settings: SettingsRepository,
            scope: CoroutineScope,
        ) : this(factory, settings) {
            this.scope = scope
        }

        override suspend fun <T> use(
            who: Engine,
            preferred: BackendKind,
            block: suspend (Embedder) -> T,
        ): T =
            withShared {
                addUser(who)
                val embedder =
                    try {
                        ensureLoaded(preferred)
                    } catch (t: Throwable) {
                        removeUser(who)
                        throw t
                    }
                block(embedder)
            }

        override fun release(who: Engine) {
            val shouldUnload =
                synchronized(userLock) {
                    users.remove(who)
                    publishReadyIfLoaded()
                    loaded != null && users.isEmpty()
                }
            if (shouldUnload) {
                scope.launch { unloadIfNobodyUses() }
            }
        }

        override suspend fun switchTo(backend: BackendKind) {
            withExclusive {
                closeLoaded()
                load(backend)
            }
        }

        override suspend fun unload() {
            withExclusive {
                closeLoaded()
                mutableState.value = EngineState.Unloaded
            }
        }

        private suspend fun ensureLoaded(preferred: BackendKind): Embedder =
            loadMutex.withLock {
                loaded ?: load(preferred)
            }

        private suspend fun load(backend: BackendKind): Embedder {
            mutableState.value = EngineState.Loading(backend)

            val visionTokens =
                try {
                    settings.settings.first().visionTokens
                } catch (t: Throwable) {
                    if (t is CancellationException) {
                        mutableState.value = EngineState.Unloaded
                    } else {
                        mutableState.value = EngineState.Failed(backend, t)
                    }
                    throw t
                }

            val created =
                try {
                    factory.create(backend, visionTokens)
                } catch (t: Throwable) {
                    if (t is CancellationException) throw t
                    // E: a model-load failure is the reason a GPU run may fall back; log it once.
                    Timber.w(t, "Model engine create failed: backend=%s tokens=%d", backend, visionTokens)
                    mutableState.value = EngineState.Failed(backend, t)
                    throw t
                }

            try {
                created.load()
            } catch (t: Throwable) {
                runCatching { created.close() }
                if (t is CancellationException) {
                    mutableState.value = EngineState.Unloaded
                } else {
                    Timber.w(t, "Model engine load failed: backend=%s tokens=%d", backend, visionTokens)
                    mutableState.value = EngineState.Failed(backend, t)
                }
                throw t
            }

            loaded = created
            mutableState.value = EngineState.Ready(backend, usersSnapshot())
            return created
        }

        private fun addUser(who: Engine) {
            synchronized(userLock) {
                users += who
                publishReadyIfLoaded()
            }
        }

        private fun removeUser(who: Engine) {
            synchronized(userLock) {
                users -= who
                publishReadyIfLoaded()
            }
        }

        private fun publishReadyIfLoaded() {
            val current = loaded ?: return
            if (mutableState.value is EngineState.Loading) return
            mutableState.value = EngineState.Ready(current.backend, users.toSet())
        }

        private fun usersSnapshot(): Set<Engine> = synchronized(userLock) { users.toSet() }

        private fun closeLoaded() {
            val current = loaded
            loaded = null
            runCatching { current?.close() }
        }

        private suspend fun unloadIfNobodyUses() {
            withExclusive {
                if (usersSnapshot().isNotEmpty()) return@withExclusive
                closeLoaded()
                mutableState.value = EngineState.Unloaded
            }
        }

        private suspend fun <T> withShared(block: suspend () -> T): T {
            while (true) {
                val wait =
                    gate.withLock {
                        if (!exclusive) {
                            activeUses++
                            if (activeUses == 1) idle = CompletableDeferred()
                            null
                        } else {
                            exclusiveDone ?: CompletableDeferred<Unit>().also { exclusiveDone = it }
                        }
                    }
                if (wait == null) break
                wait.await()
            }

            try {
                return block()
            } finally {
                gate.withLock {
                    activeUses--
                    if (activeUses == 0) idle.complete(Unit)
                }
            }
        }

        private suspend fun <T> withExclusive(block: suspend () -> T): T =
            writerMutex.withLock {
                val wait =
                    gate.withLock {
                        exclusive = true
                        exclusiveDone = CompletableDeferred()
                        if (activeUses == 0) null else idle
                    }
                try {
                    wait?.await()
                    block()
                } finally {
                    val done =
                        gate.withLock {
                            exclusive = false
                            val current = exclusiveDone
                            exclusiveDone = null
                            current
                        }
                    done?.complete(Unit)
                }
            }
    }
