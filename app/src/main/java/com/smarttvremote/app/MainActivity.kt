package com.smarttvremote.app

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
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
        // Let the app draw behind the system bars everywhere; individual
        // screens (and Exact IR mode, which hides the bars) handle insets.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        // Draw into the display-cutout area too, so a fullscreen Exact remote
        // reaches the very top edge of the screen instead of starting below
        // the status-bar/camera cutout.
        window.attributes = window.attributes.apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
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
