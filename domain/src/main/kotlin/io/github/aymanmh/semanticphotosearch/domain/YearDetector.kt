/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

object YearDetector {
    private val yearPattern = Regex("""(?<![\p{L}\p{N}])(19\d\d|20\d\d)(?![\p{L}\p{N}])""")
    private val whitespace = Regex("""\s+""")
    private const val SEPARATORS = "_-.,/"

    /**
     * The first standalone year 1900..2099, or null. "Standalone" = not preceded or followed by a
     * letter or digit: (?<![\p{L}\p{N}])(19\d\d|20\d\d)(?![\p{L}\p{N}]).
     * "20230712" and "in2023" are not years; "2023_trip" and "2019-07" are.
     * queryWithoutYear: the year and every separator character directly before and after it
     * (whitespace, `_`, `-`, `.`, `,`, `/`) are replaced by one space; then whitespace is collapsed
     * and the result trimmed. "2023_trip" -> "trip"; "summer 2019-07" -> "summer 07";
     * "beach-2023-party" -> "beach party"; "2023" -> "".
     */
    fun detect(query: String): YearSuggestion? {
        val match = yearPattern.find(query) ?: return null
        val year = match.groupValues[1].toInt()

        var from = match.range.first
        while (from > 0 && isSeparator(query[from - 1])) from--

        var to = match.range.last + 1
        while (to < query.length && isSeparator(query[to])) to++

        val withoutYear =
            (query.substring(0, from) + " " + query.substring(to))
                .replace(whitespace, " ")
                .trim()
        return YearSuggestion(year = year, queryWithoutYear = withoutYear)
    }

    private fun isSeparator(c: Char): Boolean = c.isWhitespace() || c in SEPARATORS
}
