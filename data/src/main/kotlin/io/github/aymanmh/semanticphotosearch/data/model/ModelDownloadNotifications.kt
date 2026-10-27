/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.model

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import io.github.aymanmh.semanticphotosearch.data.R
import io.github.aymanmh.semanticphotosearch.embedding.litert.ModelArtifact

/** The `dataSync` foreground notification of [ModelDownloadWorker] (`runtime-behaviour.md` §6.3). */
internal object ModelDownloadNotifications {
    private const val CHANNEL = "indexing"
    private const val NOTIFICATION_ID = 4

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.model_download_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.model_download_channel_description)
            },
        )
    }

    fun progress(
        context: Context,
        bytes: Long,
    ): Notification {
        val total = ModelArtifact.SIZE_BYTES.coerceAtLeast(1L)
        val percent = ((bytes.coerceIn(0L, total) * 100) / total).toInt()
        return NotificationCompat
            .Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(context.getString(R.string.model_download_notification_title))
            .setContentText(context.getString(R.string.model_download_notification_text, percent))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent, false)
            .build()
    }

    fun id(): Int = NOTIFICATION_ID
}
