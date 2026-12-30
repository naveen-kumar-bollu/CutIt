package com.cutit.videocutter.data.media

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object FrameExtractor {
    /** Extracts a full-resolution frame at [positionMs] and saves it as a PNG in Pictures/CutIt. */
    suspend fun saveFrameAsPng(
        context: Context,
        videoUri: Uri,
        positionMs: Long,
        rotationDegrees: Int = 0,
        baseName: String = "CutIt_frame"
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val retriever = MediaMetadataRetriever()
            val rawBitmap = try {
                retriever.setDataSource(context.applicationContext, videoUri)
                retriever.getFrameAtTime(
                    positionMs.coerceAtLeast(0L) * 1_000L,
                    MediaMetadataRetriever.OPTION_CLOSEST
                ) ?: retriever.getFrameAtTime(
                    positionMs.coerceAtLeast(0L) * 1_000L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                ) ?: error("Could not decode frame at this position")
            } finally {
                runCatching { retriever.release() }
            }

            val normalizedRot = rotationDegrees.mod(360)
            val finalBitmap = if (normalizedRot != 0) {
                val matrix = Matrix().apply { postRotate(normalizedRot.toFloat()) }
                Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true).also {
                    if (it !== rawBitmap) rawBitmap.recycle()
                }
            } else {
                rawBitmap
            }

            val sanitized = baseName.substringBeforeLast('.')
                .replace(Regex("[^A-Za-z0-9._-]+"), "_")
                .trim('_')
                .take(28)
                .ifBlank { "CutIt" }
            val filename = "${sanitized}_${positionMs}ms.png"

            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/CutIt/")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
            }
            val resolver = context.applicationContext.contentResolver
            val uri = resolver.insert(collection, values)
                ?: error("Could not create destination image in Pictures/CutIt")
            try {
                resolver.openOutputStream(uri)?.use { stream ->
                    check(finalBitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                        "Failed to encode frame as PNG"
                    }
                } ?: error("Could not open image output stream")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    resolver.update(uri, ContentValues().apply {
                        put(MediaStore.MediaColumns.IS_PENDING, 0)
                    }, null, null)
                }
                uri
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            } finally {
                finalBitmap.recycle()
            }
        }
    }
}
