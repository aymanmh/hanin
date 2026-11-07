/*
 * Hanin
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.help

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.aymanmh.semanticphotosearch.R

/**
 * Slice 14.2: a static, offline Help screen. Every section is an expandable card; all start
 * collapsed except the first, and a deep link additionally expands and scrolls to its target.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpScreen(
    initialSectionId: String?,
    onBack: () -> Unit,
) {
    val initial = remember(initialSectionId) { helpInitialState(initialSectionId) }
    // A String keeps the saved state Bundle-storable; the Set itself would not be.
    var expandedCsv by rememberSaveable(initialSectionId) {
        mutableStateOf(initial.expanded.joinToString(",") { it.id })
    }
    val expandedIds = remember(expandedCsv) { expandedCsv.split(',').filter { it.isNotEmpty() }.toSet() }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initial.scrollToIndex)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.help_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.back_content_description),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(HELP_SECTIONS, key = { it.id }) { section ->
                val expanded = section.id in expandedIds
                HelpCard(
                    section = section,
                    expanded = expanded,
                    onToggle = {
                        val next =
                            if (expanded) {
                                expandedIds - section.id
                            } else {
                                expandedIds + section.id
                            }
                        expandedCsv = next.joinToString(",")
                    },
                )
            }
        }
    }
}

@Composable
private fun HelpCard(
    section: HelpSection,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val expandText = stringResource(R.string.help_expand)
    val collapseText = stringResource(R.string.help_collapse)
    Card(modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button, onClick = onToggle)
                        .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(section.titleRes()),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (expanded) "−" else "+",
                    style = MaterialTheme.typography.titleLarge,
                    modifier =
                        Modifier.semantics {
                            contentDescription = if (expanded) collapseText else expandText
                        },
                )
            }
            if (expanded) {
                HorizontalDivider()
                Text(
                    text = stringResource(section.bodyRes()),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

private fun HelpSection.titleRes(): Int =
    when (this) {
        HelpSection.WHAT_HANIN_DOES -> R.string.help_section_what_hanin_does
        HelpSection.SEARCHING_WELL -> R.string.help_section_searching_well
        HelpSection.WHAT_HANIN_CANT_DO -> R.string.help_section_what_hanin_cant_do
        HelpSection.INDEXING -> R.string.help_section_indexing
        HelpSection.PRIVACY -> R.string.help_section_privacy
        HelpSection.ACCESS_FOLDERS -> R.string.help_section_access_folders
        HelpSection.SKIPPED_ITEMS -> R.string.help_section_skipped_items
        HelpSection.STORAGE -> R.string.help_section_storage
        HelpSection.CANT_FIND_IT -> R.string.help_section_cant_find_it
    }

private fun HelpSection.bodyRes(): Int =
    when (this) {
        HelpSection.WHAT_HANIN_DOES -> R.string.help_what_hanin_does
        HelpSection.SEARCHING_WELL -> R.string.help_searching_well
        HelpSection.WHAT_HANIN_CANT_DO -> R.string.help_what_hanin_cant_do
        HelpSection.INDEXING -> R.string.help_indexing
        HelpSection.PRIVACY -> R.string.help_privacy
        HelpSection.ACCESS_FOLDERS -> R.string.help_access_folders
        HelpSection.SKIPPED_ITEMS -> R.string.help_skipped_items
        HelpSection.STORAGE -> R.string.help_storage
        HelpSection.CANT_FIND_IT -> R.string.help_cant_find_it
    }
