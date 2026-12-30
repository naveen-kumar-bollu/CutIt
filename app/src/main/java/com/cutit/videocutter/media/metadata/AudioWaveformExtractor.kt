package com.cutit.videocutter.media.metadata

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.arthenica.ffmpegkit.ReturnCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume

object AudioWaveformExtractor {
    /** Produces a compact waveform array from the first audio stream; returns empty if unavailable. */
    suspend fun extractAmplitudes(context: Context, sourceUri: Uri, count: Int = 120): List<Float> =
        withContext(Dispatchers.IO) {
            val pointCount = count.coerceIn(16, 512)
            val output = File(context.cacheDir, "waveform_${UUID.randomUUID()}.png")
            try {
                val input = FFmpegKitConfig.getSafParameterForRead(context.applicationContext, sourceUri)
                if (input.isBlank()) return@withContext emptyList()
                val result = executeFfmpeg(
                    arrayOf(
                        "-v", "error", "-i", input,
                        "-filter_complex", "[0:a:0]showwavespic=s=${pointCount}x48:colors=white[wave]",
                        "-map", "[wave]", "-frames:v", "1", "-y", output.absolutePath
                    )
                )
                if (!ReturnCode.isSuccess(result) || !output.isFile || output.length() == 0L) {
                    return@withContext emptyList()
                }

                val bitmap = BitmapFactory.decodeFile(output.absolutePath)
                    ?: return@withContext emptyList()
                try {
                    val levels = List(pointCount) { x ->
                        var litPixels = 0
                        for (y in 0 until bitmap.height) {
                            val pixel = bitmap.getPixel(x.coerceAtMost(bitmap.width - 1), y)
                            if ((pixel ushr 24) > 0 && (pixel and 0x00FFFFFF) != 0) litPixels++
                        }
                        litPixels.toFloat() / bitmap.height.coerceAtLeast(1)
                    }
                    val max = levels.maxOrNull() ?: return@withContext emptyList()
                    if (max <= 0.001f) return@withContext emptyList()
                    levels.map { (it / max).coerceIn(0f, 1f) }
                } finally {
                    bitmap.recycle()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            } finally {
                output.delete()
            }
        }

    private suspend fun executeFfmpeg(arguments: Array<String>): com.arthenica.ffmpegkit.ReturnCode =
        suspendCancellableCoroutine { continuation ->
            val session = FFmpegKit.executeWithArgumentsAsync(arguments, { completed ->
                if (continuation.isActive) continuation.resume(completed.returnCode)
            })
            continuation.invokeOnCancellation { FFmpegKit.cancel(session.sessionId) }
        }
}
