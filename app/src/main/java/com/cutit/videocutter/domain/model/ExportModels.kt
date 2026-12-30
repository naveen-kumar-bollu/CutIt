package com.cutit.videocutter.domain.model

enum class OutputContainer(
    val extension: String,
    val mimeType: String,
    val ffmpegFormat: String,
    val isAudioOnly: Boolean = false,
    val isAnimatedImage: Boolean = false
) {
    MP4("mp4", "video/mp4", "mp4"),
    MKV("mkv", "video/x-matroska", "matroska"),
    MOV("mov", "video/quicktime", "mov"),
    WEBM("webm", "video/webm", "webm"),
    GIF("gif", "image/gif", "gif", isAnimatedImage = true),
    MP3("mp3", "audio/mpeg", "mp3", isAudioOnly = true),
    WAV("wav", "audio/x-wav", "wav", isAudioOnly = true),
    M4A("m4a", "audio/mp4", "mp4", isAudioOnly = true),
    AAC("aac", "audio/aac", "adts", isAudioOnly = true),
    OGG("ogg", "audio/ogg", "ogg", isAudioOnly = true);

    val supportsEmbeddedArtwork: Boolean
        get() = this == MP3 || this == M4A
}

enum class ExportMode { FAST_STREAM_COPY, PRECISION }

enum class TrimMode {
    /** Export only the range between IN and OUT. */
    KEEP_SELECTION,

    /** Cut out the range between IN and OUT and stitch the remaining before/after segments. */
    REMOVE_SELECTION
}

enum class ResolutionPreset(val label: String, val maxHeight: Int?, val targetBitrate: String) {
    ORIGINAL("Original", null, "6M"),
    P1080("1080p", 1080, "5M"),
    P720("720p", 720, "3M"),
    P480("480p", 480, "1500k")
}

enum class MediaStreamType { VIDEO, AUDIO, SUBTITLE, OTHER }

data class MediaStream(
    val index: Int,
    val type: MediaStreamType,
    val codec: String,
    val language: String? = null,
    val title: String? = null,
    val isAttachedPicture: Boolean = false
) {
    val isVideoTrack: Boolean
        get() = type == MediaStreamType.VIDEO && !isAttachedPicture
}

data class MediaAnalysis(
    val durationMs: Long,
    val containerNames: List<String>,
    val streams: List<MediaStream>,
    val sourceContainer: OutputContainer? = null
)

enum class CropAspectRatio(val label: String, val ratio: Float? = null) {
    FREE("Free", null),
    RATIO_1_1("1:1", 1.0f),
    RATIO_9_16("9:16", 9f / 16f),
    RATIO_16_9("16:9", 16f / 9f),
    RATIO_4_3("4:3", 4f / 3f)
}

data class CropRect(
    val leftFrac: Float = 0f,
    val topFrac: Float = 0f,
    val rightFrac: Float = 1f,
    val bottomFrac: Float = 1f,
    val preset: CropAspectRatio = CropAspectRatio.FREE
) {
    val isDefault: Boolean
        get() = leftFrac <= 0.001f && topFrac <= 0.001f && rightFrac >= 0.999f && bottomFrac >= 0.999f

    val widthFrac: Float get() = (rightFrac - leftFrac).coerceIn(0.05f, 1.0f)
    val heightFrac: Float get() = (bottomFrac - topFrac).coerceIn(0.05f, 1.0f)
}

enum class CanvasAspectRatio(val label: String, val ratio: Float? = null) {
    ORIGINAL("Original", null),
    RATIO_1_1("1:1 Square", 1.0f),
    RATIO_9_16("9:16 Portrait", 9f / 16f),
    RATIO_16_9("16:9 Landscape", 16f / 9f),
    RATIO_4_3("4:3 Standard", 4f / 3f)
}

data class VideoAdjustments(
    val brightness: Float = 0f,   // -0.5..0.5 (ffmpeg eq=brightness)
    val contrast: Float = 1f,     // 0.5..2.0  (ffmpeg eq=contrast)
    val saturation: Float = 1f,   // 0.0..2.0  (ffmpeg eq=saturation)
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false
) {
    val isDefault: Boolean
        get() = kotlin.math.abs(brightness) < 0.005f &&
            kotlin.math.abs(contrast - 1f) < 0.005f &&
            kotlin.math.abs(saturation - 1f) < 0.005f &&
            !flipHorizontal &&
            !flipVertical
}

enum class ExternalAudioMode(val label: String) {
    OVERLAY_MIX("Mix audio"),
    REPLACE_ORIGINAL("Replace")
}

data class ExternalAudioTrack(
    val uri: String,
    val displayName: String = "External Audio",
    val durationMs: Long = 0L,
    val startMs: Long = 0L,
    val endMs: Long = 0L,
    val volumeRatio: Float = 1.0f,
    val mode: ExternalAudioMode = ExternalAudioMode.OVERLAY_MIX
) {
    val trimmedDurationMs: Long
        get() = if (endMs > startMs) endMs - startMs else durationMs
}

/** One non-destructive audio region placed on the output timeline. */
data class AudioTimelineSegment(
    val id: String = java.util.UUID.randomUUID().toString(),
    val uri: String,
    val displayName: String = "Audio",
    val mediaDurationMs: Long = 0L,
    val sourceStartMs: Long = 0L,
    val sourceEndMs: Long = 0L,
    val timelineStartMs: Long = 0L,
    val volumeRatio: Float = 1f,
    val fadeInSeconds: Float = 0f,
    val fadeOutSeconds: Float = 0f,
    val mode: ExternalAudioMode = ExternalAudioMode.OVERLAY_MIX
) {
    val sourceDurationMs: Long get() = (sourceEndMs - sourceStartMs).coerceAtLeast(0L)
    val timelineEndMs: Long get() = timelineStartMs + sourceDurationMs
}

