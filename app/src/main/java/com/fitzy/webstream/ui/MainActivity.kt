package com.fitzy.webstream.ui

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Surface
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fitzy.webstream.data.SessionCleaner
import com.fitzy.webstream.data.SettingsStore
import com.fitzy.webstream.player.PlayerCache

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Cold start after a swipe-away: honour "clear on close" even if onDestroy never ran.
        if (savedInstanceState == null && SettingsStore(this).autoClear) SessionCleaner.clearGlobal(this)
        // App is always dark: force light status/nav icons regardless of the system theme.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        // Open the media cache index off the main thread so the first video starts without that stall.
        val app = applicationContext
        Thread { runCatching { PlayerCache.get(app) } }.start()
        setContent {
            WebStreamTheme {
                Surface { WebStreamApp(viewModel()) }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing && SettingsStore(this).autoClear) SessionCleaner.clearGlobal(this)
    }
}
