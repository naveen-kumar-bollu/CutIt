package com.cutit.videocutter.data.media

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast

enum class RingtoneTarget(val type: Int, val label: String) {
    RINGTONE(RingtoneManager.TYPE_RINGTONE, "Ringtone"),
    NOTIFICATION(RingtoneManager.TYPE_NOTIFICATION, "Notification Sound"),
    ALARM(RingtoneManager.TYPE_ALARM, "Alarm Tone")
}

object RingtoneHelper {
    fun canWriteSettings(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.System.canWrite(context)
        } else {
            true
        }
    }

    fun requestWriteSettingsPermission(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }.onFailure {
                Toast.makeText(context, "Please allow Modify System Settings in app settings", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun setAsTone(context: Context, fileUri: Uri, target: RingtoneTarget): Boolean {
        if (!canWriteSettings(context)) {
            requestWriteSettingsPermission(context)
            Toast.makeText(context, "Grant 'Modify system settings' permission and try again", Toast.LENGTH_LONG).show()
            return false
        }

        return runCatching {
            var mediaUri = fileUri
            if (fileUri.scheme == "file") {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DATA, fileUri.path)
                    put(MediaStore.MediaColumns.TITLE, fileUri.lastPathSegment?.substringBeforeLast('.'))
                    put(MediaStore.MediaColumns.MIME_TYPE, "audio/*")
                    put(MediaStore.Audio.Media.IS_RINGTONE, target == RingtoneTarget.RINGTONE)
                    put(MediaStore.Audio.Media.IS_NOTIFICATION, target == RingtoneTarget.NOTIFICATION)
                    put(MediaStore.Audio.Media.IS_ALARM, target == RingtoneTarget.ALARM)
                    put(MediaStore.Audio.Media.IS_MUSIC, false)
                }
                val collection = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                } else {
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                }
                context.contentResolver.delete(collection, "${MediaStore.MediaColumns.DATA}=?", arrayOf(fileUri.path))
                mediaUri = context.contentResolver.insert(collection, values) ?: fileUri
            }

            RingtoneManager.setActualDefaultRingtoneUri(context, target.type, mediaUri)
            Toast.makeText(context, "Set as default ${target.label}!", Toast.LENGTH_SHORT).show()
            true
        }.onFailure {
            Toast.makeText(context, "Could not set ${target.label}: ${it.message}", Toast.LENGTH_LONG).show()
        }.getOrDefault(false)
    }
}
