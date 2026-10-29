package com.cutit.videocutter

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.cutit.videocutter.ui.home.HomeScreen
import com.cutit.videocutter.ui.theme.CutItTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CutItTheme {
                HomeScreen()
            }
        }
    }
}
