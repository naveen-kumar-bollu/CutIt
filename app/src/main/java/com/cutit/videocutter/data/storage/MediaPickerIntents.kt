package com.cutit.videocutter.data.storage

import android.content.Intent
import android.os.Build
import android.provider.DocumentsContract

/** SAF pickers filtered by media type and opened at the matching shared-storage folder. */
object MediaPickerIntents {
    private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

    fun audio(): Intent = openDocument("audio/*", "primary:Music")

    fun video(): Intent = openDocument("video/*", "primary:Videos")

    fun media(): Intent = openDocument("*/*", "primary:Videos").apply {
        putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("video/*", "audio/*"))
    }

    private fun openDocument(mimeType: String, initialDirectoryId: String): Intent =
        Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = mimeType
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                putExtra(
                    DocumentsContract.EXTRA_INITIAL_URI,
                    DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, initialDirectoryId)
                )
            }
        }
}
