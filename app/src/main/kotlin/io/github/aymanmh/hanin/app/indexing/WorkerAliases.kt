/*
 * Hanin
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.hanin.app.indexing

/**
 * WorkManager persists a worker's fully-qualified class name in its database. The periodic and
 * charging workers were enqueued under the pre-14.5.4 package, so the Worker classes stay there;
 * these aliases let the renamed package use the new name without changing the persisted names.
 */
internal typealias UpdateWorker =
    io.github.aymanmh.semanticphotosearch.app.indexing.UpdateWorker

internal typealias IndexWhenChargingWorker =
    io.github.aymanmh.semanticphotosearch.app.indexing.IndexWhenChargingWorker
