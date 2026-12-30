package com.cutit.videocutter.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cutit.videocutter.BuildConfig
import com.cutit.videocutter.CutItApplication
import com.cutit.videocutter.R
import com.cutit.videocutter.ui.home.OpenSourceLicensesDialog
import com.cutit.videocutter.ui.theme.AppFont
import com.cutit.videocutter.ui.theme.ThemeMode
import com.cutit.videocutter.ui.theme.toFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    val settings = remember(context.applicationContext) {
        (context.applicationContext as CutItApplication).container.appSettings
    }
    val snapshot by settings.state.collectAsStateWithLifecycle()
    var showLicenses by remember { mutableStateOf(false) }

    if (showLicenses) {
        OpenSourceLicensesDialog(onDismiss = { showLicenses = false })
    }

    val privacyUrl = stringResource(R.string.privacy_policy_url)
    val noBrowserMessage = stringResource(R.string.error_no_browser)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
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
            SettingsSectionTitle(stringResource(R.string.settings_editing))

            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_looping)) },
                trailingContent = {
                    Switch(
                        checked = snapshot.previewLooping,
                        onCheckedChange = { settings.previewLooping = it }
                    )
                },
                modifier = Modifier.clickable { settings.previewLooping = !snapshot.previewLooping }
            )

            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_keyframe_snap)) },
                supportingContent = { Text(stringResource(R.string.settings_keyframe_snap_desc)) },
                trailingContent = {
                    Switch(
                        checked = snapshot.snapToKeyframes,
                        onCheckedChange = { settings.snapToKeyframes = it }
                    )
                },
                modifier = Modifier.clickable { settings.snapToKeyframes = !snapshot.snapToKeyframes }
            )

            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_seek_step)) },
                supportingContent = { Text(stringResource(R.string.settings_seek_step_desc)) }
            )
            val seekStepOptions = listOf(1, 5, 10)
            Row(modifier = Modifier.padding(horizontal = 16.dp)) {
                seekStepOptions.forEach { option ->
                    Row(
                        Modifier
                            .selectable(
                                selected = (snapshot.seekStep == option),
                                onClick = { settings.seekStep = option }
                            )
                            .padding(end = 16.dp)
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = (snapshot.seekStep == option),
                            onClick = { settings.seekStep = option }
                        )
                        Text(text = "$option sec")
                    }
                }
            }

            HorizontalDivider()

            SettingsSectionTitle(stringResource(R.string.settings_export))

            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_processing_mode)) },
                supportingContent = { Text(stringResource(R.string.settings_processing_mode_desc)) }
            )
            val modeOptions = listOf("fast" to "Fast Copy", "precision" to "Precision")
            Row(modifier = Modifier.padding(horizontal = 16.dp)) {
                modeOptions.forEach { (value, label) ->
                    Row(
                        Modifier
                            .selectable(
                                selected = (snapshot.processingMode == value),
                                onClick = { settings.processingMode = value }
                            )
                            .padding(end = 16.dp)
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = (snapshot.processingMode == value),
                            onClick = { settings.processingMode = value }
                        )
                        Text(text = label)
                    }
                }
            }

            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_save_dest)) },
                supportingContent = {
                    Text(
                        if (snapshot.saveDirectly) "Save to Videos, Pictures, or Music automatically"
                        else "Ask where to save each export"
                    )
                },
                trailingContent = {
                    Switch(
                        checked = snapshot.saveDirectly,
                        onCheckedChange = { settings.saveDirectly = it }
                    )
                },
                modifier = Modifier.clickable { settings.saveDirectly = !snapshot.saveDirectly }
            )

            HorizontalDivider()

            SettingsSectionTitle(stringResource(R.string.settings_appearance))

            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_theme)) }
            )
            val themeOptions = listOf(
                ThemeMode.DARK to "Dark",
                ThemeMode.LIGHT to "Light",
                ThemeMode.SYSTEM to "System"
            )
            Row(modifier = Modifier.padding(horizontal = 16.dp)) {
                themeOptions.forEach { (mode, label) ->
                    Row(
                        Modifier
                            .selectable(
                                selected = (snapshot.themeMode == mode),
                                onClick = { settings.themeMode = mode }
                            )
                            .padding(end = 16.dp)
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = (snapshot.themeMode == mode),
                            onClick = { settings.themeMode = mode }
                        )
                        Text(text = label)
                    }
                }
            }

            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_font)) },
                supportingContent = { Text(stringResource(R.string.settings_font_desc)) }
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AppFont.entries.forEach { font ->
                    FilterChip(
                        selected = snapshot.appFont == font,
                        onClick = { settings.appFont = font },
                        label = {
                            Text(
                                text = font.label,
                                fontFamily = font.toFontFamily(),
                                maxLines = 1,
                                softWrap = false
                            )
                        },
                        modifier = Modifier.testTag("settings_font_${font.name.lowercase()}")
                    )
                }
            }

            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_mono_labels)) },
                supportingContent = { Text(stringResource(R.string.settings_mono_labels_desc)) },
                trailingContent = {
                    Switch(
                        checked = snapshot.useMonoLabels,
                        onCheckedChange = { settings.useMonoLabels = it }
                    )
                },
                modifier = Modifier
                    .testTag("settings_mono_labels_item")
                    .clickable { settings.useMonoLabels = !snapshot.useMonoLabels }
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_dynamic_color)) },
                    supportingContent = { Text(stringResource(R.string.settings_dynamic_color_desc)) },
                    trailingContent = {
                        Switch(
                            checked = snapshot.dynamicColor,
                            onCheckedChange = { settings.dynamicColor = it }
                        )
                    },
                    modifier = Modifier.clickable { settings.dynamicColor = !snapshot.dynamicColor }
                )
            }

            HorizontalDivider()

            SettingsSectionTitle(stringResource(R.string.settings_about))

            ListItem(
                headlineContent = { Text("App Version") },
                supportingContent = {
                    Text("${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                },
                leadingContent = {
                    Icon(
                        Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                modifier = Modifier.testTag("settings_version_item")
            )

            ListItem(
                headlineContent = { Text(stringResource(R.string.nav_privacy)) },
                supportingContent = { Text("Opens in your browser") },
                leadingContent = {
                    Icon(
                        Icons.Rounded.PrivacyTip,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingContent = {
                    Icon(
                        Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                modifier = Modifier
                    .testTag("settings_privacy_item")
                    .clickable {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(privacyUrl)))
                        }.onFailure {
                            Toast.makeText(context, noBrowserMessage, Toast.LENGTH_SHORT).show()
                        }
                    }
            )

            ListItem(
                headlineContent = { Text(stringResource(R.string.nav_licenses)) },
                supportingContent = { Text("Third-party libraries and notices") },
                leadingContent = {
                    Icon(
                        Icons.Rounded.Code,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingContent = {
                    Icon(
                        Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                modifier = Modifier
                    .testTag("settings_licenses_item")
                    .clickable { showLicenses = true }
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
