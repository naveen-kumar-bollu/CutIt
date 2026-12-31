package com.cutit.videocutter

import com.cutit.videocutter.domain.model.ExportMode
import com.cutit.videocutter.domain.model.MediaStream
import com.cutit.videocutter.domain.model.MediaStreamType
import com.cutit.videocutter.domain.model.OutputContainer
import com.cutit.videocutter.domain.model.ResolutionPreset
import com.cutit.videocutter.domain.model.TrimMode
import com.cutit.videocutter.domain.model.isCopyCompatibleWith
import com.cutit.videocutter.domain.timecode.Timecode
import com.cutit.videocutter.ui.editor.EditorViewModel
import com.cutit.videocutter.ui.export.ExportUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CutItUnitTest {
    @Test
    fun timecodeParsesFlexibleFormats() {
        assertEquals(90_000L, Timecode.parse("01:30"))
        assertEquals(90_500L, Timecode.parse("1:30.5"))
        assertEquals(12_340L, Timecode.parse("12.34"))
        assertEquals(3_661_005L, Timecode.parse("01:01:01.005"))
        assertEquals(45_000L, Timecode.parse("45"))
        assertNull(Timecode.parse("01:65"))
        assertNull(Timecode.parse("not-a-time"))
        assertNull(Timecode.parse(""))
    }

    @Test
    fun timecodeFormatsCompactAndFilename() {
        assertEquals("00:01:30.500", Timecode.format(90_500L))
        assertEquals("01:30.5", Timecode.formatCompact(90_500L))
        assertEquals("01:30", Timecode.formatSeconds(90_500L))
        assertEquals("1:02:03", Timecode.formatSeconds(3_723_900L))
        assertEquals("01m30s", Timecode.formatForFilename(90_500L))
        assertEquals("1h02m03s", Timecode.formatForFilename(3_723_000L))
    }

    @Test
    fun editorDefaultsToFullDurationEvenOverTenMinutes() {
        val vm = EditorViewModel()
        val twentyMinMs = 20 * 60 * 1_000L
        vm.setDuration(twentyMinMs)
        val state = vm.uiState.value
        assertEquals(0L, state.selection?.startMs)
        assertEquals(twentyMinMs, state.selection?.endMs)
        assertEquals(twentyMinMs, state.exportedDurationMs)
    }

    @Test
    fun editorUndoRestoresPreviousSelection() {
        val vm = EditorViewModel()
        vm.setDuration(60_000L)
        assertFalse(vm.uiState.value.canUndo)

        vm.setStart(10_000L, recordUndo = true)
        vm.setEnd(40_000L, recordUndo = true)
        assertTrue(vm.uiState.value.canUndo)
        assertEquals(10_000L, vm.uiState.value.selection?.startMs)
        assertEquals(40_000L, vm.uiState.value.selection?.endMs)

        vm.undo()
        assertEquals(10_000L, vm.uiState.value.selection?.startMs)
        assertEquals(60_000L, vm.uiState.value.selection?.endMs)

        vm.undo()
        assertEquals(0L, vm.uiState.value.selection?.startMs)
        assertEquals(60_000L, vm.uiState.value.selection?.endMs)
        assertFalse(vm.uiState.value.canUndo)
    }

    @Test
    fun editorCutOutMiddleComputesRemainingDurationAndZooms() {
        val vm = EditorViewModel()
        vm.setDuration(100_000L)

        // Entering Cut out starts in draft mode without auto-creating a cut.
        vm.setTrimMode(TrimMode.REMOVE_SELECTION)
        assertTrue(vm.uiState.value.cuts.isEmpty())
        assertEquals(100_000L, vm.uiState.value.exportedDurationMs)

        // Returning to Keep without committing leaves the clip completely intact.
        vm.setTrimMode(TrimMode.KEEP_SELECTION)
        assertTrue(vm.uiState.value.cuts.isEmpty())
        assertEquals(100_000L, vm.uiState.value.exportedDurationMs)

        // Dragging handles in draft mode does not remove anything until committed.
        vm.setTrimMode(TrimMode.REMOVE_SELECTION)
        vm.setStart(20_000L)
        vm.setEnd(50_000L)
        assertTrue(vm.uiState.value.cuts.isEmpty())
        assertEquals(100_000L, vm.uiState.value.exportedDurationMs)

        assertTrue(vm.commitPendingCut())
        assertEquals(1, vm.uiState.value.cuts.size)
        assertEquals(70_000L, vm.uiState.value.exportedDurationMs)

        vm.resetSelection()
        assertEquals(35_000L, vm.uiState.value.selection?.startMs)
        assertEquals(65_000L, vm.uiState.value.selection?.endMs)
        assertEquals(70_000L, vm.uiState.value.exportedDurationMs)

        vm.setZoomWindow(4f, 50_000L)
        val zoomed = vm.uiState.value
        assertEquals(4f, zoomed.zoomLevel, 0.01f)
        assertEquals(25_000L, zoomed.effectiveWindowEndMs - zoomed.windowStartMs)
    }

    @Test
    fun losslessCopyIsDefaultAndReencodeIsOptIn() {
        val defaultState = ExportUiState()
        assertFalse(defaultState.requiresReencode)

        val precisionState = defaultState.copy(selectedMode = ExportMode.PRECISION)
        assertTrue(precisionState.requiresReencode)

        val scaledState = defaultState.copy(resolutionPreset = ResolutionPreset.P720)
        assertTrue(scaledState.requiresReencode)
    }

    @Test
    fun editorPlayheadAlwaysStaysWithinSelectionBoundaries() {
        val vm = EditorViewModel()
        vm.setDuration(60_000L)
        vm.setStart(10_000L)
        vm.setEnd(40_000L)
        assertEquals(10_000L, vm.playheadMs.value)

        // Seeking before IN or after OUT clamps strictly inside [10_000, 40_000].
        vm.setPlayhead(2_000L)
        assertEquals(10_000L, vm.playheadMs.value)
        vm.setPlayhead(55_000L)
        assertEquals(40_000L, vm.playheadMs.value)

        // Pulling OUT left of playhead clamps playhead to the new OUT.
        vm.setPlayhead(35_000L)
        vm.setEnd(25_000L)
        assertEquals(25_000L, vm.playheadMs.value)

        // Pushing IN right of playhead clamps playhead to the new IN.
        vm.setPlayhead(15_000L)
        vm.setStart(20_000L)
        assertEquals(20_000L, vm.playheadMs.value)
    }

    @Test
    fun audioOnlyM4aCopyCompatibility() {
        val aac = MediaStream(index = 1, type = MediaStreamType.AUDIO, codec = "aac", language = "eng")
        val opus = MediaStream(index = 2, type = MediaStreamType.AUDIO, codec = "opus")
        val h264 = MediaStream(index = 0, type = MediaStreamType.VIDEO, codec = "h264")
        assertTrue(aac.isCopyCompatibleWith(OutputContainer.M4A))
        assertFalse(opus.isCopyCompatibleWith(OutputContainer.M4A))
        assertFalse(h264.isCopyCompatibleWith(OutputContainer.M4A))
    }

    @Test
    fun cropRectCalculatesFractionsAndPreset() {
        val defaultCrop = com.cutit.videocutter.domain.model.CropRect()
        assertTrue(defaultCrop.isDefault)

        val customCrop = com.cutit.videocutter.domain.model.CropRect(
            leftFrac = 0.1f,
            topFrac = 0.2f,
            rightFrac = 0.9f,
            bottomFrac = 0.8f,
            preset = com.cutit.videocutter.domain.model.CropAspectRatio.RATIO_16_9
        )
        assertFalse(customCrop.isDefault)
        assertEquals(0.8f, customCrop.widthFrac, 0.001f)
        assertEquals(0.6f, customCrop.heightFrac, 0.001f)
        assertEquals(com.cutit.videocutter.domain.model.CropAspectRatio.RATIO_16_9, customCrop.preset)
    }

    @Test
    fun speedAndReverseAndExtraClipsAdjustExportedDuration() {
        val vm = EditorViewModel()
        vm.setDuration(30_000L)

        // 2.0x speed cuts 30s to 15s
        vm.setExportPlaybackSpeed(2.0f)
        assertEquals(15_000L, vm.uiState.value.exportedDurationMs)

        // Adding a 10s extra clip -> total 40s @ 2x = 20s
        vm.addExtraClip(com.cutit.videocutter.domain.model.ExtraClipItem(uri = "file://clip2.mp4", durationMs = 10_000L))
        assertEquals(20_000L, vm.uiState.value.exportedDurationMs)

        // Reverse toggle preserves duration
        vm.toggleReversed()
        assertTrue(vm.uiState.value.isReversed)
        assertEquals(20_000L, vm.uiState.value.exportedDurationMs)
    }

    @Test
    fun externalAudioTrackCalculatesTrimmedDuration() {
        val track = com.cutit.videocutter.domain.model.ExternalAudioTrack(
            uri = "content://audio/bgm.mp3",
            displayName = "BGM",
            durationMs = 120_000L,
            startMs = 10_000L,
            endMs = 40_000L,
            volumeRatio = 1.2f,
            mode = com.cutit.videocutter.domain.model.ExternalAudioMode.REPLACE_ORIGINAL
        )
        assertEquals(30_000L, track.trimmedDurationMs)
        assertEquals(com.cutit.videocutter.domain.model.ExternalAudioMode.REPLACE_ORIGINAL, track.mode)
        assertEquals(1.2f, track.volumeRatio, 0.001f)
    }

    @Test
    fun exportWorkerInputDataSerializesAndReadsAllNewFields() {
        val request = com.cutit.videocutter.domain.model.ExportRequest(
            inputUri = "content://media/video.mp4",
            outputUri = "content://media/out.mp4",
            selection = com.cutit.videocutter.domain.model.TrimSelection(0L, 10_000L),
            outputContainer = OutputContainer.MP4,
            mode = ExportMode.PRECISION,
            selectedStreamIndexes = setOf(0, 1),
            cropRect = com.cutit.videocutter.domain.model.CropRect(0.1f, 0.1f, 0.9f, 0.9f),
            canvasAspectRatio = com.cutit.videocutter.domain.model.CanvasAspectRatio.RATIO_9_16,
            playbackSpeed = 1.5f,
            isReversed = true,
            externalAudio = com.cutit.videocutter.domain.model.ExternalAudioTrack(
                uri = "content://audio/bgm.mp3",
                displayName = "Song",
                durationMs = 60_000L,
                startMs = 5_000L,
                endMs = 25_000L,
                volumeRatio = 0.8f,
                mode = com.cutit.videocutter.domain.model.ExternalAudioMode.OVERLAY_MIX
            ),
            extraInputUris = listOf("content://media/extra1.mp4", "content://media/extra2.mp4")
        )

        val inputData = com.cutit.videocutter.processing.ExportWorker.inputData(request, 10_000L)
        assertEquals("content://media/video.mp4", inputData.getString(com.cutit.videocutter.processing.ExportWorker.KEY_INPUT))
        assertEquals(0.1f, inputData.getFloat(com.cutit.videocutter.processing.ExportWorker.KEY_CROP_LEFT, 0f), 0.001f)
        assertEquals("RATIO_9_16", inputData.getString(com.cutit.videocutter.processing.ExportWorker.KEY_CANVAS_RATIO))
        assertEquals(1.5f, inputData.getFloat(com.cutit.videocutter.processing.ExportWorker.KEY_PLAYBACK_SPEED, 1f), 0.001f)
        assertTrue(inputData.getBoolean(com.cutit.videocutter.processing.ExportWorker.KEY_IS_REVERSED, false))
        assertEquals("content://audio/bgm.mp3", inputData.getString(com.cutit.videocutter.processing.ExportWorker.KEY_EXT_AUDIO_URI))
        assertEquals("content://media/extra1.mp4;content://media/extra2.mp4", inputData.getString(com.cutit.videocutter.processing.ExportWorker.KEY_EXTRA_INPUTS))
    }

    @Test
    fun editorUndoRedoAndSplitAtPlayheadWork() {
        val vm = EditorViewModel()
        vm.setDuration(30_000L)
        vm.setStart(5_000L, recordUndo = true)
        assertTrue(vm.uiState.value.canUndo)
        assertFalse(vm.uiState.value.canRedo)

        vm.undo()
        assertEquals(0L, vm.uiState.value.selection?.startMs)
        assertTrue(vm.uiState.value.canRedo)

        vm.redo()
        assertEquals(5_000L, vm.uiState.value.selection?.startMs)
        assertFalse(vm.uiState.value.canRedo)

        vm.setPlayhead(12_000L)
        assertTrue(vm.splitAtPlayhead())
        assertEquals(TrimMode.REMOVE_SELECTION, vm.uiState.value.trimMode)
        assertEquals(1, vm.uiState.value.cuts.size)
        assertEquals(12_000L, vm.uiState.value.cuts.first().startMs)
        assertEquals(14_000L, vm.uiState.value.cuts.first().endMs)
    }

    @Test
    fun videoAdjustmentsAndGifCopyCompatibility() {
        val defaultAdj = com.cutit.videocutter.domain.model.VideoAdjustments()
        assertTrue(defaultAdj.isDefault)
        assertFalse(defaultAdj.copy(flipHorizontal = true).isDefault)
        assertFalse(defaultAdj.copy(brightness = 0.2f).isDefault)

        val h264 = MediaStream(index = 0, type = MediaStreamType.VIDEO, codec = "h264")
        assertFalse(h264.isCopyCompatibleWith(OutputContainer.GIF))
        assertTrue(OutputContainer.GIF.isAnimatedImage)
    }

    @Test
    fun exportWorkerJsonRoundTripsAdjustmentsAndAudioFades() {
        val request = com.cutit.videocutter.domain.model.ExportRequest(
            inputUri = "content://media/video.mp4",
            outputUri = "content://media/out.mp4",
            selection = com.cutit.videocutter.domain.model.TrimSelection(1_000L, 12_000L),
            outputContainer = OutputContainer.MP4,
            mode = ExportMode.PRECISION,
            selectedStreamIndexes = setOf(0, 1),
            adjustments = com.cutit.videocutter.domain.model.VideoAdjustments(
                brightness = 0.15f,
                contrast = 1.25f,
                saturation = 0.8f,
                flipHorizontal = true,
                flipVertical = false
            ),
            audioSegments = listOf(
                com.cutit.videocutter.domain.model.AudioTimelineSegment(
                    id = "seg-1",
                    uri = "content://audio/song.mp3",
                    displayName = "Song",
                    mediaDurationMs = 30_000L,
                    sourceStartMs = 2_000L,
                    sourceEndMs = 10_000L,
                    timelineStartMs = 500L,
                    volumeRatio = 0.7f,
                    fadeInSeconds = 1.5f,
                    fadeOutSeconds = 2.0f
                )
            )
        )
        val json = com.cutit.videocutter.processing.ExportWorker.serializeRequestJson(request)
        val parsed = com.cutit.videocutter.processing.ExportWorker.parseRequestJson(json)
        assertEquals(0.15f, parsed.adjustments.brightness, 0.001f)
        assertEquals(1.25f, parsed.adjustments.contrast, 0.001f)
        assertEquals(0.8f, parsed.adjustments.saturation, 0.001f)
        assertTrue(parsed.adjustments.flipHorizontal)
        assertFalse(parsed.adjustments.flipVertical)
        assertEquals(1, parsed.audioSegments.size)
        assertEquals(1.5f, parsed.audioSegments.first().fadeInSeconds, 0.001f)
        assertEquals(2.0f, parsed.audioSegments.first().fadeOutSeconds, 0.001f)
    }

    @Test
    fun embeddedArtworkStreamDoesNotTurnAudioIntoVideo() {
        val audio = MediaStream(index = 0, type = MediaStreamType.AUDIO, codec = "mp3")
        val artwork = MediaStream(index = 1, type = MediaStreamType.VIDEO, codec = "mjpeg", isAttachedPicture = true)
        assertFalse(artwork.isVideoTrack)
        assertFalse(audio.isAttachedPicture)
        assertTrue(OutputContainer.MP3.supportsEmbeddedArtwork)
        assertTrue(OutputContainer.M4A.supportsEmbeddedArtwork)
        assertFalse(OutputContainer.WAV.supportsEmbeddedArtwork)
        assertFalse(OutputContainer.AAC.supportsEmbeddedArtwork)
        assertTrue(artwork.isCopyCompatibleWith(OutputContainer.MP3))
        assertTrue(artwork.isCopyCompatibleWith(OutputContainer.M4A))

        val analysis = com.cutit.videocutter.domain.model.MediaAnalysis(
            durationMs = 120_000L,
            containerNames = listOf("mp3"),
            streams = listOf(audio, artwork),
            sourceContainer = OutputContainer.MP3
        )
        val state = ExportUiState(analysis = analysis, selectedStreamIndexes = setOf(0, 1))
        val containers = state.compatibleContainers()
        assertTrue(OutputContainer.MP3 in containers)
        assertFalse(OutputContainer.MP4 in containers)
        assertFalse(OutputContainer.GIF in containers)
    }

    @Test
    fun defaultTypographyUsesSystemFont() {
        val defaultSettings = com.cutit.videocutter.data.settings.SettingsSnapshot()
        assertEquals(com.cutit.videocutter.ui.theme.AppFont.SYSTEM, defaultSettings.appFont)
        assertFalse(defaultSettings.useMonoLabels)

        val defaultType = com.cutit.videocutter.ui.theme.buildTypography()
        assertEquals(androidx.compose.ui.text.font.FontFamily.Default, defaultType.bodyMedium.fontFamily)
        assertEquals(androidx.compose.ui.text.font.FontFamily.Default, defaultType.labelMedium.fontFamily)
        assertEquals(androidx.compose.ui.text.font.FontFamily.Default, defaultType.titleLarge.fontFamily)

        val monoLabelsType = com.cutit.videocutter.ui.theme.buildTypography(useMonoLabels = true)
        assertEquals(androidx.compose.ui.text.font.FontFamily.Default, monoLabelsType.bodyMedium.fontFamily)
        assertEquals(com.cutit.videocutter.ui.theme.JetBrainsMonoFontFamily, monoLabelsType.labelMedium.fontFamily)
    }

    @Test
    fun filterPresetsAndTargetBitrateAndColorMatrixBehaveAsExpected() {
        val vm = EditorViewModel()
        vm.applyFilterPreset(com.cutit.videocutter.domain.model.VideoFilterPreset.BW)
        assertTrue(com.cutit.videocutter.domain.model.VideoFilterPreset.BW.matches(vm.uiState.value.adjustments))
        assertEquals(0f, vm.uiState.value.adjustments.saturation, 0.001f)

        val bitrate16Mb60s = com.cutit.videocutter.domain.model.computeTargetVideoBitrateBps(
            targetSizeMb = 16,
            durationMs = 60_000L,
            audioBitrateBps = 192_000L
        )
        assertTrue("Expected bitrate ~1.77 Mbps, got $bitrate16Mb60s", bitrate16Mb60s in 1_600_000L..1_950_000L)

        val tinyBitrate = com.cutit.videocutter.domain.model.computeTargetVideoBitrateBps(targetSizeMb = 1, durationMs = 600_000L)
        assertEquals(200_000L, tinyBitrate)

        val identity = com.cutit.videocutter.domain.model.buildAdjustmentColorMatrixValues(0f, 1f, 1f)
        assertEquals(20, identity.size)
        assertEquals(1f, identity[0], 0.0001f)
        assertEquals(1f, identity[6], 0.0001f)
        assertEquals(1f, identity[12], 0.0001f)
        assertEquals(0f, identity[4], 0.0001f)
    }

    @Test
    fun exportWorkerJsonRoundTripsNormalizeTargetSizeTransitionAndMetadata() {
        val request = com.cutit.videocutter.domain.model.ExportRequest(
            inputUri = "content://media/video.mp4",
            outputUri = "content://media/out.mp4",
            selection = com.cutit.videocutter.domain.model.TrimSelection(0L, 15_000L),
            outputContainer = OutputContainer.MP4,
            mode = ExportMode.PRECISION,
            selectedStreamIndexes = setOf(0, 1),
            normalizeAudio = true,
            targetSizeMb = 16,
            mergeTransition = com.cutit.videocutter.domain.model.MergeTransition.CROSSFADE,
            transitionDurationMs = 750L,
            metadataOverrides = mapOf("title" to "My Track", "artist" to "Artist Name", "album" to "Album 1")
        )
        val json = com.cutit.videocutter.processing.ExportWorker.serializeRequestJson(request)
        val parsed = com.cutit.videocutter.processing.ExportWorker.parseRequestJson(json)
        assertTrue(parsed.normalizeAudio)
        assertEquals(16, parsed.targetSizeMb)
        assertEquals(com.cutit.videocutter.domain.model.MergeTransition.CROSSFADE, parsed.mergeTransition)
        assertEquals(750L, parsed.transitionDurationMs)
        assertEquals("My Track", parsed.metadataOverrides["title"])
        assertEquals("Artist Name", parsed.metadataOverrides["artist"])
        assertEquals("Album 1", parsed.metadataOverrides["album"])
    }

    @Test
    fun trimAudioSegmentUpdatesLegacyExternalAudioAndSyncsRange() {
        val vm = EditorViewModel()
        vm.setDuration(60_000L)
        vm.setExternalAudio(
            com.cutit.videocutter.domain.model.ExternalAudioTrack(
                uri = "content://audio/song.mp3",
                displayName = "Song",
                durationMs = 240_000L,
                startMs = 0L,
                endMs = 240_000L
            )
        )
        val segId = vm.uiState.value.audioSegments.first().id
        vm.trimAudioSegment(segId, 75_000L, 134_000L)

        val seg = vm.uiState.value.audioSegments.first()
        assertEquals(75_000L, seg.sourceStartMs)
        assertEquals(134_000L, seg.sourceEndMs)
        assertEquals(75_000L, vm.uiState.value.externalAudio?.startMs)
        assertEquals(134_000L, vm.uiState.value.externalAudio?.endMs)
    }

    @Test
    fun mediaOverlayItemVisibilityAndValidationWork() {
        val fullLogo = com.cutit.videocutter.domain.model.MediaOverlayItem(
            type = com.cutit.videocutter.domain.model.OverlayType.IMAGE,
            imageUri = "/data/user/0/app/files/overlay-assets/logo.png",
            startMs = 0L,
            endMs = 0L
        )
        assertTrue(fullLogo.isValid)
        assertEquals(30_000L, fullLogo.effectiveEndMs(30_000L))
        assertTrue(fullLogo.isVisibleAt(0L, 30_000L))
        assertTrue(fullLogo.isVisibleAt(15_000L, 30_000L))
        assertTrue(fullLogo.isVisibleAt(30_000L, 30_000L))

        val blankLogo = fullLogo.copy(imageUri = "  ")
        assertFalse(blankLogo.isValid)

        val timedText = com.cutit.videocutter.domain.model.MediaOverlayItem(
            type = com.cutit.videocutter.domain.model.OverlayType.TEXT,
            text = "Hello",
            startMs = 2_000L,
            endMs = 8_000L
        )
        assertTrue(timedText.isValid)
        assertEquals(8_000L, timedText.effectiveEndMs(30_000L))
        assertFalse(timedText.isVisibleAt(1_999L, 30_000L))
        assertTrue(timedText.isVisibleAt(2_000L, 30_000L))
        assertTrue(timedText.isVisibleAt(8_000L, 30_000L))
        assertFalse(timedText.isVisibleAt(8_001L, 30_000L))

        assertFalse(timedText.copy(text = "   ").isValid)
    }

    @Test
    fun editorOverlayCrudClampingAndUndoRedoWork() {
        val vm = EditorViewModel()
        vm.setDuration(20_000L)

        val logo = com.cutit.videocutter.domain.model.MediaOverlayItem(
            type = com.cutit.videocutter.domain.model.OverlayType.IMAGE,
            imageUri = "/tmp/logo.png",
            displayName = "Logo"
        )
        vm.addOverlay(logo)
        assertEquals(1, vm.uiState.value.overlays.size)
        assertEquals(logo.id, vm.uiState.value.selectedOverlayId)
        assertTrue(vm.uiState.value.hasEdits)

        // Clamping bounds on update
        vm.updateOverlay(logo.id, recordUndo = true) {
            it.copy(centerXFrac = 2.0f, centerYFrac = -1.0f, widthFrac = 5.0f, opacity = 0.01f, startMs = 5_000L, endMs = 5_050L)
        }
        val clamped = vm.uiState.value.overlays.first()
        assertEquals(0.95f, clamped.centerXFrac, 0.001f)
        assertEquals(0.05f, clamped.centerYFrac, 0.001f)
        assertEquals(0.90f, clamped.widthFrac, 0.001f)
        assertEquals(0.10f, clamped.opacity, 0.001f)
        assertEquals(5_200L, clamped.endMs)

        vm.undo()
        assertEquals(0.5f, vm.uiState.value.overlays.first().centerXFrac, 0.001f)

        val text = com.cutit.videocutter.domain.model.MediaOverlayItem(
            type = com.cutit.videocutter.domain.model.OverlayType.TEXT,
            text = "Title"
        )
        vm.addOverlay(text)
        assertEquals(2, vm.uiState.value.overlays.size)
        assertEquals(text.id, vm.uiState.value.selectedOverlayId)

        vm.removeOverlay(text.id)
        assertEquals(1, vm.uiState.value.overlays.size)
        assertEquals(logo.id, vm.uiState.value.selectedOverlayId)

        vm.clearOverlays()
        assertTrue(vm.uiState.value.overlays.isEmpty())
        assertNull(vm.uiState.value.selectedOverlayId)
    }

    @Test
    fun exportWorkerJsonRoundTripsOverlays() {
        val imageOverlay = com.cutit.videocutter.domain.model.MediaOverlayItem(
            id = "ov-img",
            type = com.cutit.videocutter.domain.model.OverlayType.IMAGE,
            imageUri = "/files/overlay-assets/ov_1.png",
            displayName = "Brand Logo",
            centerXFrac = 0.82f,
            centerYFrac = 0.16f,
            widthFrac = 0.18f,
            opacity = 0.85f,
            startMs = 500L,
            endMs = 9_500L
        )
        val textOverlay = com.cutit.videocutter.domain.model.MediaOverlayItem(
            id = "ov-txt",
            type = com.cutit.videocutter.domain.model.OverlayType.TEXT,
            displayName = "Caption",
            text = "Line 1\nLine 2",
            textColorHex = 0xFFFFD60AL,
            textStyle = com.cutit.videocutter.domain.model.OverlayTextStyle.BOXED,
            centerXFrac = 0.50f,
            centerYFrac = 0.80f,
            widthFrac = 0.34f,
            opacity = 0.95f,
            startMs = 0L,
            endMs = 0L
        )
        val request = com.cutit.videocutter.domain.model.ExportRequest(
            inputUri = "content://media/video.mp4",
            outputUri = "content://media/out.mp4",
            selection = com.cutit.videocutter.domain.model.TrimSelection(0L, 12_000L),
            outputContainer = OutputContainer.MP4,
            mode = ExportMode.PRECISION,
            selectedStreamIndexes = setOf(0, 1),
            overlays = listOf(imageOverlay, textOverlay)
        )
        val json = com.cutit.videocutter.processing.ExportWorker.serializeRequestJson(request)
        val parsed = com.cutit.videocutter.processing.ExportWorker.parseRequestJson(json)
        assertEquals(2, parsed.overlays.size)

        val pImg = parsed.overlays[0]
        assertEquals("ov-img", pImg.id)
        assertEquals(com.cutit.videocutter.domain.model.OverlayType.IMAGE, pImg.type)
        assertEquals("/files/overlay-assets/ov_1.png", pImg.imageUri)
        assertEquals(0.82f, pImg.centerXFrac, 0.001f)
        assertEquals(0.16f, pImg.centerYFrac, 0.001f)
        assertEquals(0.18f, pImg.widthFrac, 0.001f)
        assertEquals(0.85f, pImg.opacity, 0.001f)
        assertEquals(500L, pImg.startMs)
        assertEquals(9_500L, pImg.endMs)

        val pTxt = parsed.overlays[1]
        assertEquals("ov-txt", pTxt.id)
        assertEquals(com.cutit.videocutter.domain.model.OverlayType.TEXT, pTxt.type)
        assertEquals("Line 1\nLine 2", pTxt.text)
        assertEquals(0xFFFFD60AL, pTxt.textColorHex)
        assertEquals(com.cutit.videocutter.domain.model.OverlayTextStyle.BOXED, pTxt.textStyle)
        assertEquals(0.50f, pTxt.centerXFrac, 0.001f)
        assertEquals(0.80f, pTxt.centerYFrac, 0.001f)
        assertEquals(0.34f, pTxt.widthFrac, 0.001f)
        assertEquals(0.95f, pTxt.opacity, 0.001f)
    }

    @Test
    fun bundledLicenseAssetsAreValidAndIncludeFfmpegAndFonts() {
        val baseDir = listOf(
            java.io.File("src/main/assets/licenses"),
            java.io.File("app/src/main/assets/licenses")
        ).firstOrNull { it.isDirectory }
            ?: error("Could not locate assets/licenses directory")

        val textBytes = java.io.File(baseDir, "text").readBytes()
        val metaLines = java.io.File(baseDir, "metadata").readLines().filter { it.isNotBlank() }
        assertTrue("Expected non-empty license metadata", metaLines.isNotEmpty())

        val titles = mutableMapOf<String, String>()
        metaLines.forEach { line ->
            val parts = line.split(' ', limit = 2)
            assertEquals("Malformed metadata line: $line", 2, parts.size)
            val range = parts[0].split(':')
            val offset = range[0].toInt()
            val length = range[1].toInt()
            assertTrue("Out of bounds range for ${parts[1]}", offset >= 0 && length > 0 && offset <= textBytes.size - length)
            val entryText = String(textBytes, offset, length, Charsets.UTF_8)
            assertTrue("Empty license text for ${parts[1]}", entryText.isNotBlank())
            titles[parts[1]] = entryText
        }

        assertFalse("Unused play-services-oss-licenses entry should be removed", titles.keys.any { it == "play-services-oss-licenses" })
        val ffmpegEntry = titles.entries.firstOrNull { it.key.contains("FFmpeg", ignoreCase = true) }
        assertTrue("Expected FFmpeg license entry with full LGPL text", ffmpegEntry != null && ffmpegEntry.value.contains("GNU LESSER GENERAL PUBLIC LICENSE"))
        listOf("Inter Font", "Space Grotesk Font", "JetBrains Mono Font").forEach { fontName ->
            val fontEntry = titles.entries.firstOrNull { it.key.contains(fontName) }
            assertTrue("Expected SIL OFL 1.1 entry for $fontName", fontEntry != null && fontEntry.value.contains("SIL OPEN FONT LICENSE"))
        }
    }
}



