package com.smarttvremote.app.ui

import android.Manifest
import android.content.Context
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Matrix
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowCompat
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.smarttvremote.app.connection.ConnectionState
import com.smarttvremote.app.connection.QualityGrade
import com.smarttvremote.app.connection.QualityScore
import com.smarttvremote.app.connection.TvAppsState
import com.smarttvremote.app.connection.MessageTone
import com.smarttvremote.app.connection.TvNowPlayingState
import com.smarttvremote.app.connection.TvRecordingState
import com.smarttvremote.app.connection.TvScreenState
import com.smarttvremote.app.connection.TvSettingsTarget
import com.smarttvremote.app.connection.TvState
import com.smarttvremote.app.connection.VoiceState
import com.smarttvremote.app.data.AppShortcuts
import com.smarttvremote.app.data.PlaybackStatus
import com.smarttvremote.app.data.RemoteLayout
import com.smarttvremote.app.data.TvApp
import com.smarttvremote.app.data.TvAppLabels
import com.smarttvremote.app.data.TvLevels
import com.smarttvremote.app.data.TvNowPlaying
import com.smarttvremote.app.data.seekKeySteps
import com.smarttvremote.app.protocol.RemoteFeatures
import com.smarttvremote.app.protocol.RemoteKeys
import com.smarttvremote.app.ui.components.GlassCard
import com.smarttvremote.app.ui.components.HoldKey
import com.smarttvremote.app.ui.components.IconSurfaceButton
import com.smarttvremote.app.ui.components.PillTone
import com.smarttvremote.app.ui.components.RemoteBackground
import com.smarttvremote.app.ui.components.ScreenTopBar
import com.smarttvremote.app.ui.components.SegmentedOptions
import com.smarttvremote.app.ui.components.SpacerHeight
import com.smarttvremote.app.ui.components.StatusPill
import com.smarttvremote.app.ui.components.appMonogram
import com.smarttvremote.app.ui.components.appMonogramColor
import com.smarttvremote.app.ui.components.rememberHaptics
import com.smarttvremote.app.ui.components.rememberRockerTick
import com.smarttvremote.app.ui.icons.Lucide
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin

private enum class RemoteMode(val label: String) {
    REMOTE("Remote"),
    TRACKPAD("Trackpad"),
    MEDIA("Media"),
}

private fun openAppSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

@Composable
fun RemoteScreen(viewModel: AppViewModel) {
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val device by viewModel.activeDevice.collectAsStateWithLifecycle()
    val tvState by viewModel.tvState.collectAsStateWithLifecycle()
    val brightnessPercent by viewModel.brightnessPercent.collectAsStateWithLifecycle()
    val adbVolumePercent by viewModel.adbVolumePercent.collectAsStateWithLifecycle()
    val voice by viewModel.voice.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val metrics by viewModel.metrics.collectAsStateWithLifecycle()
    val tvApps by viewModel.tvApps.collectAsStateWithLifecycle()
    var mode by rememberSaveable { mutableStateOf(RemoteMode.REMOTE) }
    var editingShortcut by rememberSaveable { mutableIntStateOf(-1) }
    val tvScreen by viewModel.tvScreen.collectAsStateWithLifecycle()
    var tvViewerOpen by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var micGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                micGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        micGranted = granted
        // The system prompt has been answered once; never ask automatically again.
        viewModel.dismissMicPrompt()
    }

    val requestMic = {
        viewModel.dismissMicPrompt()
        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    // One system request at most. After it is answered (or if the user already
    // declined earlier), pressing voice never reopens a dialog: the voice bar
    // itself becomes a quiet "tap to enable" shortcut into Android settings.
    val onVoicePress = {
        val connected = connection as? ConnectionState.Connected
        when {
            connected == null -> Unit
            connected.supportedFeatures and RemoteFeatures.VOICE == 0 -> viewModel.voiceDown()
            micGranted -> viewModel.voiceDown()
            !settings.micPromptDismissed -> requestMic()
            else -> openAppSettings(context)
        }
    }
    val micBlocked = !micGranted && settings.micPromptDismissed

    // The TV viewer owns the display while open: hide the system bars only
    // after it has faded in, and restore them at the start of the close fade so
    // the screen underneath never jumps after the animation.
    val rootView = LocalView.current
    val window = (context as? Activity)?.window
    LaunchedEffect(tvViewerOpen, window) {
        if (window == null) return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, rootView)
        if (tvViewerOpen) {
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
                val controller = WindowCompat.getInsetsController(window, rootView)
                controller.show(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            }
        }
    }
    val closeTvViewer = {
        tvViewerOpen = false
        viewModel.stopTvScreen()
        viewModel.startNowPlayingWatch()
    }
    BackHandler(enabled = tvViewerOpen) { closeTvViewer() }

    RemoteBackground {
        Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            // Connection state is shown only as a red/green dot beside the
            // device name: green when connected, amber while connecting and red
            // when the TV isn't reachable.
            val statusColor = when (connection) {
                is ConnectionState.Connected -> MaterialTheme.colorScheme.tertiary
                is ConnectionState.Connecting, is ConnectionState.Reconnecting ->
                    MaterialTheme.colorScheme.secondary
                is ConnectionState.Failed -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            RemoteTopBar(
                deviceName = device?.name?.takeIf { it.isNotBlank() } ?: "Remote",
                deviceModel = device?.subtitle?.takeIf { it.isNotBlank() && it != device?.host },
                host = device?.host ?: "No TV",
                statusColor = statusColor,
                onBack = { viewModel.back() },
                onIrRemote = { viewModel.openIrRemote() },
                onSettings = { viewModel.openSettings() },
            )

            when (val state = connection) {
                is ConnectionState.Connected -> {
                    PowerRow(
                        viewModel = viewModel,
                        haptics = settings.hapticsEnabled,
                        shortcuts = settings.customShortcuts,
                        onLaunchShortcut = { packageName -> viewModel.launchShortcut(packageName) },
                        onEditShortcut = { slot ->
                            editingShortcut = slot
                            val appsState = tvApps
                            val needsLoad = appsState !is TvAppsState.Loaded && appsState !is TvAppsState.Loading
                            if (device != null && settings.adbApprovedDeviceId == device?.id && needsLoad) {
                                viewModel.loadTvApps()
                            }
                        },
                    )
                    SegmentedOptions(
                        options = RemoteMode.entries.map { it to it.label },
                        selected = mode,
                        onSelect = { mode = it },
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        when (mode) {
                            RemoteMode.REMOTE -> RemoteKeysTab(
                                viewModel = viewModel,
                                tvState = tvState,
                                haptics = settings.hapticsEnabled,
                                layout = settings.remoteLayout,
                                brightnessPercent = brightnessPercent,
                                adbVolumePercent = adbVolumePercent,
                            )

                            RemoteMode.TRACKPAD -> TouchpadTab(
                                viewModel = viewModel,
                                haptics = settings.hapticsEnabled,
                            )

                            RemoteMode.MEDIA -> MediaTab(
                                viewModel = viewModel,
                                haptics = settings.hapticsEnabled,
                                onOpenTvViewer = { tvViewerOpen = true },
                            )
                        }
                    }

                    // Always-visible bottom bar: the keyboard box button (the TV
                    // can also open it automatically when it asks for text) and
                    // the hold-to-talk voice pill.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .padding(top = 6.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        KeyboardButton(
                            fieldFocused = tvState.textField != null,
                            haptics = settings.hapticsEnabled,
                            onClick = viewModel::openKeyboard,
                        )
                        VoiceBar(
                            voice = voice,
                            voiceSupported = state.supportedFeatures and RemoteFeatures.VOICE != 0,
                            micBlocked = micBlocked,
                            haptics = settings.hapticsEnabled,
                            onPress = onVoicePress,
                            onRelease = { viewModel.voiceUp() },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                is ConnectionState.Connecting -> CenteredState(
                    title = "Connecting to ${state.deviceName}",
                    message = "Port 6466",
                    busy = true,
                    onBack = { viewModel.disconnectAndGoHome() },
                    backLabel = "Cancel",
                )

                is ConnectionState.Reconnecting -> CenteredState(
                    title = "Reconnecting to ${state.deviceName}",
                    message = "Attempt ${state.attempt} of ${state.maxAttempts}…",
                    busy = true,
                    onBack = { viewModel.disconnectAndGoHome() },
                    backLabel = "Stop trying",
                )

                is ConnectionState.Failed -> FailedConnectionState(
                    viewModel = viewModel,
                    state = state,
                )

                ConnectionState.Disconnected -> CenteredState(
                    title = "Not connected",
                    message = "${device?.name ?: "TV"} · disconnected",
                    busy = false,
                    onBack = { device?.let { viewModel.openRemote(it.id) } },
                    backLabel = "Reconnect",
                    secondaryLabel = "Back to TVs",
                    onSecondary = { viewModel.goHome() },
                )
            }
        }
        AnimatedVisibility(
            visible = tvViewerOpen,
            enter = smoothFadeIn(initialScale = 0.97f),
            exit = smoothFadeOut(targetScale = 0.97f),
            modifier = Modifier.fillMaxSize(),
        ) {
            TvScreenViewerOverlay(
                state = tvScreen,
                haptics = settings.hapticsEnabled,
                onClose = closeTvViewer,
                onRetry = viewModel::retryTvScreen,
                onKey = viewModel::keyTap,
                onOpenSettings = {
                    tvViewerOpen = false
                    viewModel.stopTvScreen()
                    viewModel.openSettings()
                },
                onMessage = { text, ok ->
                    viewModel.show(text, if (ok) MessageTone.SUCCESS else MessageTone.ERROR)
                },
            )
        }
        }
    }

    if (editingShortcut in 0 until AppShortcuts.SLOT_COUNT) {
        ShortcutPickerDialog(
            slot = editingShortcut,
            current = settings.customShortcuts,
            tvApps = (tvApps as? TvAppsState.Loaded)?.apps.orEmpty(),
            onSelect = { packageName ->
                viewModel.setCustomShortcut(editingShortcut, packageName)
                editingShortcut = -1
            },
            onReset = {
                viewModel.resetCustomShortcuts()
                editingShortcut = -1
            },
            onDismiss = { editingShortcut = -1 },
        )
    }
}

