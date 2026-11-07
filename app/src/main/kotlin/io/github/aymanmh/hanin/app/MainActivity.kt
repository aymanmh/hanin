/*
 * Hanin
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.hanin.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import io.github.aymanmh.hanin.app.indexing.ResumeRecheck
import io.github.aymanmh.hanin.app.ui.HaninTheme
import io.github.aymanmh.hanin.app.ui.PhotoSearchNavDisplay
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var developerOptions: DeveloperOptions

    @Inject
    lateinit var resumeRecheck: ResumeRecheck

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            HaninTheme {
                PhotoSearchNavDisplay(developerOptions = developerOptions)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch { resumeRecheck.onResume() }
    }
}
