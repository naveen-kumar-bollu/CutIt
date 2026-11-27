package com.cutit.videocutter.domain.timecode

import java.util.Locale

/** Formats and parses timecodes cleanly without floating-point rounding drift. */
object Timecode {
    private val hmsPattern = Regex("^(\\d+):(\\d{1,2}):(\\d{1,2})(?:\\.(\\d{1,3}))?$")
    private val msPattern = Regex("^(\\d+):(\\d{1,2})(?:\\.(\\d{1,3}))?$")
    private val secPattern = Regex("^(\\d+)(?:\\.(\\d{1,3}))?$")

    fun format(milliseconds: Long): String {
        val safeMs = milliseconds.coerceAtLeast(0L)
        val totalSeconds = safeMs / 1_000L
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds / 60L) % 60L
        val seconds = totalSeconds % 60L
        val millis = safeMs % 1_000L
        return String.format(Locale.ROOT, "%02d:%02d:%02d.%03d", hours, minutes, seconds, millis)
    }

    /** Human-readable compact duration/position such as "01:23.4" or "1:02:03". */
    fun formatCompact(milliseconds: Long): String {
        val safeMs = milliseconds.coerceAtLeast(0L)
        val totalSeconds = safeMs / 1_000L
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds / 60L) % 60L
        val seconds = totalSeconds % 60L
        val tenths = (safeMs % 1_000L) / 100L
        return if (hours > 0L) {
            String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
        } else if (tenths > 0L) {
            String.format(Locale.ROOT, "%02d:%02d.%d", minutes, seconds, tenths)
        } else {
            String.format(Locale.ROOT, "%02d:%02d", minutes, seconds)
        }
    }

    /** Clean whole-second duration/position without milliseconds (e.g. "01:23" or "1:02:03"). */
    fun formatSeconds(milliseconds: Long): String {
        val safeMs = milliseconds.coerceAtLeast(0L)
        val totalSeconds = safeMs / 1_000L
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds / 60L) % 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.ROOT, "%02d:%02d", minutes, seconds)
        }
    }

    /** Safe timestamp token for filenames (e.g. "01m25s" or "1h02m03s"). */
    fun formatForFilename(milliseconds: Long): String {
        val safeMs = milliseconds.coerceAtLeast(0L)
        val totalSeconds = safeMs / 1_000L
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds / 60L) % 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.ROOT, "%dh%02dm%02ds", hours, minutes, seconds)
        } else {
            String.format(Locale.ROOT, "%02dm%02ds", minutes, seconds)
        }
    }

    /**
     * Parses flexible timecode input:
     * - HH:mm:ss.SSS / HH:mm:ss.S / HH:mm:ss
     * - mm:ss.SSS / mm:ss.S / mm:ss
     * - ss.SSS / ss
     */
    fun parse(value: String): Long? {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return null

        hmsPattern.matchEntire(trimmed)?.let { match ->
            val hours = match.groupValues[1].toLongOrNull() ?: return null
            val minutes = match.groupValues[2].toLongOrNull() ?: return null
            val seconds = match.groupValues[3].toLongOrNull() ?: return null
            val millis = parseFractionMillis(match.groupValues[4]) ?: return null
            if (minutes > 59L || seconds > 59L) return null
            return combineSafe(hours, minutes, seconds, millis)
        }

        msPattern.matchEntire(trimmed)?.let { match ->
            val minutes = match.groupValues[1].toLongOrNull() ?: return null
            val seconds = match.groupValues[2].toLongOrNull() ?: return null
            val millis = parseFractionMillis(match.groupValues[3]) ?: return null
            if (seconds > 59L) return null
            return combineSafe(0L, minutes, seconds, millis)
        }

        secPattern.matchEntire(trimmed)?.let { match ->
            val seconds = match.groupValues[1].toLongOrNull() ?: return null
            val millis = parseFractionMillis(match.groupValues[2]) ?: return null
            return combineSafe(0L, 0L, seconds, millis)
        }

        return null
    }

    private fun parseFractionMillis(fraction: String): Long? {
        if (fraction.isEmpty()) return 0L
        val padded = fraction.padEnd(3, '0').take(3)
        return padded.toLongOrNull()
    }

    private fun combineSafe(hours: Long, minutes: Long, seconds: Long, millis: Long): Long? = try {
        Math.addExact(
            Math.addExact(Math.multiplyExact(hours, 3_600_000L), Math.multiplyExact(minutes, 60_000L)),
            Math.addExact(Math.multiplyExact(seconds, 1_000L), millis)
        )
    } catch (_: ArithmeticException) {
        null
    }
}
