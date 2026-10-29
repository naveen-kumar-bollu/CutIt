package com.cutit.videocutter.media.engine

import android.content.Context
import android.provider.OpenableColumns
import android.net.Uri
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
            // FFprobe exposes this value as Long, while the app uses Int stream map indexes.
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
            MediaStream(
                index = index,
                type = type,
                codec = stream.codec ?: "unknown"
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
            "mp4", "m4v", "m4a", "3gp", "3g2" -> OutputContainer.MP4
            "mov", "qt" -> OutputContainer.MOV
            "mkv", "mk3d", "mks" -> OutputContainer.MKV
            "webm" -> OutputContainer.WEBM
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
        require(request.selection.endMs <= sourceAnalysis.durationMs) { "The selected end time is past the video duration" }
        val selectedStreams = sourceAnalysis.streams.filter { it.index in request.selectedStreamIndexes }
        require(selectedStreams.size == request.selectedStreamIndexes.size && selectedStreams.isNotEmpty()) {
            "The selected source streams could not be validated"
        }
        require(selectedStreams.any { it.type == MediaStreamType.VIDEO }) { "Select a video stream to export" }
        if (request.mode == ExportMode.PRECISION) {
            require(request.outputContainer in setOf(OutputContainer.MP4, OutputContainer.MKV, OutputContainer.MOV)) {
                "Precision export currently supports MP4, MKV, and MOV output"
            }
            require(selectedStreams.all { it.type == MediaStreamType.VIDEO || it.type == MediaStreamType.AUDIO }) {
                "Precision export supports video and audio streams; deselect subtitles and data streams"
            }
        }
        if (request.mode == ExportMode.FAST_STREAM_COPY) {
            require(selectedStreams.all { it.isCopyCompatibleWith(request.outputContainer) }) {
                "The selected streams cannot be copied into ${request.outputContainer.name}. Choose a compatible container or use precision mode."
            }
        }

        val input = FFmpegKitConfig.getSafParameterForRead(appContext, Uri.parse(request.inputUri))
        val output = FFmpegKitConfig.getSafParameterForWrite(appContext, Uri.parse(request.outputUri))
        check(input.isNotBlank() && output.isNotBlank()) { "Could not access the selected input or output document" }
        val args = buildList {
            addAll(listOf("-hide_banner", "-nostdin", "-y"))
            if (request.mode == ExportMode.FAST_STREAM_COPY) {
                // Input-side seeking is fast, but stream-copy boundaries remain keyframe limited.
                addAll(listOf("-ss", seconds(request.selection.startMs), "-i", input))
                addAll(listOf("-t", seconds(request.selection.durationMs)))
                request.selectedStreamIndexes.sorted().forEach { index -> addAll(listOf("-map", "0:$index")) }
                addAll(listOf("-c", "copy", "-avoid_negative_ts", "make_zero"))
            } else {
                // Output-side seeking decodes from the preceding keyframe and re-encodes the
                // selected audio/video tracks, allowing a frame-accurate start boundary.
                require(request.selectedStreamIndexes.all { it >= 0 }) { "Invalid stream selection" }
                addAll(listOf("-i", input, "-ss", seconds(request.selection.startMs), "-t", seconds(request.selection.durationMs)))
                request.selectedStreamIndexes.sorted().forEach { index -> addAll(listOf("-map", "0:$index")) }
                addAll(listOf("-c:v", "mpeg4", "-q:v", "3", "-c:a", "aac", "-b:a", "192k", "-avoid_negative_ts", "make_zero"))
            }
            addAll(listOf("-f", request.outputContainer.ffmpegFormat, output))
        }.toTypedArray()

        val session = FFmpegKit.executeWithArgumentsAsync(
            args,
            { completed ->
                if (ReturnCode.isSuccess(completed.returnCode)) {
                    trySend(ExportEvent.Completed)
                } else {
                    val message = completed.failStackTrace ?: "FFmpeg export failed (code ${completed.returnCode})"
                    trySend(ExportEvent.Failed(message))
                }
                close()
            },
            null,
            { statistics ->
                // FFmpegKit exposes time as a platform numeric type; normalize it to the
                // Long milliseconds used by ExportEvent before doing progress arithmetic.
                val processed = statistics.time.toLong().coerceAtLeast(0L)
                val fraction = (processed.toFloat() / request.selection.durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
                trySend(ExportEvent.Progress(fraction, processed, statistics.speed?.toString()))
            }
        )
        awaitClose { FFmpegKit.cancel(session.sessionId) }
    }

    private fun seconds(milliseconds: Long): String =
        String.format(Locale.ROOT, "%.3f", milliseconds / 1_000.0)
}