data class ExtraClipItem(
    val id: String = java.util.UUID.randomUUID().toString(),
    val uri: String,
    val displayName: String = "Clip",
    val durationMs: Long = 0L,
    val sourceStartMs: Long = 0L,
    val sourceEndMs: Long = durationMs,
    val playbackSpeed: Float = 1f,
    val cropRect: CropRect? = null
) {
    val effectiveSourceEndMs: Long get() = sourceEndMs.takeIf { it > sourceStartMs } ?: durationMs
    val editedDurationMs: Long
        get() = ((effectiveSourceEndMs - sourceStartMs).coerceAtLeast(0L) / playbackSpeed.coerceAtLeast(0.01f)).toLong()
}

data class ExportRequest(
    val inputUri: String,
    val outputUri: String,
    val selection: TrimSelection,
    val outputContainer: OutputContainer,
    val mode: ExportMode,
    val selectedStreamIndexes: Set<Int>,
    val trimMode: TrimMode = TrimMode.KEEP_SELECTION,
    val cuts: List<TrimSelection> = emptyList(),
    val rotationDegrees: Int = 0,
    val resolutionPreset: ResolutionPreset = ResolutionPreset.ORIGINAL,
    val outputDisplayName: String? = null,
    val fadeInSeconds: Float = 0f,
    val fadeOutSeconds: Float = 0f,
    val volumeBoostRatio: Float = 1.0f,
    val cropRect: CropRect? = null,
    val canvasAspectRatio: CanvasAspectRatio = CanvasAspectRatio.ORIGINAL,
    val adjustments: VideoAdjustments = VideoAdjustments(),
    val playbackSpeed: Float = 1.0f,
    val isReversed: Boolean = false,
    val externalAudio: ExternalAudioTrack? = null,
    val extraInputUris: List<String> = emptyList(),
    val exportDurationMs: Long = 0L,
    val audioSegments: List<AudioTimelineSegment> = emptyList(),
    val extraClips: List<ExtraClipItem> = emptyList(),
    val originalAudioVolumeRatio: Float = 1.0f
)

sealed interface ExportEvent {
    data class Progress(val fraction: Float, val processedMs: Long, val speed: String?) : ExportEvent
    data object Completed : ExportEvent
    data class Failed(val message: String) : ExportEvent
}

fun MediaStream.isCopyCompatibleWith(container: OutputContainer): Boolean {
    if (container.isAnimatedImage) return false
    val codecName = codec.lowercase()
    return when (type) {
        MediaStreamType.VIDEO -> when {
            isAttachedPicture && container.supportsEmbeddedArtwork ->
                codecName in setOf("mjpeg", "jpeg", "png")
            container == OutputContainer.MP4 -> codecName in setOf("h264", "hevc", "av1", "mpeg4", "mjpeg")
            container == OutputContainer.MKV -> codecName in setOf(
                "h264", "hevc", "av1", "mpeg4", "mjpeg", "vp8", "vp9", "mpeg1video", "mpeg2video",
                "vc1", "wmv3", "prores", "dnxhd", "rawvideo", "ffv1", "theora", "h263"
            )
            container == OutputContainer.MOV -> codecName in setOf("h264", "hevc", "mpeg4", "mjpeg", "prores", "dnxhd", "rawvideo")
            container == OutputContainer.WEBM -> codecName in setOf("vp8", "vp9", "av1")
            else -> false
        }
        MediaStreamType.AUDIO -> when (container) {
            OutputContainer.MP4 -> codecName in setOf("aac", "alac", "ac3", "eac3", "mp3")
            OutputContainer.MKV -> codecName in setOf(
                "aac", "ac3", "eac3", "alac", "mp3", "opus", "vorbis", "flac", "dts", "truehd",
                "pcm_s16le", "pcm_s24le", "pcm_s32le", "pcm_f32le", "wma", "amr_nb", "amr_wb"
            )
            OutputContainer.MOV -> codecName in setOf("aac", "alac", "mp3", "pcm_s16le", "pcm_s24le", "pcm_s32le")
            OutputContainer.WEBM -> codecName in setOf("opus", "vorbis")
            OutputContainer.MP3 -> codecName in setOf("mp3", "mpeg")
            OutputContainer.WAV -> codecName in setOf("pcm_s16le", "pcm_s24le", "pcm_s32le", "pcm_f32le", "pcm", "wav")
            OutputContainer.M4A -> codecName in setOf("aac", "alac", "mp3")
            OutputContainer.AAC -> codecName in setOf("aac")
            OutputContainer.OGG -> codecName in setOf("vorbis", "opus", "flac")
            OutputContainer.GIF -> false
        }
        MediaStreamType.SUBTITLE -> when (container) {
            OutputContainer.MP4, OutputContainer.MOV -> codecName in setOf("mov_text", "tx3g")
            OutputContainer.MKV -> codecName in setOf("subrip", "srt", "ass", "ssa", "webvtt", "hdmv_pgs_subtitle", "dvd_subtitle")
            OutputContainer.WEBM -> codecName == "webvtt"
            else -> false
        }
        MediaStreamType.OTHER -> false
    }
}
