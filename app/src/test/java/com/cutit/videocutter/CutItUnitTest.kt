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
        vm.setTrimMode(TrimMode.REMOVE_SELECTION)
        vm.setStart(20_000L)
        vm.setEnd(50_000L)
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
        assertEquals(10_000L, vm.uiState.value.playheadMs)

        // Seeking before IN or after OUT clamps strictly inside [10_000, 40_000].
        vm.setPlayhead(2_000L)
        assertEquals(10_000L, vm.uiState.value.playheadMs)
        vm.setPlayhead(55_000L)
        assertEquals(40_000L, vm.uiState.value.playheadMs)

        // Pulling OUT left of playhead clamps playhead to the new OUT.
        vm.setPlayhead(35_000L)
        vm.setEnd(25_000L)
        assertEquals(25_000L, vm.uiState.value.playheadMs)

        // Pushing IN right of playhead clamps playhead to the new IN.
        vm.setPlayhead(15_000L)
        vm.setStart(20_000L)
        assertEquals(20_000L, vm.uiState.value.playheadMs)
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
}
