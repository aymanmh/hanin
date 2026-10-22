/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.logging

import android.util.Log
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Writes level, tag and message to a rotating file. The tree never records throwables, and it
 * never throws: logging must not be able to break the app.
 */
class FileLogTree(
    logFile: File,
    private val maxBytes: Long = 1_048_576L,
    private val maxFiles: Int = 3,
) : Timber.Tree() {
    private val file = logFile
    private val directory = logFile.parentFile
    private val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    private val executor: ExecutorService =
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "file-log").apply { isDaemon = true }
        }

    override fun log(
        priority: Int,
        tag: String?,
        message: String,
        t: Throwable?,
    ) {
        executor.execute {
            synchronized(this) {
                append(format(priority = priority, tag = tag, message = message))
            }
        }
    }

    private fun format(
        priority: Int,
        tag: String?,
        message: String,
    ): String =
        buildString {
            append(timestamp.format(Date()))
            append(' ')
            append(level(priority))
            append('/')
            append(tag ?: "-")
            append(": ")
            append(message)
            append('\n')
        }

    private fun append(line: String) {
        try {
            val dir = directory ?: return
            dir.mkdirs()
            if (file.length() + line.toByteArray().size > maxBytes) {
                rotate(dir)
            }
            file.appendText(line)
        } catch (_: IOException) {
            // Nothing to do: a failed log write must not affect the app.
        } catch (_: SecurityException) {
            // Same as above: logging is best effort.
        }
    }

    private fun rotate(dir: File) {
        if (maxFiles <= 1) {
            file.delete()
            return
        }

        File(dir, "${file.name}.${maxFiles - 1}").delete()
        for (index in maxFiles - 2 downTo 1) {
            val source = File(dir, "${file.name}.$index")
            if (source.exists()) {
                source.renameTo(File(dir, "${file.name}.${index + 1}"))
            }
        }
        file.renameTo(File(dir, "${file.name}.1"))
    }

    private fun level(priority: Int): String =
        when (priority) {
            Log.VERBOSE -> "V"
            Log.DEBUG -> "D"
            Log.INFO -> "I"
            Log.WARN -> "W"
            Log.ERROR -> "E"
            Log.ASSERT -> "A"
            else -> "?"
        }
}
