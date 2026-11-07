/*
 * Hanin
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.hanin.data.model

/**
 * WorkManager persists a worker's fully-qualified class name in its database. The model download
 * was enqueued under the pre-14.5.4 package, so the Worker class stays there; this alias lets the
 * renamed package use the new name without changing the persisted class name.
 */
internal typealias ModelDownloadWorker =
    io.github.aymanmh.semanticphotosearch.data.model.ModelDownloadWorker
