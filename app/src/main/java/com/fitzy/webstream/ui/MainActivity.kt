package com.fitzy.webstream.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fitzy.webstream.data.SessionCleaner
import com.fitzy.webstream.data.SettingsStore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Cold start after a swipe-away: honour "clear on close" even if onDestroy never ran.
        if (savedInstanceState == null && SettingsStore(this).autoClear) SessionCleaner.clearGlobal(this)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface { WebStreamApp(viewModel()) }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing && SettingsStore(this).autoClear) SessionCleaner.clearGlobal(this)
    }
}
