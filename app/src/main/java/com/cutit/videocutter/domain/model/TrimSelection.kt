package com.cutit.videocutter.domain.model

/** A half-open clip range in milliseconds: start inclusive, end exclusive. */
data class TrimSelection(val startMs: Long, val endMs: Long) {
    init {
        require(startMs >= 0L) { "Start time cannot be negative" }
        require(endMs > startMs) { "End time must be after start time" }
    }

    val durationMs: Long get() = endMs - startMs
}

/** Subtract cuts from the kept source range. Overlapping cuts are merged implicitly. */
fun computeKeptSegments(keepRange: TrimSelection, cuts: List<TrimSelection>): List<TrimSelection> {
    val relevant = cuts.mapNotNull { cut ->
        val start = maxOf(keepRange.startMs, cut.startMs)
        val end = minOf(keepRange.endMs, cut.endMs)
        if (end > start) TrimSelection(start, end) else null
    }.sortedBy { it.startMs }
    val kept = mutableListOf<TrimSelection>()
    var cursor = keepRange.startMs
    for (cut in relevant) {
        if (cut.startMs > cursor) kept.add(TrimSelection(cursor, cut.startMs))
        cursor = maxOf(cursor, cut.endMs)
    }
    if (cursor < keepRange.endMs) kept.add(TrimSelection(cursor, keepRange.endMs))
    return kept
}

fun computeKeptSegments(durationMs: Long, cuts: List<TrimSelection>): List<TrimSelection> =
    if (durationMs <= 0L) emptyList() else computeKeptSegments(TrimSelection(0L, durationMs), cuts)
