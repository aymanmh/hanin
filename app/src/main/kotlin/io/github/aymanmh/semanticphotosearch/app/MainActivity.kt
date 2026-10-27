/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import io.github.aymanmh.semanticphotosearch.app.indexing.ResumeRecheck
import io.github.aymanmh.semanticphotosearch.app.ui.PhotoSearchNavDisplay
import io.github.aymanmh.semanticphotosearch.app.ui.SemanticPhotoSearchTheme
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
            SemanticPhotoSearchTheme {
                PhotoSearchNavDisplay(developerOptions = developerOptions)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch { resumeRecheck.onResume() }
    }
}
