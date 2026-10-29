package com.cutit.videocutter.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.cutit.videocutter.domain.model.TrimSelection
import com.cutit.videocutter.domain.timecode.Timecode

/** Exact timestamp entry for the same IN/OUT range manipulated by ClipRangeControl. */
@Composable
fun TrimEditor(
    selection: TrimSelection,
    startError: String?,
    endError: String?,
    onCommitStart: (String) -> Boolean,
    onCommitEnd: (String) -> Boolean,
    modifier: Modifier = Modifier
) {
    var startText by remember { mutableStateOf(Timecode.format(selection.startMs)) }
    var endText by remember { mutableStateOf(Timecode.format(selection.endMs)) }
    LaunchedEffect(selection.startMs) { startText = Timecode.format(selection.startMs) }
    LaunchedEffect(selection.endMs) { endText = Timecode.format(selection.endMs) }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Or enter exact times", style = MaterialTheme.typography.titleSmall)
        Text(
            "The IN and OUT markers above set the part to preview and export.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = startText,
                onValueChange = { startText = it },
                modifier = Modifier.weight(1f),
                label = { Text("IN · start") },
                supportingText = { if (startError != null) Text(startError) else Text("HH:mm:ss.SSS") },
                isError = startError != null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onCommitStart(startText) })
            )
            OutlinedTextField(
                value = endText,
                onValueChange = { endText = it },
                modifier = Modifier.weight(1f),
                label = { Text("OUT · end") },
                supportingText = { if (endError != null) Text(endError) else Text("HH:mm:ss.SSS") },
                isError = endError != null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onCommitEnd(endText) })
            )
        }
        Text(
            "Selected duration · ${Timecode.format(selection.durationMs)}",
            Modifier.padding(top = 2.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
        )
    }
}
