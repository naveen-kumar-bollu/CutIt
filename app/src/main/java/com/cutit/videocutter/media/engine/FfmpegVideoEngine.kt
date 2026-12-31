package com.cutit.videocutter.media.engine

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import com.cutit.videocutter.domain.model.CanvasAspectRatio
import com.cutit.videocutter.domain.model.CropAspectRatio
import com.cutit.videocutter.domain.model.CropRect
import com.cutit.videocutter.domain.model.ExportEvent
import com.cutit.videocutter.domain.model.ExportMode
import com.cutit.videocutter.domain.model.ExportRequest
import com.cutit.videocutter.domain.model.AudioTimelineSegment
import com.cutit.videocutter.domain.model.ExternalAudioMode
import com.cutit.videocutter.domain.model.ExternalAudioTrack
import com.cutit.videocutter.domain.model.MediaAnalysis
import com.cutit.videocutter.domain.model.MediaOverlayItem
import com.cutit.videocutter.domain.model.MediaStream
import com.cutit.videocutter.domain.model.MediaStreamType
import com.cutit.videocutter.domain.model.MergeTransition
import com.cutit.videocutter.domain.model.OutputContainer
import com.cutit.videocutter.domain.model.OverlayTextStyle
import com.cutit.videocutter.domain.model.OverlayType
import com.cutit.videocutter.domain.model.ResolutionPreset
import com.cutit.videocutter.domain.model.TrimMode
import com.cutit.videocutter.domain.model.TrimSelection
import com.cutit.videocutter.domain.model.VideoAdjustments
import com.cutit.videocutter.domain.model.computeKeptSegments
import com.cutit.videocutter.domain.model.computeTargetVideoBitrateBps
import com.cutit.videocutter.domain.model.isCopyCompatibleWith
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import kotlin.random.Random
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class FfmpegVideoEngine(context: Context) : VideoEngine {
    private val appContext = context.applicationContext

    override suspend fun inspect(sourceUri: Uri): MediaAnalysis = withContext(Dispatchers.IO) {
        val input = inputParameter(sourceUri)
        require(input.isNotBlank()) { "Could not open the selected video" }
        var session = FFprobeKit.getMediaInformation(input)
        if (!ReturnCode.isSuccess(session.returnCode) && sourceUri.scheme == "content") {
            // Some document providers expose a non-seekable stream. MP4/MOV probing needs
            // seeking to the moov atom, so retry from a cache file only after SAF probing fails.
            val localInput = copySourceToFallbackCache(sourceUri)
            session = FFprobeKit.getMediaInformation(localInput.absolutePath)
            if (!ReturnCode.isSuccess(session.returnCode)) localInput.delete()
        }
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
            val isAttachedPicture = type == MediaStreamType.VIDEO && runCatching {
                stream.allProperties?.optJSONObject("disposition")?.optInt("attached_pic", 0) == 1
            }.getOrDefault(false)
            MediaStream(
                index = index,
                type = type,
                codec = stream.codec ?: "unknown",
                language = language,
                title = title,
                isAttachedPicture = isAttachedPicture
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

    /** Uses a seekable cached copy after SAF probing fails for a content provider stream. */
    private fun inputParameter(uri: Uri): String {
        if (uri.scheme == "file") return uri.path.orEmpty()
        val cached = fallbackCacheFile(uri)
        if (uri.scheme == "content" && cached.isFile && cached.length() > 0L) {
            return cached.absolutePath
        }
        return FFmpegKitConfig.getSafParameterForRead(appContext, uri)
    }

    private suspend fun copySourceToFallbackCache(uri: Uri): File = withContext(Dispatchers.IO) {
        val directory = File(appContext.cacheDir, "ffmpeg-inputs")
        check(directory.exists() || directory.mkdirs()) { "Could not create video cache" }
        val now = System.currentTimeMillis()
        directory.listFiles().orEmpty()
            .filter { now - it.lastModified() > FALLBACK_CACHE_MAX_AGE_MS }
            .forEach { it.delete() }
        val sourceSize = runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getLong(0).takeIf { it > 0L } else null
                }
        }.getOrNull()
        if (sourceSize != null) {
            check(sourceSize + FALLBACK_CACHE_FREE_SPACE_RESERVE_BYTES < directory.usableSpace) {
                "Not enough free space to safely read this video. Free space or choose another file."
            }
        }

        val cached = fallbackCacheFile(uri)
        val temporary = File(directory, "${cached.name}.partial")
        temporary.delete()
        try {
            val input = appContext.contentResolver.openInputStream(uri)
                ?: error("Could not reopen the selected video")
            input.use { source ->
                temporary.outputStream().buffered(COPY_BUFFER_SIZE).use { target ->
                    val buffer = ByteArray(COPY_BUFFER_SIZE)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = source.read(buffer)
                        if (count < 0) break
                        target.write(buffer, 0, count)
                    }
                }
            }
            check(temporary.length() > 0L) { "The selected video is empty" }
            cached.delete()
            check(temporary.renameTo(cached)) { "Could not cache the selected video" }
            cached
        } catch (error: Exception) {
            temporary.delete()
            throw error
        }
    }

    private fun fallbackCacheFile(uri: Uri): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(uri.toString().toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(File(appContext.cacheDir, "ffmpeg-inputs"), "$digest.media")
    }

    /**
     * Reads video packet headers (without decoding frames) to locate exact keyframe timestamps
     * for visual timeline markers and lossless Fast Copy snapping.
     */
    override suspend fun probeKeyframes(sourceUri: Uri, maxCount: Int): List<Long> = withContext(Dispatchers.IO) {
        val maxSamples = maxCount.coerceIn(2, 2_000)
        val outputFile = File(appContext.cacheDir, "keyframes_${UUID.randomUUID()}.csv")
        try {
            val input = inputParameter(sourceUri)
            if (input.isBlank()) return@withContext emptyList()
            val returnCode = executeFfprobe(
                arrayOf(
                    "-v", "error",
                    "-select_streams", "v:0",
                    "-show_entries", "packet=pts_time,flags",
                    "-of", "csv=p=0",
                    "-o", outputFile.absolutePath,
                    input
                )
            )
            if (!ReturnCode.isSuccess(returnCode) || !outputFile.isFile) return@withContext emptyList()

            // Stream the probe file and keep a bounded uniform reservoir, rather than retaining
            // every packet line and every keyframe for multi-hour/high-frame-rate sources.
            val sampleCapacity = maxSamples - 2
            val samples = ArrayList<Long>(sampleCapacity)
            val random = Random(0x43555449)
            var seen = 0L
            var first: Long? = null
            var last: Long? = null
            outputFile.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val parts = line.split(',')
                    if (parts.size >= 2 && parts[1].contains('K')) {
                        val ptsSec = parts[0].trim().toDoubleOrNull()
                        if (ptsSec != null && ptsSec >= 0.0) {
                            val ms = (ptsSec * 1_000.0).toLong()
                            if (last == null || ms > last!!) {
                                if (first == null) first = ms
                                last = ms
                                seen++
                                if (samples.size < sampleCapacity) samples.add(ms)
                                else {
                                    val slot = random.nextLong(seen)
                                    if (slot < sampleCapacity) samples[slot.toInt()] = ms
                                }
                            }
                        }
                    }
                }
            }
            (samples + listOfNotNull(first, last)).distinct().sorted()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyList()
        } finally {
            outputFile.delete()
        }
    }

    private suspend fun executeFfprobe(arguments: Array<String>): com.arthenica.ffmpegkit.ReturnCode =
        suspendCancellableCoroutine { continuation ->
            val session = FFprobeKit.executeWithArgumentsAsync(arguments, { completed ->
                if (continuation.isActive) continuation.resume(completed.returnCode)
            })
            continuation.invokeOnCancellation { FFmpegKit.cancel(session.sessionId) }
        }

    private fun detectSourceContainer(uri: Uri, formatNames: List<String>): OutputContainer? {
        val mimeType = appContext.contentResolver.getType(uri)?.lowercase()
        val fromMime = when (mimeType) {
            "video/mp4", "video/x-m4v" -> OutputContainer.MP4
            "video/quicktime" -> OutputContainer.MOV
            "video/x-matroska", "application/x-matroska" -> OutputContainer.MKV
            "video/webm" -> OutputContainer.WEBM
            "audio/mp4", "audio/x-m4a" -> OutputContainer.M4A
            "audio/mpeg", "audio/mp3" -> OutputContainer.MP3
            "audio/wav", "audio/x-wav", "audio/wave" -> OutputContainer.WAV
            "audio/ogg", "application/ogg" -> OutputContainer.OGG
            "audio/aac", "audio/aacp" -> OutputContainer.AAC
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
            "mp3" -> OutputContainer.MP3
            "wav" -> OutputContainer.WAV
            "ogg", "oga", "opus" -> OutputContainer.OGG
            "aac" -> OutputContainer.AAC
            else -> null
        }
        if (fromExtension != null) return fromExtension

        val names = formatNames.map(String::lowercase)
        return when {
            names.any { "mp3" in it } -> OutputContainer.MP3
            names.any { "wav" in it } -> OutputContainer.WAV
            names.any { "ogg" in it } -> OutputContainer.OGG
            names.any { "adts" in it || it == "aac" } -> OutputContainer.AAC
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
        val extraAnalyses = request.extraInputUris.map { extraUri ->
            inspect(Uri.parse(extraUri))
        }
        require(extraAnalyses.all { it.durationMs > 0L } || extraAnalyses.isEmpty()) {
            "Could not determine the duration of an added merge clip"
        }
        require(extraAnalyses.isEmpty() || sourceDurationMs > 0L) {
            "Could not determine the duration of the primary video for merging"
        }
        val sourceDurationsMs = listOf(sourceDurationMs) + extraAnalyses.mapIndexed { index, analysis ->
            request.extraClips.getOrNull(index)?.editedDurationMs?.takeIf { it > 0L } ?: analysis.durationMs
        }
        val projectDurationMs = sourceDurationsMs.sum().takeIf { it > 0L } ?: sourceDurationMs
        if (projectDurationMs > 0L) {
            require(request.selection.endMs <= projectDurationMs + DURATION_TOLERANCE_MS) {
                "The selected end time is past the combined video duration"
            }
        }

        val isAudioOnly = request.outputContainer.isAudioOnly
        val isGif = request.outputContainer.isAnimatedImage
        val activeStreams = sourceAnalysis.streams.filter { it.index in request.selectedStreamIndexes }
        val selectedStreams = when {
            isAudioOnly -> activeStreams.filter { it.type == MediaStreamType.AUDIO }
            isGif -> activeStreams.filter { it.type == MediaStreamType.VIDEO }
            else -> activeStreams
        }
        require(selectedStreams.isNotEmpty()) {
            if (isAudioOnly) "Select at least one audio stream for audio-only export"
            else "Select a video stream to export"
        }

        val hasVideo = selectedStreams.any { it.type == MediaStreamType.VIDEO }
        val hasAudio = !isGif && selectedStreams.any { it.type == MediaStreamType.AUDIO }
        if (isAudioOnly) {
            require(hasAudio) { "Select at least one audio stream for audio-only export" }
        } else {
            require(hasVideo) { "Select a video stream to export" }
        }

        if (!isAudioOnly) {
            require(extraAnalyses.all { analysis -> analysis.streams.any { it.type == MediaStreamType.VIDEO } }) {
                "Every added merge clip must contain a video stream"
            }
        }
        val hasExtraAudio = extraAnalyses.any { analysis -> analysis.streams.any { it.type == MediaStreamType.AUDIO } }
        val hasAnyAudio = hasAudio || hasExtraAudio

        // New requests carry the kept range plus cuts in source timeline coordinates.
        // Retain support for older queued remove-only requests.
        val keptSegments = if (request.trimMode == TrimMode.REMOVE_SELECTION) {
            computeKeptSegments(projectDurationMs, request.cuts.ifEmpty { listOf(request.selection) })
        } else {
            computeKeptSegments(request.selection, request.cuts)
        }

        require(keptSegments.isNotEmpty()) {
            "Removing all video sections leaves nothing to export. Adjust your cuts."
        }

        val isMultiSegment = keptSegments.size > 1
        val sourceSegments = keptSegments.flatMap { kept ->
            var timelineOffsetMs = 0L
            sourceDurationsMs.mapIndexedNotNull { index, clipDurationMs ->
                val clipTimelineStartMs = timelineOffsetMs
                val clipTimelineEndMs = clipTimelineStartMs + clipDurationMs
                timelineOffsetMs = clipTimelineEndMs
                val overlapStartMs = maxOf(kept.startMs, clipTimelineStartMs)
                val overlapEndMs = minOf(kept.endMs, clipTimelineEndMs)
                if (overlapEndMs <= overlapStartMs) null
                else {
                    val clip = request.extraClips.getOrNull(index - 1)
                    val speed = clip?.playbackSpeed?.coerceIn(0.25f, 4f) ?: 1f
                    val localStartMs = overlapStartMs - clipTimelineStartMs
                    val localEndMs = overlapEndMs - clipTimelineStartMs
                    val sourceStartMs = if (clip == null) localStartMs else
                        clip.sourceStartMs + (localStartMs * speed).toLong()
                    val sourceEndMs = if (clip == null) localEndMs else
                        minOf(clip.effectiveSourceEndMs, clip.sourceStartMs + (localEndMs * speed).toLong())
                    EngineClipSegment(
                        inputIndex = index,
                        startMs = sourceStartMs,
                        endMs = sourceEndMs,
                        playbackSpeed = speed,
                        cropRect = clip?.cropRect,
                        outputDurationMs = (localEndMs - localStartMs).coerceAtLeast(0L)
                    )
                }
            }
        }

        // Re-encode only when precision, scaling, an incompatible selected stream, or audio
        // processing requires an encoder. Fast compatible trims remain stream-copy exports.
        val isAudioCopyCompatible = selectedStreams
            .filter { it.type == MediaStreamType.AUDIO }
            .all { it.isCopyCompatibleWith(request.outputContainer) }
        val isVideoCopyCompatible = selectedStreams
            .filter { it.type == MediaStreamType.VIDEO }
            .all { it.isCopyCompatibleWith(request.outputContainer) }

        val hasCrop = request.cropRect != null && !request.cropRect.isDefault
        val hasCanvasBlur = request.canvasAspectRatio != CanvasAspectRatio.ORIGINAL
        val hasAdjustments = !request.adjustments.isDefault
        val hasSpeed = request.playbackSpeed != 1.0f && request.playbackSpeed > 0f
        val hasReverse = request.isReversed
        val audioTracks = if (isGif) emptyList() else request.audioSegments.filter { it.uri.isNotBlank() }.ifEmpty {
            request.externalAudio?.takeIf { it.uri.isNotBlank() }?.let { track ->
                listOf(AudioTimelineSegment(
                    uri = track.uri,
                    displayName = track.displayName,
                    mediaDurationMs = track.durationMs,
                    sourceStartMs = track.startMs,
                    sourceEndMs = track.endMs.takeIf { it > track.startMs } ?: track.durationMs,
                    volumeRatio = track.volumeRatio,
                    mode = track.mode
                ))
            }.orEmpty()
        }
        val hasExternalAudio = audioTracks.isNotEmpty()
        val hasExtraInputs = request.extraInputUris.isNotEmpty()

        val hasAudioFilters = request.fadeInSeconds > 0f ||
            request.fadeOutSeconds > 0f ||
            request.volumeBoostRatio != 1.0f ||
            request.normalizeAudio
        val hasTargetSize = !isAudioOnly && !isGif && request.targetSizeMb != null && request.targetSizeMb > 0
        val hasMergeTransition = request.mergeTransition == MergeTransition.CROSSFADE && sourceSegments.size > 1
        val activeOverlays = if (!isAudioOnly && hasVideo) request.overlays.filter { it.isValid } else emptyList()
        val hasOverlays = activeOverlays.isNotEmpty()

        val needsVideoEncode = hasVideo && (
            isGif ||
                request.mode == ExportMode.PRECISION ||
                request.resolutionPreset != ResolutionPreset.ORIGINAL ||
                !isVideoCopyCompatible ||
                hasCrop ||
                hasCanvasBlur ||
                hasAdjustments ||
                hasSpeed ||
                hasReverse ||
                hasExtraInputs ||
                hasTargetSize ||
                hasMergeTransition ||
                hasOverlays
            )
        val needsAudioEncode = !isGif && (hasExternalAudio || (hasAnyAudio && (
            request.mode == ExportMode.PRECISION ||
                !isAudioCopyCompatible ||
                hasAudioFilters ||
                hasSpeed ||
                hasReverse ||
                hasExtraInputs ||
                hasMergeTransition
            )))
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

        val stagedOutput = File(
            appContext.cacheDir,
            "cutit_export_${UUID.randomUUID()}.${request.outputContainer.extension}"
        )
        var artworkFile: File? = null
        val tempOverlayFiles = mutableListOf<File>()

        try {
            if (isAudioOnly && request.outputContainer.supportsEmbeddedArtwork) {
                artworkFile = extractEmbeddedArtworkFile(Uri.parse(request.inputUri), sourceAnalysis)
            }
            if (isMultiSegment && !needsReencode) {
                val sourceTags = if (isAudioOnly) {
                    readAudioMetadataTags(Uri.parse(request.inputUri)) + request.metadataOverrides.filterValues(String::isNotBlank)
                } else {
                    request.metadataOverrides.filterValues(String::isNotBlank)
                }
                // Lossless stream-copy multi-segment stitch via temp segments + concat demuxer.
                exportMultiSegmentLossless(
                    request = request,
                    selectedStreams = selectedStreams,
                    keptSegments = keptSegments,
                    isAudioOnly = isAudioOnly,
                    hasAudio = hasAudio,
                    stagedOutput = stagedOutput,
                    artworkFile = artworkFile,
                    metadataTags = sourceTags,
                    onProgress = { fraction, processedMs, speed ->
                        trySend(ExportEvent.Progress(fraction, processedMs, speed))
                    }
                )
            } else {
                val input0 = inputParameter(Uri.parse(request.inputUri))
                check(input0.isNotBlank()) { "Could not access the selected input document" }

                val extraInputs = request.extraInputUris.map { uriStr ->
                    inputParameter(Uri.parse(uriStr))
                        .takeIf(String::isNotBlank)
                        ?: error("Could not access one of the added merge clips")
                }

                val audioInputs = audioTracks.map { track ->
                    inputParameter(Uri.parse(track.uri)).takeIf(String::isNotBlank)
                        ?: error("Could not access audio track: ${track.displayName}")
                }
                // The worker's exportDurationMs is already the resulting playback duration
                // after speed changes. Use it directly so external music cannot extend the
                // output past the selected video duration.
                val targetProgressDurationMs = request.exportDurationMs.coerceAtLeast(1L)
                val targetSize = withContext(Dispatchers.IO) {
                    readDisplayVideoSize(Uri.parse(request.inputUri))
                }
                // The concat filter requires matching geometry, pixel format, frame rate and timebase.
                val normalizeVideo = "scale=${targetSize.first}:${targetSize.second}:force_original_aspect_ratio=decrease," +
                    "pad=${targetSize.first}:${targetSize.second}:(ow-iw)/2:(oh-ih)/2:color=black," +
                    "setsar=1,fps=30,format=yuv420p,settb=AVTB"
                val normalizeAudio = "aresample=48000,aformat=sample_fmts=fltp:sample_rates=48000:channel_layouts=stereo"

                val postFilterSize = computePostFilterVideoSize(
                    baseWidth = targetSize.first,
                    baseHeight = targetSize.second,
                    rotationDegrees = request.rotationDegrees,
                    cropRect = request.cropRect,
                    resolutionPreset = request.resolutionPreset,
                    canvasAspectRatio = request.canvasAspectRatio
                )
                val resolvedOverlays = if (!isAudioOnly && hasOverlays) {
                    activeOverlays.mapNotNull { item ->
                        resolveOverlayInput(item, postFilterSize.first, postFilterSize.second, tempOverlayFiles)
                    }
                } else emptyList()

                val useFastSingleCopy = !needsReencode && !isMultiSegment && extraInputs.isEmpty() && audioInputs.isEmpty() && resolvedOverlays.isEmpty()
                val args = buildList {
                    addAll(listOf("-hide_banner", "-nostdin", "-y"))
                    if (useFastSingleCopy && isAudioOnly && artworkFile != null) {
                        val singleSeg = keptSegments.first()
                        val rangeStartMs = singleSeg.startMs
                        val rangeDurMs = singleSeg.durationMs.coerceAtLeast(1L)
                        // Apply -ss/-t strictly to input 0 so the separate cover-art input is never trimmed away.
                        addAll(listOf("-ss", seconds(rangeStartMs), "-t", seconds(rangeDurMs), "-i", input0))
                    } else {
                        addAll(listOf("-i", input0))
                    }
                    extraInputs.forEach { extraIn -> addAll(listOf("-i", extraIn)) }
                    audioInputs.forEach { audioInput -> addAll(listOf("-i", audioInput)) }
                    val artworkInputIndex = if (isAudioOnly && artworkFile != null) {
                        val index = 1 + extraInputs.size + audioInputs.size
                        addAll(listOf("-i", artworkFile.absolutePath))
                        index
                    } else {
                        null
                    }
                    val firstOverlayInputIndex = 1 + extraInputs.size + audioInputs.size + if (artworkInputIndex != null) 1 else 0
                    resolvedOverlays.forEach { resolved ->
                        addAll(listOf("-i", resolved.inputPath))
                    }
                    val firstAudioInputIndex = 1 + extraInputs.size
                    val hasAudioInputs = audioInputs.isNotEmpty()

                    if (useFastSingleCopy) {
                        val singleSeg = keptSegments.first()
                        val rangeStartMs = singleSeg.startMs
                        val rangeDurMs = singleSeg.durationMs.coerceAtLeast(1L)

                        if (!(isAudioOnly && artworkInputIndex != null)) {
                            addAll(listOf("-ss", seconds(rangeStartMs), "-t", seconds(rangeDurMs)))
                        }
                        selectedStreams.sortedBy { it.index }.forEach { stream ->
                            addAll(listOf("-map", "0:${stream.index}"))
                        }
                        if (artworkInputIndex != null) {
                            addAll(listOf("-c:a", "copy"))
                            appendArtworkMuxArgs(this, artworkInputIndex, request.outputContainer)
                        } else {
                            if (isAudioOnly) add("-vn")
                            addAll(listOf("-c", "copy"))
                        }
                        if (!hasAudio) add("-an")
                        addAll(listOf("-avoid_negative_ts", "make_zero"))
                        addAll(listOf("-map_metadata", "0"))
                        request.metadataOverrides.forEach { (key, value) ->
                            val clean = value.trim()
                            if (clean.isNotEmpty()) addAll(listOf("-metadata", "$key=$clean"))
                        }
                        val normalizedRotation = request.rotationDegrees.mod(360)
                        if (!isAudioOnly && normalizedRotation != 0) {
                            addAll(listOf("-metadata:s:v:0", "rotate=$normalizedRotation"))
                        }
                    } else {
                        val videoStream = selectedStreams.firstOrNull { it.type == MediaStreamType.VIDEO }
                        val audioStream = selectedStreams.firstOrNull { it.type == MediaStreamType.AUDIO }

                        val vFilterOps = buildVideoFilterChain(
                            rotationDegrees = request.rotationDegrees,
                            resolutionPreset = request.resolutionPreset,
                            cropRect = request.cropRect,
                            playbackSpeed = request.playbackSpeed,
                            isReversed = request.isReversed,
                            canvasAspectRatio = request.canvasAspectRatio,
                            adjustments = request.adjustments
                        )
                        val aFilterOps = buildList {
                            buildAudioFilterChain(request, request.exportDurationMs).takeIf(String::isNotBlank)?.let(::add)
                            if (request.originalAudioVolumeRatio != 1f) {
                                add("volume=${request.originalAudioVolumeRatio.coerceIn(0f, 2f)}")
                            }
                        }.joinToString(",")

                        var finalVLabel = "[v0_0]"
                        var finalALabel = "[a0_0]"
                        val replaceOriginalAudio = audioTracks.any { it.mode == ExternalAudioMode.REPLACE_ORIGINAL }
                        val hasOrigAudio = !isGif && !replaceOriginalAudio && hasAnyAudio
                        val hasMainVideo = videoStream != null && !isAudioOnly

                        val filterComplex = buildString {
                            sourceSegments.forEachIndexed { i, seg ->
                                val startSec = seconds(seg.startMs)
                                val endSec = seconds(seg.endMs)
                                if (videoStream != null && !isAudioOnly) {
                                    val videoInput = if (seg.inputIndex == 0) {
                                        "[0:${videoStream.index}]"
                                    } else {
                                        "[${seg.inputIndex}:v:0]"
                                    }
                                    val clipCrop = buildCropFilter(seg.cropRect)?.let { "$it," }.orEmpty()
                                    val speedSetpts = if (seg.playbackSpeed == 1f) "" else "setpts=PTS/${seg.playbackSpeed},"
                                    append("${videoInput}trim=start=$startSec:end=$endSec,setpts=PTS-STARTPTS,${speedSetpts}${clipCrop}${normalizeVideo}[v0_$i];")
                                }
                                if (hasOrigAudio) {
                                    val inputHasAudio = if (seg.inputIndex == 0) {
                                        audioStream != null
                                    } else {
                                        extraAnalyses[seg.inputIndex - 1].streams.any { it.type == MediaStreamType.AUDIO }
                                    }
                                    if (inputHasAudio) {
                                        val audioInput = if (seg.inputIndex == 0) {
                                            "[0:${checkNotNull(audioStream).index}]"
                                        } else {
                                            "[${seg.inputIndex}:a:0]"
                                        }
                                        val clipAtempo = buildAtempoFilter(seg.playbackSpeed)?.let { "$it," }.orEmpty()
                                        append("${audioInput}atrim=start=$startSec:end=$endSec,$normalizeAudio,$clipAtempo,asetpts=PTS-STARTPTS[a0_$i];")
                                    } else {
                                        append("anullsrc=r=48000:cl=stereo,atrim=duration=${seconds(seg.outputDurationMs)},asetpts=PTS-STARTPTS[a0_$i];")
                                    }
                                }
                            }

                            val totalConcatClips = sourceSegments.size

                            if (totalConcatClips > 1) {
                                val minSegDurMs = sourceSegments.minOf { it.outputDurationMs }
                                val canCrossfade = request.mergeTransition == MergeTransition.CROSSFADE &&
                                    minSegDurMs >= 600L
                                if (canCrossfade) {
                                    val fadeMs = request.transitionDurationMs.coerceIn(200L, minSegDurMs / 2L)
                                    val fadeSec = String.format(Locale.ROOT, "%.3f", fadeMs / 1_000.0)
                                    if (hasMainVideo) {
                                        var prevLabel = "[v0_0]"
                                        var runningDurMs = sourceSegments[0].outputDurationMs
                                        for (i in 1 until totalConcatClips) {
                                            val offsetMs = (runningDurMs - fadeMs).coerceAtLeast(100L)
                                            val offsetSec = String.format(Locale.ROOT, "%.3f", offsetMs / 1_000.0)
                                            val outLabel = if (i == totalConcatClips - 1) "[vconcat]" else "[vx$i]"
                                            append("${prevLabel}[v0_$i]xfade=transition=fade:duration=$fadeSec:offset=$offsetSec$outLabel;")
                                            prevLabel = outLabel
                                            runningDurMs = offsetMs + sourceSegments[i].outputDurationMs
                                        }
                                        finalVLabel = "[vconcat]"
                                    }
                                    if (hasOrigAudio) {
                                        var prevLabel = "[a0_0]"
                                        for (i in 1 until totalConcatClips) {
                                            val outLabel = if (i == totalConcatClips - 1) "[aconcat]" else "[ax$i]"
                                            append("${prevLabel}[a0_$i]acrossfade=d=$fadeSec:c1=tri:c2=tri$outLabel;")
                                            prevLabel = outLabel
                                        }
                                        finalALabel = "[aconcat]"
                                    }
                                } else {
                                    sourceSegments.indices.forEach { i ->
                                        if (hasMainVideo) append("[v0_$i]")
                                        if (hasOrigAudio) append("[a0_$i]")
                                    }
                                    val vFlag = if (hasMainVideo) 1 else 0
                                    val aFlag = if (hasOrigAudio) 1 else 0
                                    if (hasMainVideo && hasOrigAudio) {
                                        append("concat=n=$totalConcatClips:v=$vFlag:a=$aFlag[vconcat][aconcat];")
                                        finalVLabel = "[vconcat]"
                                        finalALabel = "[aconcat]"
                                    } else if (hasMainVideo) {
                                        append("concat=n=$totalConcatClips:v=1:a=0[vconcat];")
                                        finalVLabel = "[vconcat]"
                                    } else if (hasOrigAudio) {
                                        append("concat=n=$totalConcatClips:v=0:a=1[aconcat];")
                                        finalALabel = "[aconcat]"
                                    }
                                }
                            } else {
                                if (hasMainVideo) finalVLabel = "[v0_0]"
                                if (hasOrigAudio) finalALabel = "[a0_0]"
                            }

                            if (hasMainVideo) {
                                if (vFilterOps.isNotBlank()) {
                                    append("${finalVLabel}${vFilterOps}[vout];")
                                    finalVLabel = "[vout]"
                                }
                                resolvedOverlays.forEachIndexed { idx, resolved ->
                                    val ov = resolved.item
                                    val inIdx = firstOverlayInputIndex + idx
                                    val ovLabel = "[ov_$idx]"
                                    val prepOps = buildList {
                                        if (resolved.scaleWidthPx != null) {
                                            add("scale=${resolved.scaleWidthPx}:-2:flags=lanczos")
                                        }
                                        if (ov.opacity < 0.99f) {
                                            val alpha = String.format(Locale.ROOT, "%.3f", ov.opacity.coerceIn(0.05f, 1.0f))
                                            add("format=rgba,colorchannelmixer=aa=$alpha")
                                        }
                                    }
                                    val sourceLabel = if (prepOps.isNotEmpty()) {
                                        append("[$inIdx:v]${prepOps.joinToString(",")}$ovLabel;")
                                        ovLabel
                                    } else {
                                        "[$inIdx:v]"
                                    }
                                    val cx = String.format(Locale.ROOT, "%.4f", ov.centerXFrac.coerceIn(0.0f, 1.0f))
                                    val cy = String.format(Locale.ROOT, "%.4f", ov.centerYFrac.coerceIn(0.0f, 1.0f))
                                    val startSec = seconds(ov.startMs.coerceAtLeast(0L))
                                    val endSec = seconds(ov.effectiveEndMs(targetProgressDurationMs).coerceAtLeast(ov.startMs + 50L))
                                    val outLabel = "[vov_$idx]"
                                    append("${finalVLabel}${sourceLabel}overlay=x='main_w*$cx-overlay_w/2':y='main_h*$cy-overlay_h/2':eof_action=repeat:enable='between(t,$startSec,$endSec)'$outLabel;")
                                    finalVLabel = outLabel
                                }
                            }

                            if (hasMainVideo && isGif) {
                                val gifScale = if (request.resolutionPreset == ResolutionPreset.ORIGINAL) "min(480,iw)" else "min(${request.resolutionPreset.maxHeight ?: 480},iw)"
                                append("${finalVLabel}fps=12,scale=$gifScale:-1:flags=lanczos,split[gif0][gif1];[gif0]palettegen=stats_mode=diff[gifp];[gif1][gifp]paletteuse=dither=bayer:bayer_scale=3[vgif];")
                                finalVLabel = "[vgif]"
                            }

                            if (hasOrigAudio) {
                                if (aFilterOps.isNotBlank()) {
                                    append("${finalALabel}${aFilterOps}[aorig_filt];")
                                    finalALabel = "[aorig_filt]"
                                }
                            }

                            if (hasAudioInputs) {
                                val segmentLabels = audioTracks.mapIndexedNotNull { index, track ->
                                    val sourceDuration = (track.sourceEndMs - track.sourceStartMs).coerceAtLeast(0L)
                                    val remaining = targetProgressDurationMs - track.timelineStartMs
                                    val duration = minOf(sourceDuration, remaining)
                                    if (duration <= 0L) return@mapIndexedNotNull null
                                    val label = "[aext_$index]"
                                    val delay = track.timelineStartMs.coerceAtLeast(0L)
                                    val durationSec = duration / 1_000.0
                                    val fadeIn = track.fadeInSeconds.coerceIn(0f, durationSec.toFloat() / 2f)
                                    val fadeOut = track.fadeOutSeconds.coerceIn(0f, durationSec.toFloat() / 2f)
                                    val segFadeOps = buildList {
                                        if (fadeIn > 0f) add("afade=t=in:st=0:d=${String.format(Locale.ROOT, "%.2f", fadeIn)}")
                                        if (fadeOut > 0f) {
                                            val st = (durationSec - fadeOut).coerceAtLeast(0.0)
                                            add("afade=t=out:st=${String.format(Locale.ROOT, "%.3f", st)}:d=${String.format(Locale.ROOT, "%.2f", fadeOut)}")
                                        }
                                    }.joinToString(",").let { if (it.isNotBlank()) ",$it" else "" }
                                    append("[${firstAudioInputIndex + index}:a]atrim=start=${seconds(track.sourceStartMs)}:duration=${seconds(duration)},")
                                    append("asetpts=PTS-STARTPTS$segFadeOps,adelay=${delay}:all=1,volume=${track.volumeRatio.coerceIn(0f, 2f)}$label;")
                                    label
                                }
                                val mixInputs = buildList {
                                    if (hasOrigAudio && !replaceOriginalAudio) add(finalALabel)
                                    addAll(segmentLabels)
                                }
                                if (mixInputs.isNotEmpty()) {
                                    if (mixInputs.size == 1) {
                                        append("${mixInputs.single()}apad,atrim=duration=${seconds(targetProgressDurationMs)}[asingle];")
                                        finalALabel = "[asingle]"
                                    } else {
                                        mixInputs.forEach(::append)
                                        append("amix=inputs=${mixInputs.size}:duration=longest:dropout_transition=2,apad,atrim=duration=${seconds(targetProgressDurationMs)}[amixout];")
                                        finalALabel = "[amixout]"
                                    }
                                } else {
                                    append("anullsrc=r=48000:cl=stereo,atrim=duration=${seconds(targetProgressDurationMs)},asetpts=PTS-STARTPTS[asilence];")
                                    finalALabel = "[asilence]"
                                }
                            }
                        }

                        addAll(listOf("-filter_complex", filterComplex))

                        if (hasVideo && !isAudioOnly) {
                            addAll(listOf("-map", finalVLabel))
                            if (!isGif) {
                                val targetBitrateBps = request.targetSizeMb?.takeIf { it > 0 }?.let { mb ->
                                    computeTargetVideoBitrateBps(mb, targetProgressDurationMs)
                                }
                                addAll(videoEncoderArgs(request.outputContainer, request.resolutionPreset, targetBitrateBps))
                            }
                        } else if (isAudioOnly && artworkInputIndex != null) {
                            appendArtworkMuxArgs(this, artworkInputIndex, request.outputContainer)
                        } else if (isAudioOnly) {
                            add("-vn")
                        }

                        if (!isGif && (hasAnyAudio || hasAudioInputs)) {
                            addAll(listOf("-map", finalALabel))
                            addAll(audioEncoderArgs(request.outputContainer))
                        } else {
                            add("-an")
                        }
                        if (!isGif) addAll(listOf("-map_metadata", "0"))
                        if (!isGif) {
                            request.metadataOverrides.forEach { (key, value) ->
                                val clean = value.trim()
                                if (clean.isNotEmpty()) addAll(listOf("-metadata", "$key=$clean"))
                            }
                        }
                        if (!isGif) addAll(listOf("-avoid_negative_ts", "make_zero"))
                    }

                    if (request.outputContainer in setOf(OutputContainer.MP4, OutputContainer.MOV, OutputContainer.M4A)) {
                        addAll(listOf("-movflags", "+faststart"))
                    }
                    addAll(listOf("-f", request.outputContainer.ffmpegFormat, stagedOutput.absolutePath))
                }.toTypedArray()

                runFfmpegCommand(args) { processedMs, speed ->
                    val fraction = (processedMs.toFloat() / targetProgressDurationMs).coerceIn(0f, 1f)
                    trySend(ExportEvent.Progress(fraction, processedMs, speed))
                }
            }
            check(stagedOutput.isFile && stagedOutput.length() > 0L) { "FFmpeg created an empty output file" }
            if (!isGif) {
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
            }
            val destinationUri = Uri.parse(request.outputUri)
            publishStagedOutput(stagedOutput, destinationUri)
            if (!isGif) {
                val expectedStreamType = if (isAudioOnly) MediaStreamType.AUDIO else MediaStreamType.VIDEO
                val publishedAnalysis = inspect(destinationUri)
                check(publishedAnalysis.streams.any { it.type == expectedStreamType }) {
                    "The destination did not retain a playable ${expectedStreamType.name.lowercase()} stream"
                }
            }
            trySend(ExportEvent.Completed)
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            trySend(ExportEvent.Failed(error.message ?: "Export failed"))
        } finally {
            runCatching { stagedOutput.delete() }
            runCatching { artworkFile?.delete() }
            tempOverlayFiles.forEach { runCatching { it.delete() } }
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
        stagedOutput: File,
        artworkFile: File?,
        metadataTags: Map<String, String>,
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
                val inputParam = inputParameter(Uri.parse(request.inputUri))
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
                if (isAudioOnly && artworkFile != null) {
                    addAll(listOf("-i", artworkFile.absolutePath))
                    addAll(listOf("-map", "0:a", "-c:a", "copy"))
                    appendArtworkMuxArgs(this, 1, request.outputContainer)
                } else {
                    addAll(listOf("-map", "0", "-c", "copy"))
                }
                addAll(listOf("-map_metadata", "0"))
                metadataTags.forEach { (key, value) ->
                    addAll(listOf("-metadata", "$key=$value"))
                }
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

    /** Maps a standalone cover-art image input into MP3/M4A as an attached_pic stream. */
    private fun appendArtworkMuxArgs(
        args: MutableList<String>,
        artworkInputIndex: Int,
        container: OutputContainer
    ) {
        args.addAll(listOf("-map", "$artworkInputIndex:0"))
        args.addAll(listOf("-c:v", "copy"))
        args.addAll(listOf("-disposition:v:0", "attached_pic"))
        if (container == OutputContainer.MP3) {
            args.addAll(
                listOf(
                    "-id3v2_version", "3",
                    "-metadata:s:v", "title=Album cover",
                    "-metadata:s:v", "comment=Cover (front)"
                )
            )
        }
    }

    /** Extracts embedded JPEG/PNG album artwork to a temp cache file, falling back to FFmpeg if needed. */
    private suspend fun extractEmbeddedArtworkFile(
        sourceUri: Uri,
        sourceAnalysis: MediaAnalysis
    ): File? = withContext(Dispatchers.IO) {
        val retriever = android.media.MediaMetadataRetriever()
        val embeddedBytes = try {
            retriever.setDataSource(appContext, sourceUri)
            retriever.embeddedPicture
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
        if (embeddedBytes != null && embeddedBytes.isNotEmpty()) {
            val ext = detectArtworkExtension(embeddedBytes)
            if (ext != null) {
                val outFile = File(appContext.cacheDir, "cutit_artwork_${UUID.randomUUID()}.$ext")
                return@withContext runCatching {
                    outFile.writeBytes(embeddedBytes)
                    outFile.takeIf { it.isFile && it.length() > 0L }
                }.getOrElse {
                    outFile.delete()
                    null
                }
            }
        }

        val artStream = sourceAnalysis.streams.firstOrNull { it.isAttachedPicture } ?: return@withContext null
        val fallbackExt = when (artStream.codec.lowercase(Locale.ROOT)) {
            "png" -> "png"
            "mjpeg", "jpeg", "jpg" -> "jpg"
            else -> return@withContext null
        }
        val input = runCatching { inputParameter(sourceUri) }.getOrNull()?.takeIf(String::isNotBlank)
            ?: return@withContext null
        val outFile = File(appContext.cacheDir, "cutit_artwork_${UUID.randomUUID()}.$fallbackExt")
        return@withContext try {
            runFfmpegCommand(
                arrayOf(
                    "-hide_banner", "-nostdin", "-y",
                    "-i", input,
                    "-map", "0:${artStream.index}",
                    "-c:v", "copy",
                    "-frames:v", "1",
                    outFile.absolutePath
                )
            ) { _, _ -> }
            if (outFile.isFile && outFile.length() > 0L) outFile else {
                outFile.delete()
                null
            }
        } catch (_: Exception) {
            outFile.delete()
            null
        }
    }

    private fun detectArtworkExtension(bytes: ByteArray): String? = when {
        bytes.size >= 4 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte() -> "png"
        bytes.size >= 3 &&
            bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xD8.toByte() &&
            bytes[2] == 0xFF.toByte() -> "jpg"
        else -> null
    }

    /** Reads standard audio tags so multi-segment concat exports keep source metadata intact. */
    private suspend fun readAudioMetadataTags(sourceUri: Uri): Map<String, String> = withContext(Dispatchers.IO) {
        val retriever = android.media.MediaMetadataRetriever()
        try {
            retriever.setDataSource(appContext, sourceUri)
            val fields = listOf(
                android.media.MediaMetadataRetriever.METADATA_KEY_TITLE to "title",
                android.media.MediaMetadataRetriever.METADATA_KEY_ARTIST to "artist",
                android.media.MediaMetadataRetriever.METADATA_KEY_ALBUM to "album",
                android.media.MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST to "album_artist",
                android.media.MediaMetadataRetriever.METADATA_KEY_GENRE to "genre",
                android.media.MediaMetadataRetriever.METADATA_KEY_YEAR to "date",
                android.media.MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER to "track",
                android.media.MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER to "disc",
                android.media.MediaMetadataRetriever.METADATA_KEY_COMPOSER to "composer"
            )
            buildMap {
                fields.forEach { (key, ffmpegTag) ->
                    val value = retriever.extractMetadata(key)?.trim()
                    if (!value.isNullOrEmpty()) put(ffmpegTag, value)
                }
            }
        } catch (_: Exception) {
            emptyMap()
        } finally {
            runCatching { retriever.release() }
        }
    }

    /** Returns the primary clip's display dimensions, rounded down to encoder-safe even values. */
    private fun readDisplayVideoSize(sourceUri: Uri): Pair<Int, Int> {
        val retriever = android.media.MediaMetadataRetriever()
        return try {
            retriever.setDataSource(appContext, sourceUri)
            var width = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 1280
            var height = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 720
            val rotation = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull()?.mod(360) ?: 0
            if (rotation == 90 || rotation == 270) {
                val oldWidth = width
                width = height
                height = oldWidth
            }
            fun even(value: Int) = (value.coerceAtLeast(2) / 2) * 2
            even(width) to even(height)
        } catch (_: Exception) {
            1280 to 720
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
                    // The final "frames left in queue" line is often just encoder cleanup after
                    // an earlier filter/decoder error. Preserve enough output to expose the cause.
                    val outputTail = completed.output
                        ?.lineSequence()
                        ?.filter(String::isNotBlank)
                        ?.toList()
                        ?.takeLast(24)
                        ?.joinToString("\n")
                    val stackTail = completed.failStackTrace
                        ?.lineSequence()
                        ?.filter(String::isNotBlank)
                        ?.toList()
                        ?.takeLast(8)
                        ?.joinToString("\n")
                    val message = listOfNotNull(outputTail, stackTail)
                        .filter(String::isNotBlank)
                        .joinToString("\n")
                        .takeLast(MAX_FFMPEG_ERROR_CHARS)
                        .ifBlank { "FFmpeg export failed (code ${completed.returnCode})" }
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

    private fun buildCropFilter(cropRect: CropRect?): String? {
        if (cropRect == null || cropRect.isDefault) return null
        val w = String.format(Locale.ROOT, "%.4f", cropRect.widthFrac)
        val h = String.format(Locale.ROOT, "%.4f", cropRect.heightFrac)
        val x = String.format(Locale.ROOT, "%.4f", cropRect.leftFrac)
        val y = String.format(Locale.ROOT, "%.4f", cropRect.topFrac)
        return "crop=trunc(iw*$w/2)*2:trunc(ih*$h/2)*2:trunc(iw*$x/2)*2:trunc(ih*$y/2)*2"
    }

    private fun buildSpeedVideoFilter(speed: Float): String? {
        if (speed == 1.0f || speed <= 0f) return null
        val setpts = 1.0f / speed
        return String.format(Locale.ROOT, "setpts=%.4f*PTS", setpts)
    }

    private fun buildAtempoFilter(speed: Float): String? {
        if (speed == 1.0f || speed <= 0f) return null
        var s = speed
        val filters = mutableListOf<String>()
        while (s < 0.499f) {
            filters.add("atempo=0.5")
            s /= 0.5f
        }
        while (s > 2.001f) {
            filters.add("atempo=2.0")
            s /= 2.0f
        }
        filters.add(String.format(Locale.ROOT, "atempo=%.4f", s))
        return filters.joinToString(",")
    }

    private fun buildCanvasBlurFilter(aspectRatio: CanvasAspectRatio): String? {
        val ratio = aspectRatio.ratio ?: return null
        val rStr = String.format(Locale.ROOT, "%.4f", ratio)
        return "split[fg][bg];[bg]scale=w='max(iw,ih*$rStr)':h='max(ih,iw/$rStr)':force_original_aspect_ratio=increase,crop='max(iw,ih*$rStr)':'max(ih,iw/$rStr)',boxblur=30:5[blurred];[fg]scale=w='if(gt(a,$rStr),max(iw,ih*$rStr),ih*$rStr)':h='if(gt(a,$rStr),iw/$rStr,max(ih,iw/$rStr))':force_original_aspect_ratio=decrease[scaled_fg];[blurred][scaled_fg]overlay=(W-w)/2:(H-h)/2"
    }

    private fun buildVideoFilterChain(
        rotationDegrees: Int,
        resolutionPreset: ResolutionPreset,
        cropRect: CropRect? = null,
        playbackSpeed: Float = 1.0f,
        isReversed: Boolean = false,
        canvasAspectRatio: CanvasAspectRatio = CanvasAspectRatio.ORIGINAL,
        adjustments: VideoAdjustments = VideoAdjustments()
    ): String {
        val filters = buildList {
            buildCropFilter(cropRect)?.let { add(it) }
            if (isReversed) {
                add("reverse")
                add("setpts=PTS-STARTPTS")
            }
            buildSpeedVideoFilter(playbackSpeed)?.let { add(it) }
            when (rotationDegrees.mod(360)) {
                90 -> add("transpose=1")
                180 -> add("transpose=2,transpose=2")
                270 -> add("transpose=2")
            }
            if (adjustments.flipHorizontal) add("hflip")
            if (adjustments.flipVertical) add("vflip")
            if (kotlin.math.abs(adjustments.brightness) >= 0.005f ||
                kotlin.math.abs(adjustments.contrast - 1f) >= 0.005f ||
                kotlin.math.abs(adjustments.saturation - 1f) >= 0.005f
            ) {
                add(
                    String.format(
                        Locale.ROOT,
                        "eq=brightness=%.3f:contrast=%.3f:saturation=%.3f",
                        adjustments.brightness.coerceIn(-0.5f, 0.5f),
                        adjustments.contrast.coerceIn(0.5f, 2.0f),
                        adjustments.saturation.coerceIn(0.0f, 2.0f)
                    )
                )
            }
            resolutionPreset.maxHeight?.let { maxH ->
                add("scale=-2:'min($maxH,ih)'")
            }
            buildCanvasBlurFilter(canvasAspectRatio)?.let { add(it) }
        }
        return filters.joinToString(",")
    }

    private fun buildAudioFilterChain(request: ExportRequest, durationMs: Long): String {
        return buildList {
            if (request.isReversed) {
                add("areverse")
                add("asetpts=PTS-STARTPTS")
            }
            buildAtempoFilter(request.playbackSpeed)?.let { add(it) }
            if (request.fadeInSeconds > 0f) {
                add("afade=t=in:ss=0:d=${request.fadeInSeconds}")
            }
            if (request.fadeOutSeconds > 0f) {
                val totalSec = (durationMs / 1000.0)
                val fadeOutStart = (totalSec - request.fadeOutSeconds).coerceAtLeast(0.0)
                add("afade=t=out:st=${String.format(Locale.ROOT, "%.3f", fadeOutStart)}:d=${request.fadeOutSeconds}")
            }
            if (request.volumeBoostRatio != 1.0f && request.volumeBoostRatio >= 0f) {
                add("volume=${request.volumeBoostRatio}")
            }
            if (request.normalizeAudio) {
                add("loudnorm=I=-16:TP=-1.5:LRA=11")
            }
        }.joinToString(",")
    }

    /** Encoders supplied by the LGPL `ffmpeg-kit-full` artifact with resolution-aware or target-size bitrates. */
    private fun videoEncoderArgs(
        container: OutputContainer,
        resolutionPreset: ResolutionPreset,
        targetBitrateBps: Long? = null
    ): List<String> = when (container) {
        OutputContainer.MP4, OutputContainer.MOV, OutputContainer.MKV -> {
            val bitrate = targetBitrateBps?.let { "${(it / 1_000L).coerceAtLeast(200L)}k" } ?: resolutionPreset.targetBitrate
            listOf(
                "-c:v", "libopenh264",
                "-b:v", bitrate,
                // Regular IDR/keyframes keep merged exports seekable in Android players.
                "-g", "60",
                "-profile:v", "constrained_baseline",
                "-pix_fmt", "yuv420p"
            )
        }
        OutputContainer.WEBM -> {
            val bitrate = targetBitrateBps?.let { "${(it / 1_000L).coerceAtLeast(200L)}k" } ?: when (resolutionPreset) {
                ResolutionPreset.P480 -> "1M"
                ResolutionPreset.P720 -> "2M"
                ResolutionPreset.P1080 -> "4M"
                ResolutionPreset.ORIGINAL -> "4M"
            }
            listOf(
                "-c:v", "libvpx-vp9",
                "-b:v", bitrate,
                "-deadline", "realtime",
                "-cpu-used", "6",
                "-pix_fmt", "yuv420p"
            )
        }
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
        OutputContainer.GIF -> emptyList()
    }

    private fun seconds(milliseconds: Long): String =
        String.format(Locale.ROOT, "%.3f", milliseconds / 1_000.0)

    private fun computePostFilterVideoSize(
        baseWidth: Int,
        baseHeight: Int,
        rotationDegrees: Int,
        cropRect: CropRect?,
        resolutionPreset: ResolutionPreset,
        canvasAspectRatio: CanvasAspectRatio
    ): Pair<Int, Int> {
        var w = baseWidth.coerceAtLeast(2)
        var h = baseHeight.coerceAtLeast(2)
        if (cropRect != null && !cropRect.isDefault) {
            w = (w * cropRect.widthFrac).toInt().coerceAtLeast(2)
            h = (h * cropRect.heightFrac).toInt().coerceAtLeast(2)
        }
        val normRot = rotationDegrees.mod(360)
        if (normRot == 90 || normRot == 270) {
            val tmp = w; w = h; h = tmp
        }
        val maxH = resolutionPreset.maxHeight
        if (maxH != null && h > maxH) {
            val scale = maxH.toDouble() / h.toDouble()
            w = (w * scale).toInt().coerceAtLeast(2)
            h = maxH
        }
        val canvasRatio = canvasAspectRatio.ratio
        if (canvasRatio != null && canvasRatio > 0f) {
            val newW = maxOf(w, (h * canvasRatio).toInt())
            val newH = maxOf(h, (w / canvasRatio).toInt())
            w = newW
            h = newH
        }
        fun even(value: Int) = (value.coerceAtLeast(2) / 2) * 2
        return even(w) to even(h)
    }

    private suspend fun resolveOverlayInput(
        item: MediaOverlayItem,
        videoWidth: Int,
        videoHeight: Int,
        tempFiles: MutableList<File>
    ): ResolvedOverlay? = withContext(Dispatchers.IO) {
        when (item.type) {
            OverlayType.IMAGE -> {
                val rawUri = item.imageUri ?: return@withContext null
                val localFile = when {
                    rawUri.startsWith("/") -> File(rawUri).takeIf { it.isFile && it.length() > 0L }
                    rawUri.startsWith("file://") -> Uri.parse(rawUri).path?.let(::File)?.takeIf { it.isFile && it.length() > 0L }
                    else -> {
                        val ext = when (appContext.contentResolver.getType(Uri.parse(rawUri))?.lowercase()) {
                            "image/png" -> "png"
                            "image/webp" -> "webp"
                            else -> "jpg"
                        }
                        val temp = File(appContext.cacheDir, "cutit_img_ov_${UUID.randomUUID()}.$ext")
                        runCatching {
                            appContext.contentResolver.openInputStream(Uri.parse(rawUri))?.use { input ->
                                temp.outputStream().use { out -> input.copyTo(out) }
                            }
                            temp.takeIf { it.isFile && it.length() > 0L }?.also { tempFiles.add(it) }
                        }.getOrElse {
                            temp.delete()
                            null
                        }
                    }
                } ?: return@withContext null
                val scaledWidth = (videoWidth * item.widthFrac.coerceIn(0.06f, 0.90f)).toInt()
                    .coerceIn(24, videoWidth.coerceAtLeast(24))
                val evenWidth = (scaledWidth / 2) * 2
                ResolvedOverlay(item = item, inputPath = localFile.absolutePath, scaleWidthPx = evenWidth.coerceAtLeast(2))
            }
            OverlayType.TEXT -> {
                val pngFile = renderTextOverlayToPng(item, videoWidth, videoHeight) ?: return@withContext null
                tempFiles.add(pngFile)
                ResolvedOverlay(item = item, inputPath = pngFile.absolutePath, scaleWidthPx = null)
            }
        }
    }

    private fun renderTextOverlayToPng(
        item: MediaOverlayItem,
        videoWidth: Int,
        videoHeight: Int
    ): File? {
        val text = item.text.trim()
        if (text.isEmpty()) return null
        return runCatching {
            val fontSizePx = (videoWidth * item.widthFrac.coerceIn(0.06f, 0.90f) * 0.22f)
                .coerceIn(18f, (videoHeight * 0.35f).coerceAtLeast(24f))
            val textPaint = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = item.textColorHex.toInt()
                textSize = fontSizePx
                typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
                if (item.textStyle == OverlayTextStyle.SHADOW) {
                    setShadowLayer(fontSizePx * 0.14f, 0f, fontSizePx * 0.05f, android.graphics.Color.argb(210, 0, 0, 0))
                }
            }
            val maxLineWidth = (videoWidth * 0.86f).toInt().coerceAtLeast(100)
            val lines = text.split('\n')
            val measuredMax = lines.maxOfOrNull { line -> textPaint.measureText(line) } ?: fontSizePx
            val layoutWidth = kotlin.math.ceil(measuredMax.toDouble()).toInt().coerceIn(1, maxLineWidth)

            val layout = android.text.StaticLayout.Builder
                .obtain(text, 0, text.length, textPaint, layoutWidth)
                .setAlignment(android.text.Layout.Alignment.ALIGN_CENTER)
                .setIncludePad(true)
                .build()

            val padX = when (item.textStyle) {
                OverlayTextStyle.BOXED -> (fontSizePx * 0.44f).toInt()
                OverlayTextStyle.SHADOW -> (fontSizePx * 0.24f).toInt()
                OverlayTextStyle.CLEAN -> (fontSizePx * 0.12f).toInt()
            }.coerceAtLeast(8)
            val padY = when (item.textStyle) {
                OverlayTextStyle.BOXED -> (fontSizePx * 0.24f).toInt()
                OverlayTextStyle.SHADOW -> (fontSizePx * 0.20f).toInt()
                OverlayTextStyle.CLEAN -> (fontSizePx * 0.10f).toInt()
            }.coerceAtLeast(6)

            val bitmapW = (layout.width + padX * 2).coerceIn(2, maxOf(2, videoWidth * 2))
            val bitmapH = (layout.height + padY * 2).coerceIn(2, maxOf(2, videoHeight * 2))
            val bitmap = android.graphics.Bitmap.createBitmap(bitmapW, bitmapH, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)

            if (item.textStyle == OverlayTextStyle.BOXED) {
                val r = android.graphics.Color.red(textPaint.color)
                val g = android.graphics.Color.green(textPaint.color)
                val b = android.graphics.Color.blue(textPaint.color)
                val lum = (0.299 * r + 0.587 * g + 0.114 * b)
                val bgPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (lum < 100.0) {
                        android.graphics.Color.argb(205, 255, 255, 255)
                    } else {
                        android.graphics.Color.argb(190, 18, 18, 22)
                    }
                }
                val radius = fontSizePx * 0.26f
                canvas.drawRoundRect(
                    android.graphics.RectF(0f, 0f, bitmapW.toFloat(), bitmapH.toFloat()),
                    radius,
                    radius,
                    bgPaint
                )
            }

            canvas.save()
            canvas.translate(padX.toFloat(), padY.toFloat())
            layout.draw(canvas)
            canvas.restore()

            val file = File(appContext.cacheDir, "cutit_text_ov_${UUID.randomUUID()}.png")
            file.outputStream().use { out ->
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
            }
            bitmap.recycle()
            file.takeIf { it.isFile && it.length() > 0L }
        }.getOrNull()
    }

    private data class ResolvedOverlay(
        val item: MediaOverlayItem,
        val inputPath: String,
        val scaleWidthPx: Int?
    )

    private data class EngineClipSegment(
        val inputIndex: Int,
        val startMs: Long,
        val endMs: Long,
        val playbackSpeed: Float = 1f,
        val cropRect: CropRect? = null,
        val outputDurationMs: Long = (endMs - startMs).coerceAtLeast(0L)
    ) {
        val durationMs: Long get() = outputDurationMs
    }

    companion object {
        private const val DURATION_TOLERANCE_MS = 1_500L
        private const val COPY_BUFFER_SIZE = 1024 * 1024
        private const val FALLBACK_CACHE_FREE_SPACE_RESERVE_BYTES = 64L * 1024L * 1024L
        private const val FALLBACK_CACHE_MAX_AGE_MS = 3L * 24L * 60L * 60L * 1_000L
        private const val MAX_FFMPEG_ERROR_CHARS = 3_000
    }
}
