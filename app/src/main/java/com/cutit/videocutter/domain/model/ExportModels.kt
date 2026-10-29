package com.cutit.videocutter.domain.model

enum class OutputContainer(val extension: String, val mimeType: String, val ffmpegFormat: String) {
    MP4("mp4", "video/mp4", "mp4"),
    MKV("mkv", "video/x-matroska", "matroska"),
    MOV("mov", "video/quicktime", "mov"),
    WEBM("webm", "video/webm", "webm")
}

enum class ExportMode { FAST_STREAM_COPY, PRECISION }
enum class MediaStreamType { VIDEO, AUDIO, SUBTITLE, OTHER }

data class MediaStream(
    val index: Int,
    val type: MediaStreamType,
    val codec: String,
    val language: String? = null,
    val title: String? = null
)

data class MediaAnalysis(
    val durationMs: Long,
    val containerNames: List<String>,
    val streams: List<MediaStream>,
    val sourceContainer: OutputContainer? = null
)

data class ExportRequest(
    val inputUri: String,
    val outputUri: String,
    val selection: TrimSelection,
    val outputContainer: OutputContainer,
    val mode: ExportMode,
    val selectedStreamIndexes: Set<Int>
)

sealed interface ExportEvent {
    data class Progress(val fraction: Float, val processedMs: Long, val speed: String?) : ExportEvent
    data object Completed : ExportEvent
    data class Failed(val message: String) : ExportEvent
}

fun MediaStream.isCopyCompatibleWith(container: OutputContainer): Boolean {
    val codecName = codec.lowercase()
    return when (type) {
        MediaStreamType.VIDEO -> when (container) {
            OutputContainer.MP4 -> codecName in setOf("h264", "hevc", "av1", "mpeg4", "mjpeg")
            OutputContainer.MKV -> codecName in setOf(
                "h264", "hevc", "av1", "mpeg4", "mjpeg", "vp8", "vp9", "mpeg1video", "mpeg2video",
                "vc1", "wmv3", "prores", "dnxhd", "rawvideo", "ffv1", "theora", "h263"
            )
            OutputContainer.MOV -> codecName in setOf("h264", "hevc", "mpeg4", "mjpeg", "prores", "dnxhd", "rawvideo")
            OutputContainer.WEBM -> codecName in setOf("vp8", "vp9", "av1")
        }
        MediaStreamType.AUDIO -> when (container) {
            OutputContainer.MP4 -> codecName in setOf("aac", "alac", "ac3", "eac3", "mp3")
            OutputContainer.MKV -> codecName in setOf(
                "aac", "ac3", "eac3", "alac", "mp3", "opus", "vorbis", "flac", "dts", "truehd",
                "pcm_s16le", "pcm_s24le", "pcm_s32le", "pcm_f32le", "wma", "amr_nb", "amr_wb"
            )
            OutputContainer.MOV -> codecName in setOf("aac", "alac", "mp3", "pcm_s16le", "pcm_s24le", "pcm_s32le")
            OutputContainer.WEBM -> codecName in setOf("opus", "vorbis")
        }
        MediaStreamType.SUBTITLE -> when (container) {
            OutputContainer.MP4, OutputContainer.MOV -> codecName in setOf("mov_text", "tx3g")
            OutputContainer.MKV -> codecName in setOf("subrip", "srt", "ass", "ssa", "webvtt", "hdmv_pgs_subtitle", "dvd_subtitle")
            OutputContainer.WEBM -> codecName == "webvtt"
        }
        MediaStreamType.OTHER -> false
    }
}
