package com.cutit.videocutter.domain.timecode

import java.util.Locale

/** Formats and parses timecodes in HH:mm:ss.SSS form without floating-point arithmetic. */
object Timecode {
    private val pattern = Regex("^(\\d{2,}):(\\d{2}):(\\d{2})\\.(\\d{3})$")

    fun format(milliseconds: Long): String {
        require(milliseconds >= 0L)
        val totalSeconds = milliseconds / 1_000L
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds / 60L) % 60L
        val seconds = totalSeconds % 60L
        val millis = milliseconds % 1_000L
        return String.format(Locale.ROOT, "%02d:%02d:%02d.%03d", hours, minutes, seconds, millis)
    }

    fun parse(value: String): Long? {
        val match = pattern.matchEntire(value.trim()) ?: return null
        val hours = match.groupValues[1].toLongOrNull() ?: return null
        val minutes = match.groupValues[2].toLongOrNull() ?: return null
        val seconds = match.groupValues[3].toLongOrNull() ?: return null
        val millis = match.groupValues[4].toLongOrNull() ?: return null
        if (minutes > 59L || seconds > 59L) return null
        return try {
            Math.addExact(
                Math.addExact(Math.multiplyExact(hours, 3_600_000L), Math.multiplyExact(minutes, 60_000L)),
                Math.addExact(Math.multiplyExact(seconds, 1_000L), millis)
            )
        } catch (_: ArithmeticException) {
            null
        }
    }
}
