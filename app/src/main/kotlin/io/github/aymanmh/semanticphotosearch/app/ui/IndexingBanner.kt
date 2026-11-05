/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aymanmh.semanticphotosearch.R
import io.github.aymanmh.semanticphotosearch.app.search.IndexingBannerState
import io.github.aymanmh.semanticphotosearch.app.search.QueuedBannerText
import io.github.aymanmh.semanticphotosearch.app.search.queuedText
import io.github.aymanmh.semanticphotosearch.domain.AbortReason
import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.Eta
import io.github.aymanmh.semanticphotosearch.domain.IndexPhase
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
import io.github.aymanmh.semanticphotosearch.domain.PauseReason

/**
 * The Home indexing banner (`spec.md` §4.3). It only displays what the coordinator state and the
 * stored counts already say: the CPU-fallback flag and the Samsung hint are copied from the
 * coordinator, never recomputed here.
 */
@Composable
fun IndexingBanner(
    banner: IndexingBannerState,
    videoAware: Boolean,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onGrantPermission: () -> Unit,
    onRetry: () -> Unit,
    onRebuildIndex: () -> Unit,
    onOpenSkipped: () -> Unit,
    onDownloadModel: () -> Unit,
    onImportModel: () -> Unit,
    onIndexNow: () -> Unit,
    showBatteryExemptionAction: Boolean,
    onRequestBatteryExemption: () -> Unit,
) {
    if (!banner.visible) return
    var expanded by rememberSaveable { mutableStateOf(false) }

    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = summary(banner, videoAware),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = { expanded = !expanded }) {
                    Text(
                        stringResource(
                            if (expanded) R.string.banner_details_hide else R.string.banner_details_show,
                        ),
                    )
                }
            }
            if (banner.waitingForCharger) {
                Button(onClick = onIndexNow) {
                    Text(stringResource(R.string.banner_index_now))
                }
            }
            banner.queuedText?.let { queued ->
                Text(
                    text =
                        stringResource(
                            if (queued == QueuedBannerText.FULL_LIBRARY) {
                                R.string.banner_run_queued
                            } else {
                                R.string.banner_more_queued
                            },
                        ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (expanded) {
                ExpandedBanner(
                    banner = banner,
                    onPause = onPause,
                    onResume = onResume,
                    onGrantPermission = onGrantPermission,
                    onRetry = onRetry,
                    onRebuildIndex = onRebuildIndex,
                    onOpenSkipped = onOpenSkipped,
                    onDownloadModel = onDownloadModel,
                    onImportModel = onImportModel,
                    showBatteryExemptionAction = showBatteryExemptionAction,
                    onRequestBatteryExemption = onRequestBatteryExemption,
                )
            }
        }
    }
}

@Composable
private fun ExpandedBanner(
    banner: IndexingBannerState,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onGrantPermission: () -> Unit,
    onRetry: () -> Unit,
    onRebuildIndex: () -> Unit,
    onOpenSkipped: () -> Unit,
    onDownloadModel: () -> Unit,
    onImportModel: () -> Unit,
    showBatteryExemptionAction: Boolean,
    onRequestBatteryExemption: () -> Unit,
) {
    Text(
        stringResource(
            R.string.banner_counts,
            banner.indexed,
            banner.pending,
            banner.skipped,
            banner.excluded,
        ),
        style = MaterialTheme.typography.bodySmall,
    )
    if (banner.photosTotal > 0) {
        Text(
            stringResource(R.string.banner_photos_part, banner.photosDone, banner.photosTotal),
            style = MaterialTheme.typography.bodySmall,
        )
    }
    if (banner.videosTotal > 0) {
        Text(
            stringResource(R.string.banner_videos_part, banner.videosDone, banner.videosTotal),
            style = MaterialTheme.typography.bodySmall,
        )
    }
    banner.backend?.let {
        Text(
            stringResource(R.string.banner_backend, backendText(it)),
            style = MaterialTheme.typography.bodySmall,
        )
    }
    banner.msPerPhoto?.let {
        Text(
            stringResource(R.string.banner_speed, it),
            style = MaterialTheme.typography.bodySmall,
        )
    }
    Text(
        stringResource(R.string.banner_thermal, thermalText(banner.thermalStatus)),
        style = MaterialTheme.typography.bodySmall,
    )
    Text(
        stringResource(R.string.banner_percent, banner.percent),
        style = MaterialTheme.typography.bodySmall,
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (banner.active || banner.userPaused) {
            Button(
                onClick = if (banner.userPaused) onResume else onPause,
            ) {
                Text(
                    stringResource(
                        if (banner.userPaused) R.string.banner_resume else R.string.banner_pause,
                    ),
                )
            }
        }
        if (banner.skipped > 0) {
            TextButton(onClick = onOpenSkipped) {
                Text(stringResource(R.string.banner_skipped_link, banner.skipped))
            }
        }
    }

    if (banner.usingCpuFallback) {
        Text(
            stringResource(R.string.banner_using_cpu),
            style = MaterialTheme.typography.bodySmall,
        )
    }
    if (banner.samsungDelayHint) {
        Text(
            stringResource(R.string.banner_samsung_hint),
            style = MaterialTheme.typography.bodySmall,
        )
        if (showBatteryExemptionAction) {
            TextButton(onClick = onRequestBatteryExemption) {
                Text(stringResource(R.string.banner_ask_battery_exemption))
            }
        }
    }
    if (banner.escalationPostponed) {
        Text(
            stringResource(R.string.banner_escalation_postponed),
            style = MaterialTheme.typography.bodySmall,
        )
    }

    banner.abort?.let { abort ->
        AbortAction(
            abort = abort,
            onGrantPermission = onGrantPermission,
            onRetry = onRetry,
            onRebuildIndex = onRebuildIndex,
            onDownloadModel = onDownloadModel,
            onImportModel = onImportModel,
        )
    }
}

