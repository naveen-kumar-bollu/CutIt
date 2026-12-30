package com.cutit.videocutter.ui.navigation

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.cutit.videocutter.ui.export.ExportHistoryScreen
import com.cutit.videocutter.ui.home.HomeScreen
import com.cutit.videocutter.ui.settings.SettingsScreen

enum class Screen {
    HOME, EXPORT_HISTORY, SETTINGS
}

@Composable
fun AppNavigation(
    incomingVideoUri: Uri?,
    onIncomingVideoConsumed: () -> Unit
) {
    var currentScreen by rememberSaveable { mutableStateOf(Screen.HOME) }
    var autoOpenVideoPicker by rememberSaveable { mutableStateOf(false) }
    val stateHolder = rememberSaveableStateHolder()
    BackHandler(enabled = currentScreen != Screen.HOME) {
        currentScreen = Screen.HOME
    }

    stateHolder.SaveableStateProvider(currentScreen.name) {
        when (currentScreen) {
        Screen.HOME -> {
            HomeScreen(
                incomingVideoUri = incomingVideoUri,
                onIncomingVideoConsumed = onIncomingVideoConsumed,
                onNavigateToHistory = { currentScreen = Screen.EXPORT_HISTORY },
                onNavigateToSettings = { currentScreen = Screen.SETTINGS },
                autoOpenVideoPicker = autoOpenVideoPicker,
                onAutoOpenVideoPickerConsumed = { autoOpenVideoPicker = false }
            )
        }
        Screen.EXPORT_HISTORY -> {
            ExportHistoryScreen(
                onNavigateBack = { currentScreen = Screen.HOME },
                onSelectVideo = {
                    autoOpenVideoPicker = true
                    currentScreen = Screen.HOME
                }
            )
        }
        Screen.SETTINGS -> {
            SettingsScreen(
                onNavigateBack = { currentScreen = Screen.HOME }
            )
        }
        }
    }
}
