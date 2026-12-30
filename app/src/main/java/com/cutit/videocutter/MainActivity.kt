package com.cutit.videocutter

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cutit.videocutter.ui.navigation.AppNavigation
import com.cutit.videocutter.ui.theme.CutItTheme

class MainActivity : ComponentActivity() {
    private var incomingVideoUri by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        incomingVideoUri = extractVideoUri(intent)
        val appSettings = (application as CutItApplication).container.appSettings
        setContent {
            val settings by appSettings.state.collectAsStateWithLifecycle()
            CutItTheme(
                themeMode = settings.themeMode,
                dynamicColor = settings.dynamicColor,
                appFont = settings.appFont,
                useMonoLabels = settings.useMonoLabels
            ) {
                AppNavigation(
                    incomingVideoUri = incomingVideoUri,
                    onIncomingVideoConsumed = { incomingVideoUri = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractVideoUri(intent)?.let { incomingVideoUri = it }
    }

    private fun extractVideoUri(intent: Intent?): Uri? {
        if (intent == null) return null
        val uri = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                } ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            }
            else -> null
        } ?: return null
        runCatching {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }.onFailure {
            // Temporary ACTION_VIEW intents often won't allow persistable permissions.
            // Ignore the failure; we can still read it for the life of this Activity.
        }
        return uri
    }
}