@Composable
private fun AbortAction(
    abort: AbortReason,
    onGrantPermission: () -> Unit,
    onRetry: () -> Unit,
    onRebuildIndex: () -> Unit,
    onDownloadModel: () -> Unit,
    onImportModel: () -> Unit,
) {
    when (abort) {
        AbortReason.NO_PERMISSION -> {
            Button(onClick = onGrantPermission) {
                Text(stringResource(R.string.banner_grant_permission))
            }
        }

        AbortReason.CATALOG_FAILED, AbortReason.ENGINE_FAILED -> {
            Button(onClick = onRetry) {
                Text(stringResource(R.string.banner_retry))
            }
        }

        AbortReason.INDEX_MISMATCH -> {
            Button(onClick = onRebuildIndex) {
                Text(stringResource(R.string.banner_rebuild_index))
            }
        }

        AbortReason.MODEL_MISSING -> {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onDownloadModel) {
                    Text(stringResource(R.string.model_missing_download))
                }
                TextButton(onClick = onImportModel) {
                    Text(stringResource(R.string.model_missing_import))
                }
            }
        }

        AbortReason.EMPTY_GALLERY -> {}
    }
}

@Composable
private fun summary(
    banner: IndexingBannerState,
    videoAware: Boolean,
): String {
    if (banner.waitingForCharger) {
        val items = if (banner.waitingItems > 0) banner.waitingItems else banner.waitingPending
        return stringResource(
            if (banner.waitingHasVideos) {
                R.string.banner_waiting_charger_videos
            } else {
                R.string.banner_waiting_charger
            },
            items,
        )
    }
    banner.abort?.let { return abortText(it) }
    banner.pauseReason?.let { return stringResource(R.string.banner_paused, pauseText(it)) }
    if (banner.active) {
        return when (banner.phase) {
            IndexPhase.DIFFING -> {
                stringResource(
                    if (videoAware) R.string.banner_checking_videos else R.string.banner_checking,
                )
            }

            IndexPhase.LOADING_MODEL -> {
                stringResource(R.string.banner_loading_model)
            }

            IndexPhase.PREPARING_GPU -> {
                stringResource(R.string.banner_preparing_gpu)
            }

            IndexPhase.SWITCHING_BACKEND -> {
                stringResource(R.string.banner_switching)
            }

            else -> {
                val progress =
                    when (banner.kind) {
                        MediaKind.PHOTO -> {
                            stringResource(
                                R.string.banner_indexing_photos,
                                banner.photosDone,
                                banner.photosTotal,
                            )
                        }

                        MediaKind.VIDEO -> {
                            stringResource(
                                if (banner.photosTotal > 0) {
                                    R.string.banner_indexing_videos
                                } else {
                                    R.string.banner_indexing_videos_only
                                },
                                banner.videosDone,
                                banner.videosTotal,
                            )
                        }

                        null -> {
                            stringResource(R.string.banner_indexing, banner.done, banner.total)
                        }
                    }
                val eta = etaText(banner.eta) ?: stringResource(R.string.banner_estimating)
                "$progress · $eta"
            }
        }
    }
    // E: an idle banner with a pending count says why it is waiting instead of a bare percentage.
    if (banner.pending > 0) return stringResource(R.string.banner_idle_pending, banner.pending)
    return stringResource(R.string.banner_percent, banner.percent)
}

