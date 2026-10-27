/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.index

import io.github.aymanmh.semanticphotosearch.domain.BackendKind
import io.github.aymanmh.semanticphotosearch.domain.BackendMode
import io.github.aymanmh.semanticphotosearch.domain.IndexTrigger
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess

/** The backend one run start uses, plus the reason logged with it (patch 8.2, item E). */
internal data class BackendDecision(
    val backend: BackendKind,
    val reason: String,
)

/**
 * The documented AUTO rule (`code-contracts.md` §1.6: "GPU for bulk index, CPU otherwise") as a
 * pure function, recomputed at every run start:
 *
 * - a service run or a `FIRST_INDEX`/`REINDEX` trigger is bulk → GPU;
 * - an update run (`APP_OPEN`, `PERIODIC`, `RETRY_SKIPPED`) is → CPU; the coordinator escalates
 *   above 500 pending photos before this point, so a large update still ends on the GPU service;
 * - after a GPU attempt failed inside the same run, the retry is CPU with an explicit reason. A new
 *   job starts with `gpuFailedBefore = false` again, so one failure does not pin the app to CPU.
 *
 * [access] does not change the backend rule; it is carried into the reason so a device log shows
 * whether the run was full-library or limited-access (item E diagnosis).
 */
internal fun backendDecision(
    mode: BackendMode,
    trigger: IndexTrigger,
    fromService: Boolean,
    access: PhotoAccess,
    gpuFailedBefore: Boolean,
): BackendDecision {
    val limited = access == PhotoAccess.PARTIAL
    return when (mode) {
        BackendMode.GPU -> {
            BackendDecision(BackendKind.GPU, "forced_gpu")
        }

        BackendMode.CPU -> {
            BackendDecision(BackendKind.CPU, "forced_cpu")
        }

        BackendMode.AUTO -> {
            when {
                gpuFailedBefore -> {
                    BackendDecision(BackendKind.CPU, "auto_after_gpu_failure")
                }

                fromService || trigger == IndexTrigger.FIRST_INDEX || trigger == IndexTrigger.REINDEX -> {
                    BackendDecision(BackendKind.GPU, if (limited) "auto_bulk_limited" else "auto_bulk_full")
                }

                else -> {
                    BackendDecision(BackendKind.CPU, if (limited) "auto_update_limited" else "auto_update_full")
                }
            }
        }
    }
}
