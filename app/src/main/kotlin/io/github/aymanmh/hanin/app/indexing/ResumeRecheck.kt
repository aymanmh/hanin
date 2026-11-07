/*
 * Hanin
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.hanin.app.indexing

import io.github.aymanmh.hanin.domain.RecheckAccess
import javax.inject.Inject
import javax.inject.Singleton

/** One app-wide activity-resume entry point for the access re-check (slice 9.5). */
@Singleton
class ResumeRecheck
    @Inject
    constructor(
        private val recheckAccess: RecheckAccess,
    ) {
        suspend fun onResume() = recheckAccess()
    }