/**
 * Top bar for the remote: round back button, a soft device card showing the
 * TV name and live connection state, then IR Remote and Settings.
 */
@Composable
private fun RemoteTopBar(
    deviceName: String,
    deviceModel: String?,
    host: String,
    statusColor: Color,
    onBack: () -> Unit,
    onIrRemote: () -> Unit,
    onSettings: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconSurfaceButton(onClick = onBack) {
            Icon(
                imageVector = Lucide.ArrowLeft,
                contentDescription = "Back",
                modifier = Modifier.size(22.dp),
            )
        }
        Surface(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(14.dp),
            color = scheme.surfaceVariant.copy(alpha = 0.78f),
            contentColor = scheme.onSurface,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(statusColor),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = deviceName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = listOfNotNull(deviceModel, host).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        IconSurfaceButton(onClick = onIrRemote) {
            Icon(Lucide.RadioTower, contentDescription = "IR Remote", modifier = Modifier.size(21.dp))
        }
        IconSurfaceButton(onClick = onSettings) {
            Icon(Lucide.Settings, contentDescription = "Settings", modifier = Modifier.size(21.dp))
        }
    }
}

// ----------------------------------------------------------------------
// Connection placeholders
// ----------------------------------------------------------------------

@Composable
private fun CenteredState(
    title: String,
    message: String,
    busy: Boolean,
    onBack: () -> Unit,
    backLabel: String,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(110.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(92.dp),
                    strokeWidth = 3.dp,
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            }
            Icon(
                Lucide.Tv,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(42.dp),
            )
        }
        SpacerHeight(24.dp)
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
        )
        SpacerHeight(8.dp)
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        SpacerHeight(24.dp)
        Button(
            onClick = onBack,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = RoundedCornerShape(14.dp),
        ) {
            Text(backLabel)
        }
        if (secondaryLabel != null && onSecondary != null) {
            SpacerHeight(10.dp)
            OutlinedButton(
                onClick = onSecondary,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(secondaryLabel)
            }
        }
    }
}

@Composable
private fun FailedConnectionState(viewModel: AppViewModel, state: ConnectionState.Failed) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.error.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Lucide.Power,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(32.dp),
                    )
                }
                SpacerHeight(16.dp)
                Text(
                    text = "Couldn't connect to ${state.deviceName}",
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                )
                SpacerHeight(8.dp)
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                SpacerHeight(20.dp)
                Button(
                    onClick = { viewModel.retryConnection() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Lucide.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Try again")
                }
                SpacerHeight(10.dp)
                OutlinedButton(
                    onClick = { viewModel.pairAgainForActive() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(if (state.needsPairing) "Pair this TV again" else "Re-pair this TV")
                }
                SpacerHeight(8.dp)
                TextButton(onClick = { viewModel.goHome() }) {
                    Text("Back to TVs")
                }
            }
        }
    }
}

// ----------------------------------------------------------------------
// Remote tab
// ----------------------------------------------------------------------

/**
 * Power key row shown above the mode switcher, like the top key of a physical
 * remote. Beside the Power button sit four customizable app shortcuts that
 * default to SmartTube, Open Browser, VLC and NetMirror. Tap one to open the
 * app on the TV; long-press one to choose a different app.
 */
