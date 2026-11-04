/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.domain

object FileNameMatcher {
    /** Image and video extensions stripped from a query that ends with ".<ext>" (case-insensitive). */
    val MEDIA_EXTENSIONS: Set<String> =
        setOf(
            "jpg",
            "jpeg",
            "png",
            "webp",
            "heic",
            "heif",
            "avif",
            "gif",
            "mp4",
            "mov",
            "3gp",
            "mkv",
            "webm",
            "m4v",
        )

    private val separators = Regex("[_\\s.-]+")

    /** Split on `_`, `-`, `.`, whitespace; lowercase; drop the extension (the part after the last `.`). */
    fun tokenize(fileName: String): Set<String> {
        val base = fileName.substringBeforeLast('.', fileName)
        return splitTokens(base).toSet()
    }

    /**
     * Same splitting and lowercasing. The last token is dropped only if the trimmed query ends
     * with "." + one of MEDIA_EXTENSIONS ("IMG_1234.jpg" -> [img, 1234]; "beach jpg" keeps "jpg").
     */
    fun tokenizeQuery(query: String): List<String> {
        val tokens = splitTokens(query)
        if (tokens.isEmpty()) return tokens

        val trimmed = query.trim()
        val extension = trimmed.substringAfterLast('.', missingDelimiterValue = "").lowercase()
        val endsWithImageExtension = trimmed.contains('.') && extension in MEDIA_EXTENSIONS
        return if (endsWithImageExtension) tokens.dropLast(1) else tokens
    }

    /** True if every query word equals a file-name word. An empty query matches nothing. */
    fun matches(
        queryWords: List<String>,
        nameWords: Set<String>,
    ): Boolean = queryWords.isNotEmpty() && queryWords.all { it in nameWords }

    private fun splitTokens(value: String): List<String> =
        value
            .split(separators)
            .map { it.lowercase() }
            .filter { it.isNotEmpty() }
}
