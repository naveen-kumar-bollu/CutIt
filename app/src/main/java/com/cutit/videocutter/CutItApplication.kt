package com.cutit.videocutter

import android.app.Application
import android.content.Context
import androidx.work.WorkManager
import com.cutit.videocutter.data.repository.DefaultVideoMetadataRepository
import com.cutit.videocutter.data.repository.ExportHistoryRepository
import com.cutit.videocutter.media.engine.FfmpegVideoEngine

/** App-scoped composition root; repositories and the engine outlive individual Compose screens. */
class CutItApplication : Application() {
    val container: AppContainer by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { AppContainer(this) }
}

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val videoMetadataRepository = DefaultVideoMetadataRepository(appContext)
    val exportHistoryRepository = ExportHistoryRepository(appContext)
    val videoEngine = FfmpegVideoEngine(appContext)
    val workManager: WorkManager = WorkManager.getInstance(appContext)
}
