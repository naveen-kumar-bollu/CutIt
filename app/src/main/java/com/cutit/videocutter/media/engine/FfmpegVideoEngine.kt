package com.cutit.videocutter.media.engine

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import com.cutit.videocutter.domain.model.ExportEvent
import com.cutit.videocutter.domain.model.ExportMode
import com.cutit.videocutter.domain.model.ExportRequest
import com.cutit.videocutter.domain.model.MediaAnalysis
import com.cutit.videocutter.domain.model.MediaStream
import com.cutit.videocutter.domain.model.MediaStreamType
import com.cutit.videocutter.domain.model.OutputContainer
import com.cutit.videocutter.domain.model.ResolutionPreset
import com.cutit.videocutter.domain.model.TrimMode
import com.cutit.videocutter.domain.model.isCopyCompatibleWith
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import java.util.Locale

class FfmpegVideoEngine(context: Context) : VideoEngine {
    private val appContext = context.applicationContext

    override suspend fun inspect(sourceUri: Uri): MediaAnalysis = withContext(Dispatchers.IO) {
        val input = FFmpegKitConfig.getSafParameterForRead(appContext, sourceUri)
        require(input.isNotBlank()) { "Could not open the selected video" }
        val session = FFprobeKit.getMediaInformation(input)
        check(ReturnCode.isSuccess(session.returnCode)) {
            session.failStackTrace ?: session.output ?: "FFprobe could not inspect this video"
        }
        val information = checkNotNull(session.mediaInformation) { "FFprobe returned no media information" }
        val streams = information.streams.orEmpty().mapNotNull { stream ->
            val index = stream.index
                ?.takeIf { it in 0..Int.MAX_VALUE.toLong() }
                ?.toInt()
                ?: return@mapNotNull null
            val type = when (stream.type?.lowercase()) {
                "video" -> MediaStreamType.VIDEO
                "audio" -> MediaStreamType.AUDIO
                "subtitle" -> MediaStreamType.SUBTITLE
                else -> MediaStreamType.OTHER
            }
            val tags = runCatching { stream.tags }.getOrNull()
            val language = tags?.optString("language")
                ?.takeIf { it.isNotBlank() && !it.equals("und", ignoreCase = true) }
            val title = tags?.optString("title")?.takeIf(String::isNotBlank)
            MediaStream(
                index = index,
                type = type,
                codec = stream.codec ?: "unknown",
                language = language,
                title = title
            )
        }
        val durationMs = information.duration?.toDoubleOrNull()?.let { (it * 1_000.0).toLong() } ?: 0L
        val containerNames = information.format.orEmpty().split(',').filter(String::isNotBlank)
        MediaAnalysis(
            durationMs = durationMs,
            containerNames = containerNames,
            streams = streams,
            sourceContainer = detectSourceContainer(sourceUri, containerNames)
        )
    }

