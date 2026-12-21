package com.smarttvremote.app.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.smarttvremote.app.connection.ConnectionState
import com.smarttvremote.app.connection.QualityGrade
import com.smarttvremote.app.connection.QualityScore
import com.smarttvremote.app.connection.TvNowPlayingState
import com.smarttvremote.app.connection.TvSettingsTarget
import com.smarttvremote.app.connection.TvState
import com.smarttvremote.app.connection.VoiceState
import com.smarttvremote.app.data.PlaybackStatus
import com.smarttvremote.app.data.RemoteLayout
import com.smarttvremote.app.data.TvAppLabels
import com.smarttvremote.app.data.TvNowPlaying
import com.smarttvremote.app.protocol.RemoteFeatures
import com.smarttvremote.app.protocol.RemoteKeys
import com.smarttvremote.app.ui.components.FeatureUnavailableCard
import com.smarttvremote.app.ui.components.GlassCard
import com.smarttvremote.app.ui.components.HoldKey
import com.smarttvremote.app.ui.components.IconSurfaceButton
import com.smarttvremote.app.ui.components.PillTone
import com.smarttvremote.app.ui.components.RemoteBackground
import com.smarttvremote.app.ui.components.ScreenTopBar
import com.smarttvremote.app.ui.components.SegmentedOptions
import com.smarttvremote.app.ui.components.SpacerHeight
import com.smarttvremote.app.ui.components.StatusPill
import com.smarttvremote.app.ui.components.rememberHaptics
import com.smarttvremote.app.ui.components.rememberRockerTick
import com.smarttvremote.app.ui.icons.Lucide
import java.util.Locale
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private enum class RemoteMode(val label: String) {
    REMOTE("Remote"),
    TRACKPAD("Trackpad"),
    MUSIC("Music"),
}

private enum class MicDialog { RATIONALE, SETTINGS }

private fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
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
    val voice by viewModel.voice.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val metrics by viewModel.metrics.collectAsStateWithLifecycle()
    var mode by rememberSaveable { mutableStateOf(RemoteMode.REMOTE) }
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    var micRequested by rememberSaveable { mutableStateOf(false) }
    var micDialog by rememberSaveable { mutableStateOf<MicDialog?>(null) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            micDialog = null
            viewModel.show(
                "Microphone ready. Hold the voice button and speak.",
                com.smarttvremote.app.connection.MessageTone.INFO,
            )
        } else {
            val canAskAgain = activity?.shouldShowRequestPermissionRationale(
                Manifest.permission.RECORD_AUDIO,
            ) == true
            micDialog = if (canAskAgain) MicDialog.RATIONALE else MicDialog.SETTINGS
        }
    }

    val requestMic = {
        if (micRequested) {
            val canAskAgain = activity?.shouldShowRequestPermissionRationale(
                Manifest.permission.RECORD_AUDIO,
            ) == true
            micDialog = if (canAskAgain) MicDialog.RATIONALE else MicDialog.SETTINGS
        } else {
            micRequested = true
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val onVoicePress = {
        val micGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        val connected = connection as? ConnectionState.Connected
        when {
            connected == null -> Unit
            connected.supportedFeatures and RemoteFeatures.VOICE == 0 -> viewModel.voiceDown()
            !micGranted -> requestMic()
            else -> viewModel.voiceDown()
        }
    }

    when (micDialog) {
        MicDialog.RATIONALE -> AlertDialog(
            onDismissRequest = { micDialog = null },
            title = { Text("Microphone access") },
            text = {
                Text("Voice search streams your voice to the TV while you hold the button. Allow microphone access to use it.")
            },
            confirmButton = {
                TextButton(onClick = {
                    micDialog = null
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }) { Text("Continue") }
            },
            dismissButton = {
                TextButton(onClick = { micDialog = null }) { Text("Not now") }
            },
        )

        MicDialog.SETTINGS -> AlertDialog(
            onDismissRequest = { micDialog = null },
            title = { Text("Microphone access is off") },
            text = {
                Text("Android is blocking the microphone for this app. Open Settings → Apps → Smart TV Remote → Permissions → Microphone and choose Allow.")
            },
            confirmButton = {
                TextButton(onClick = {
                    micDialog = null
                    openAppSettings(context)
                }) { Text("Open settings") }
            },
            dismissButton = {
                TextButton(onClick = { micDialog = null }) { Text("Not now") }
            },
        )

        null -> Unit
    }

    RemoteBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            val statusText = when (connection) {
                is ConnectionState.Connected -> "Connected"
                is ConnectionState.Connecting -> "Connecting…"
                is ConnectionState.Reconnecting -> "Reconnecting…"
                is ConnectionState.Failed -> "Not connected"
                ConnectionState.Disconnected -> "Not connected"
            }
            val statusColor = when (connection) {
                is ConnectionState.Connected -> MaterialTheme.colorScheme.tertiary
                is ConnectionState.Reconnecting -> MaterialTheme.colorScheme.secondary
                is ConnectionState.Failed -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            RemoteTopBar(
                title = listOfNotNull(
                    device?.name?.takeIf { it.isNotBlank() } ?: "Remote",
                    device?.subtitle?.takeIf { it.isNotBlank() && it != device?.host },
                ).joinToString(" • "),
                subtitle = device?.host ?: "No TV",
                statusText = statusText,
                statusColor = statusColor,
                onBack = { viewModel.back() },
                appsEnabled = connection is ConnectionState.Connected,
                onApps = { viewModel.openApps() },
                onSettings = { viewModel.openSettings() },
            )

            when (val state = connection) {
                is ConnectionState.Connected -> {
                    PowerRow(
                        viewModel = viewModel,
                        tvState = tvState,
                        metrics = metrics,
                        haptics = settings.hapticsEnabled,
                        showStatus = settings.remoteLayout == RemoteLayout.STANDARD,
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
                            )

                            RemoteMode.TRACKPAD -> TouchpadTab(
                                viewModel = viewModel,
                                haptics = settings.hapticsEnabled,
                            )

                            RemoteMode.MUSIC -> MusicTab(
                                viewModel = viewModel,
                                haptics = settings.hapticsEnabled,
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
                            haptics = settings.hapticsEnabled,
                            onPress = onVoicePress,
                            onRelease = { viewModel.voiceUp() },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                is ConnectionState.Connecting -> CenteredState(
                    title = "Connecting to ${state.deviceName}",
                    message = "Opening the secure remote connection on port 6466. The TV may wake from standby.",
                    busy = true,
                    onBack = { viewModel.disconnectAndGoHome() },
                    backLabel = "Cancel",
                )

                is ConnectionState.Reconnecting -> CenteredState(
                    title = "Reconnecting to ${state.deviceName}",
                    message = "The connection dropped. Attempt ${state.attempt} of ${state.maxAttempts}…",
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
                    message = "The remote is disconnected. Reconnect to ${device?.name ?: "your TV"} to start controlling it.",
                    busy = false,
                    onBack = { device?.let { viewModel.openRemote(it.id) } },
                    backLabel = "Reconnect",
                    secondaryLabel = "Back to TVs",
                    onSecondary = { viewModel.goHome() },
                )
            }
        }
    }
}

/**
 * Top bar for the remote: round back button, a soft device card showing the
 * TV name and live connection state, then Apps and Settings.
 */
@Composable
private fun RemoteTopBar(
    title: String,
    subtitle: String,
    statusText: String,
    statusColor: Color,
    onBack: () -> Unit,
    appsEnabled: Boolean,
    onApps: () -> Unit,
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
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "$subtitle • ",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = statusColor,
                        maxLines = 1,
                    )
                }
            }
        }
        IconSurfaceButton(onClick = onApps, enabled = appsEnabled) {
            Icon(Lucide.LogIn, contentDescription = "Apps & links", modifier = Modifier.size(21.dp))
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
        SpacerHeight(14.dp)
        FeatureUnavailableCard(
            title = "If it keeps failing",
            message = "Check that the TV is powered on (not fully off), awake, and on the same Wi-Fi network as this phone. If the TV was reset or its old pairing removed, pair it again.",
        )
    }
}

