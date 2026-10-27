/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.about

import android.net.Uri
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aymanmh.semanticphotosearch.app.logging.LogExporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AboutUiState(
    val exportingLogs: Boolean = false,
)

sealed interface AboutEffect {
    data class ShareLogs(
        val uri: Uri,
    ) : AboutEffect

    data object NoLogs : AboutEffect

    data object ExportFailed : AboutEffect
}

@HiltViewModel
class AboutViewModel
    @Inject
    constructor(
        private val logExporter: LogExporter,
    ) : ViewModel() {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val mutableState = MutableStateFlow(AboutUiState())
        val state: StateFlow<AboutUiState> = mutableState.asStateFlow()

        private val effectChannel = Channel<AboutEffect>(Channel.BUFFERED)
        val effects: Flow<AboutEffect> = effectChannel.receiveAsFlow()

        fun exportLogs() {
            if (mutableState.value.exportingLogs) return
            mutableState.update { it.copy(exportingLogs = true) }
            scope.launch {
                try {
                    val uri = logExporter.export()
                    if (uri == null) {
                        effectChannel.send(AboutEffect.NoLogs)
                    } else {
                        effectChannel.send(AboutEffect.ShareLogs(uri))
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    effectChannel.send(AboutEffect.ExportFailed)
                } finally {
                    mutableState.update { it.copy(exportingLogs = false) }
                }
            }
        }

        override fun onCleared() {
            scope.cancel()
        }
    }
