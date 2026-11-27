package com.cutit.videocutter.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.cutit.videocutter.domain.model.TrimMode
import com.cutit.videocutter.domain.model.TrimSelection
import com.cutit.videocutter.domain.timecode.Timecode

/**
 * Exact timestamp entry for the same IN/OUT range manipulated by ClipRangeControl.
 * Commits automatically when focus leaves a field, on IME Done, or via the Apply button,
 * and accepts flexible mm:ss / ss.S / HH:mm:ss.SSS formats.
 */
@Composable
fun TrimEditor(
    selection: TrimSelection,
    trimMode: TrimMode,
    exportedDurationMs: Long,
    startError: String?,
    endError: String?,
    cuts: List<TrimSelection> = emptyList(),
    onCommitStart: (String) -> Boolean,
    onCommitEnd: (String) -> Boolean,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    var startText by remember { mutableStateOf(Timecode.format(selection.startMs)) }
    var endText by remember { mutableStateOf(Timecode.format(selection.endMs)) }
    var startHadFocus by remember { mutableStateOf(false) }
    var endHadFocus by remember { mutableStateOf(false) }

    val formattedStart = Timecode.format(selection.startMs)
    val formattedEnd = Timecode.format(selection.endMs)
    LaunchedEffect(selection.startMs) { startText = formattedStart }
    LaunchedEffect(selection.endMs) { endText = formattedEnd }

    val hasUncommittedChanges = startText.trim() != formattedStart || endText.trim() != formattedEnd

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Exact timestamps", style = MaterialTheme.typography.titleSmall)
            if (hasUncommittedChanges) {
                OutlinedButton(
                    onClick = {
                        if (startText.trim() != formattedStart) onCommitStart(startText)
                        if (endText.trim() != formattedEnd) onCommitEnd(endText)
                        focusManager.clearFocus()
                    },
                    shape = RoundedCornerShape(10.dp)
                ) { Text("Apply") }
            }
        }
        Text(
            "Accepts mm:ss, seconds, or HH:mm:ss.SSS (e.g. 01:30 or 12.5).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = startText,
                onValueChange = { startText = it },
                modifier = Modifier
                    .weight(1f)
                    .onFocusChanged { state ->
                        if (state.isFocused) {
                            startHadFocus = true
                        } else if (startHadFocus) {
                            startHadFocus = false
                            if (startText.trim() != formattedStart) onCommitStart(startText)
                        }
                    },
                label = { Text(if (trimMode == TrimMode.KEEP_SELECTION) "IN · start" else "Cut start") },
                supportingText = { if (startError != null) Text(startError) else Text("mm:ss or HH:mm:ss.SSS") },
                isError = startError != null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    onCommitStart(startText)
                    focusManager.clearFocus()
                })
            )
            OutlinedTextField(
                value = endText,
                onValueChange = { endText = it },
                modifier = Modifier
                    .weight(1f)
                    .onFocusChanged { state ->
                        if (state.isFocused) {
                            endHadFocus = true
                        } else if (endHadFocus) {
                            endHadFocus = false
                            if (endText.trim() != formattedEnd) onCommitEnd(endText)
                        }
                    },
                label = { Text(if (trimMode == TrimMode.KEEP_SELECTION) "OUT · end" else "Cut end") },
                supportingText = { if (endError != null) Text(endError) else Text("mm:ss or HH:mm:ss.SSS") },
                isError = endError != null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    onCommitEnd(endText)
                    focusManager.clearFocus()
                })
            )
        }

        val totalRemovedMs = if (trimMode == TrimMode.REMOVE_SELECTION && cuts.isNotEmpty()) cuts.sumOf { it.durationMs } else selection.durationMs
        val summary = if (trimMode == TrimMode.KEEP_SELECTION) {
            "Output duration · ${Timecode.format(exportedDurationMs)}"
        } else {
            "Removing ${Timecode.formatCompact(totalRemovedMs)} total  ·  Output ${Timecode.format(exportedDurationMs)}"
        }
        Text(
            summary,
            Modifier.padding(top = 2.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
        )
    }
}
