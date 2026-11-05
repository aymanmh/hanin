/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.indexing

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import io.github.aymanmh.semanticphotosearch.R
import io.github.aymanmh.semanticphotosearch.app.MainActivity
import io.github.aymanmh.semanticphotosearch.app.ui.roundedSeconds
import io.github.aymanmh.semanticphotosearch.app.ui.secondsRange
import io.github.aymanmh.semanticphotosearch.domain.AbortReason
import io.github.aymanmh.semanticphotosearch.domain.Eta
import io.github.aymanmh.semanticphotosearch.domain.IndexPhase
import io.github.aymanmh.semanticphotosearch.domain.IndexProgress
import io.github.aymanmh.semanticphotosearch.domain.PauseReason
import io.github.aymanmh.semanticphotosearch.domain.mostImportantPause

/** H: what the completion notification says, decided without Android resources. */
internal sealed interface CompletionSummary {
    /** The searchable total, honouring exclusions and access (patch 8.2, item H). */
    data class NewPhotos(
        val searchable: Int,
    ) : CompletionSummary

    data class UpToDate(
        val searchable: Int,
    ) : CompletionSummary
}

/** A run that indexed nothing reports the up-to-date wording instead of "0 photos". */
internal fun completionSummary(
    searchable: Int,
    newPhotos: Int,
): CompletionSummary =
    if (newPhotos > 0) {
        CompletionSummary.NewPhotos(searchable = searchable)
    } else {
        CompletionSummary.UpToDate(searchable = searchable)
    }

/** The completion copy variant: videos on uses the media wording (13.4 B). */
internal enum class CompletionCopy { PHOTOS, PHOTOS_AND_VIDEOS }

internal fun completionCopy(indexVideos: Boolean): CompletionCopy =
    if (indexVideos) CompletionCopy.PHOTOS_AND_VIDEOS else CompletionCopy.PHOTOS

/** The one notification action for a run state; the label must follow this, not toggle. */
internal enum class NotificationAction(
    val resume: Boolean,
) {
    PAUSE(resume = false),
    RESUME(resume = true),
}

/**
 * The notification action per run state (slice 9.5): running -> Pause; user-paused -> Resume;
 * waiting/completed/stopped -> no action. The enum maps directly to the same
 * `setUserPaused` path the in-app control uses.
 */
internal fun notificationAction(
    active: Boolean,
    waitingForCharger: Boolean,
    userPaused: Boolean,
    phase: IndexPhase?,
): NotificationAction? {
    if (!active || waitingForCharger || phase == IndexPhase.DONE || phase == IndexPhase.ABORTED) {
        return null
    }
    return if (userPaused) NotificationAction.RESUME else NotificationAction.PAUSE
}

/** Channels and notification builders shared by `IndexingService` and `UpdateWorker`. */
object IndexingNotifications {
    const val CHANNEL_INDEXING = "indexing"
    const val CHANNEL_DONE = "indexing_done"
    const val PROGRESS_NOTIFICATION_ID = 1
    const val DONE_NOTIFICATION_ID = 2
    const val WORKER_NOTIFICATION_ID = 3

