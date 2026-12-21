package com.smarttvremote.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.smarttvremote.app.data.ThemeMode
import com.smarttvremote.app.ui.AppRoot
import com.smarttvremote.app.ui.AppViewModel
import com.smarttvremote.app.ui.theme.RemoteTheme
import androidx.compose.foundation.isSystemInDarkTheme

class MainActivity : ComponentActivity() {

    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val material = settings.themeMode == ThemeMode.MATERIAL
            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM, ThemeMode.MATERIAL -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            RemoteTheme(darkTheme = darkTheme, material = material) {
                AppRoot(viewModel)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.onForeground()
    }

    override fun onStop() {
        viewModel.onBackground()
        super.onStop()
    }
}