    private fun detectSourceContainer(uri: Uri, formatNames: List<String>): OutputContainer? {
        val mimeType = appContext.contentResolver.getType(uri)?.lowercase()
        val fromMime = when (mimeType) {
            "video/mp4", "video/x-m4v" -> OutputContainer.MP4
            "video/quicktime" -> OutputContainer.MOV
            "video/x-matroska", "application/x-matroska" -> OutputContainer.MKV
            "video/webm" -> OutputContainer.WEBM
            "audio/mp4", "audio/x-m4a" -> OutputContainer.M4A
            else -> null
        }
        if (fromMime != null) return fromMime

        val displayName = runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull() ?: uri.lastPathSegment
        val extension = displayName?.substringAfterLast('.', "")?.lowercase()
        val fromExtension = when (extension) {
            "mp4", "m4v", "3gp", "3g2" -> OutputContainer.MP4
            "mov", "qt" -> OutputContainer.MOV
            "mkv", "mk3d", "mks" -> OutputContainer.MKV
            "webm" -> OutputContainer.WEBM
            "m4a" -> OutputContainer.M4A
            else -> null
        }
        if (fromExtension != null) return fromExtension

        val names = formatNames.map(String::lowercase)
        return when {
            names.any { "webm" in it } -> OutputContainer.WEBM
            names.any { "matroska" in it } -> OutputContainer.MKV
            names.any { "quicktime" in it } -> OutputContainer.MOV
            names.any { "mp4" in it || it == "mov" } -> OutputContainer.MP4
            else -> null
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun export(request: ExportRequest): Flow<ExportEvent> = callbackFlow {
        require(request.inputUri != request.outputUri) { "Choose a different output file" }
        require(request.selectedStreamIndexes.isNotEmpty()) { "Select at least one media stream" }
        require(request.selection.startMs >= 0L && request.selection.endMs > request.selection.startMs) {
            "Choose a valid start and end time"
        }

        val sourceAnalysis = inspect(Uri.parse(request.inputUri))
        val sourceDurationMs = sourceAnalysis.durationMs
        // ExoPlayer and FFprobe can differ by a few milliseconds at the end of a file.
        // Allow small tolerance and clamp cleanly instead of failing valid end-of-video exports.
        if (sourceDurationMs > 0L) {
            require(request.selection.endMs <= sourceDurationMs + DURATION_TOLERANCE_MS) {
                "The selected end time is past the video duration"
            }
        }
        val effectiveEndMs = if (sourceDurationMs > 0L) {
            request.selection.endMs.coerceAtMost(sourceDurationMs)
        } else {
            request.selection.endMs
        }
        val effectiveStartMs = request.selection.startMs.coerceIn(0L, (effectiveEndMs - 1L).coerceAtLeast(0L))
        val effectiveDurationMs = (effectiveEndMs - effectiveStartMs).coerceAtLeast(1L)

        val selectedStreams = sourceAnalysis.streams.filter { it.index in request.selectedStreamIndexes }
        require(selectedStreams.size == request.selectedStreamIndexes.size && selectedStreams.isNotEmpty()) {
            "The selected source streams could not be validated"
        }

        val isAudioOnly = request.outputContainer.isAudioOnly
        val hasVideo = selectedStreams.any { it.type == MediaStreamType.VIDEO }
        val hasAudio = selectedStreams.any { it.type == MediaStreamType.AUDIO }
        if (isAudioOnly) {
            require(hasAudio) { "Select at least one audio stream for audio-only export" }
            require(selectedStreams.all { it.type == MediaStreamType.AUDIO }) {
                "Audio-only export supports audio streams only"
            }
        } else {
            require(hasVideo) { "Select a video stream to export" }
        }

        val isCutMiddle = request.trimMode == TrimMode.REMOVE_SELECTION &&
            effectiveStartMs > EDGE_EPSILON_MS &&
            sourceDurationMs > 0L &&
            effectiveEndMs < sourceDurationMs - EDGE_EPSILON_MS

        if (request.trimMode == TrimMode.REMOVE_SELECTION) {
            require(sourceDurationMs > 0L) { "Cannot cut out a middle section without a known video duration" }
            require(!(effectiveStartMs <= EDGE_EPSILON_MS && effectiveEndMs >= sourceDurationMs - EDGE_EPSILON_MS)) {
                "Removing the entire video leaves nothing to export. Adjust IN or OUT."
            }
        }

        val needsReencode = request.mode == ExportMode.PRECISION ||
            isCutMiddle ||
            (!isAudioOnly && request.resolutionPreset != ResolutionPreset.ORIGINAL)

        if (needsReencode) {
            require(request.outputContainer in setOf(OutputContainer.MP4, OutputContainer.MKV, OutputContainer.MOV, OutputContainer.M4A)) {
                "Re-encoding supports MP4, MKV, MOV, and M4A output"
            }
            require(selectedStreams.all { it.type == MediaStreamType.VIDEO || it.type == MediaStreamType.AUDIO }) {
                "Precision / Cut-middle export supports video and audio streams; deselect subtitles"
            }
        } else {
            require(selectedStreams.all { it.isCopyCompatibleWith(request.outputContainer) }) {
                "The selected streams cannot be copied into ${request.outputContainer.name}. Choose a compatible container or use precision mode."
            }
        }

        val input = FFmpegKitConfig.getSafParameterForRead(appContext, Uri.parse(request.inputUri))
        val output = FFmpegKitConfig.getSafParameterForWrite(appContext, Uri.parse(request.outputUri))
        check(input.isNotBlank() && output.isNotBlank()) { "Could not access the selected input or output document" }

        val targetProgressDurationMs: Long
        val args = buildList {
            addAll(listOf("-hide_banner", "-nostdin", "-y"))

            if (isCutMiddle) {
                // Cut out [effectiveStartMs, effectiveEndMs] and concatenate [0..start] + [end..sourceEnd].
                targetProgressDurationMs = (sourceDurationMs - effectiveDurationMs).coerceAtLeast(1L)
                addAll(listOf("-i", input))

                val videoStream = selectedStreams.firstOrNull { it.type == MediaStreamType.VIDEO }
                val audioStream = selectedStreams.firstOrNull { it.type == MediaStreamType.AUDIO }
                val startSec = seconds(effectiveStartMs)
                val endSec = seconds(effectiveEndMs)
                val videoFilters = buildVideoFilterChain(request.rotationDegrees, request.resolutionPreset)
                val postVideoChain = if (videoFilters.isNotEmpty()) ",$videoFilters" else ""

                val filterComplex = buildString {
                    if (videoStream != null && audioStream != null) {
                        append("[0:${videoStream.index}]trim=start=0:end=$startSec,setpts=PTS-STARTPTS[v0];")
                        append("[0:${videoStream.index}]trim=start=$endSec,setpts=PTS-STARTPTS[v1];")
                        append("[0:${audioStream.index}]atrim=start=0:end=$startSec,asetpts=PTS-STARTPTS[a0];")
                        append("[0:${audioStream.index}]atrim=start=$endSec,asetpts=PTS-STARTPTS[a1];")
                        append("[v0][a0][v1][a1]concat=n=2:v=1:a=1[vout_raw][aout]")
                        if (postVideoChain.isNotEmpty()) {
                            append(";[vout_raw]${videoFilters}[vout]")
                        }
                    } else if (videoStream != null) {
                        append("[0:${videoStream.index}]trim=start=0:end=$startSec,setpts=PTS-STARTPTS[v0];")
                        append("[0:${videoStream.index}]trim=start=$endSec,setpts=PTS-STARTPTS[v1];")
                        append("[v0][v1]concat=n=2:v=1:a=0[vout_raw]")
                        if (postVideoChain.isNotEmpty()) {
                            append(";[vout_raw]${videoFilters}[vout]")
                        }
                    } else if (audioStream != null) {
                        append("[0:${audioStream.index}]atrim=start=0:end=$startSec,asetpts=PTS-STARTPTS[a0];")
                        append("[0:${audioStream.index}]atrim=start=$endSec,asetpts=PTS-STARTPTS[a1];")
                        append("[a0][a1]concat=n=2:v=0:a=1[aout]")
                    }
                }

                addAll(listOf("-filter_complex", filterComplex))
                if (videoStream != null) {
                    val vLabel = if (videoFilters.isNotEmpty()) "[vout]" else "[vout_raw]"
                    addAll(listOf("-map", vLabel, "-c:v", "mpeg4", "-q:v", "3"))
                } else {
                    add("-vn")
                }
                if (audioStream != null) {
                    addAll(listOf("-map", "[aout]", "-c:a", "aac", "-b:a", "192k"))
                } else {
                    add("-an")
                }
            } else {
                // Single contiguous range (either KEEP_SELECTION, or REMOVE_SELECTION anchored to start or end).
                val (rangeStartMs, rangeDurMs) = when {
                    request.trimMode == TrimMode.REMOVE_SELECTION && effectiveStartMs <= EDGE_EPSILON_MS ->
                        effectiveEndMs to (sourceDurationMs - effectiveEndMs).coerceAtLeast(1L)
                    request.trimMode == TrimMode.REMOVE_SELECTION ->
                        0L to effectiveStartMs.coerceAtLeast(1L)
                    else ->
                        effectiveStartMs to effectiveDurationMs
                }
                targetProgressDurationMs = rangeDurMs

                if (!needsReencode) {
                    addAll(listOf("-ss", seconds(rangeStartMs), "-i", input))
                    addAll(listOf("-t", seconds(rangeDurMs)))
                    selectedStreams.sortedBy { it.index }.forEach { stream ->
                        addAll(listOf("-map", "0:${stream.index}"))
                    }
                    if (isAudioOnly) add("-vn")
                    if (!hasAudio) add("-an")
                    addAll(listOf("-c", "copy", "-avoid_negative_ts", "make_zero"))
                    val normalizedRotation = request.rotationDegrees.mod(360)
                    if (!isAudioOnly && normalizedRotation != 0) {
                        addAll(listOf("-metadata:s:v:0", "rotate=$normalizedRotation"))
                    }
                } else {
                    addAll(listOf("-i", input, "-ss", seconds(rangeStartMs), "-t", seconds(rangeDurMs)))
                    selectedStreams.sortedBy { it.index }.forEach { stream ->
                        addAll(listOf("-map", "0:${stream.index}"))
                    }
                    if (isAudioOnly || !hasVideo) {
                        add("-vn")
                    } else {
                        val videoFilters = buildVideoFilterChain(request.rotationDegrees, request.resolutionPreset)
                        if (videoFilters.isNotEmpty()) {
                            addAll(listOf("-vf", videoFilters))
                        }
                        addAll(listOf("-c:v", "mpeg4", "-q:v", "3"))
                    }
                    if (hasAudio) {
                        addAll(listOf("-c:a", "aac", "-b:a", "192k"))
                    } else {
                        add("-an")
                    }
                    addAll(listOf("-avoid_negative_ts", "make_zero"))
                }
            }

            if (request.outputContainer in setOf(OutputContainer.MP4, OutputContainer.MOV, OutputContainer.M4A)) {
                addAll(listOf("-movflags", "+faststart"))
            }
            addAll(listOf("-f", request.outputContainer.ffmpegFormat, output))
        }.toTypedArray()

        val session = FFmpegKit.executeWithArgumentsAsync(
            args,
            { completed ->
                if (ReturnCode.isSuccess(completed.returnCode)) {
                    trySend(ExportEvent.Completed)
                } else {
                    val message = completed.failStackTrace
                        ?: completed.output?.lines()?.takeLast(3)?.joinToString(" ")?.takeIf(String::isNotBlank)
                        ?: "FFmpeg export failed (code ${completed.returnCode})"
                    trySend(ExportEvent.Failed(message))
                }
                close()
            },
            null,
            { statistics ->
                val processed = statistics.time.toLong().coerceAtLeast(0L)
                val fraction = (processed.toFloat() / targetProgressDurationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
                val formattedSpeed = statistics.speed.takeIf { it > 0.0 }?.let { String.format(Locale.ROOT, "%.1fx", it) }
                trySend(ExportEvent.Progress(fraction, processed, formattedSpeed))
            }
        )
        awaitClose { FFmpegKit.cancel(session.sessionId) }
    }

    private fun buildVideoFilterChain(rotationDegrees: Int, resolutionPreset: ResolutionPreset): String {
        val filters = buildList {
            when (rotationDegrees.mod(360)) {
                90 -> add("transpose=1")
                180 -> add("transpose=2,transpose=2")
                270 -> add("transpose=2")
            }
            resolutionPreset.maxHeight?.let { maxH ->
                // Scale down only if taller than maxH while keeping width/height divisible by 2.
                add("scale=-2:'min($maxH,ih)'")
            }
        }
        return filters.joinToString(",")
    }

    private fun seconds(milliseconds: Long): String =
        String.format(Locale.ROOT, "%.3f", milliseconds / 1_000.0)

    companion object {
        private const val DURATION_TOLERANCE_MS = 1_500L
        private const val EDGE_EPSILON_MS = 100L
    }
}
