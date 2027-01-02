package com.smarttvremote.app.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.smarttvremote.app.connection.ConnectionState
import com.smarttvremote.app.connection.MessageTone
import com.smarttvremote.app.data.IrRemoteMode
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import com.smarttvremote.app.ui.icons.Lucide
import kotlinx.coroutines.delay

/**
 * Root composable: owns the back-stack rendering, global snackbar messages and
 * system back handling. Screens are plain composables that receive the shared
 * [AppViewModel].
 */
@Composable
fun AppRoot(viewModel: AppViewModel) {
    val backStack by viewModel.backStack.collectAsStateWithLifecycle()
    val pairing by viewModel.pairing.collectAsStateWithLifecycle()
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val tvState by viewModel.tvState.collectAsStateWithLifecycle()
    val keyboardOpen by viewModel.keyboardOpen.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var snackbarTone by remember { mutableStateOf(MessageTone.INFO) }

    val connected = connection as? ConnectionState.Connected
    LaunchedEffect(connected == null) {
        if (connected == null) viewModel.closeKeyboard()
    }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            // Replace an older message instead of queueing stale errors.
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarTone = message.tone
            snackbarHostState.showSnackbar(message.text)
        }
    }

    val current = backStack.lastOrNull() ?: Screen.Home
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val irPreview by viewModel.irPreview.collectAsStateWithLifecycle()
    // Normal IR mode (real or read-only preview on a phone without an IR
    // emitter) owns the whole display: system bars hide and no scaffold inset
    // is applied. Insets are shown immediately when leaving that state so the
    // incoming screen is already laid out correctly while the old one fades.
    val irFullscreen = current is Screen.IrRemote &&
        if (viewModel.irHasEmitter) {
            settings.irRemoteMode == IrRemoteMode.EXACT
        } else {
            irPreview
        }
    BackHandler(enabled = backStack.size > 1) { viewModel.back() }

    val view = LocalView.current
    val window = (LocalContext.current as? Activity)?.window
    LaunchedEffect(window, irFullscreen) {
        if (window == null) return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        if (irFullscreen) {
            // Let the outgoing screen finish fading before bars disappear so
            // its content never jumps vertically mid-transition.
            delay(IMMERSIVE_BAR_HIDE_DELAY_MS)
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
        }
    }
    DisposableEffect(window) {
        onDispose {
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.show(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            // Every screen applies its own status/navigation bar padding, so
            // the scaffold must not add window insets on top. This also keeps
            // the content completely still while screens cross-fade.
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = {
                SnackbarHost(snackbarHostState) { data ->
                    RemoteSnackbar(data.visuals.message, snackbarTone)
                }
            },
        ) { _ ->
            Box(
                modifier = Modifier.fillMaxSize(),
            ) {
                AnimatedContent(
                    targetState = current,
                    transitionSpec = {
                        smoothContentTransform().using(SizeTransform(clip = false))
                    },
                    contentKey = { key ->
                        when (key) {
                            is Screen.Home -> "home"
                            is Screen.Pairing -> "pairing:${key.host}"
                            is Screen.Remote -> "remote"
                            is Screen.IrRemote -> "ir-remote"
                            is Screen.Apps -> "apps"
                            is Screen.Settings -> "settings"
                            is Screen.TvFiles -> "tv-files"
                        }
                    },
                    label = "screenTransition",
                ) { screen ->
                    when (screen) {
                        is Screen.Home -> HomeScreen(viewModel)
                        is Screen.Pairing -> PairingScreen(
                            viewModel = viewModel,
                            state = pairing ?: PairingUi(
                                host = screen.host,
                                suggestedName = screen.suggestedName,
                                phase = PairingPhase.CONNECTING,
                            ),
                        )

                        is Screen.Remote -> RemoteScreen(viewModel)
                        is Screen.IrRemote -> IrRemoteScreen(viewModel)
                        is Screen.Apps -> AppsScreen(viewModel)
                        is Screen.Settings -> SettingsScreen(viewModel)
                        is Screen.TvFiles -> TvFilesScreen(viewModel)
                    }
                }
            }
        }
    }

    // Keyboard box: opened from the remote's keyboard button or automatically
    // when the TV sends remote_ime_show_request for a focused text field.
    if (keyboardOpen && connected != null) {
        TvKeyboardDialog(
            viewModel = viewModel,
            tvState = tvState,
            features = connected.supportedFeatures,
            onDismiss = viewModel::closeKeyboard,
        )
    }
}

@Composable
private fun RemoteSnackbar(message: String, tone: MessageTone) {
    val scheme = MaterialTheme.colorScheme
    val accent = when (tone) {
        MessageTone.INFO -> scheme.primary
        MessageTone.SUCCESS -> scheme.tertiary
        MessageTone.ERROR -> scheme.error
    }
    val icon: ImageVector = when (tone) {
        MessageTone.INFO -> Lucide.Info
        MessageTone.SUCCESS -> Lucide.CircleCheck
        MessageTone.ERROR -> Lucide.CircleAlert
    }
    Snackbar(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        shape = RoundedCornerShape(18.dp),
        containerColor = scheme.inverseSurface,
        contentColor = scheme.inverseOnSurface,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(icon, contentDescription = null, tint = accent)
            Text(message, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
