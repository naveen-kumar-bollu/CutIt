package com.cutit.videocutter.domain.model

/** A half-open clip range in milliseconds: start inclusive, end exclusive. */
data class TrimSelection(val startMs: Long, val endMs: Long) {
    init {
        require(startMs >= 0L) { "Start time cannot be negative" }
        require(endMs > startMs) { "End time must be after start time" }
    }

    val durationMs: Long get() = endMs - startMs
}

/**
 * Computes the remaining kept video segments given total video duration
 * and a list of cut out (removed) ranges.
 */
fun computeKeptSegments(durationMs: Long, cuts: List<TrimSelection>): List<TrimSelection> {
    if (durationMs <= 0L) return emptyList()
    if (cuts.isEmpty()) return listOf(TrimSelection(0L, durationMs))

    val validCuts = cuts
        .map { TrimSelection(it.startMs.coerceIn(0L, durationMs), it.endMs.coerceIn(0L, durationMs)) }
        .filter { it.durationMs > 0L }
        .sortedBy { it.startMs }

    if (validCuts.isEmpty()) return listOf(TrimSelection(0L, durationMs))

    val mergedCuts = mutableListOf<TrimSelection>()
    for (cut in validCuts) {
        val last = mergedCuts.lastOrNull()
        if (last == null || cut.startMs > last.endMs) {
            mergedCuts.add(cut)
        } else {
            mergedCuts[mergedCuts.lastIndex] = TrimSelection(last.startMs, maxOf(last.endMs, cut.endMs))
        }
    }

    val kept = mutableListOf<TrimSelection>()
    var cursor = 0L

    for (cut in mergedCuts) {
        if (cut.startMs > cursor) {
            kept.add(TrimSelection(cursor, cut.startMs))
        }
        cursor = maxOf(cursor, cut.endMs)
    }

    if (cursor < durationMs) {
        kept.add(TrimSelection(cursor, durationMs))
    }

    return kept
}

