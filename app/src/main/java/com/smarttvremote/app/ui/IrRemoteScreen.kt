package com.smarttvremote.app.ui

import android.app.Activity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.smarttvremote.app.R
import com.smarttvremote.app.connection.MessageTone
import com.smarttvremote.app.data.IrRemoteMode
import com.smarttvremote.app.ir.IrTransmission
import com.smarttvremote.app.ir.TataPlayExactRemote
import com.smarttvremote.app.ir.TataPlayHotspot
import com.smarttvremote.app.ir.TataPlayKey
import com.smarttvremote.app.ui.components.FeatureUnavailableCard
import com.smarttvremote.app.ui.components.GlassCard
import com.smarttvremote.app.ui.components.HoldKey
import com.smarttvremote.app.ui.components.IconSurfaceButton
import com.smarttvremote.app.ui.components.PillTone
import com.smarttvremote.app.ui.components.RemoteBackground
import com.smarttvremote.app.ui.components.ScreenTopBar
import com.smarttvremote.app.ui.components.SectionTitle
import com.smarttvremote.app.ui.components.SpacerHeight
import com.smarttvremote.app.ui.components.StatusPill
import com.smarttvremote.app.ui.icons.Lucide
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Phone-IR remote for Tata Play / Tata Sky HD set-top boxes.
 *
 * This screen talks to the phone's own IR LED through Android's
 * ConsumerIrManager. It does not use the network or the paired-TV connection.
 * When the phone has no IR emitter, Android's report is shown honestly and no
 * controls are offered.
 *
 * With an emitter, the mode is chosen in Settings > IR remote:
 *  - Exact: the supplied Tata Play remote photograph keeps its original aspect
 *    ratio and is scaled so the visible remote's length fits the screen height
 *    exactly, centred vertically and horizontally (system bars hidden, no
 *    scrolling). Back and Settings float in the top corners, verified hit
 *    regions sit over the photo's buttons, and the red indicator LED blinks on
 *    every successful send.
 *  - Keys: the full grouped list of all 40 verified RC6 keys.
 */
@Composable
fun IrRemoteScreen(viewModel: AppViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val lastSent by viewModel.irLastSent.collectAsStateWithLifecycle()
    val sendTick by viewModel.irSendTick.collectAsStateWithLifecycle()
    val hasEmitter = viewModel.irHasEmitter
    val irPreview by viewModel.irPreview.collectAsStateWithLifecycle()
    val haptics = settings.hapticsEnabled

    // Exact mode needs a real emitter to be interactive; on a phone without
    // one the user can still open the same artwork read-only as a preview.
    if (settings.irRemoteMode == IrRemoteMode.EXACT && (hasEmitter || irPreview)) {
        ExactRemoteFullscreen(
            viewModel = viewModel,
            sendTick = sendTick,
            haptics = haptics,
        )
        return
    }

    RemoteBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            ScreenTopBar(
                title = "IR Remote",
                subtitle = "Tata Play HD · RC6 38 kHz",
                onBack = viewModel::back,
                actions = {
                    StatusPill(
                        text = if (hasEmitter) "Keys mode" else "No IR emitter",
                        tone = if (hasEmitter) PillTone.INFO else PillTone.ERROR,
                        showDot = hasEmitter,
                    )
                },
            )
            if (!hasEmitter) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    FeatureUnavailableCard(
                        title = "No IR blaster on this phone",
                        message = "Android reports that this phone has no IR emitter, so the Tata Play HD remote cannot send any IR signal. The Wi-Fi remote tab still controls paired Android TV and Google TV boxes.",
                    )
                    GlassCard {
                        Text(
                            text = "How the IR remote works",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        SpacerHeight(6.dp)
                        Text(
                            text = "It sends the public Tata Play / Tata Sky HD RC6 code set straight through the phone's IR LED to the set-top box. Nothing is installed on the box, and no network, account or cloud service is used.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Button(
                        onClick = viewModel::openIrPreview,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(vertical = 14.dp),
                    ) {
                        Icon(
                            imageVector = Lucide.Tv,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Preview remote")
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    KeysRemoteList(
                        viewModel = viewModel,
                        lastSent = lastSent,
                        haptics = haptics,
                    )
                }
            }
        }
    }
}

