package com.cutit.videocutter.domain.model

/** A half-open clip range in milliseconds: start inclusive, end exclusive. */
data class TrimSelection(val startMs: Long, val endMs: Long) {
    init {
        require(startMs >= 0L) { "Start time cannot be negative" }
        require(endMs > startMs) { "End time must be after start time" }
    }

    val durationMs: Long get() = endMs - startMs
}