@Composable
private fun abortText(abort: AbortReason): String =
    stringResource(
        when (abort) {
            AbortReason.NO_PERMISSION -> R.string.banner_abort_no_permission
            AbortReason.CATALOG_FAILED -> R.string.banner_abort_catalog_failed
            AbortReason.EMPTY_GALLERY -> R.string.banner_abort_empty_gallery
            AbortReason.MODEL_MISSING -> R.string.banner_abort_model_missing
            AbortReason.ENGINE_FAILED -> R.string.banner_abort_engine_failed
            AbortReason.INDEX_MISMATCH -> R.string.banner_abort_index_mismatch
        },
    )

@Composable
private fun etaText(eta: Eta): String? =
    when (eta) {
        Eta.Unknown -> {
            null
        }

        is Eta.Range -> {
            stringResource(R.string.banner_eta_range, durationRangeText(eta.minMs, eta.maxMs))
        }

        is Eta.Single -> {
            stringResource(R.string.banner_eta_single, durationText(eta.ms))
        }
    }

@Composable
fun durationText(ms: Long): String = durationValueText(durationValue(ms))

/** The shared range text: collapses equal bounds and uses one unit for a real range (B8). */
@Composable
fun durationRangeText(
    minMs: Long,
    maxMs: Long,
): String =
    when (val range = durationRange(minMs, maxMs)) {
        is DurationRangeText.Single -> {
            durationValueText(range.value)
        }

        is DurationRangeText.Minutes -> {
            pluralStringResource(R.plurals.duration_minutes_range, range.max, range.min, range.max)
        }

        is DurationRangeText.Hours -> {
            pluralStringResource(R.plurals.duration_hours_range, range.max, range.min, range.max)
        }

        is DurationRangeText.Mixed -> {
            stringResource(
                R.string.duration_range_join,
                durationValueText(range.min),
                durationValueText(range.max),
            )
        }
    }

@Composable
private fun durationValueText(value: DurationValue): String =
    when (value.unit) {
        DurationUnit.LESS_THAN_MINUTE -> {
            stringResource(R.string.duration_less_than_minute)
        }

        DurationUnit.MINUTES -> {
            pluralStringResource(R.plurals.duration_minutes, value.minutes, value.minutes)
        }

        DurationUnit.HOURS -> {
            pluralStringResource(R.plurals.duration_hours, value.hours, value.hours)
        }

        DurationUnit.HOURS_MINUTES -> {
            stringResource(
                R.string.duration_hours_minutes,
                pluralStringResource(R.plurals.duration_hours, value.hours, value.hours),
                pluralStringResource(R.plurals.duration_minutes, value.minutes, value.minutes),
            )
        }
    }

@Composable
fun backendText(backend: BackendKind): String =
    stringResource(
        when (backend) {
            BackendKind.GPU -> R.string.backend_gpu
            BackendKind.CPU -> R.string.backend_cpu
        },
    )

@Composable
fun pauseText(reason: PauseReason): String =
    stringResource(
        when (reason) {
            PauseReason.THERMAL -> R.string.pause_thermal
            PauseReason.LOW_BATTERY -> R.string.pause_low_battery
            PauseReason.BATTERY_SAVER -> R.string.pause_battery_saver
            PauseReason.USER -> R.string.pause_user
        },
    )

@Composable
fun thermalText(status: Int): String =
    stringResource(
        when (status) {
            0 -> R.string.thermal_none
            1 -> R.string.thermal_light
            2 -> R.string.thermal_moderate
            3 -> R.string.thermal_severe
            4 -> R.string.thermal_critical
            5 -> R.string.thermal_emergency
            6 -> R.string.thermal_shutdown
            else -> R.string.thermal_unknown
        },
    )