    /** Completion is a short-lived heads-up; it auto-dismisses after this. */
    private const val COMPLETION_TIMEOUT_MS = 6_000L

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_INDEXING,
                context.getString(R.string.indexing_channel_progress),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.indexing_channel_progress_description)
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_DONE,
                context.getString(R.string.indexing_channel_done),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = context.getString(R.string.indexing_channel_done_description)
            },
        )
    }

    fun progress(
        context: Context,
        progress: IndexProgress?,
        pauseReasons: Set<PauseReason>,
        userPaused: Boolean,
        active: Boolean,
        waitingForCharger: Boolean,
    ): Notification {
        val reason = mostImportantPause(pauseReasons)
        val text =
            when {
                reason != null -> context.getString(R.string.indexing_notification_paused, pauseLabel(context, reason))
                progress == null -> context.getString(R.string.indexing_notification_preparing)
                progress.phase == IndexPhase.DIFFING -> context.getString(R.string.indexing_notification_diffing)
                progress.phase == IndexPhase.SWITCHING_BACKEND -> context.getString(R.string.indexing_notification_switching)
                progress.phase == IndexPhase.DONE -> context.getString(R.string.indexing_notification_done)
                progress.phase == IndexPhase.ABORTED -> context.getString(R.string.indexing_notification_aborted)
                else -> context.getString(R.string.indexing_notification_progress, progress.done, progress.total)
            }
        val subText =
            buildList {
                progress?.backend?.let { add(context.getString(R.string.indexing_notification_backend, it.name)) }
                if (reason == null && progress != null) {
                    etaText(context, progress.eta)?.let { add(it) }
                }
            }.joinToString(" · ").takeIf { it.isNotEmpty() }

        val builder =
            NotificationCompat
                .Builder(context, CHANNEL_INDEXING)
                .setSmallIcon(R.drawable.ic_indexing)
                .setContentTitle(context.getString(R.string.indexing_notification_title))
                .setContentText(text)
                .setSubText(subText)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(contentIntent(context))
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

        notificationAction(
            active = active,
            waitingForCharger = waitingForCharger,
            userPaused = userPaused,
            phase = progress?.phase,
        )?.let { action ->
            builder.addAction(
                0,
                context.getString(
                    if (action == NotificationAction.RESUME) {
                        R.string.indexing_notification_resume_action
                    } else {
                        R.string.indexing_notification_pause_action
                    },
                ),
                IndexingService.commandIntent(context, resume = action.resume),
            )
        }

        if (progress != null && progress.phase == IndexPhase.INDEXING && progress.total > 0) {
            builder.setProgress(progress.total, progress.done, false)
        }
        return builder.build()
    }

    fun worker(context: Context): Notification =
        NotificationCompat
            .Builder(context, CHANNEL_INDEXING)
            .setSmallIcon(R.drawable.ic_indexing)
            .setContentTitle(context.getString(R.string.indexing_worker_title))
            .setContentText(context.getString(R.string.indexing_worker_text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentIntent(context))
            .build()

    fun completion(
        context: Context,
        searchable: Int,
        newPhotos: Int,
        indexVideos: Boolean,
    ): Notification {
        val copy = completionCopy(indexVideos)
        val text =
            when (val summary = completionSummary(searchable = searchable, newPhotos = newPhotos)) {
                is CompletionSummary.NewPhotos -> {
                    context.resources.getQuantityString(
                        when (copy) {
                            CompletionCopy.PHOTOS -> R.plurals.indexing_done_text
                            CompletionCopy.PHOTOS_AND_VIDEOS -> R.plurals.indexing_done_text_videos
                        },
                        summary.searchable,
                        summary.searchable,
                    )
                }

                is CompletionSummary.UpToDate -> {
                    context.resources.getQuantityString(
                        when (copy) {
                            CompletionCopy.PHOTOS -> R.plurals.indexing_done_up_to_date
                            CompletionCopy.PHOTOS_AND_VIDEOS -> R.plurals.indexing_done_up_to_date_videos
                        },
                        summary.searchable,
                        summary.searchable,
                    )
                }
            }
        return NotificationCompat
            .Builder(context, CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_indexing)
            .setContentTitle(context.getString(R.string.indexing_done_title))
            .setContentText(text)
            .setAutoCancel(true)
            .setTimeoutAfter(COMPLETION_TIMEOUT_MS)
            .setContentIntent(contentIntent(context))
            .build()
    }

    /** A failure the user must act on: photo permission lost or the model went missing. */
    fun failure(
        context: Context,
        abort: AbortReason,
    ): Notification {
        val (title, text) =
            when (abort) {
                AbortReason.NO_PERMISSION -> {
                    R.string.indexing_failed_permission_title to R.string.indexing_failed_permission_text
                }

                else -> {
                    R.string.indexing_failed_model_title to R.string.indexing_failed_model_text
                }
            }
        return NotificationCompat
            .Builder(context, CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_indexing)
            .setContentTitle(context.getString(title))
            .setContentText(context.getString(text))
            .setAutoCancel(true)
            .setContentIntent(contentIntent(context))
            .build()
    }

    /**
     * The one place a failure notification is decided and posted, shared by `IndexingService`, the
     * worker path and the in-process `APP_OPEN` run (`runtime-behaviour.md` §6.3).
     * [failureVisibleInUi] is true while the banner already shows the same failure; the notification
     * is then suppressed.
     */
    fun notifyFailureIfNeeded(
        context: Context,
        phase: IndexPhase?,
        abort: AbortReason?,
        failureVisibleInUi: Boolean,
    ) {
        if (!shouldNotifyFailure(phase, abort, failureVisibleInUi) || abort == null) return
        notifyFailure(context, abort)
    }

    fun notifyFailure(
        context: Context,
        abort: AbortReason,
    ) {
        runCatching {
            context
                .getSystemService(NotificationManager::class.java)
                ?.notify(DONE_NOTIFICATION_ID, failure(context, abort))
        }
    }

    private fun contentIntent(context: Context): PendingIntent {
        val intent =
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun etaText(
        context: Context,
        eta: Eta,
    ): String? =
        when (eta) {
            Eta.Unknown -> {
                null
            }

            is Eta.Range -> {
                val range = secondsRange(eta.minMs, eta.maxMs)
                if (range.collapsed) {
                    context.getString(R.string.indexing_notification_eta_single, range.minSeconds)
                } else {
                    context.getString(
                        R.string.indexing_notification_eta_range,
                        range.minSeconds,
                        range.maxSeconds,
                    )
                }
            }

            is Eta.Single -> {
                context.getString(R.string.indexing_notification_eta_single, roundedSeconds(eta.ms))
            }
        }

    private fun pauseLabel(
        context: Context,
        reason: PauseReason,
    ): String =
        context.getString(
            when (reason) {
                PauseReason.THERMAL -> R.string.pause_thermal
                PauseReason.LOW_BATTERY -> R.string.pause_low_battery
                PauseReason.BATTERY_SAVER -> R.string.pause_battery_saver
                PauseReason.USER -> R.string.pause_user
            },
        )
}