/** Redmi Note 11S bottom bezel (~6.5 mm = 41 dp), mirrored above and below the remote. */
private const val REMOTE_VERTICAL_CLEARANCE_DP = 41f

/**
 * Full-screen exact remote. System bars are hidden, the supplied photograph
 * keeps its original aspect ratio and is scaled so the visible remote body's
 * length fits the screen height minus equal top and bottom bezel clearance,
 * centred vertically and horizontally without scrolling; Back / Settings float
 * in the top corners. Hit regions and the red indicator LED are placed in the
 * photograph's own 824 x 1464 coordinate space and scale with it.
 */
@Composable
private fun ExactRemoteFullscreen(
    viewModel: AppViewModel,
    sendTick: Long,
    haptics: Boolean,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val window = (context as? Activity)?.window
    DisposableEffect(window) {
        if (window != null) {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            val controller = WindowCompat.getInsetsController(window, view)
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        onDispose {
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.show(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            }
        }
    }

    var ledOn by remember { mutableStateOf(false) }

    // Blink on every successful transmission, even when the same key is tapped
    // again (sendTick increments each time; lastSent alone would not change).
    LaunchedEffect(sendTick) {
        if (sendTick > 0L) {
            ledOn = true
            delay(200)
            ledOn = false
        }
    }

    RemoteBackground {
        BoxWithConstraints(modifier = Modifier.fillMaxSize().clipToBounds()) {
            // Original aspect ratio, scaled so the visible remote fits the screen
            // height minus the same clearance above and below as the Redmi Note
            // 11S bottom bezel (~6.5 mm = 41 dp), keeping the body centred both
            // ways. The cutout's transparent padding may extend past the screen
            // edge; nothing is stretched.
            val placement = TataPlayExactRemote.Placement.fitLengthCentered(
                maxWidth.value,
                maxHeight.value,
                REMOTE_VERTICAL_CLEARANCE_DP,
            )
            val remoteBitmap = ImageBitmap.imageResource(R.drawable.tataplay_remote_exact)
            // Draw the bitmap at the exact placement rather than as a laid-out
            // child: the full photo is wider than a portrait screen (the
            // transparent padding hangs past the edges), and layout modifiers
            // clamp or re-centre oversized children, which squished the remote
            // horizontally. Drawing here keeps a single uniform scale and clips
            // only to the viewport.
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .semantics { contentDescription = "Tata Play remote" },
            ) {
                drawImage(
                    image = remoteBitmap,
                    dstOffset = IntOffset(
                        placement.offsetX.dp.toPx().roundToInt(),
                        placement.offsetY.dp.toPx().roundToInt(),
                    ),
                    dstSize = IntSize(
                        placement.width.dp.toPx().roundToInt(),
                        placement.height.dp.toPx().roundToInt(),
                    ),
                    filterQuality = FilterQuality.High,
                )
            }

            // Red indicator LED at the top-centre of the remote: dim when
            // idle, bright red with a pale core while a send just happened.
            val ledHalf = TataPlayExactRemote.LED_RADIUS
            val ledSize = placement.extent(ledHalf * 2f).dp
            Box(
                modifier = Modifier
                    .offset(
                        x = placement.x(TataPlayExactRemote.LED_X - ledHalf).dp,
                        y = placement.y(TataPlayExactRemote.LED_Y - ledHalf).dp,
                    )
                    .size(ledSize)
                    .clip(CircleShape)
                    .background(if (ledOn) Color(0xFFFF3B30) else Color(0xFF5A2420)),
                contentAlignment = Alignment.Center,
            ) {
                if (ledOn) {
                    Box(
                        modifier = Modifier
                            .size(ledSize * 0.42f)
                            .clip(CircleShape)
                            .background(Color(0xFFFFDDD6)),
                    )
                }
            }

            TataPlayExactRemote.hotspots.forEach { hotspot ->
                ExactHotspot(
                    hotspot = hotspot,
                    viewModel = viewModel,
                    haptics = haptics,
                    left = placement.x(hotspot.cx - hotspot.rx).dp,
                    top = placement.y(hotspot.cy - hotspot.ry).dp,
                    width = placement.extent(hotspot.rx * 2f).dp,
                    height = placement.extent(hotspot.ry * 2f).dp,
                )
            }
        }

        // Full-screen corners: Back on the left, Settings on the right.
        IconSurfaceButton(
            onClick = viewModel::back,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(16.dp),
        ) {
            Icon(
                imageVector = Lucide.ArrowLeft,
                contentDescription = "Back",
                modifier = Modifier.size(22.dp),
            )
        }
        IconSurfaceButton(
            onClick = viewModel::openSettings,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(16.dp),
        ) {
            Icon(
                imageVector = Lucide.Settings,
                contentDescription = "Settings",
                modifier = Modifier.size(21.dp),
            )
        }
    }
}

