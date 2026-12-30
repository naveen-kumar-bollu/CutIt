package com.cutit.videocutter.data.settings

import android.content.Context
import android.content.SharedPreferences
import com.cutit.videocutter.ui.theme.AppFont
import com.cutit.videocutter.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SettingsSnapshot(
    val previewLooping: Boolean = true,
    val seekStep: Int = 1,
    val processingMode: String = "fast",
    val saveDirectly: Boolean = true,
    val snapToKeyframes: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val dynamicColor: Boolean = false,
    val appFont: AppFont = AppFont.SYSTEM,
    val useMonoLabels: Boolean = false
)

/**
 * Reactive device-local preferences backed by SharedPreferences and a shared StateFlow
 * so changes in Settings immediately update the active UI and theme.
 */
class AppSettings(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    val state: StateFlow<SettingsSnapshot> = sharedFlow(prefs)

    var previewLooping: Boolean
        get() = prefs.getBoolean(KEY_PREVIEW_LOOPING, true)
        set(value) {
            prefs.edit().putBoolean(KEY_PREVIEW_LOOPING, value).apply()
            publish()
        }

    // Seek step in seconds
    var seekStep: Int
        get() = prefs.getInt(KEY_SEEK_STEP, 1)
        set(value) {
            prefs.edit().putInt(KEY_SEEK_STEP, value).apply()
            publish()
        }

    // Processing mode: "fast" or "precision"
    var processingMode: String
        get() = prefs.getString(KEY_PROCESSING_MODE, "fast") ?: "fast"
        set(value) {
            prefs.edit().putString(KEY_PROCESSING_MODE, value).apply()
            publish()
        }

    var saveDirectly: Boolean
        get() = prefs.getBoolean(KEY_SAVE_DIRECTLY, true)
        set(value) {
            prefs.edit().putBoolean(KEY_SAVE_DIRECTLY, value).apply()
            publish()
        }

    var snapToKeyframes: Boolean
        get() = prefs.getBoolean(KEY_SNAP_KEYFRAMES, true)
        set(value) {
            prefs.edit().putBoolean(KEY_SNAP_KEYFRAMES, value).apply()
            publish()
        }

    var themeMode: ThemeMode
        get() = runCatching {
            ThemeMode.valueOf(prefs.getString(KEY_THEME_MODE, ThemeMode.DARK.name) ?: ThemeMode.DARK.name)
        }.getOrDefault(ThemeMode.DARK)
        set(value) {
            prefs.edit().putString(KEY_THEME_MODE, value.name).apply()
            publish()
        }

    var dynamicColor: Boolean
        get() = prefs.getBoolean(KEY_DYNAMIC_COLOR, false)
        set(value) {
            prefs.edit().putBoolean(KEY_DYNAMIC_COLOR, value).apply()
            publish()
        }

    var appFont: AppFont
        get() = runCatching {
            AppFont.valueOf(prefs.getString(KEY_APP_FONT, AppFont.SYSTEM.name) ?: AppFont.SYSTEM.name)
        }.getOrDefault(AppFont.SYSTEM)
        set(value) {
            prefs.edit().putString(KEY_APP_FONT, value.name).apply()
            publish()
        }

    var useMonoLabels: Boolean
        get() = prefs.getBoolean(KEY_USE_MONO_LABELS, false)
        set(value) {
            prefs.edit().putBoolean(KEY_USE_MONO_LABELS, value).apply()
            publish()
        }

    private fun publish() {
        sharedState?.value = readSnapshot(prefs)
    }

    companion object {
        private const val PREFS_NAME = "app_settings"
        private const val KEY_PREVIEW_LOOPING = "preview_looping"
        private const val KEY_SEEK_STEP = "seek_step"
        private const val KEY_PROCESSING_MODE = "processing_mode"
        private const val KEY_SAVE_DIRECTLY = "save_directly"
        private const val KEY_SNAP_KEYFRAMES = "snap_keyframes"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_DYNAMIC_COLOR = "dynamic_color"
        private const val KEY_APP_FONT = "app_font"
        private const val KEY_USE_MONO_LABELS = "use_mono_labels"

        @Volatile
        private var sharedState: MutableStateFlow<SettingsSnapshot>? = null
        private val LOCK = Any()

        private fun sharedFlow(prefs: SharedPreferences): StateFlow<SettingsSnapshot> {
            sharedState?.let { return it.asStateFlow() }
            return synchronized(LOCK) {
                val flow = sharedState ?: MutableStateFlow(readSnapshot(prefs)).also { sharedState = it }
                flow.asStateFlow()
            }
        }

        private fun readSnapshot(prefs: SharedPreferences): SettingsSnapshot = SettingsSnapshot(
            previewLooping = prefs.getBoolean(KEY_PREVIEW_LOOPING, true),
            seekStep = prefs.getInt(KEY_SEEK_STEP, 1),
            processingMode = prefs.getString(KEY_PROCESSING_MODE, "fast") ?: "fast",
            saveDirectly = prefs.getBoolean(KEY_SAVE_DIRECTLY, true),
            snapToKeyframes = prefs.getBoolean(KEY_SNAP_KEYFRAMES, true),
            themeMode = runCatching {
                ThemeMode.valueOf(prefs.getString(KEY_THEME_MODE, ThemeMode.DARK.name) ?: ThemeMode.DARK.name)
            }.getOrDefault(ThemeMode.DARK),
            dynamicColor = prefs.getBoolean(KEY_DYNAMIC_COLOR, false),
            appFont = runCatching {
                AppFont.valueOf(prefs.getString(KEY_APP_FONT, AppFont.SYSTEM.name) ?: AppFont.SYSTEM.name)
            }.getOrDefault(AppFont.SYSTEM),
            useMonoLabels = prefs.getBoolean(KEY_USE_MONO_LABELS, false)
        )
    }
}
