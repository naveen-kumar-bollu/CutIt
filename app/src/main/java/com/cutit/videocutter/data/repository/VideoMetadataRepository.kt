package com.cutit.videocutter.data.repository

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import com.cutit.videocutter.domain.model.VideoMetadata
import com.cutit.videocutter.media.metadata.VideoThumbnail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface VideoMetadataRepository {
    suspend fun inspect(uri: Uri): VideoMetadata
    suspend fun loadThumbnails(
        uri: Uri,
        metadata: VideoMetadata,
        startMs: Long = 0L,
        endMs: Long = metadata.durationMs,
        count: Int = 8
    ): List<VideoThumbnail>
}

class DefaultVideoMetadataRepository(context: Context) : VideoMetadataRepository {
    private val appContext = context.applicationContext

    override suspend fun inspect(uri: Uri): VideoMetadata = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(appContext, uri)
            VideoMetadata(
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L,
                width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull(),
                height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull(),
                bitrateBitsPerSecond = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull(),
                mimeType = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE),
                rotationDegrees = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull()?.mod(360) ?: 0
            )
        } finally {
            retriever.release()
        }
    }

    override suspend fun loadThumbnails(
        uri: Uri,
        metadata: VideoMetadata,
        startMs: Long,
        endMs: Long,
        count: Int
    ): List<VideoThumbnail> =
        withContext(Dispatchers.IO) {
            if (metadata.durationMs <= 0L || count <= 0) return@withContext emptyList()
            val rangeStart = startMs.coerceIn(0L, metadata.durationMs)
            if (rangeStart >= metadata.durationMs) return@withContext emptyList()
            val rangeEnd = endMs.coerceIn(rangeStart + 1L, metadata.durationMs)
            val rangeDuration = (rangeEnd - rangeStart).coerceAtLeast(1L)
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(appContext, uri)
                val displayWidth = metadata.displayWidth?.coerceAtLeast(1) ?: 16
                val displayHeight = metadata.displayHeight?.coerceAtLeast(1) ?: 9
                val targetWidth = if (displayWidth >= displayHeight) 192 else 108
                val targetHeight = (targetWidth.toFloat() * displayHeight / displayWidth).toInt().coerceAtLeast(1)
                buildList {
                    repeat(count) { index ->
                        val timeMs = (rangeStart + ((index + 0.5) * rangeDuration / count).toLong())
                            .coerceIn(rangeStart, (rangeEnd - 1L).coerceAtLeast(rangeStart))
                        val frame = extractScaledFrame(retriever, timeMs * 1_000L, targetWidth, targetHeight)
                        if (frame != null) add(VideoThumbnail(timeMs, frame))
                    }
                }
            } finally {
                retriever.release()
            }
        }

    private fun extractScaledFrame(
        retriever: MediaMetadataRetriever,
        timeUs: Long,
        width: Int,
        height: Int
    ): android.graphics.Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            return retriever.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, width, height)
        }
        val original = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return null
        if (original.width <= width && original.height <= height) return original
        val ratio = minOf(width.toFloat() / original.width, height.toFloat() / original.height)
        val scaled = android.graphics.Bitmap.createScaledBitmap(
            original,
            (original.width * ratio).toInt().coerceAtLeast(1),
            (original.height * ratio).toInt().coerceAtLeast(1),
            true
        )
        if (scaled !== original) original.recycle()
        return scaled
    }
}