@Composable
private fun ExactHotspot(
    hotspot: TataPlayHotspot,
    viewModel: AppViewModel,
    haptics: Boolean,
    left: Dp,
    top: Dp,
    width: Dp,
    height: Dp,
) {
    val shape: Shape = if (hotspot.isCircle) CircleShape else RoundedCornerShape(50)
    val description = if (hotspot.isAvailable) hotspot.label else "${hotspot.label}, not available"
    HoldKey(
        onDown = {
            val key = hotspot.key
            if (key != null) {
                viewModel.sendIrKey(key)
            } else {
                viewModel.show(
                    hotspot.unavailableMessage
                        ?: "${hotspot.label} is not in the verified Tata Play code set.",
                    MessageTone.INFO,
                )
            }
        },
        onUp = {},
        modifier = Modifier
            .offset(x = left, y = top)
            .size(width = width, height = height)
            .semantics { contentDescription = description },
        hapticsEnabled = haptics,
        shape = shape,
        containerColor = Color.Transparent,
        contentColor = Color.Transparent,
    ) {}
}

@Composable
private fun KeysRemoteList(
    viewModel: AppViewModel,
    lastSent: IrTransmission?,
    haptics: Boolean,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { IrFeedbackCard(lastSent) }

        item {
            SectionTitle(
                text = "Power & volume",
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        item { PowerVolumeCard(viewModel, haptics) }

        item { SectionTitle(text = "Navigation") }
        item { NavigationCard(viewModel, haptics) }

        item { SectionTitle(text = "Tata Play keys") }
        item { ShortcutKeysCard(viewModel, haptics) }

        item { SectionTitle(text = "Playback & colours") }
        item { PlaybackColoursCard(viewModel, haptics) }

        item { SectionTitle(text = "Numbers") }
        item { DigitsCard(viewModel, haptics) }
    }
}

@Composable
private fun IrFeedbackCard(lastSent: IrTransmission?) {
    val scheme = MaterialTheme.colorScheme
    GlassCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = if (lastSent != null) Lucide.CircleCheck else Lucide.Info,
                contentDescription = null,
                tint = if (lastSent != null) scheme.tertiary else scheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = lastSent?.let { "Sent ${it.key.label}" } ?: "Ready to send",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = lastSent?.let {
                        "RC6 mode 6A · 38 kHz · F=0x${it.function.toString(16).uppercase().padStart(2, '0')}"
                    } ?: "Point the phone's IR blaster at the Tata Play HD box, then tap a key.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PowerVolumeCard(viewModel: AppViewModel, haptics: Boolean) {
    val scheme = MaterialTheme.colorScheme
    GlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IrKey(
                    key = TataPlayKey.POWER,
                    viewModel = viewModel,
                    haptics = haptics,
                    modifier = Modifier.weight(1f),
                    icon = Lucide.Power,
                    label = "Power",
                    height = 56.dp,
                    containerColor = scheme.primary,
                    contentColor = scheme.onPrimary,
                    stacked = false,
                )
                IrKey(
                    key = TataPlayKey.MUTE,
                    viewModel = viewModel,
                    haptics = haptics,
                    modifier = Modifier.weight(1f),
                    icon = Lucide.VolumeOff,
                    label = "Mute",
                    height = 56.dp,
                    stacked = false,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IrKey(
                    key = TataPlayKey.VOLUME_UP,
                    viewModel = viewModel,
                    haptics = haptics,
                    modifier = Modifier.weight(1f),
                    icon = Lucide.VolumeUp,
                    label = "Vol +",
                    stacked = false,
                )
                IrKey(
                    key = TataPlayKey.VOLUME_DOWN,
                    viewModel = viewModel,
                    haptics = haptics,
                    modifier = Modifier.weight(1f),
                    icon = Lucide.VolumeDown,
                    label = "Vol -",
                    stacked = false,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IrKey(
                    key = TataPlayKey.CHANNEL_UP,
                    viewModel = viewModel,
                    haptics = haptics,
                    modifier = Modifier.weight(1f),
                    icon = Lucide.ChevronUp,
                    label = "Channel +",
                    stacked = false,
                )
                IrKey(
                    key = TataPlayKey.CHANNEL_DOWN,
                    viewModel = viewModel,
                    haptics = haptics,
                    modifier = Modifier.weight(1f),
                    icon = Lucide.ChevronDown,
                    label = "Channel -",
                    stacked = false,
                )
            }
        }
    }
}

