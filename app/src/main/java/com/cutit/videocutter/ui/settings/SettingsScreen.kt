package com.cutit.videocutter.ui.settings

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.android.gms.oss.licenses.OssLicensesMenuActivity

class AppSettings(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)

    var previewLooping: Boolean
        get() = prefs.getBoolean("preview_looping", true)
        set(value) = prefs.edit().putBoolean("preview_looping", value).apply()

    // Seek step in seconds
    var seekStep: Int
        get() = prefs.getInt("seek_step", 1)
        set(value) = prefs.edit().putInt("seek_step", value).apply()

    // Processing mode: "fast" or "precision"
    var processingMode: String
        get() = prefs.getString("processing_mode", "fast") ?: "fast"
        set(value) = prefs.edit().putString("processing_mode", value).apply()

    var saveDirectly: Boolean
        get() = prefs.getBoolean("save_directly", true)
        set(value) = prefs.edit().putBoolean("save_directly", value).apply()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { AppSettings(context) }

    var previewLooping by remember { mutableStateOf(settings.previewLooping) }
    var seekStep by remember { mutableIntStateOf(settings.seekStep) }
    var processingMode by remember { mutableStateOf(settings.processingMode) }
    var saveDirectly by remember { mutableStateOf(settings.saveDirectly) }
    var showLicenses by remember { mutableStateOf(false) }

    if (showLicenses) {
        com.cutit.videocutter.ui.home.OpenSourceLicensesDialog(onDismiss = { showLicenses = false })
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Text("Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            // Editing Section
            SettingsSectionTitle("Editing")

            ListItem(
                headlineContent = { Text("Default preview looping") },
                trailingContent = {
                    Switch(
                        checked = previewLooping,
                        onCheckedChange = {
                            previewLooping = it
                            settings.previewLooping = it
                        }
                    )
                },
                modifier = Modifier.clickable {
                    previewLooping = !previewLooping
                    settings.previewLooping = previewLooping
                }
            )

            ListItem(
                headlineContent = { Text("Default seek step") },
                supportingContent = { Text("Used for rewind/forward buttons") }
            )
            val seekStepOptions = listOf(1, 5, 10)
            Row(modifier = Modifier.padding(horizontal = 16.dp)) {
                seekStepOptions.forEach { option ->
                    Row(
                        Modifier
                            .selectable(
                                selected = (seekStep == option),
                                onClick = {
                                    seekStep = option
                                    settings.seekStep = option
                                }
                            )
                            .padding(end = 16.dp)
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = (seekStep == option),
                            onClick = {
                                seekStep = option
                                settings.seekStep = option
                            }
                        )
                        Text(text = "$option sec")
                    }
                }
            }

            HorizontalDivider()

            // Export Section
            SettingsSectionTitle("Export")

            ListItem(
                headlineContent = { Text("Default processing mode") },
                supportingContent = { Text("Fast Copy for speed, Precision for exact cuts") }
            )
            val modeOptions = listOf("fast" to "Fast Copy", "precision" to "Precision")
            Row(modifier = Modifier.padding(horizontal = 16.dp)) {
                modeOptions.forEach { (value, label) ->
                    Row(
                        Modifier
                            .selectable(
                                selected = (processingMode == value),
                                onClick = {
                                    processingMode = value
                                    settings.processingMode = value
                                }
                            )
                            .padding(end = 16.dp)
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = (processingMode == value),
                            onClick = {
                                processingMode = value
                                settings.processingMode = value
                            }
                        )
                        Text(text = label)
                    }
                }
            }

            ListItem(
                headlineContent = { Text("Default save destination") },
                supportingContent = {
                    Text(if (saveDirectly) "Save to Videos or Music automatically" else "Ask where to save each export")
                },
                trailingContent = {
                    Switch(
                        checked = saveDirectly,
                        onCheckedChange = {
                            saveDirectly = it
                            settings.saveDirectly = it
                        }
                    )
                }
            )

            HorizontalDivider()

            // Appearance and About Section
            SettingsSectionTitle("Appearance and About")

            ListItem(
                headlineContent = { Text("App Version") },
                supportingContent = {
                    Text("${com.cutit.videocutter.BuildConfig.VERSION_NAME} (${com.cutit.videocutter.BuildConfig.VERSION_CODE})")
                }
            )

            val privacyUrl = androidx.compose.ui.res.stringResource(com.cutit.videocutter.R.string.privacy_policy_url)
            ListItem(
                headlineContent = { Text("Privacy Policy") },
                modifier = Modifier.clickable {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(privacyUrl)))
                    }
                }
            )

            ListItem(
                headlineContent = { Text("Open Source Licenses") },
                modifier = Modifier.clickable { showLicenses = true }
            )
        }
    }
}

@Composable
fun SettingsSectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp)
    )
}
