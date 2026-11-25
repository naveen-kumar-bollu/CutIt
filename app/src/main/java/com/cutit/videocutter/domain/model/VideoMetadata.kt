package com.cutit.videocutter.domain.model

data class VideoMetadata(
    val durationMs: Long,
    val width: Int?,
    val height: Int?,
    val bitrateBitsPerSecond: Long?,
    val mimeType: String?,
    val rotationDegrees: Int,
    val displayName: String? = null,
    val fileSizeBytes: Long? = null
) {
    val displayWidth: Int? get() = if (rotationDegrees % 180 == 0) width else height
    val displayHeight: Int? get() = if (rotationDegrees % 180 == 0) height else width
}