@Composable
private fun NavigationCard(viewModel: AppViewModel, haptics: Boolean) {
    GlassCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Spacer(Modifier.size(62.dp))
                IrDpadKey(TataPlayKey.UP, Lucide.ArrowUp, viewModel, haptics)
                Spacer(Modifier.size(62.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IrDpadKey(TataPlayKey.LEFT, Lucide.ArrowLeft, viewModel, haptics)
                IrOkKey(viewModel, haptics)
                IrDpadKey(TataPlayKey.RIGHT, Lucide.ArrowRight, viewModel, haptics)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Spacer(Modifier.size(62.dp))
                IrDpadKey(TataPlayKey.DOWN, Lucide.ArrowDown, viewModel, haptics)
                Spacer(Modifier.size(62.dp))
            }
            SpacerHeight(6.dp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IrKey(
                    key = TataPlayKey.BACK,
                    viewModel = viewModel,
                    haptics = haptics,
                    modifier = Modifier.weight(1f),
                    icon = Lucide.ArrowLeft,
                    height = 50.dp,
                    stacked = false,
                )
                IrKey(
                    key = TataPlayKey.HOME,
                    viewModel = viewModel,
                    haptics = haptics,
                    modifier = Modifier.weight(1f),
                    icon = Lucide.Home,
                    height = 50.dp,
                    stacked = false,
                )
            }
        }
    }
}

@Composable
private fun ShortcutKeysCard(viewModel: AppViewModel, haptics: Boolean) {
    GlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ShortcutRow(
                listOf(
                    TataPlayKey.GUIDE to "Guide",
                    TataPlayKey.INFO to "Info",
                    TataPlayKey.HELP to "Help",
                ),
                viewModel,
                haptics,
            )
            ShortcutRow(
                listOf(
                    TataPlayKey.ON_DEMAND to "On Demand",
                    TataPlayKey.TV to "TV",
                    TataPlayKey.FAVOURITE to "Favourite",
                ),
                viewModel,
                haptics,
            )
            ShortcutRow(
                listOf(
                    TataPlayKey.APPS to "Apps",
                    TataPlayKey.SETTINGS to "Settings",
                    TataPlayKey.PLAN to "Plan",
                ),
                viewModel,
                haptics,
            )
        }
    }
}

@Composable
private fun ShortcutRow(
    keys: List<Pair<TataPlayKey, String>>,
    viewModel: AppViewModel,
    haptics: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        keys.forEach { (key, label) ->
            IrKey(
                key = key,
                viewModel = viewModel,
                haptics = haptics,
                modifier = Modifier.weight(1f),
                label = label,
                height = 50.dp,
                stacked = true,
            )
        }
    }
}

