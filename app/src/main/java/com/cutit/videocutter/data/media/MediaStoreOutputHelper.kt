package com.cutit.videocutter.data.media

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.cutit.videocutter.domain.model.OutputContainer

/**
 * Creates one-tap MediaStore output entries directly in Videos, Pictures (GIF), or Music
 * on Android 10+ so exports show up immediately in Gallery without requiring a folder picker.
 */
object MediaStoreOutputHelper {
    val isDirectSaveSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    fun createOutputUri(
        context: Context,
        displayName: String,
        container: OutputContainer
    ): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val collection = when {
            container.isAudioOnly -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            container.isAnimatedImage -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val relativePath = when {
            container.isAudioOnly -> "${Environment.DIRECTORY_MUSIC}/"
            container.isAnimatedImage -> "${Environment.DIRECTORY_PICTURES}/$VIDEO_SUBDIRECTORY/"
            else -> "${Environment.DIRECTORY_MOVIES}/$VIDEO_SUBDIRECTORY/"
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, container.mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        return runCatching { context.contentResolver.insert(collection, values) }.getOrNull()
    }

    /** Marks a MediaStore item as ready so Gallery / Photos indexes it immediately. */
    fun markCompleted(context: Context, uri: Uri, container: OutputContainer): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || uri.authority != MediaStore.AUTHORITY) return true
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.IS_PENDING, 0)
        }
        runCatching { context.contentResolver.update(uri, values, null, null) }
        val expectedDirectory = when {
            container.isAudioOnly -> Environment.DIRECTORY_MUSIC
            container.isAnimatedImage -> "${Environment.DIRECTORY_PICTURES}/$VIDEO_SUBDIRECTORY"
            else -> "${Environment.DIRECTORY_MOVIES}/$VIDEO_SUBDIRECTORY"
        }
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns.IS_PENDING, MediaStore.MediaColumns.RELATIVE_PATH),
                null,
                null,
                null
            )?.use { cursor ->
                cursor.moveToFirst() &&
                    cursor.getInt(0) == 0 &&
                    cursor.getString(1)?.trimEnd('/') == expectedDirectory
            } == true
        }.getOrDefault(false)
    }

    private const val VIDEO_SUBDIRECTORY = "CutIt"
}
