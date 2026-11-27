package com.cutit.videocutter.domain.model

data class VideoMetadata(
    val durationMs: Long,
    val width: Int?,
    val height: Int?,
    val bitrateBitsPerSecond: Long?,
    val mimeType: String?,
    val rotationDegrees: Int,
    val displayName: String? = null,
    val fileSizeBytes: Long? = null,
    val title: String? = null,
    val artist: String? = null,
    val artworkBitmap: android.graphics.Bitmap? = null
) {
    val displayWidth: Int? get() = if (rotationDegrees % 180 == 0) width else height
    val displayHeight: Int? get() = if (rotationDegrees % 180 == 0) height else width
    val isAudioOnly: Boolean get() = (width == null || height == null || width <= 0 || height <= 0) || mimeType?.startsWith("audio/") == true
}