@Composable
private fun PlaybackColoursCard(viewModel: AppViewModel, haptics: Boolean) {
    GlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IrKey(
                    key = TataPlayKey.REWIND,
                    viewModel = viewModel,
                    haptics = haptics,
                    modifier = Modifier.weight(1f),
                    icon = Lucide.Rewind,
                    label = "Rewind",
                    height = 62.dp,
                    compact = true,
                )
                IrKey(
                    key = TataPlayKey.PLAY_PAUSE,
                    viewModel = viewModel,
                    haptics = haptics,
                    modifier = Modifier.weight(1f),
                    icon = Lucide.Play,
                    label = "Play/Pause",
                    height = 62.dp,
                    compact = true,
                )
                IrKey(
                    key = TataPlayKey.FAST_FORWARD,
                    viewModel = viewModel,
                    haptics = haptics,
                    modifier = Modifier.weight(1f),
                    icon = Lucide.FastForward,
                    label = "Forward",
                    height = 62.dp,
                    compact = true,
                )
                IrKey(
                    key = TataPlayKey.RECORD,
                    viewModel = viewModel,
                    haptics = haptics,
                    modifier = Modifier.weight(1f),
                    icon = Lucide.Record,
                    label = "Record",
                    height = 62.dp,
                    compact = true,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IrColourKey(TataPlayKey.RED, "Red", Color(0xFFE5484D), viewModel, haptics, Modifier.weight(1f))
                IrColourKey(TataPlayKey.GREEN, "Green", Color(0xFF30A46C), viewModel, haptics, Modifier.weight(1f))
                IrColourKey(TataPlayKey.YELLOW, "Yellow", Color(0xFFF5D90A), viewModel, haptics, Modifier.weight(1f))
                IrColourKey(TataPlayKey.BLUE, "Blue", Color(0xFF3E63DD), viewModel, haptics, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun DigitsCard(viewModel: AppViewModel, haptics: Boolean) {
    GlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TataPlayKey.digits.chunked(3).forEach { rowKeys ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowKeys.forEach { key ->
                        IrKey(
                            key = key,
                            viewModel = viewModel,
                            haptics = haptics,
                            modifier = Modifier.weight(1f),
                            label = key.label,
                            height = 54.dp,
                            stacked = true,
                            compact = true,
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Spacer(Modifier.weight(1f).height(54.dp))
                IrKey(
                    key = TataPlayKey.DIGIT_0,
                    viewModel = viewModel,
                    haptics = haptics,
                    modifier = Modifier.weight(1f),
                    label = "0",
                    height = 54.dp,
                    stacked = true,
                    compact = true,
                )
                Spacer(Modifier.weight(1f).height(54.dp))
            }
        }
    }
}

@Composable
private fun IrKey(
    key: TataPlayKey,
    viewModel: AppViewModel,
    haptics: Boolean,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    label: String = key.label,
    height: Dp = 54.dp,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    shape: Shape = RoundedCornerShape(16.dp),
    stacked: Boolean = true,
    compact: Boolean = false,
) {
    HoldKey(
        onDown = { viewModel.sendIrKey(key) },
        onUp = {},
        modifier = modifier.height(height),
        hapticsEnabled = haptics,
        shape = shape,
        containerColor = containerColor,
        contentColor = contentColor,
    ) {
        if (stacked) {
            if (icon == null) {
                Text(
                    text = label,
                    style = if (compact) {
                        MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp)
                    } else {
                        MaterialTheme.typography.labelLarge
                    },
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(21.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = if (compact) 10.sp else 11.sp,
                        ),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                if (icon != null) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(7.dp))
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun IrDpadKey(
    key: TataPlayKey,
    icon: ImageVector,
    viewModel: AppViewModel,
    haptics: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    HoldKey(
        onDown = { viewModel.sendIrKey(key) },
        onUp = {},
        modifier = modifier.size(62.dp),
        hapticsEnabled = haptics,
        shape = RoundedCornerShape(20.dp),
        containerColor = scheme.surfaceVariant,
        contentColor = scheme.onSurface,
    ) {
        Icon(icon, contentDescription = key.label, modifier = Modifier.size(26.dp))
    }
}

@Composable
private fun IrOkKey(viewModel: AppViewModel, haptics: Boolean) {
    val scheme = MaterialTheme.colorScheme
    HoldKey(
        onDown = { viewModel.sendIrKey(TataPlayKey.OK) },
        onUp = {},
        modifier = Modifier.size(62.dp),
        hapticsEnabled = haptics,
        shape = CircleShape,
        containerColor = scheme.primaryContainer,
        contentColor = scheme.primary,
    ) {
        Text(
            text = "OK",
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

@Composable
private fun IrColourKey(
    key: TataPlayKey,
    label: String,
    colour: Color,
    viewModel: AppViewModel,
    haptics: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    HoldKey(
        onDown = { viewModel.sendIrKey(key) },
        onUp = {},
        modifier = modifier.height(48.dp),
        hapticsEnabled = haptics,
        shape = RoundedCornerShape(16.dp),
        containerColor = scheme.surfaceVariant,
        contentColor = scheme.onSurface,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(colour),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