// ----------------------------------------------------------------------
// Remote tab
// ----------------------------------------------------------------------

/**
 * Power key row shown above the mode switcher, like the top key of a physical
 * remote. In Standard arrangement the measured link quality and live volume
 * sit on the right; Exact keeps the row clean like the reference design.
 */
@Composable
private fun PowerRow(
    viewModel: AppViewModel,
    tvState: TvState,
    metrics: com.smarttvremote.app.connection.ConnectionMetrics,
    haptics: Boolean,
    showStatus: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val grade = QualityScore.grade(metrics)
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
        if (showStatus) {
            Spacer(Modifier.weight(1f))
            VolumeReadout(tvState)
            StatusPill(
                text = qualityLabel(grade),
                tone = when (grade) {
                    QualityGrade.EXCELLENT -> PillTone.SUCCESS
                    QualityGrade.GOOD -> PillTone.INFO
                    QualityGrade.FAIR -> PillTone.WARNING
                    QualityGrade.POOR -> PillTone.ERROR
                },
            )
        }
    }
}

@Composable
private fun RemoteKeysTab(
    viewModel: AppViewModel,
    tvState: TvState,
    haptics: Boolean,
    layout: RemoteLayout,
) {
    val scheme = MaterialTheme.colorScheme
    val muted = tvState.volume?.muted == true
    val exact = layout == RemoteLayout.EXACT
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 8.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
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
                    upIcon = Lucide.Plus,
                    downIcon = Lucide.Minus,
                    center = {
                        Icon(
                            imageVector = Lucide.VolumeUp,
                            contentDescription = null,
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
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
            val channelRocker: @Composable () -> Unit = {
                ScrollRocker(
                    label = "Channel",
                    upIcon = Lucide.TriangleUp,
                    downIcon = Lucide.TriangleDown,
                    center = {
                        Text(
                            text = "CH",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onSurfaceVariant,
                        )
                    },
                    upCode = RemoteKeys.CHANNEL_UP,
                    downCode = RemoteKeys.CHANNEL_DOWN,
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
                    channelRocker()
                } else {
                    Dpad(
                        viewModel = viewModel,
                        haptics = haptics,
                        modifier = Modifier.size(padSize),
                    )
                    volumeRocker()
                    channelRocker()
                }
            }
        }

        Text(
            text = "Swipe to navigate • Click to select",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )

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

        QuickActionsGrid(viewModel = viewModel, haptics = haptics)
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

private fun qualityLabel(grade: QualityGrade): String = when (grade) {
    QualityGrade.EXCELLENT -> "Strong link"
    QualityGrade.GOOD -> "Good link"
    QualityGrade.FAIR -> "Fair link"
    QualityGrade.POOR -> "Unstable link"
}

@Composable
private fun VolumeReadout(tvState: TvState) {
    val volume = tvState.volume ?: return
    val scheme = MaterialTheme.colorScheme
    val muted = volume.muted || volume.level == 0
    val level = if (volume.max > 0) {
        "${volume.level}/${volume.max}"
    } else {
        volume.level.toString()
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = if (muted) Lucide.VolumeOff else Lucide.VolumeUp,
            contentDescription = null,
            tint = if (volume.muted) scheme.error else scheme.onSurfaceVariant,
            modifier = Modifier.size(17.dp),
        )
        Text(
            text = if (volume.muted) "Muted · $level" else "Volume $level",
            style = MaterialTheme.typography.labelMedium,
            color = if (volume.muted) scheme.error else scheme.onSurfaceVariant,
        )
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
 * Vertical pill for volume/channel. Tap the top or bottom end for one step, or
 * slide a finger up/down the pill to step repeatedly (one step per ~22 dp).
 * Every step is a real SHORT key press, so the TV's own volume OSD reacts.
 */
@Composable
private fun ScrollRocker(
    label: String,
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
                contentDescription = "$label: tap the top or bottom, or slide up and down"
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
private fun MusicTab(viewModel: AppViewModel, haptics: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val nowPlaying by viewModel.nowPlaying.collectAsStateWithLifecycle()
    DisposableEffect(Unit) {
        viewModel.startNowPlayingWatch()
        onDispose { viewModel.stopNowPlayingWatch() }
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
        NowPlayingCard(
            state = nowPlaying,
            onEnable = viewModel::connectNowPlaying,
            onRetry = viewModel::retryNowPlaying,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HoldKey(
                onDown = { viewModel.keyTap(RemoteKeys.MEDIA_PREVIOUS) },
                onUp = {},
                modifier = Modifier.size(58.dp),
                hapticsEnabled = haptics,
                containerColor = scheme.surfaceVariant,
            ) {
                Icon(
                    Lucide.SkipPrevious,
                    contentDescription = "Previous track",
                    modifier = Modifier.size(28.dp),
                )
            }
            HoldKey(
                onDown = { viewModel.keyTap(RemoteKeys.MEDIA_PLAY_PAUSE) },
                onUp = {},
                modifier = Modifier.size(96.dp),
                hapticsEnabled = haptics,
                containerColor = scheme.primaryContainer,
                contentColor = scheme.primary,
            ) {
                PlayPauseGlyph(
                    modifier = Modifier.size(38.dp),
                    tint = scheme.primary,
                )
            }
            HoldKey(
                onDown = { viewModel.keyTap(RemoteKeys.MEDIA_NEXT) },
                onUp = {},
                modifier = Modifier.size(58.dp),
                hapticsEnabled = haptics,
                containerColor = scheme.surfaceVariant,
            ) {
                Icon(
                    Lucide.SkipNext,
                    contentDescription = "Next track",
                    modifier = Modifier.size(28.dp),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PillKey(
                icon = Lucide.Rewind,
                label = "Rewind",
                code = RemoteKeys.MEDIA_REWIND,
                viewModel = viewModel,
                haptics = haptics,
                modifier = Modifier.weight(1f),
                tapOnly = true,
            )
            PillKey(
                icon = Lucide.Stop,
                label = "Stop",
                code = RemoteKeys.MEDIA_STOP,
                viewModel = viewModel,
                haptics = haptics,
                modifier = Modifier.weight(1f),
                tapOnly = true,
            )
            PillKey(
                icon = Lucide.FastForward,
                label = "Forward",
                code = RemoteKeys.MEDIA_FAST_FORWARD,
                viewModel = viewModel,
                haptics = haptics,
                modifier = Modifier.weight(1f),
                tapOnly = true,
            )
        }

        Text(
            text = "These send standard Android TV media keys to whichever app is playing. The card above shows only what the TV reports over debugging — title and state when available, and a progress bar only when the TV also reports position and duration.",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun NowPlayingCard(
    state: TvNowPlayingState,
    onEnable: () -> Unit,
    onRetry: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val info = (state as? TvNowPlayingState.Watching)?.info
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(scheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Lucide.Music,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = when {
                            info != null -> info.title ?: TvAppLabels.labelFor(info.packageName)
                            state is TvNowPlayingState.Watching -> "Music & media"
                            state is TvNowPlayingState.Connecting -> "Checking what's playing…"
                            else -> "Music & media"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = when {
                            info != null -> nowPlayingSubtitle(info)
                            state is TvNowPlayingState.Watching -> "Nothing is playing on the TV right now."
                            state is TvNowPlayingState.NeedsPermission ->
                                "Allow TV debugging once to see the title, state and progress here."
                            state is TvNowPlayingState.Connecting && state.waitingForApproval ->
                                "Approve the debugging prompt on the TV."
                            state is TvNowPlayingState.Connecting ->
                                "Checking what's playing on the TV…"
                            state is TvNowPlayingState.Unavailable -> state.message
                            else -> "Controls the media app that's playing on your TV."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state is TvNowPlayingState.Unavailable) scheme.error else scheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (info != null) {
                        StatusPill(
                            text = info.status.label,
                            tone = when (info.status) {
                                PlaybackStatus.PLAYING -> PillTone.SUCCESS
                                PlaybackStatus.BUFFERING -> PillTone.INFO
                                PlaybackStatus.PAUSED -> PillTone.WARNING
                                else -> PillTone.NEUTRAL
                            },
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }

            if (info != null && info.hasProgress) {
                val progress = info.progress ?: 0f
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(scheme.surfaceVariant),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .fillMaxHeight()
                            .background(scheme.primary),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = formatPlaybackTime(info.positionMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                    )
                    Text(
                        text = formatPlaybackTime(info.durationMs ?: 0L),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            } else if (info != null && info.positionMs > 0) {
                Text(
                    text = "${formatPlaybackTime(info.positionMs)} played",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )
            }

            when (state) {
                TvNowPlayingState.NeedsPermission -> TextButton(
                    onClick = onEnable,
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Text("Show what's playing")
                }
                is TvNowPlayingState.Unavailable -> TextButton(
                    onClick = onRetry,
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Text("Retry")
                }
                else -> Unit
            }
        }
    }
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

/** Combined play/pause glyph (triangle plus two bars) used on the transport keys. */
@Composable
private fun PlayPauseGlyph(
    modifier: Modifier = Modifier,
    tint: Color,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.05f, h * 0.14f)
            lineTo(w * 0.52f, h * 0.50f)
            lineTo(w * 0.05f, h * 0.86f)
            close()
        }
        drawPath(path = path, color = tint)
        val barWidth = w * 0.14f
        val barHeight = h * 0.72f
        val top = h * 0.14f
        val radius = CornerRadius(barWidth * 0.4f, barWidth * 0.4f)
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.64f, top),
            size = Size(barWidth, barHeight),
            cornerRadius = radius,
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.85f, top),
            size = Size(barWidth, barHeight),
            cornerRadius = radius,
        )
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
            horizontalArrangement = Arrangement.spacedBy(10.dp),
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
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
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
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            QuickActionButton(
                icon = Lucide.Menu,
                label = "Menu",
                haptics = haptics,
                onClick = { viewModel.keyTap(RemoteKeys.MENU) },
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
    Surface(
        onClick = {
            haptic()
            onClick()
        },
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(18.dp),
        color = scheme.surfaceVariant,
        contentColor = scheme.onSurface,
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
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
                    text = if (voiceSupported) "Hold to talk" else "Voice search not offered by this TV",
                    style = MaterialTheme.typography.labelLarge,
                    color = contentColor,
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
                                    val right = accX > 0f
                                    viewModel.keyTap(
                                        if (right) RemoteKeys.DPAD_RIGHT else RemoteKeys.DPAD_LEFT,
                                    )
                                    accX = 0f
                                    accY = 0f
                                    lastDirection = if (right) "→ right" else "← left"
                                } else {
                                    val down = accY > 0f
                                    viewModel.keyTap(
                                        if (down) RemoteKeys.DPAD_DOWN else RemoteKeys.DPAD_UP,
                                    )
                                    accX = 0f
                                    accY = 0f
                                    lastDirection = if (down) "↓ down" else "↑ up"
                                }
                                lastSentAt = now
                            }
                        },
                    )
                }
                .pointerInput(viewModel) {
                    detectTapGestures(
                        onTap = {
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

        Text(
            text = "Android TV's Remote Service has no pointer or cursor API, so swipes are translated into D-pad direction presses.",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )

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
            HoldKey(
                onDown = { viewModel.keyTap(RemoteKeys.MEDIA_PLAY_PAUSE) },
                onUp = {},
                modifier = Modifier.size(52.dp),
                hapticsEnabled = haptics,
                shape = RoundedCornerShape(18.dp),
                containerColor = scheme.surfaceVariant,
            ) {
                Icon(Lucide.Play, contentDescription = "Play or pause", modifier = Modifier.size(22.dp))
            }
        }
    }
}
