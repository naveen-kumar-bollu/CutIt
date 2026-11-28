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
import com.cutit.videocutter.domain.model.TrimSelection
import com.cutit.videocutter.domain.model.computeKeptSegments
import com.cutit.videocutter.domain.model.isCopyCompatibleWith
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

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

    /**
     * Reads video packet headers (without decoding frames) to locate exact keyframe timestamps
     * for visual timeline markers and lossless Fast Copy snapping.
     */
    override suspend fun probeKeyframes(sourceUri: Uri, maxCount: Int): List<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val input = FFmpegKitConfig.getSafParameterForRead(appContext, sourceUri)
            if (input.isBlank()) return@runCatching emptyList()
            val session = FFprobeKit.executeWithArguments(
                arrayOf(
                    "-v", "error",
                    "-select_streams", "v:0",
                    "-show_entries", "packet=pts_time,flags",
                    "-of", "csv=p=0",
                    input
                )
            )
            if (!ReturnCode.isSuccess(session.returnCode)) return@runCatching emptyList()
            val raw = session.output.orEmpty()
            val keyframes = mutableListOf<Long>()
            raw.lineSequence().forEach { line ->
                val parts = line.split(',')
                if (parts.size >= 2 && parts[1].contains('K')) {
                    val ptsSec = parts[0].trim().toDoubleOrNull()
                    if (ptsSec != null && ptsSec >= 0.0) {
                        val ms = (ptsSec * 1_000.0).toLong()
                        if (keyframes.isEmpty() || ms > keyframes.last()) {
                            keyframes.add(ms)
                        }
                    }
                }
            }
            if (keyframes.size <= maxCount) keyframes
            else {
                // Downsample evenly when a very long video has thousands of keyframes.
                val step = keyframes.size.toDouble() / maxCount
                List(maxCount) { idx -> keyframes[(idx * step).toInt().coerceAtMost(keyframes.lastIndex)] }
            }
        }.getOrDefault(emptyList())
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
    override fun export(request: ExportRequest): Flow<ExportEvent> = channelFlow {
        require(request.inputUri != request.outputUri) { "Choose a different output file" }
        require(request.selectedStreamIndexes.isNotEmpty()) { "Select at least one media stream" }
        require(request.selection.startMs >= 0L && request.selection.endMs > request.selection.startMs) {
            "Choose a valid start and end time"
        }

        val sourceAnalysis = inspect(Uri.parse(request.inputUri))
        val sourceDurationMs = sourceAnalysis.durationMs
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

        val isAudioOnly = request.outputContainer.isAudioOnly
        val activeStreams = sourceAnalysis.streams.filter { it.index in request.selectedStreamIndexes }
        val selectedStreams = if (isAudioOnly) {
            activeStreams.filter { it.type == MediaStreamType.AUDIO }
        } else {
            activeStreams
        }
        require(selectedStreams.isNotEmpty()) {
            if (isAudioOnly) "Select at least one audio stream for audio-only export"
            else "Select a video stream to export"
        }

        val hasVideo = selectedStreams.any { it.type == MediaStreamType.VIDEO }
        val hasAudio = selectedStreams.any { it.type == MediaStreamType.AUDIO }
        if (isAudioOnly) {
            require(hasAudio) { "Select at least one audio stream for audio-only export" }
        } else {
            require(hasVideo) { "Select a video stream to export" }
        }

        val cutsList = if (request.cuts.isNotEmpty()) {
            request.cuts
        } else if (request.trimMode == TrimMode.REMOVE_SELECTION) {
            listOf(request.selection)
        } else {
            emptyList()
        }

        val keptSegments = if (cutsList.isNotEmpty()) {
            computeKeptSegments(sourceDurationMs, cutsList)
        } else {
            listOf(request.selection)
        }

        require(keptSegments.isNotEmpty()) {
            "Removing all video sections leaves nothing to export. Adjust your cuts."
        }

        val isMultiSegment = keptSegments.size > 1

        // Re-encode only when precision, scaling, an incompatible selected stream, or audio
        // processing requires an encoder. Fast compatible trims remain stream-copy exports.
        val isAudioCopyCompatible = selectedStreams
            .filter { it.type == MediaStreamType.AUDIO }
            .all { it.isCopyCompatibleWith(request.outputContainer) }
        val isVideoCopyCompatible = selectedStreams
            .filter { it.type == MediaStreamType.VIDEO }
            .all { it.isCopyCompatibleWith(request.outputContainer) }

        val hasAudioFilters = request.fadeInSeconds > 0f || request.fadeOutSeconds > 0f || request.volumeBoostRatio != 1.0f

        val needsVideoEncode = hasVideo && (
            request.mode == ExportMode.PRECISION ||
                request.resolutionPreset != ResolutionPreset.ORIGINAL ||
                !isVideoCopyCompatible
            )
        val needsAudioEncode = hasAudio && (
            request.mode == ExportMode.PRECISION ||
                !isAudioCopyCompatible ||
                hasAudioFilters
            )
        val needsReencode = needsVideoEncode || needsAudioEncode

        if (needsReencode) {
            require(selectedStreams.all { it.type == MediaStreamType.VIDEO || it.type == MediaStreamType.AUDIO }) {
                "Precision / scaled export supports video and audio streams; deselect subtitles"
            }
        } else {
            require(selectedStreams.all { it.isCopyCompatibleWith(request.outputContainer) }) {
                "The selected streams cannot be copied into ${request.outputContainer.name}. Choose a compatible container or use Precision mode."
            }
        }

        val artworkFile = if (isAudioOnly && request.outputContainer in setOf(OutputContainer.MP3, OutputContainer.M4A)) {
            withContext(Dispatchers.IO) { extractTempArtworkFile(Uri.parse(request.inputUri)) }
        } else null
        // FFmpeg's SAF output protocol can leave ISO-BMFF files without a finalized moov atom.
        // Mux to a seekable local file first, validate it, then publish its bytes to SAF.
        val stagedOutput = File(
            appContext.cacheDir,
            "cutit_export_${UUID.randomUUID()}.${request.outputContainer.extension}"
        )

        try {
            if (isMultiSegment && !needsReencode) {
                // Lossless stream-copy multi-segment stitch via temp segments + concat demuxer.
                exportMultiSegmentLossless(
                    request = request,
                    selectedStreams = selectedStreams,
                    keptSegments = keptSegments,
                    isAudioOnly = isAudioOnly,
                    hasAudio = hasAudio,
                    artworkFile = artworkFile,
                    stagedOutput = stagedOutput,
                    onProgress = { fraction, processedMs, speed ->
                        trySend(ExportEvent.Progress(fraction, processedMs, speed))
                    }
                )
            } else {
                val input = FFmpegKitConfig.getSafParameterForRead(appContext, Uri.parse(request.inputUri))
                check(input.isNotBlank()) { "Could not access the selected input document" }

                val totalKeptDurationMs = keptSegments.sumOf { it.durationMs }.coerceAtLeast(1L)
                val targetProgressDurationMs: Long
                val args = buildList {
                    addAll(listOf("-hide_banner", "-nostdin", "-y"))

                    if (isMultiSegment) {
                        // Precision / scaled multi-segment cut using filter_complex.
                        targetProgressDurationMs = totalKeptDurationMs
                        addAll(listOf("-i", input))

                        val videoStream = selectedStreams.firstOrNull { it.type == MediaStreamType.VIDEO }
                        val audioStream = selectedStreams.firstOrNull { it.type == MediaStreamType.AUDIO }
                        val videoFilters = buildVideoFilterChain(request.rotationDegrees, request.resolutionPreset)

                        val filterComplex = buildString {
                            keptSegments.forEachIndexed { i, seg ->
                                val startSec = seconds(seg.startMs)
                                val endSec = seconds(seg.endMs)
                                if (videoStream != null) {
                                    append("[0:${videoStream.index}]trim=start=$startSec:end=$endSec,setpts=PTS-STARTPTS[v$i];")
                                }
                                if (audioStream != null) {
                                    append("[0:${audioStream.index}]atrim=start=$startSec:end=$endSec,asetpts=PTS-STARTPTS[a$i];")
                                }
                            }
                            if (videoStream != null && audioStream != null) {
                                keptSegments.indices.forEach { i -> append("[v$i][a$i]") }
                                val aFilt = buildAudioFilterChain(request, totalKeptDurationMs)
                                val aOutName = if (aFilt.isNotEmpty()) "[aout_raw]" else "[aout]"
                                append("concat=n=${keptSegments.size}:v=1:a=1[vout_raw]$aOutName")
                                if (videoFilters.isNotEmpty()) append(";[vout_raw]${videoFilters}[vout]")
                                if (aFilt.isNotEmpty()) append(";$aOutName${aFilt}[aout]")
                            } else if (videoStream != null) {
                                keptSegments.indices.forEach { i -> append("[v$i]") }
                                append("concat=n=${keptSegments.size}:v=1:a=0[vout_raw]")
                                if (videoFilters.isNotEmpty()) append(";[vout_raw]${videoFilters}[vout]")
                            } else if (audioStream != null) {
                                keptSegments.indices.forEach { i -> append("[a$i]") }
                                val aFilt = buildAudioFilterChain(request, totalKeptDurationMs)
                                val aOutName = if (aFilt.isNotEmpty()) "[aout_raw]" else "[aout]"
                                append("concat=n=${keptSegments.size}:v=0:a=1$aOutName")
                                if (aFilt.isNotEmpty()) append(";$aOutName${aFilt}[aout]")
                            }
                        }

                        addAll(listOf("-filter_complex", filterComplex))
                        if (videoStream != null) {
                            val vLabel = if (videoFilters.isNotEmpty()) "[vout]" else "[vout_raw]"
                            addAll(listOf("-map", vLabel))
                            addAll(videoEncoderArgs(request.outputContainer))
                        } else {
                            add("-vn")
                        }
                        if (audioStream != null) {
                            addAll(listOf("-map", "[aout]"))
                            addAll(audioEncoderArgs(request.outputContainer))
                        } else {
                            add("-an")
                        }
                    } else {
                        val singleSeg = keptSegments.first()
                        val rangeStartMs = singleSeg.startMs
                        val rangeDurMs = singleSeg.durationMs.coerceAtLeast(1L)
                        targetProgressDurationMs = rangeDurMs

                        if (!needsReencode) {
                            if (isAudioOnly && artworkFile != null && artworkFile.exists()) {
                                addAll(listOf("-ss", seconds(rangeStartMs), "-i", input, "-i", artworkFile.absolutePath))
                                addAll(listOf("-t", seconds(rangeDurMs)))
                                addAll(listOf("-map", "0:a", "-map", "1:v"))
                                addAll(listOf("-c:a", "copy", "-c:v", "copy", "-disposition:v", "attached_pic"))
                                if (request.outputContainer == OutputContainer.MP3) {
                                    addAll(listOf("-id3v2_version", "3"))
                                }
                            } else {
                                addAll(listOf("-ss", seconds(rangeStartMs), "-i", input))
                                addAll(listOf("-t", seconds(rangeDurMs)))
                                selectedStreams.sortedBy { it.index }.forEach { stream ->
                                    addAll(listOf("-map", "0:${stream.index}"))
                                }
                                if (isAudioOnly) add("-vn")
                                if (!hasAudio) add("-an")
                                addAll(listOf("-c", "copy", "-avoid_negative_ts", "make_zero"))
                            }
                            addAll(listOf("-map_metadata", "0"))
                            val normalizedRotation = request.rotationDegrees.mod(360)
                            if (!isAudioOnly && normalizedRotation != 0) {
                                addAll(listOf("-metadata:s:v:0", "rotate=$normalizedRotation"))
                            }
                        } else {
                            if (isAudioOnly && artworkFile != null && artworkFile.exists()) {
                                addAll(listOf("-ss", seconds(rangeStartMs), "-i", input, "-i", artworkFile.absolutePath, "-t", seconds(rangeDurMs)))
                                addAll(listOf("-map", "0:a", "-map", "1:v"))
                                addAll(audioEncoderArgs(request.outputContainer))
                                addAll(listOf("-c:v", "copy", "-disposition:v", "attached_pic"))
                                val audioFilters = buildAudioFilterChain(request, targetProgressDurationMs)
                                if (audioFilters.isNotEmpty()) {
                                    addAll(listOf("-af", audioFilters))
                                }
                                if (request.outputContainer == OutputContainer.MP3) {
                                    addAll(listOf("-id3v2_version", "3"))
                                }
                            } else {
                                addAll(listOf("-ss", seconds(rangeStartMs), "-i", input, "-t", seconds(rangeDurMs)))
                                selectedStreams.sortedBy { it.index }.forEach { stream ->
                                    addAll(listOf("-map", "0:${stream.index}"))
                                }
                                if (isAudioOnly || !hasVideo) {
                                    add("-vn")
                                } else {
                                    val videoFilters = buildVideoFilterChain(request.rotationDegrees, request.resolutionPreset)
                                    if (videoFilters.isNotEmpty()) {
                                        addAll(listOf("-vf", videoFilters))
                                        addAll(videoEncoderArgs(request.outputContainer))
                                    } else if (needsVideoEncode) {
                                        addAll(videoEncoderArgs(request.outputContainer))
                                    } else {
                                        addAll(listOf("-c:v", "copy"))
                                    }
                                }
                                if (hasAudio) {
                                    val audioFilters = buildAudioFilterChain(request, targetProgressDurationMs)
                                    if (audioFilters.isNotEmpty()) {
                                        addAll(listOf("-af", audioFilters))
                                    }
                                    if (audioFilters.isNotEmpty() || needsAudioEncode) {
                                        addAll(audioEncoderArgs(request.outputContainer))
                                    } else {
                                        addAll(listOf("-c:a", "copy"))
                                    }
                                } else {
                                    add("-an")
                                }
                                addAll(listOf("-avoid_negative_ts", "make_zero"))
                            }
                            addAll(listOf("-map_metadata", "0"))
                        }
                    }

                    if (request.outputContainer in setOf(OutputContainer.MP4, OutputContainer.MOV, OutputContainer.M4A)) {
                        addAll(listOf("-movflags", "+faststart"))
                    }
                    addAll(listOf("-f", request.outputContainer.ffmpegFormat, stagedOutput.absolutePath))
                }.toTypedArray()

                runFfmpegCommand(args) { processedMs, speed ->
                    val fraction = (processedMs.toFloat() / targetProgressDurationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
                    trySend(ExportEvent.Progress(fraction, processedMs, speed))
                }
            }
            check(stagedOutput.isFile && stagedOutput.length() > 0L) { "FFmpeg created an empty output file" }
            val outputProbe = FFprobeKit.getMediaInformation(stagedOutput.absolutePath)
            check(ReturnCode.isSuccess(outputProbe.returnCode)) {
                outputProbe.failStackTrace ?: outputProbe.output ?: "The exported file could not be validated"
            }
            val outputAnalysis = checkNotNull(outputProbe.mediaInformation) {
                "FFprobe returned no information for the exported file"
            }
            val expectedStreamType = if (isAudioOnly) MediaStreamType.AUDIO else MediaStreamType.VIDEO
            check(outputAnalysis.streams.orEmpty().any { it.type?.equals(expectedStreamType.name.lowercase(), true) == true }) {
                if (isAudioOnly) "FFmpeg finished, but the exported file has no playable audio stream"
                else "FFmpeg finished, but the exported file has no playable video stream"
            }
            val destinationUri = Uri.parse(request.outputUri)
            publishStagedOutput(stagedOutput, destinationUri)
            val publishedAnalysis = inspect(destinationUri)
            check(publishedAnalysis.streams.any { it.type == expectedStreamType }) {
                "The destination did not retain a playable ${expectedStreamType.name.lowercase()} stream"
            }
            trySend(ExportEvent.Completed)
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            trySend(ExportEvent.Failed(error.message ?: "Export failed"))
        } finally {
            runCatching { stagedOutput.delete() }
            runCatching { artworkFile?.delete() }
        }
        close()
        awaitClose { }
    }

    private suspend fun exportMultiSegmentLossless(
        request: ExportRequest,
        selectedStreams: List<MediaStream>,
        keptSegments: List<TrimSelection>,
        isAudioOnly: Boolean,
        hasAudio: Boolean,
        artworkFile: File?,
        stagedOutput: File,
        onProgress: (Float, Long, String?) -> Unit
    ) {
        val tempDir = File(appContext.cacheDir, "cutit_concat_${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val ext = request.outputContainer.extension
            val listFile = File(tempDir, "list.txt")
            val totalKeptDurationMs = keptSegments.sumOf { it.durationMs }.coerceAtLeast(1L)
            var accumulatedProcessedMs = 0L

            val partFiles = mutableListOf<File>()
            val segmentWeight = 0.85f / keptSegments.size

            for ((index, segment) in keptSegments.withIndex()) {
                val partFile = File(tempDir, "part$index.$ext")
                partFiles.add(partFile)
                val inputParam = FFmpegKitConfig.getSafParameterForRead(appContext, Uri.parse(request.inputUri))
                check(inputParam.isNotBlank()) { "Could not access input document" }
                val segArgs = buildList {
                    addAll(listOf("-hide_banner", "-nostdin", "-y"))
                    addAll(listOf("-ss", seconds(segment.startMs), "-i", inputParam, "-t", seconds(segment.durationMs)))
                    selectedStreams.sortedBy { it.index }.forEach { addAll(listOf("-map", "0:${it.index}")) }
                    if (isAudioOnly) add("-vn")
                    if (!hasAudio) add("-an")
                    addAll(listOf("-c", "copy", "-avoid_negative_ts", "make_zero"))
                    addAll(listOf("-f", request.outputContainer.ffmpegFormat, partFile.absolutePath))
                }.toTypedArray()

                runFfmpegCommand(segArgs) { processedMs, speed ->
                    val curProgress = (index * segmentWeight) + (processedMs.toFloat() / segment.durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f) * segmentWeight
                    onProgress(curProgress.coerceIn(0f, 0.85f), accumulatedProcessedMs + processedMs, speed)
                }
                accumulatedProcessedMs += segment.durationMs
            }

            fun escapeForConcat(path: String): String = path.replace("'", "'\\''")
            listFile.writeText(
                partFiles.joinToString("\n") { "file '${escapeForConcat(it.absolutePath)}'" } + "\n"
            )
            val concatArgs = buildList {
                addAll(listOf("-hide_banner", "-nostdin", "-y"))
                addAll(listOf("-f", "concat", "-safe", "0", "-i", listFile.absolutePath))
                if (isAudioOnly && artworkFile != null && artworkFile.exists()) {
                    addAll(listOf("-i", artworkFile.absolutePath))
                    addAll(listOf("-map", "0:a", "-map", "1:v"))
                    addAll(listOf("-c:a", "copy", "-c:v", "copy", "-disposition:v", "attached_pic"))
                    if (request.outputContainer == OutputContainer.MP3) {
                        addAll(listOf("-id3v2_version", "3"))
                    }
                } else {
                    addAll(listOf("-map", "0", "-c", "copy"))
                }
                addAll(listOf("-map_metadata", "0"))
                val normalizedRotation = request.rotationDegrees.mod(360)
                if (!isAudioOnly && normalizedRotation != 0) {
                    addAll(listOf("-metadata:s:v:0", "rotate=$normalizedRotation"))
                }
                if (request.outputContainer in setOf(OutputContainer.MP4, OutputContainer.MOV, OutputContainer.M4A)) {
                    addAll(listOf("-movflags", "+faststart"))
                }
                addAll(listOf("-f", request.outputContainer.ffmpegFormat, stagedOutput.absolutePath))
            }.toTypedArray()
            runFfmpegCommand(concatArgs) { processedMs, speed ->
                val frac = 0.85f + (processedMs.toFloat() / totalKeptDurationMs).coerceIn(0f, 1f) * 0.15f
                onProgress(frac.coerceIn(0f, 0.99f), processedMs, speed)
            }
        } finally {
            runCatching { tempDir.deleteRecursively() }
        }
    }

    private suspend fun publishStagedOutput(source: File, destination: Uri) = withContext(Dispatchers.IO) {
        val output = appContext.contentResolver.openOutputStream(destination, "wt")
            ?: error("Could not open the selected output document for writing")
        FileInputStream(source).use { input ->
            output.use { target ->
                input.copyTo(target, bufferSize = COPY_BUFFER_SIZE)
                target.flush()
            }
        }
        check(source.length() > 0L) { "The exported video is empty" }
    }

    private fun extractTempArtworkFile(sourceUri: Uri): File? {
        val retriever = android.media.MediaMetadataRetriever()
        return try {
            retriever.setDataSource(appContext, sourceUri)
            val pic = retriever.embeddedPicture
            if (pic != null && pic.isNotEmpty()) {
                val file = File(appContext.cacheDir, "artwork_${UUID.randomUUID()}.jpg")
                file.writeBytes(pic)
                file
            } else null
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private suspend fun runFfmpegCommand(
        args: Array<String>,
        onStats: (processedMs: Long, speed: String?) -> Unit
    ) = suspendCancellableCoroutine { cont ->
        val session = FFmpegKit.executeWithArgumentsAsync(
            args,
            { completed ->
                if (!cont.isActive) return@executeWithArgumentsAsync
                if (ReturnCode.isSuccess(completed.returnCode)) {
                    cont.resume(Unit)
                } else {
                    val message = completed.failStackTrace
                        ?: completed.output?.lines()?.takeLast(3)?.joinToString(" ")?.takeIf(String::isNotBlank)
                        ?: "FFmpeg export failed (code ${completed.returnCode})"
                    cont.resumeWithException(IllegalStateException(message))
                }
            },
            null,
            { statistics ->
                val processed = statistics.time.toLong().coerceAtLeast(0L)
                val formattedSpeed = statistics.speed.takeIf { it > 0.0 }?.let { String.format(Locale.ROOT, "%.1fx", it) }
                onStats(processed, formattedSpeed)
            }
        )
        cont.invokeOnCancellation { FFmpegKit.cancel(session.sessionId) }
    }

    private fun buildVideoFilterChain(rotationDegrees: Int, resolutionPreset: ResolutionPreset): String {
        val filters = buildList {
            when (rotationDegrees.mod(360)) {
                90 -> add("transpose=1")
                180 -> add("transpose=2,transpose=2")
                270 -> add("transpose=2")
            }
            resolutionPreset.maxHeight?.let { maxH ->
                add("scale=-2:'min($maxH,ih)'")
            }
        }
        return filters.joinToString(",")
    }

    /** Encoders supplied by the LGPL `ffmpeg-kit-full` artifact. */
    private fun videoEncoderArgs(container: OutputContainer): List<String> = when (container) {
        OutputContainer.MP4, OutputContainer.MOV, OutputContainer.MKV -> listOf(
            "-c:v", "libopenh264",
            "-b:v", "5M",
            "-profile:v", "baseline",
            "-pix_fmt", "yuv420p"
        )
        OutputContainer.WEBM -> listOf(
            "-c:v", "libvpx-vp9",
            "-b:v", "4M",
            "-deadline", "realtime",
            "-cpu-used", "6",
            "-pix_fmt", "yuv420p"
        )
        else -> error("${container.name} does not support video encoding")
    }

    /** Encoders supplied by the LGPL `ffmpeg-kit-full` artifact. */
    private fun audioEncoderArgs(container: OutputContainer): List<String> = when (container) {
        OutputContainer.MP3 -> listOf("-c:a", "libmp3lame", "-b:a", "256k")
        OutputContainer.WAV -> listOf("-c:a", "pcm_s16le")
        OutputContainer.M4A, OutputContainer.AAC, OutputContainer.MP4, OutputContainer.MOV, OutputContainer.MKV ->
            listOf("-c:a", "aac", "-b:a", "192k")
        OutputContainer.WEBM -> listOf("-c:a", "libopus", "-b:a", "160k")
        OutputContainer.OGG -> listOf("-c:a", "libvorbis", "-qscale:a", "5")
    }

    private fun buildAudioFilterChain(request: ExportRequest, durationMs: Long): String {
        return buildList {
            if (request.fadeInSeconds > 0f) {
                add("afade=t=in:ss=0:d=${request.fadeInSeconds}")
            }
            if (request.fadeOutSeconds > 0f) {
                val totalSec = (durationMs / 1000.0)
                val fadeOutStart = (totalSec - request.fadeOutSeconds).coerceAtLeast(0.0)
                add("afade=t=out:st=${String.format(Locale.ROOT, "%.3f", fadeOutStart)}:d=${request.fadeOutSeconds}")
            }
            if (request.volumeBoostRatio != 1.0f && request.volumeBoostRatio > 0f) {
                add("volume=${request.volumeBoostRatio}")
            }
        }.joinToString(",")
    }

    private fun seconds(milliseconds: Long): String =
        String.format(Locale.ROOT, "%.3f", milliseconds / 1_000.0)

    companion object {
        private const val DURATION_TOLERANCE_MS = 1_500L
        private const val COPY_BUFFER_SIZE = 1024 * 1024
    }
}