@Composable
private fun PowerRow(
    viewModel: AppViewModel,
    haptics: Boolean,
    shortcuts: List<String>,
    onLaunchShortcut: (String) -> Unit,
    onEditShortcut: (Int) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val slots = AppShortcuts.normalize(shortcuts)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(top = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HoldKey(
            onDown = { viewModel.keyTap(RemoteKeys.POWER) },
            onUp = {},
            modifier = Modifier.size(46.dp),
            hapticsEnabled = haptics,
            containerColor = scheme.error.copy(alpha = 0.14f),
            contentColor = scheme.error,
        ) {
            Icon(
                Lucide.Power,
                contentDescription = "Power",
                modifier = Modifier.size(22.dp),
            )
        }
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            slots.forEachIndexed { index, packageName ->
                ShortcutButton(
                    packageName = packageName,
                    index = index,
                    haptics = haptics,
                    onClick = { onLaunchShortcut(packageName) },
                    onLongClick = { onEditShortcut(index) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShortcutButton(
    packageName: String,
    index: Int,
    haptics: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = rememberHaptics(haptics)
    val label = TvAppLabels.labelFor(packageName)
    val accent = appMonogramColor(packageName, scheme)
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = 0.16f))
            .combinedClickable(
                onClick = {
                    haptic()
                    onClick()
                },
                onLongClick = {
                    haptic()
                    onLongClick()
                },
            )
            .semantics {
                contentDescription = "$label. Long-press to change shortcut ${index + 1}."
                role = Role.Button
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = appMonogram(label),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = accent,
            maxLines = 1,
        )
    }
}

@Composable
private fun ShortcutPickerDialog(
    slot: Int,
    current: List<String>,
    tvApps: List<TvApp>,
    onSelect: (String) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val candidates = remember(tvApps, current) {
        val map = LinkedHashMap<String, String>()
        tvApps.forEach { app -> map[app.packageName] = app.label }
        AppShortcuts.CURATED_PACKAGES.forEach { pkg -> map.putIfAbsent(pkg, TvAppLabels.labelFor(pkg)) }
        current.forEach { pkg -> map.putIfAbsent(pkg, TvAppLabels.labelFor(pkg)) }
        map.entries.map { it.key to it.value }
    }
    val selectedPackage = current.getOrNull(slot)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Shortcut ${slot + 1}") },
        text = {
            Column {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(candidates, key = { it.first }) { (packageName, label) ->
                        val selected = packageName == selectedPackage
                        val accent = appMonogramColor(packageName, scheme)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) scheme.primaryContainer else Color.Transparent)
                                .clickable { onSelect(packageName) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(accent.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = appMonogram(label),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = accent,
                                    maxLines = 1,
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = packageName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Lucide.Check,
                                    contentDescription = "Selected",
                                    tint = scheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
        dismissButton = {
            TextButton(onClick = onReset) { Text("Reset defaults") }
        },
    )
}

@Composable
private fun RemoteKeysTab(
    viewModel: AppViewModel,
    tvState: TvState,
    haptics: Boolean,
    layout: RemoteLayout,
    brightnessPercent: Int?,
    adbVolumePercent: Int?,
) {
    val scheme = MaterialTheme.colorScheme
    val volume = tvState.volume
    val muted = volume?.muted == true
    val volumePercent = volume?.let { TvLevels.volumePercent(it.level, it.max) }
        ?: adbVolumePercent
    val volumeLabel = when {
        volumePercent == null -> "--"
        muted -> "0%"
        else -> "$volumePercent%"
    }
    val brightnessLabel = brightnessPercent?.let { "$it%" } ?: "--"
    val exact = layout == RemoteLayout.EXACT
    // Center the controls in the space between the mode switch and the bottom
    // bar on tall phones, and let the same column scroll when it doesn't fit.
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val viewportHeight = maxHeight
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = viewportHeight)
                .padding(horizontal = 20.dp)
                .padding(top = 8.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val gap = if (exact) 8.dp else 10.dp
            val rockerWidth = if (exact) 44.dp else 46.dp
            val padSize = (maxWidth - (rockerWidth + gap) * 2)
                .coerceAtMost(if (exact) 236.dp else 232.dp)
                .coerceAtLeast(140.dp)
            val rockerHeight = (padSize * 0.66f).coerceAtLeast(96.dp)
            val volumeRocker: @Composable () -> Unit = {
                ScrollRocker(
                    label = "Volume",
                    valueText = volumeLabel,
                    upIcon = Lucide.Plus,
                    downIcon = Lucide.Minus,
                    center = {
                        RockerReadout(
                            icon = if (muted) Lucide.VolumeOff else Lucide.VolumeUp,
                            percentText = volumeLabel,
                            alert = muted,
                        )
                    },
                    upCode = RemoteKeys.VOLUME_UP,
                    downCode = RemoteKeys.VOLUME_DOWN,
                    viewModel = viewModel,
                    haptics = haptics,
                    modifier = Modifier
                        .width(rockerWidth)
                        .height(rockerHeight),
                )
            }
            val brightnessRocker: @Composable () -> Unit = {
                ScrollRocker(
                    label = "Brightness",
                    valueText = brightnessLabel,
                    upIcon = Lucide.Plus,
                    downIcon = Lucide.Minus,
                    center = {
                        RockerReadout(
                            icon = Lucide.Sun,
                            percentText = brightnessLabel,
                        )
                    },
                    upCode = RemoteKeys.BRIGHTNESS_UP,
                    downCode = RemoteKeys.BRIGHTNESS_DOWN,
                    viewModel = viewModel,
                    haptics = haptics,
                    modifier = Modifier
                        .width(rockerWidth)
                        .height(rockerHeight),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (exact) {
                    volumeRocker()
                    Dpad(
                        viewModel = viewModel,
                        haptics = haptics,
                        modifier = Modifier.size(padSize),
                    )
                    brightnessRocker()
                } else {
                    Dpad(
                        viewModel = viewModel,
                        haptics = haptics,
                        modifier = Modifier.size(padSize),
                    )
                    volumeRocker()
                    brightnessRocker()
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PillKey(
                icon = Lucide.ArrowLeft,
                label = "Back",
                code = RemoteKeys.BACK,
                viewModel = viewModel,
                haptics = haptics,
                modifier = Modifier.weight(1f),
            )
            PillKey(
                icon = Lucide.Home,
                label = "Home",
                code = RemoteKeys.HOME,
                viewModel = viewModel,
                haptics = haptics,
                modifier = Modifier.weight(1f),
            )
            PillKey(
                icon = if (muted) Lucide.VolumeUp else Lucide.VolumeOff,
                label = if (muted) "Unmute" else "Mute",
                code = RemoteKeys.MUTE,
                viewModel = viewModel,
                haptics = haptics,
                tapOnly = true,
                modifier = Modifier.weight(1f),
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "QUICK ACTIONS",
                style = MaterialTheme.typography.labelSmall,
                letterSpacing = 0.9.sp,
                fontWeight = FontWeight.Medium,
                color = scheme.onSurfaceVariant.copy(alpha = 0.75f),
                modifier = Modifier.padding(start = 4.dp),
            )
            QuickActionsGrid(viewModel = viewModel, haptics = haptics)
        }
        }
    }
}

@Composable
private fun KeyboardButton(
    fieldFocused: Boolean,
    haptics: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = rememberHaptics(haptics)
    Surface(
        onClick = {
            haptic()
            onClick()
        },
        modifier = Modifier.size(56.dp),
        shape = CircleShape,
        color = if (fieldFocused) scheme.primaryContainer else scheme.surfaceVariant,
        contentColor = if (fieldFocused) scheme.primary else scheme.onSurface,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Lucide.Keyboard,
                contentDescription = if (fieldFocused) {
                    "Open keyboard. The TV has a text field focused."
                } else {
                    "Open keyboard"
                },
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun PillKey(
    icon: ImageVector,
    label: String,
    code: Int,
    viewModel: AppViewModel,
    haptics: Boolean,
    modifier: Modifier = Modifier,
    tapOnly: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    HoldKey(
        onDown = { if (tapOnly) viewModel.keyTap(code) else viewModel.keyDown(code) },
        onUp = { if (!tapOnly) viewModel.keyUp(code) },
        modifier = modifier.height(48.dp),
        hapticsEnabled = haptics,
        shape = CircleShape,
        containerColor = scheme.surfaceVariant,
        contentColor = scheme.onSurface,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(19.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Circular D-pad drawn as four soft arc wedges around a centre OK key.
 * Press and slide across directions without lifting the finger; releasing or
 * leaving the pad always sends the matching key-up.
 */
@Composable
private fun Dpad(
    viewModel: AppViewModel,
    haptics: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = rememberHaptics(haptics)
    var active by remember { mutableStateOf<Int?>(null) }
    val latestActive by rememberUpdatedState(active)

    DisposableEffect(Unit) {
        onDispose { latestActive?.let { viewModel.keyUp(it) } }
    }

    Box(
        modifier = modifier
            .semantics { contentDescription = "Directional pad. Slide to navigate, tap the centre to select." }
            .pointerInput(viewModel) {
                val radius = minOf(size.width, size.height) / 2f
                val center = Offset(size.width / 2f, size.height / 2f)
                fun codeAt(position: Offset): Int? {
                    val dx = position.x - center.x
                    val dy = position.y - center.y
                    val dist = hypot(dx, dy)
                    if (dist > radius * 1.02f) return null
                    if (dist <= radius * 0.42f) return RemoteKeys.DPAD_CENTER
                    val angle = Math.toDegrees(atan2(dy, dx).toDouble()).toFloat()
                    return when {
                        angle > -135f && angle <= -45f -> RemoteKeys.DPAD_UP
                        angle > -45f && angle <= 45f -> RemoteKeys.DPAD_RIGHT
                        angle > 45f && angle <= 135f -> RemoteKeys.DPAD_DOWN
                        else -> RemoteKeys.DPAD_LEFT
                    }
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var code = codeAt(down.position)
                    try {
                        if (code != null) {
                            active = code
                            haptic()
                            viewModel.keyDown(code)
                        }
                        down.consume()
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            val next = codeAt(change.position)
                            if (next != code) {
                                if (code != null) viewModel.keyUp(code)
                                if (next != null) {
                                    haptic()
                                    viewModel.keyDown(next)
                                }
                                code = next
                                active = next
                            }
                            change.consume()
                        }
                    } finally {
                        if (code != null) viewModel.keyUp(code)
                        active = null
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val segmentColor = scheme.surfaceVariant
        val segmentActive = scheme.primaryContainer
        val markerColor = scheme.onSurface.copy(alpha = 0.9f)
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            val center = Offset(size.width / 2f, size.height / 2f)
            val outer = r * 0.98f
            val inner = r * 0.415f
            val centerRadius = r * 0.375f
            val mid = (outer + inner) / 2f
            val centers = floatArrayOf(-90f, 0f, 90f, 180f)
            val codes = intArrayOf(
                RemoteKeys.DPAD_UP,
                RemoteKeys.DPAD_RIGHT,
                RemoteKeys.DPAD_DOWN,
                RemoteKeys.DPAD_LEFT,
            )
            val outerRect = Rect(center.x - outer, center.y - outer, center.x + outer, center.y + outer)
            val innerRect = Rect(center.x - inner, center.y - inner, center.x + inner, center.y + inner)
            // Four clean annular wedges that together form one circle.
            for (i in centers.indices) {
                val selected = active == codes[i]
                val start = centers[i] - 45f
                val end = start + 90f
                val wedge = Path().apply {
                    arcTo(outerRect, start, 90f, true)
                    val endRad = Math.toRadians(end.toDouble())
                    lineTo(
                        center.x + (inner * cos(endRad)).toFloat(),
                        center.y + (inner * sin(endRad)).toFloat(),
                    )
                    arcTo(innerRect, end, -90f, false)
                    close()
                }
                drawPath(
                    path = wedge,
                    color = if (selected) segmentActive else segmentColor,
                )
            }
            // Thin background-coloured channels separate the wedges and round
            // their corners without breaking the circular silhouette.
            val gapWidth = 3.dp.toPx()
            val gapStart = inner * 0.94f
            val gapEnd = outer + 0.5f
            for (angle in floatArrayOf(45f, 135f, 225f, 315f)) {
                val rad = Math.toRadians(angle.toDouble())
                val dx = cos(rad).toFloat()
                val dy = sin(rad).toFloat()
                drawLine(
                    color = scheme.background,
                    start = Offset(center.x + dx * gapStart, center.y + dy * gapStart),
                    end = Offset(center.x + dx * gapEnd, center.y + dy * gapEnd),
                    strokeWidth = gapWidth,
                    cap = StrokeCap.Round,
                )
            }
            // Solid direction markers in the middle of each wedge.
            val tri = r * 0.058f
            for (i in centers.indices) {
                val selected = active == codes[i]
                val a = Math.toRadians(centers[i].toDouble())
                val cx = center.x + (mid * cos(a)).toFloat()
                val cy = center.y + (mid * sin(a)).toFloat()
                val tip = Offset(
                    cx + (cos(a) * tri * 1.25f).toFloat(),
                    cy + (sin(a) * tri * 1.25f).toFloat(),
                )
                val left = Offset(
                    cx + (cos(a + 2.1) * tri).toFloat(),
                    cy + (sin(a + 2.1) * tri).toFloat(),
                )
                val right = Offset(
                    cx + (cos(a - 2.1) * tri).toFloat(),
                    cy + (sin(a - 2.1) * tri).toFloat(),
                )
                val path = Path().apply {
                    moveTo(tip.x, tip.y)
                    lineTo(left.x, left.y)
                    lineTo(right.x, right.y)
                    close()
                }
                drawPath(
                    path = path,
                    color = if (selected) scheme.primary else markerColor,
                )
            }
            // Centre OK key.
            drawCircle(
                color = if (active == RemoteKeys.DPAD_CENTER) {
                    scheme.primary.copy(alpha = 0.34f)
                } else {
                    scheme.primaryContainer
                },
                radius = centerRadius,
                center = center,
            )
        }
        Text(
            text = "OK",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = scheme.primary,
        )
    }
}

private enum class RockerStep { NONE, UP, DOWN }

/**
 * Vertical pill for volume/brightness. Tap the top or bottom end for one step,
 * or slide a finger up/down the pill to step repeatedly (one step per ~22 dp).
 * Every step is a real SHORT key press, so the TV's own volume/brightness OSD
 * reacts. The center shows the live percentage.
 */
@Composable
private fun ScrollRocker(
    label: String,
    valueText: String? = null,
    upIcon: ImageVector,
    downIcon: ImageVector,
    center: @Composable () -> Unit,
    upCode: Int,
    downCode: Int,
    viewModel: AppViewModel,
    haptics: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val tick = rememberRockerTick(haptics)
    val density = LocalDensity.current
    val stepPx = with(density) { 22.dp.toPx() }
    val slopPx = with(density) { 5.dp.toPx() }
    var highlight by remember { mutableStateOf(RockerStep.NONE) }
    var pulseTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(pulseTick) {
        if (pulseTick > 0 && highlight != RockerStep.NONE) {
            delay(190)
            highlight = RockerStep.NONE
        }
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(scheme.surfaceVariant)
            .semantics {
                role = Role.Button
                contentDescription = if (valueText != null) {
                    "$label $valueText: tap the top or bottom, or slide up and down"
                } else {
                    "$label: tap the top or bottom, or slide up and down"
                }
            }
            .pointerInput(upCode, downCode) {
                val heightPx = size.height.toFloat()
                fun zoneFor(y: Float): RockerStep = when {
                    y < heightPx * 0.36f -> RockerStep.UP
                    y > heightPx * 0.64f -> RockerStep.DOWN
                    else -> RockerStep.NONE
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startY = down.position.y
                    val tapZone = zoneFor(startY)
                    var dragging = false
                    var lastY = startY
                    var acc = 0f
                    fun send(step: RockerStep) {
                        // One detent tick per adjustment step, fired in lockstep
                        // with the key so touch feedback and TV change coincide.
                        tick()
                        if (step == RockerStep.UP) viewModel.keyTap(upCode) else viewModel.keyTap(downCode)
                        highlight = step
                        pulseTick++
                    }
                    try {
                        // React on press, not release, so the detent feels instant.
                        if (tapZone != RockerStep.NONE) send(tapZone)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                break
                            }
                            val dy = change.position.y - lastY
                            lastY = change.position.y
                            if (!dragging) {
                                val total = change.position.y - startY
                                if (abs(total) > slopPx) {
                                    dragging = true
                                    acc = total
                                }
                            } else {
                                acc += dy
                            }
                            if (dragging) {
                                while (abs(acc) >= stepPx) {
                                    val up = acc < 0f
                                    acc -= if (up) -stepPx else stepPx
                                    send(if (up) RockerStep.UP else RockerStep.DOWN)
                                }
                                change.consume()
                            }
                        }
                    } finally {
                        highlight = RockerStep.NONE
                    }
                }
            }
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        RockerEnd(
            active = highlight == RockerStep.UP,
            modifier = Modifier.weight(1f),
        ) {
            Icon(
                imageVector = upIcon,
                contentDescription = null,
                tint = if (highlight == RockerStep.UP) scheme.primary else scheme.onSurface,
                modifier = Modifier.size(22.dp),
            )
        }
        Box(
            modifier = Modifier.padding(vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            center()
        }
        RockerEnd(
            active = highlight == RockerStep.DOWN,
            modifier = Modifier.weight(1f),
        ) {
            Icon(
                imageVector = downIcon,
                contentDescription = null,
                tint = if (highlight == RockerStep.DOWN) scheme.primary else scheme.onSurface,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun RockerReadout(
    icon: ImageVector,
    percentText: String,
    alert: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (alert) scheme.error else scheme.onSurfaceVariant,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = percentText,
            fontSize = 11.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (alert) scheme.error else scheme.onSurface,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun RockerEnd(
    active: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val background by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        animationSpec = tween(120),
        label = "rockerEnd",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun WideHoldKey(
    icon: ImageVector,
    label: String,
    code: Int,
    viewModel: AppViewModel,
    haptics: Boolean,
    modifier: Modifier = Modifier,
) {
    HoldKey(
        onDown = { viewModel.keyDown(code) },
        onUp = { viewModel.keyUp(code) },
        modifier = modifier.height(48.dp),
        hapticsEnabled = haptics,
        shape = RoundedCornerShape(18.dp),
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun MediaTab(
    viewModel: AppViewModel,
    haptics: Boolean,
    onOpenTvViewer: () -> Unit,
) {
    val nowPlaying by viewModel.nowPlaying.collectAsStateWithLifecycle()
    val tvScreen by viewModel.tvScreen.collectAsStateWithLifecycle()
    val recording by viewModel.tvRecording.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    DisposableEffect(Unit) {
        viewModel.startNowPlayingWatch()
        onDispose {
            viewModel.stopNowPlayingWatch()
            viewModel.stopTvScreen()
            // Leaving the Media tab finishes any running capture and saves it.
            viewModel.stopTvRecording()
        }
    }
    val dispatchSeek: (Int) -> Unit = remember(viewModel, scope) {
        { steps ->
            if (steps != 0) {
                scope.launch {
                    val key = if (steps > 0) RemoteKeys.DPAD_RIGHT else RemoteKeys.DPAD_LEFT
                    repeat(abs(steps)) {
                        viewModel.keyTap(key)
                        delay(45)
                    }
                }
            }
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PlayerOverlay(
            state = nowPlaying,
            haptics = haptics,
            onEnable = viewModel::connectNowPlaying,
            onRetry = viewModel::retryNowPlaying,
            onPrevious = viewModel::musicPrevious,
            onPlayPause = { viewModel.keyTap(RemoteKeys.MEDIA_PLAY_PAUSE) },
            onNext = { viewModel.keyTap(RemoteKeys.MEDIA_NEXT) },
            onSeekBack = { viewModel.keyTap(RemoteKeys.DPAD_LEFT) },
            onSeekForward = { viewModel.keyTap(RemoteKeys.DPAD_RIGHT) },
            onSeekFraction = viewModel::seekToFraction,
            onSeekSteps = dispatchSeek,
            onMute = { viewModel.keyTap(RemoteKeys.VOLUME_MUTE) },
            onStop = { viewModel.keyTap(RemoteKeys.MEDIA_STOP) },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ScreenActionTile(
                icon = Lucide.Tv,
                label = "TV screen",
                active = tvScreen !is TvScreenState.Off,
                haptics = haptics,
                onClick = {
                    if (tvScreen is TvScreenState.Off) viewModel.toggleTvScreen()
                    // Free the debugging bridge for the capture loop while the
                    // full-screen viewer is open: lowest possible frame latency.
                    viewModel.stopNowPlayingWatch()
                    onOpenTvViewer()
                },
                modifier = Modifier.weight(1f),
            )
            ScreenActionTile(
                icon = Lucide.Cast,
                label = "Cast phone",
                active = false,
                haptics = haptics,
                onClick = {
                    val opened = openSystemScreenCast(context)
                    viewModel.show(
                        if (opened) {
                            "Opened the phone's Cast settings. Pick your TV there to mirror."
                        } else {
                            "This phone has no Cast settings screen. Open Quick Settings and tap Cast / Screen cast."
                        },
                        if (opened) MessageTone.INFO else MessageTone.ERROR,
                    )
                },
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val recordingLabel = when (recording) {
                TvRecordingState.Idle -> "Record screen"
                TvRecordingState.Starting -> "Starting…"
                is TvRecordingState.Recording -> "Stop recording"
                TvRecordingState.Finishing -> "Saving…"
            }
            ScreenActionTile(
                icon = if (recording is TvRecordingState.Recording) Lucide.Stop else Lucide.Video,
                label = recordingLabel,
                active = recording !is TvRecordingState.Idle,
                haptics = haptics,
                onClick = { viewModel.toggleTvRecording() },
                modifier = Modifier.weight(1f),
            )
            ScreenActionTile(
                icon = Lucide.Folder,
                label = "File manager",
                active = false,
                haptics = haptics,
                onClick = { viewModel.openTvFiles() },
                modifier = Modifier.weight(1f),
            )
        }
        if (recording is TvRecordingState.Recording) {
            Text(
                text = "Recording the TV screen (video only, up to 3 minutes). HDMI/AV inputs won't be captured.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * Opens the phone's own screen-cast settings screen. Android exposes no public
 * API to start system screen mirroring from a third-party app (that needs a
 * cloud Cast SDK or an OEM private intent), so the honest action is to open
 * the phone's Cast / wireless-display page where the user picks the TV.
 * Returns true only when a real settings activity was resolved and opened.
 */
private fun openSystemScreenCast(context: Context): Boolean {
    val candidates = listOf(
        "android.settings.CAST_SETTINGS",
        "android.settings.WIFI_DISPLAY_SETTINGS",
    )
    for (action in candidates) {
        val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Try to start each settings screen directly: an activity that really
        // opens counts as success, an unresolvable one throws and we move on.
        if (runCatching { context.startActivity(intent) }.isSuccess) return true
    }
    return false
}

private const val SEEK_STEP_MS = 10_000L
private const val SEEK_MAX_CLICK_STEPS = 12

@Composable
private fun PlayerOverlay(
    state: TvNowPlayingState,
    haptics: Boolean,
    onEnable: () -> Unit,
    onRetry: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onSeekSteps: (Int) -> Unit,
    onMute: () -> Unit,
    onStop: () -> Unit,
) {
    val info = (state as? TvNowPlayingState.Watching)?.info
    val playing = info?.status == PlaybackStatus.PLAYING
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFF16181D))
            .border(1.dp, Color.White.copy(alpha = 0.07f), shape)
            .padding(horizontal = 18.dp, vertical = 18.dp),
    ) {
        // Status line: live state dot + player name.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(
                        if (info != null) statusDotColor(info.status)
                        else Color.White.copy(alpha = 0.35f),
                    ),
            )
            Text(
                text = if (info != null) {
                    "${info.status.label} · ${TvAppLabels.labelFor(info.packageName)}"
                } else {
                    "Media"
                },
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = overlayTitle(info, state),
            color = Color.White,
            fontSize = 23.sp,
            lineHeight = 27.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val subtitle = overlaySubtitle(info, state)
        if (subtitle.isNotEmpty()) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = subtitle,
                color = Color.White.copy(alpha = 0.68f),
                fontSize = 14.sp,
                lineHeight = 18.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        when (state) {
            TvNowPlayingState.NeedsPermission -> OverlayTextButton(
                label = "Show what's playing",
                haptics = haptics,
                onClick = onEnable,
                modifier = Modifier.padding(top = 10.dp),
            )
            is TvNowPlayingState.Unavailable -> OverlayTextButton(
                label = "Retry",
                haptics = haptics,
                onClick = onRetry,
                modifier = Modifier.padding(top = 10.dp),
            )
            else -> Unit
        }
        Spacer(Modifier.height(14.dp))
        if (info != null) {
            PlayerSeekBar(
                info = info,
                haptics = haptics,
                modifier = Modifier.fillMaxWidth(),
                onSeekFraction = onSeekFraction,
                onSeekSteps = onSeekSteps,
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 16.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.22f)),
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            OverlayTransportButton(
                icon = Lucide.SkipPrevious,
                contentDescription = "Previous",
                haptics = haptics,
                onClick = onPrevious,
            )
            // SmartTube ignores MEDIA_REWIND/FAST_FORWARD; the D-pad
            // left/right keys are the real -10 s/+10 s seeks.
            SeekStepButton(
                icon = Lucide.RotateCcw,
                contentDescription = "Back 10 seconds",
                haptics = haptics,
                onClick = onSeekBack,
            )
            OverlayPrimaryPlayButton(
                playing = playing,
                haptics = haptics,
                onClick = onPlayPause,
            )
            SeekStepButton(
                icon = Lucide.RotateCw,
                contentDescription = "Forward 10 seconds",
                haptics = haptics,
                onClick = onSeekForward,
            )
            OverlayTransportButton(
                icon = Lucide.SkipNext,
                contentDescription = "Next",
                haptics = haptics,
                onClick = onNext,
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OverlayUtilityPill(
                icon = Lucide.VolumeOff,
                label = "Mute",
                haptics = haptics,
                onClick = onMute,
                modifier = Modifier.weight(1f),
            )
            OverlayUtilityPill(
                icon = Lucide.Stop,
                label = "Stop",
                haptics = haptics,
                onClick = onStop,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun OverlayTextButton(
    label: String,
    haptics: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tick = rememberHaptics(haptics)
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.16f))
            .border(
                1.dp,
                if (focused) Color.White.copy(alpha = 0.8f) else Color.Transparent,
                CircleShape,
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(role = Role.Button) {
                tick()
                onClick()
            }
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun OverlayPrimaryPlayButton(
    playing: Boolean,
    haptics: Boolean,
    onClick: () -> Unit,
) {
    val tick = rememberHaptics(haptics)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 800f),
        label = "overlayPrimaryScale",
    )
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = Modifier
            .size(64.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(Color(0xFFEFF3F4))
            .border(
                2.dp,
                if (focused) Color(0xFFB9D7FF) else Color.Transparent,
                shape,
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
            ) {
                tick()
                onClick()
            }
            .semantics { contentDescription = if (playing) "Pause" else "Play or pause" },
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(
            targetState = playing,
            animationSpec = tween(180),
            label = "overlayPlayPause",
        ) { isPlaying ->
            PlayerPlayPauseGlyph(
                playing = isPlaying,
                tint = Color(0xFF15171B),
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

@Composable
private fun OverlayTransportButton(
    icon: ImageVector,
    contentDescription: String,
    haptics: Boolean,
    onClick: () -> Unit,
) {
    val tick = rememberHaptics(haptics)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 800f),
        label = "overlayTransportScale",
    )
    Box(
        modifier = Modifier
            .size(42.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(
                if (focused || pressed) Color.White.copy(alpha = 0.14f) else Color.Transparent,
            )
            .border(
                1.5.dp,
                if (focused) Color(0xFFB9D7FF) else Color.Transparent,
                CircleShape,
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
            ) {
                tick()
                onClick()
            }
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun SeekStepButton(
    icon: ImageVector,
    contentDescription: String,
    haptics: Boolean,
    onClick: () -> Unit,
) {
    val tick = rememberHaptics(haptics)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 800f),
        label = "seekStepScale",
    )
    Box(
        modifier = Modifier
            .size(46.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(
                if (focused || pressed) Color.White.copy(alpha = 0.14f) else Color.Transparent,
            )
            .border(
                1.5.dp,
                if (focused) Color(0xFFB9D7FF) else Color.Transparent,
                CircleShape,
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
            ) {
                tick()
                onClick()
            }
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(30.dp),
        )
        Text(
            text = "10",
            color = Color.White,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun OverlayUtilityPill(
    icon: ImageVector,
    label: String,
    haptics: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tick = rememberHaptics(haptics)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .height(44.dp)
            .clip(CircleShape)
            .background(
                if (pressed) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.09f),
            )
            .border(
                1.5.dp,
                if (focused) Color(0xFFB9D7FF) else Color.Transparent,
                CircleShape,
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
            ) {
                tick()
                onClick()
            },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.9f),
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun ScreenActionTile(
    icon: ImageVector,
    label: String,
    active: Boolean,
    haptics: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val tick = rememberHaptics(haptics)
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .height(52.dp)
            .clip(shape)
            .background(
                if (active) scheme.primary.copy(alpha = 0.18f) else scheme.surface,
            )
            .border(
                1.dp,
                if (focused) scheme.primary else scheme.outlineVariant.copy(alpha = 0.8f),
                shape,
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(role = Role.Button) {
                tick()
                onClick()
            }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) scheme.primary else scheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (active) scheme.primary else scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Full-screen live view of the TV with the real remote controls around it:
 * D-pad cluster on top, display tools (fit/fill, rotate, mute, play/pause),
 * the TV frame in the middle and Settings/Home/Back/Close at the bottom.
 * Everything sends real keys except the local display toggles.
 */
/**
 * Immersive full-screen live view of the TV. The picture fills the screen and
 * accepts touch gestures (tap = OK, swipe = a D-pad direction); the control
 * overlays (D-pad, display tools, Settings/Home/Back/Close) fade in and out
 * from the hide handle so the picture can stay unobstructed.
 */
@Composable
private fun TvScreenViewerOverlay(
    state: TvScreenState,
    haptics: Boolean,
    onClose: () -> Unit,
    onRetry: () -> Unit,
    onKey: (Int) -> Unit,
    onOpenSettings: () -> Unit,
    onMessage: (String, Boolean) -> Unit,
) {
        var fit by remember { mutableStateOf(true) }
        var rotation by remember { mutableIntStateOf(0) }
        var controlsVisible by remember { mutableStateOf(true) }
        val tick = rememberHaptics(haptics)
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val liveFrame = (state as? TvScreenState.Live)?.frame
        val shownFrame = remember(liveFrame, rotation) {
            when {
                liveFrame == null -> null
                rotation == 0 -> liveFrame
                else -> Bitmap.createBitmap(
                    liveFrame,
                    0,
                    0,
                    liveFrame.width,
                    liveFrame.height,
                    Matrix().apply { postRotate(rotation.toFloat()) },
                    true,
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val stepPx = 44.dp.toPx()
                        var anchor = down.position
                        var lastPosition = down.position
                        var lastSentAt = 0L
                        var consumed = false
                        var sentDirection = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.isConsumed) {
                                consumed = true
                                break
                            }
                            lastPosition = change.position
                            if (!change.pressed) break
                            val dx = change.position.x - anchor.x
                            val dy = change.position.y - anchor.y
                            if ((abs(dx) >= stepPx || abs(dy) >= stepPx) &&
                                SystemClock.uptimeMillis() - lastSentAt >= 55L
                            ) {
                                val horizontal = abs(dx) >= abs(dy)
                                onKey(
                                    if (horizontal) {
                                        // Inverted horizontal touch control: drag right = Left, drag left = Right.
                                        if (dx > 0) RemoteKeys.DPAD_LEFT else RemoteKeys.DPAD_RIGHT
                                    } else {
                                        // Inverted vertical touch control: drag down = Up, drag up = Down.
                                        if (dy > 0) RemoteKeys.DPAD_UP else RemoteKeys.DPAD_DOWN
                                    },
                                )
                                tick()
                                sentDirection = true
                                lastSentAt = SystemClock.uptimeMillis()
                                // Step the anchor forward by one threshold in the
                                // direction of travel so dragging keeps scrolling
                                // without waiting for the finger to lift.
                                anchor = if (horizontal) {
                                    Offset(anchor.x + sign(dx) * stepPx, change.position.y)
                                } else {
                                    Offset(change.position.x, anchor.y + sign(dy) * stepPx)
                                }
                            }
                        }
                        // Let the buttons handle their own taps.
                        if (consumed) return@awaitEachGesture
                        val dx = lastPosition.x - down.position.x
                        val dy = lastPosition.y - down.position.y
                        if (!sentDirection && abs(dx) < stepPx && abs(dy) < stepPx) {
                            tick()
                            onKey(RemoteKeys.DPAD_CENTER)
                        }
                    }
                },
        ) {
            when (state) {
                is TvScreenState.Live -> {
                    if (shownFrame != null) {
                        Image(
                            bitmap = shownFrame.asImageBitmap(),
                            contentDescription = "Live TV screen",
                            contentScale = if (fit) ContentScale.Fit else ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    if (state.black && controlsVisible) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color.Black.copy(alpha = 0.72f))
                                .padding(horizontal = 18.dp, vertical = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "The TV is showing a black frame",
                                color = Color.White,
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = "Android TV only shares its own apps. HDMI / AV inputs and DRM-protected video stay black in screen capture.",
                                color = Color.White.copy(alpha = 0.72f),
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    if (state.fps > 0f) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(start = 10.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.55f))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF5FD08E)),
                            )
                            Text(
                                text = "${state.fps.roundToInt()} fps",
                                color = Color.White.copy(alpha = 0.85f),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
                TvScreenState.Starting -> Text(
                    text = "Connecting to the TV…",
                    color = Color.White.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.align(Alignment.Center),
                )
                is TvScreenState.Failed -> Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = state.message,
                        color = Color.White.copy(alpha = 0.8f),
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                    TextButton(onClick = onRetry) {
                        Text("Retry", fontWeight = FontWeight.SemiBold)
                    }
                }
                TvScreenState.Off -> Unit
            }

            AnimatedVisibility(
                visible = controlsVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0A0B0D).copy(alpha = 0.72f))
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ViewerSquareKey(Lucide.ArrowUp, "Up", haptics) { onKey(RemoteKeys.DPAD_UP) }
                        ViewerSquareKey(Lucide.ArrowLeft, "Left", haptics) {
                            onKey(RemoteKeys.DPAD_LEFT)
                        }
                        ViewerSquareKey(null, "OK", haptics) { onKey(RemoteKeys.DPAD_CENTER) }
                        ViewerSquareKey(Lucide.ArrowRight, "Right", haptics) {
                            onKey(RemoteKeys.DPAD_RIGHT)
                        }
                        ViewerSquareKey(Lucide.ArrowDown, "Down", haptics) {
                            onKey(RemoteKeys.DPAD_DOWN)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        ViewerRoundKey(
                            icon = Lucide.Maximize,
                            contentDescription = if (fit) "Fill the screen" else "Fit the screen",
                            haptics = haptics,
                        ) { fit = !fit }
                        ViewerRoundKey(
                            icon = Lucide.RotateCw,
                            contentDescription = "Rotate the screen",
                            haptics = haptics,
                        ) { rotation = (rotation + 90) % 360 }
                        ViewerRoundKey(
                            icon = Lucide.VolumeOff,
                            contentDescription = "Mute the TV",
                            haptics = haptics,
                        ) { onKey(RemoteKeys.VOLUME_MUTE) }
                        ViewerRoundKey(
                            icon = Lucide.Play,
                            contentDescription = "Play or pause",
                            haptics = haptics,
                        ) { onKey(RemoteKeys.MEDIA_PLAY_PAUSE) }
                        ViewerRoundKey(
                            icon = Lucide.Camera,
                            contentDescription = "Save screenshot",
                            haptics = haptics,
                        ) {
                            val frame = shownFrame
                            if (frame == null) {
                                onMessage("No TV screen frame to save yet.", false)
                            } else {
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) {
                                        ScreenshotStore.save(context, frame)
                                    }
                                    result.onSuccess { onMessage(it, true) }
                                        .onFailure {
                                            onMessage(
                                                "Couldn't save the screenshot: ${it.message ?: "unknown error"}.",
                                                false,
                                            )
                                        }
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = controlsVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0A0B0D).copy(alpha = 0.72f))
                        .padding(top = 8.dp, bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "HDMI/AV and DRM-protected video stay black: the TV only shares its own display.",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.55f),
                        textAlign = TextAlign.Center,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ViewerRoundKey(Lucide.Settings, "Settings", haptics, onOpenSettings)
                        ViewerRoundKey(Lucide.Home, "Home", haptics) { onKey(RemoteKeys.HOME) }
                        ViewerRoundKey(Lucide.ArrowLeft, "Back", haptics) {
                            onKey(RemoteKeys.BACK)
                        }
                        ViewerRoundKey(Lucide.Close, "Close TV screen", haptics, onClose)
                    }
                    ViewerHideHandle(
                        icon = Lucide.ChevronDown,
                        contentDescription = "Hide controls",
                        haptics = haptics,
                    ) { controlsVisible = false }
                }
            }

            AnimatedVisibility(
                visible = !controlsVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 20.dp),
            ) {
                ViewerHideHandle(
                    icon = Lucide.ChevronUp,
                    contentDescription = "Show controls",
                    haptics = haptics,
                ) { controlsVisible = true }
            }
        }
}

@Composable
private fun ViewerHideHandle(
    icon: ImageVector,
    contentDescription: String,
    haptics: Boolean,
    onClick: () -> Unit,
) {
    val tick = rememberHaptics(haptics)
    Box(
        modifier = Modifier
            .size(width = 52.dp, height = 26.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.14f))
            .clickable(role = Role.Button) {
                tick()
                onClick()
            }
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun ViewerSquareKey(
    icon: ImageVector?,
    contentDescription: String,
    haptics: Boolean,
    onClick: () -> Unit,
) {
    val tick = rememberHaptics(haptics)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.9f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 800f),
        label = "viewerSquareScale",
    )
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = Modifier
            .size(58.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(Color.White.copy(alpha = if (focused) 0.16f else 0.09f))
            .border(1.5.dp, if (focused) Color(0xFFB9D7FF) else Color.Transparent, shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
            ) {
                tick()
                onClick()
            }
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(24.dp))
        } else {
            Text("OK", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ViewerRoundKey(
    icon: ImageVector,
    contentDescription: String,
    haptics: Boolean,
    onClick: () -> Unit,
) {
    val tick = rememberHaptics(haptics)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 800f),
        label = "viewerRoundScale",
    )
    Box(
        modifier = Modifier
            .size(48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(Color.White.copy(alpha = if (focused) 0.16f else 0.09f))
            .border(1.5.dp, if (focused) Color(0xFFB9D7FF) else Color.Transparent, CircleShape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
            ) {
                tick()
                onClick()
            }
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
    }
}


private const val SEEK_CONFIRM_TOLERANCE_MS = 3_000L

@Composable
private fun PlayerSeekBar(
    info: TvNowPlaying,
    haptics: Boolean,
    modifier: Modifier = Modifier,
    onSeekFraction: (Float) -> Unit,
    onSeekSteps: (Int) -> Unit,
) {
    val anchor = remember(info) { SystemClock.elapsedRealtime() }
    var nowElapsed by remember(info) { mutableStateOf(anchor) }
    LaunchedEffect(info) {
        nowElapsed = SystemClock.elapsedRealtime()
        while (true) {
            delay(250)
            nowElapsed = SystemClock.elapsedRealtime()
        }
    }
    val position = info.positionAt(anchor, nowElapsed).coerceAtLeast(0L)
    val duration = info.durationMs?.takeIf { it > 0L }
    val fraction = duration?.let { (position.toFloat() / it.toFloat()).coerceIn(0f, 1f) }

    val tick = rememberRockerTick(haptics)
    val stepPx = with(LocalDensity.current) { 22.dp.toPx() }
    val latestFraction by rememberUpdatedState(fraction)
    val latestDuration by rememberUpdatedState(duration)
    val latestOnSeekFraction by rememberUpdatedState(onSeekFraction)
    val latestOnSeekSteps by rememberUpdatedState(onSeekSteps)

    var dragging by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableStateOf<Float?>(null) }

    // Optimistic target while the TV's own seek bar tap is in flight. Cleared
    // as soon as the TV reports a position at the target, or after a timeout
    // so the dot always falls back to the real position.
    var pendingTargetMs by remember { mutableStateOf<Long?>(null) }
    var stepsFeedback by remember { mutableIntStateOf(0) }
    var scrubFraction by remember { mutableStateOf<Float?>(null) }

    LaunchedEffect(info.positionMs) {
        val target = pendingTargetMs ?: return@LaunchedEffect
        if (abs(info.positionMs - target) <= SEEK_CONFIRM_TOLERANCE_MS) pendingTargetMs = null
    }
    // A seek on the TV buffers before it lands. Keep showing the optimistic
    // target while the TV reports BUFFERING and only fall back to the stale
    // TV position after a timeout once playback is running again.
    LaunchedEffect(pendingTargetMs) {
        val target = pendingTargetMs ?: return@LaunchedEffect
        delay(20_000)
        if (pendingTargetMs == target) pendingTargetMs = null
    }
    LaunchedEffect(pendingTargetMs, info.status) {
        val target = pendingTargetMs ?: return@LaunchedEffect
        if (info.status == PlaybackStatus.BUFFERING) return@LaunchedEffect
        delay(8_000)
        if (pendingTargetMs == target) pendingTargetMs = null
    }
    LaunchedEffect(dragging, stepsFeedback) {
        if (!dragging && stepsFeedback != 0) {
            delay(1300)
            stepsFeedback = 0
            scrubFraction = null
        }
    }

    // With a reported duration the dot sits at the real current timestamp (or
    // the finger / target while scrubbing). Without one it rests at the very
    // start (00:00) so it never implies fake progress.
    val dotFraction = when {
        dragFraction != null -> dragFraction!!
        pendingTargetMs != null && duration != null ->
            (pendingTargetMs!!.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
        fraction != null -> fraction
        else -> scrubFraction ?: 0f
    }
    val previewPosition = when {
        dragFraction != null && duration != null -> (dragFraction!! * duration).toLong()
        pendingTargetMs != null -> pendingTargetMs!!
        else -> position
    }

    val gestureModifier = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val widthPx = size.width.toFloat().coerceAtLeast(1f)
            val durationNow = latestDuration
            if (durationNow != null) {
                // Exact YouTube-style scrub: the dot follows the finger and
                // releasing jumps the TV to that exact timestamp.
                stepsFeedback = 0
                dragging = true
                dragFraction = (down.position.x / widthPx).coerceIn(0f, 1f)
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        dragFraction = (change.position.x / widthPx).coerceIn(0f, 1f)
                        change.consume()
                        if (!change.pressed) break
                    }
                } finally {
                    val target = dragFraction
                    dragging = false
                    dragFraction = null
                    if (target != null) {
                        tick()
                        pendingTargetMs = (target * durationNow).toLong().coerceIn(0L, durationNow)
                        latestOnSeekFraction(target)
                    }
                }
            } else {
                // No duration reported: relative handle, right of centre seeks
                // forward and left seeks back in approximate 10 s key steps.
                stepsFeedback = 0
                dragging = true
                val startX = down.position.x
                scrubFraction = (startX / widthPx).coerceIn(0f, 1f)
                var lastX = startX
                var totalDx = 0f
                var accumulated = 0f
                var moved = false
                val slop = viewConfiguration.touchSlop
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (!moved) {
                                val target = (change.position.x / widthPx).coerceIn(0f, 1f)
                                scrubFraction = target
                                val rel = ((target - 0.5f) * 10f).roundToInt()
                                val steps = if (rel == 0) {
                                    if (target >= 0.5f) 1 else -1
                                } else {
                                    rel.coerceIn(-5, 5)
                                }
                                repeat(abs(steps)) { tick() }
                                stepsFeedback += steps
                                latestOnSeekSteps(steps)
                            }
                            break
                        }
                        val dx = change.position.x - lastX
                        lastX = change.position.x
                        totalDx += dx
                        if (!moved && abs(totalDx) > slop) moved = true
                        if (moved) {
                            scrubFraction = (change.position.x / widthPx).coerceIn(0f, 1f)
                            accumulated += dx
                            change.consume()
                            while (abs(accumulated) >= stepPx) {
                                val dir = if (accumulated > 0f) 1 else -1
                                accumulated -= dir * stepPx
                                tick()
                                stepsFeedback += dir
                                latestOnSeekSteps(dir)
                            }
                        }
                    }
                } finally {
                    dragging = false
                    if (stepsFeedback == 0) scrubFraction = null
                }
            }
        }
    }

    fun seekRelative(direction: Int) {
        val dur = latestDuration
        if (dur == null) {
            tick()
            stepsFeedback += direction
            latestOnSeekSteps(direction)
            return
        }
        val base = pendingTargetMs?.let { it.toFloat() / dur.toFloat() }
            ?: dragFraction
            ?: latestFraction
            ?: return
        val delta = SEEK_STEP_MS.toFloat() / dur.toFloat()
        val target = (base + direction * delta).coerceIn(0f, 1f)
        tick()
        pendingTargetMs = (target * dur).toLong().coerceIn(0L, dur)
        latestOnSeekFraction(target)
    }

    val keyModifier = Modifier
        .onFocusChanged { focused = it.isFocused }
        .onKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown) {
                when (event.key) {
                    Key.DirectionLeft -> {
                        seekRelative(-1)
                        true
                    }
                    Key.DirectionRight -> {
                        seekRelative(1)
                        true
                    }
                    else -> false
                }
            } else {
                false
            }
        }
        .focusable()

    Column(modifier = modifier) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (focused) Color.White.copy(alpha = 0.08f) else Color.Transparent)
                .then(keyModifier)
                .then(gestureModifier)
                .semantics { contentDescription = "Seek bar" },
            contentAlignment = Alignment.CenterStart,
        ) {
            val barHeight by animateDpAsState(
                targetValue = if (dragging) 6.dp else 4.dp,
                animationSpec = tween(140),
                label = "seekBarHeight",
            )
            val thumbSize by animateDpAsState(
                targetValue = if (dragging || focused) 19.dp else 14.dp,
                animationSpec = spring(dampingRatio = 0.65f, stiffness = 700f),
                label = "seekThumbSize",
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(barHeight)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.White.copy(alpha = 0.26f)),
            )
            if (fraction != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(dotFraction)
                        .height(barHeight)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color.White),
                )
            }
            val thumbX = (maxWidth - thumbSize) * dotFraction
            Box(
                modifier = Modifier
                    .offset(x = thumbX)
                    .size(thumbSize)
                    .clip(CircleShape)
                    .background(Color.White),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formatPlaybackTime(previewPosition),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.78f),
            )
            if (duration != null) {
                Text(
                    text = formatPlaybackTime(duration),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.78f),
                )
            } else if (dragging || stepsFeedback != 0) {
                Text(
                    text = if (stepsFeedback == 0) {
                        "Drag to seek"
                    } else {
                        "\u2248 ${if (stepsFeedback > 0) "+" else ""}${stepsFeedback * (SEEK_STEP_MS / 1000L).toInt()} s"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
            } else {
                Text(
                    text = "No duration",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.62f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun overlayTitle(info: TvNowPlaying?, state: TvNowPlayingState): String = when {
    info != null -> info.title ?: TvAppLabels.labelFor(info.packageName)
    state is TvNowPlayingState.Watching -> "Nothing is playing"
    state is TvNowPlayingState.Connecting -> "Checking what's playing…"
    else -> "Media"
}

private fun overlaySubtitle(info: TvNowPlaying?, state: TvNowPlayingState): String = when {
    info != null -> nowPlayingSubtitle(info)
    state is TvNowPlayingState.NeedsPermission -> "Allow TV debugging in Media"
    state is TvNowPlayingState.Connecting && state.waitingForApproval ->
        "Allow debugging on the TV"
    state is TvNowPlayingState.Unavailable -> state.message
    else -> ""
}

private fun statusDotColor(status: PlaybackStatus): Color = when (status) {
    PlaybackStatus.PLAYING -> Color(0xFF4ADE80)
    PlaybackStatus.BUFFERING -> Color(0xFF7DD3FC)
    PlaybackStatus.PAUSED -> Color(0xFFFCD34D)
    PlaybackStatus.FAST_FORWARDING, PlaybackStatus.REWINDING -> Color(0xFF7DD3FC)
    else -> Color.White.copy(alpha = 0.5f)
}

private fun nowPlayingSubtitle(info: TvNowPlaying): String {
    val details = listOfNotNull(info.artist, info.album)
        .distinct()
        .joinToString(" · ")
    if (details.isNotBlank()) return details
    return if (info.title != null) TvAppLabels.labelFor(info.packageName) else "Media playing on TV"
}

private fun formatPlaybackTime(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

@Composable
private fun PlayerPlayPauseGlyph(
    playing: Boolean,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (playing) {
            val barWidth = w * 0.26f
            val gap = w * 0.18f
            val top = h * 0.10f
            val barHeight = h * 0.80f
            val radius = CornerRadius(barWidth * 0.28f, barWidth * 0.28f)
            val startX = (w - (barWidth * 2f + gap)) / 2f
            drawRoundRect(
                color = tint,
                topLeft = Offset(startX, top),
                size = Size(barWidth, barHeight),
                cornerRadius = radius,
            )
            drawRoundRect(
                color = tint,
                topLeft = Offset(startX + barWidth + gap, top),
                size = Size(barWidth, barHeight),
                cornerRadius = radius,
            )
        } else {
            val path = Path().apply {
                moveTo(w * 0.24f, h * 0.12f)
                lineTo(w * 0.86f, h * 0.50f)
                lineTo(w * 0.24f, h * 0.88f)
                close()
            }
            drawPath(path = path, color = tint)
            drawPath(
                path = path,
                color = tint,
                style = Stroke(
                    width = w * 0.10f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }
    }
}

@Composable
private fun QuickActionsGrid(viewModel: AppViewModel, haptics: Boolean) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QuickActionButton(
                icon = Lucide.Input,
                label = "Input menu",
                haptics = haptics,
                onClick = { viewModel.keyTap(RemoteKeys.TV_INPUT) },
                modifier = Modifier.weight(1f),
            )
            QuickActionButton(
                icon = Lucide.Apps,
                label = "App list",
                haptics = haptics,
                onClick = viewModel::openApps,
                modifier = Modifier.weight(1f),
            )
            QuickActionButton(
                icon = Lucide.Menu,
                label = "Menu",
                haptics = haptics,
                onClick = { viewModel.keyTap(RemoteKeys.MENU) },
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QuickActionButton(
                icon = Lucide.Wifi,
                label = "Wi-Fi",
                haptics = haptics,
                onClick = { viewModel.openTvSettings(TvSettingsTarget.WIFI) },
                modifier = Modifier.weight(1f),
            )
            QuickActionButton(
                icon = Lucide.Bluetooth,
                label = "Bluetooth",
                haptics = haptics,
                onClick = { viewModel.openTvSettings(TvSettingsTarget.BLUETOOTH) },
                modifier = Modifier.weight(1f),
            )
            QuickActionButton(
                icon = Lucide.Settings,
                label = "Settings",
                haptics = haptics,
                onClick = { viewModel.keyTap(RemoteKeys.SETTINGS) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun QuickActionButton(
    icon: ImageVector,
    label: String,
    haptics: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = rememberHaptics(haptics)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 900f),
        label = "quickActionScale",
    )
    Surface(
        onClick = {
            haptic()
            onClick()
        },
        interactionSource = interaction,
        modifier = modifier
            .height(68.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        shape = RoundedCornerShape(18.dp),
        color = scheme.surfaceVariant,
        contentColor = scheme.onSurface,
        border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.7f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(
                text = label,
                fontSize = 12.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun VoiceBar(
    voice: VoiceState,
    voiceSupported: Boolean,
    micBlocked: Boolean,
    haptics: Boolean,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val listening = voice as? VoiceState.Listening
    val amplitude = listening?.amplitude ?: 0f
    val active = listening != null
    val background by animateColorAsState(
        targetValue = if (active) scheme.primaryContainer else scheme.surfaceVariant,
        animationSpec = tween(120),
        label = "voiceBackground",
    )
    val borderColor by animateColorAsState(
        targetValue = if (active) scheme.primary.copy(alpha = 0.55f) else Color.Transparent,
        animationSpec = tween(160),
        label = "voiceBorder",
    )
    val contentColor by animateColorAsState(
        targetValue = if (active) scheme.primary else scheme.onSurface,
        animationSpec = tween(160),
        label = "voiceContent",
    )

    Box(
        modifier = modifier
            .height(56.dp)
            .alpha(if (voiceSupported) 1f else 0.5f)
            .clip(CircleShape)
            .background(background)
            .border(1.dp, borderColor, CircleShape)
            .semantics {
                role = Role.Button
                contentDescription = "Hold to talk to the TV"
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        onPress()
                        try {
                            tryAwaitRelease()
                        } finally {
                            onRelease()
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        when (voice) {
            VoiceState.Idle -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Lucide.Mic, contentDescription = null, tint = contentColor, modifier = Modifier.size(20.dp))
                Text(
                    text = when {
                        !voiceSupported -> "Voice search not offered by this TV"
                        micBlocked -> "Microphone off. Tap to enable"
                        else -> "Hold to talk"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            VoiceState.Starting -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = contentColor,
                )
                Text(
                    text = "Opening voice search on the TV…",
                    style = MaterialTheme.typography.labelLarge,
                    color = contentColor,
                )
            }

            is VoiceState.Listening -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Lucide.Mic, contentDescription = null, tint = contentColor, modifier = Modifier.size(20.dp))
                Text(
                    text = "Listening… release to send",
                    style = MaterialTheme.typography.labelLarge,
                    color = contentColor,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    val weights = listOf(0.55f, 0.9f, 1f, 0.75f, 0.5f)
                    weights.forEach { weight ->
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height((4 + amplitude * 16f * weight).dp.coerceAtLeast(4.dp))
                                .clip(CircleShape)
                                .background(scheme.primary),
                        )
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------------------------
// Touchpad tab
// ----------------------------------------------------------------------

@Composable
private fun TouchpadTab(viewModel: AppViewModel, haptics: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val thresholdPx = with(LocalDensity.current) { 46.dp.toPx() }
    var lastDirection by remember { mutableStateOf<String?>(null) }
    val haptic = rememberHaptics(haptics)
    val currentHaptic by rememberUpdatedState(haptic)

    // Slow pulse on the hint icon so the pad feels alive without faking input.
    val transition = rememberInfiniteTransition(label = "touchHint")
    val hintAlpha by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(1400), RepeatMode.Reverse),
        label = "touchHintAlpha",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp)
            .padding(top = 12.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(30.dp))
                .background(scheme.surface)
                .border(1.dp, scheme.outlineVariant, RoundedCornerShape(30.dp))
                .pointerInput(thresholdPx, viewModel) {
                    var accX = 0f
                    var accY = 0f
                    var lastSentAt = 0L
                    detectDragGestures(
                        onDragStart = {
                            accX = 0f
                            accY = 0f
                        },
                        onDragCancel = {
                            accX = 0f
                            accY = 0f
                        },
                        onDragEnd = {
                            accX = 0f
                            accY = 0f
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            accX += dragAmount.x
                            accY += dragAmount.y
                            val now = SystemClock.elapsedRealtime()
                            if (now - lastSentAt < 65L) return@detectDragGestures
                            if (abs(accX) >= thresholdPx || abs(accY) >= thresholdPx) {
                                if (abs(accX) >= abs(accY)) {
                                    // Inverted horizontal touch control: drag right = Left, drag left = Right.
                                    val dragRight = accX > 0f
                                    currentHaptic()
                                    viewModel.keyTap(
                                        if (dragRight) RemoteKeys.DPAD_LEFT else RemoteKeys.DPAD_RIGHT,
                                    )
                                    accX = 0f
                                    accY = 0f
                                    lastDirection = if (dragRight) "left" else "right"
                                } else {
                                    // Inverted vertical touch control: drag down = Up, drag up = Down.
                                    val up = accY > 0f
                                    currentHaptic()
                                    viewModel.keyTap(
                                        if (up) RemoteKeys.DPAD_UP else RemoteKeys.DPAD_DOWN,
                                    )
                                    accX = 0f
                                    accY = 0f
                                    lastDirection = if (up) "up" else "down"
                                }
                                lastSentAt = now
                            }
                        },
                    )
                }
                .pointerInput(viewModel) {
                    detectTapGestures(
                        onTap = {
                            currentHaptic()
                            viewModel.keyTap(RemoteKeys.DPAD_CENTER)
                            lastDirection = "OK"
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Lucide.Hand,
                    contentDescription = null,
                    tint = scheme.primary.copy(alpha = hintAlpha),
                    modifier = Modifier.size(42.dp),
                )
                Text(
                    text = "Swipe to move focus",
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onSurface,
                )
                Text(
                    text = "Tap anywhere to select",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                if (lastDirection != null) {
                    SpacerHeight(4.dp)
                    StatusPill(
                        text = "Sent $lastDirection",
                        tone = PillTone.INFO,
                        showDot = false,
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            WideHoldKey(
                icon = Lucide.ArrowLeft,
                label = "Back",
                code = RemoteKeys.BACK,
                viewModel = viewModel,
                haptics = haptics,
                modifier = Modifier.weight(1f),
            )
            WideHoldKey(
                icon = Lucide.Home,
                label = "Home",
                code = RemoteKeys.HOME,
                viewModel = viewModel,
                haptics = haptics,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
