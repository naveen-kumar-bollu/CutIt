package com.cutit.videocutter.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class LicenseEntry(val name: String, val text: String)

@Composable
fun OpenSourceLicensesDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var entries by remember { mutableStateOf<List<LicenseEntry>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<LicenseEntry?>(null) }
    LaunchedEffect(context) {
        try {
            entries = withContext(Dispatchers.IO) {
                val bytes = context.assets.open("licenses/text").use { it.readBytes() }
                val lines = context.assets.open("licenses/metadata").bufferedReader().use { it.readLines() }
                lines.mapNotNull { line ->
                    val parts = line.split(' ', limit = 2)
                    val range = parts.firstOrNull()?.split(':') ?: return@mapNotNull null
                    val offset = range.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
                    val length = range.getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null
                    val name = parts.getOrNull(1) ?: return@mapNotNull null
                    if (offset < 0 || length < 0 || offset > bytes.size - length) return@mapNotNull null
                    LicenseEntry(name, String(bytes, offset, length, Charsets.UTF_8))
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        }
    }
    val current = selected
    AlertDialog(
        onDismissRequest = { if (current != null) selected = null else onDismiss() },
        title = { Text(current?.name ?: "Open source licenses") },
        text = {
            when {
                current != null -> Column(
                    Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())
                ) { Text(current.text, style = MaterialTheme.typography.bodySmall) }
                failed -> Text("Unable to read license information.")
                entries == null -> CircularProgressIndicator()
                else -> LazyColumn(
                    Modifier.fillMaxWidth().heightIn(max = 440.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(entries.orEmpty()) { entry ->
                        Text(
                            entry.name,
                            Modifier.fillMaxWidth().clickable { selected = entry }.padding(vertical = 10.dp),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (current != null) selected = null else onDismiss() }) {
                Text(if (current != null) "Back" else "Close")
            }
        }
    )
}
