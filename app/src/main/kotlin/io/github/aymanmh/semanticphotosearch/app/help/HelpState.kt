/*
 * Hanin
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.help

/**
 * Slice 14.2: the stable keys and order of the Help sections. The copy and titles live in
 * `strings.xml`; the IDs are what the deep link carries, not resource names.
 */
internal enum class HelpSection(
    val id: String,
) {
    WHAT_HANIN_DOES("what-hanin-does"),
    SEARCHING_WELL("searching-well"),
    WHAT_HANIN_CANT_DO("what-hanin-cant-do"),
    INDEXING("indexing"),
    PRIVACY("privacy"),
    ACCESS_FOLDERS("access-folders"),
    SKIPPED_ITEMS("skipped-items"),
    STORAGE("storage"),
    CANT_FIND_IT("cant-find-it"),
}

internal val HELP_SECTIONS: List<HelpSection> = HelpSection.entries

/** The deep-link target used by the search empty state. */
internal const val HELP_SEARCHING_WELL_ID = "searching-well"

/**
 * U-HELP: the initial expansion and scroll target for a Help deep link. With no link the first
 * section is open; a known link opens its target too (the first section stays open) and scrolls
 * to it. An unknown or missing ID falls back to the first section without scrolling.
 */
internal data class HelpInitialState(
    val expanded: Set<HelpSection>,
    val scrollToIndex: Int,
)

internal fun helpInitialState(sectionId: String?): HelpInitialState {
    val target = HELP_SECTIONS.firstOrNull { it.id == sectionId }
    val expanded =
        buildSet {
            add(HELP_SECTIONS.first())
            if (target != null) add(target)
        }
    return HelpInitialState(
        expanded = expanded,
        scrollToIndex = target?.let { HELP_SECTIONS.indexOf(it) } ?: 0,
    )
}
