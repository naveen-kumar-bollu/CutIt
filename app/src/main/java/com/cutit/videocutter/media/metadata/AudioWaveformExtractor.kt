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
    /** Produces a compact waveform image; FFmpeg's console output is never buffered in memory. */
    suspend fun extractAmplitudes(context: Context, sourceUri: Uri, count: Int = 120): List<Float> =
        withContext(Dispatchers.IO) {
            val pointCount = count.coerceIn(16, 512)
            val output = File(context.cacheDir, "waveform_${UUID.randomUUID()}.png")
            try {
                val input = FFmpegKitConfig.getSafParameterForRead(context.applicationContext, sourceUri)
                if (input.isBlank()) return@withContext defaultSyntheticWaveform(pointCount)
                val result = executeFfmpeg(
                    arrayOf(
                        "-v", "error", "-i", input,
                        "-filter_complex", "[0:a:0]showwavespic=s=${pointCount}x48:colors=white[wave]",
                        "-map", "[wave]", "-frames:v", "1", "-y", output.absolutePath
                    )
                )
                if (!ReturnCode.isSuccess(result) || !output.isFile || output.length() == 0L) {
                    return@withContext defaultSyntheticWaveform(pointCount)
                }

                val bitmap = BitmapFactory.decodeFile(output.absolutePath)
                    ?: return@withContext defaultSyntheticWaveform(pointCount)
                try {
                    val levels = List(pointCount) { x ->
                        var litPixels = 0
                        for (y in 0 until bitmap.height) {
                            if ((bitmap.getPixel(x.coerceAtMost(bitmap.width - 1), y) ushr 24) > 0 &&
                                (bitmap.getPixel(x.coerceAtMost(bitmap.width - 1), y) and 0x00FFFFFF) != 0
                            ) litPixels++
                        }
                        litPixels.toFloat() / bitmap.height.coerceAtLeast(1)
                    }
                    val max = levels.maxOrNull()?.coerceAtLeast(0.001f) ?: 1f
                    levels.map { (it / max).coerceIn(0f, 1f) }
                } finally {
                    bitmap.recycle()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                defaultSyntheticWaveform(pointCount)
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

    private fun defaultSyntheticWaveform(count: Int): List<Float> = List(count) { index ->
        val first = Math.sin(index * 0.15).toFloat()
        val second = Math.sin(index * 0.35).toFloat()
        (first * 0.4f + second * 0.3f + 0.5f).coerceIn(0.15f, 0.95f)
    }
}
