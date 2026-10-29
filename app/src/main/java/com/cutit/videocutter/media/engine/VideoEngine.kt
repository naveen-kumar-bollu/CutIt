package com.cutit.videocutter.media.engine

import android.net.Uri
import com.cutit.videocutter.domain.model.ExportEvent
import com.cutit.videocutter.domain.model.ExportRequest
import com.cutit.videocutter.domain.model.MediaAnalysis
import kotlinx.coroutines.flow.Flow

interface VideoEngine {
    suspend fun inspect(sourceUri: Uri): MediaAnalysis
    fun export(request: ExportRequest): Flow<ExportEvent>
}
