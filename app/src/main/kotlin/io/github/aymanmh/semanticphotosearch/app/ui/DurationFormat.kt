/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.ui

/**
 * Pure duration/range rules behind every duration string (`IndexingBanner.durationText`,
 * onboarding and both Settings video dialogs). The composables map these values to plural
 * resources; keeping the collapse rule here makes it testable on the JVM (U-DUR).
 */
internal const val MINUTE_MS = 60_000L

internal enum class DurationUnit { LESS_THAN_MINUTE, MINUTES, HOURS, HOURS_MINUTES }

internal data class DurationValue(
    val unit: DurationUnit,
    val hours: Int = 0,
    val minutes: Int = 0,
)

internal sealed interface DurationRangeText {
    /** One display value, used when both bounds format to the same text. */
    data class Single(
        val value: DurationValue,
    ) : DurationRangeText

    /** "5–10 minutes": one unit, plural quantity taken from [max]. */
    data class Minutes(
        val min: Int,
        val max: Int,
    ) : DurationRangeText

    /** "1–2 hours". */
    data class Hours(
        val min: Int,
        val max: Int,
    ) : DurationRangeText

    /** Different units or hours+minutes on either side; both sides keep their own text. */
    data class Mixed(
        val min: DurationValue,
        val max: DurationValue,
    ) : DurationRangeText
}

/** Rounds to the nearest whole minute once a value reaches one minute; below that it stays "less". */
internal fun durationValue(ms: Long): DurationValue {
    val safe = ms.coerceAtLeast(0L)
    if (safe < MINUTE_MS) return DurationValue(DurationUnit.LESS_THAN_MINUTE)
    val totalMinutes = (safe + MINUTE_MS / 2) / MINUTE_MS
    val hours = (totalMinutes / 60).toInt()
    val minutes = (totalMinutes % 60).toInt()
    return when {
        hours == 0 -> DurationValue(DurationUnit.MINUTES, minutes = minutes)
        minutes == 0 -> DurationValue(DurationUnit.HOURS, hours = hours)
        else -> DurationValue(DurationUnit.HOURS_MINUTES, hours = hours, minutes = minutes)
    }
}

/**
 * The shared collapse rule (patch 13.2, B8): equal formatted bounds become one value, so a range
 * such as "less than a minute–less than a minute" or "5 minutes–5 minutes" is never shown.
 */
internal fun durationRange(
    minMs: Long,
    maxMs: Long,
): DurationRangeText {
    val low = durationValue(minOf(minMs, maxMs))
    val high = durationValue(maxOf(minMs, maxMs))
    if (low == high) return DurationRangeText.Single(low)
    if (low.unit == DurationUnit.MINUTES && high.unit == DurationUnit.MINUTES) {
        return DurationRangeText.Minutes(low.minutes, high.minutes)
    }
    if (low.unit == DurationUnit.HOURS && high.unit == DurationUnit.HOURS) {
        return DurationRangeText.Hours(low.hours, high.hours)
    }
    return DurationRangeText.Mixed(low, high)
}

/**
 * The seconds form of the same collapse rule, for the indexing notification (13.4 D). Bounds are
 * rounded to the nearest whole second; equal rounded bounds render as one value, never "5–5 s".
 */
internal data class SecondsRange(
    val minSeconds: Long,
    val maxSeconds: Long,
) {
    val collapsed: Boolean get() = minSeconds == maxSeconds
}

internal fun secondsRange(
    minMs: Long,
    maxMs: Long,
): SecondsRange {
    val low = roundedSeconds(minOf(minMs, maxMs))
    val high = roundedSeconds(maxOf(minMs, maxMs))
    return SecondsRange(minSeconds = low, maxSeconds = high)
}

internal fun roundedSeconds(ms: Long): Long = (ms.coerceAtLeast(0L) + 500L) / 1_000L
