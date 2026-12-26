package com.smarttvremote.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.smarttvremote.app.ir.IrTransmission
import com.smarttvremote.app.ir.TataPlayKey
import com.smarttvremote.app.ui.components.FeatureUnavailableCard
import com.smarttvremote.app.ui.components.GlassCard
import com.smarttvremote.app.ui.components.HoldKey
import com.smarttvremote.app.ui.components.PillTone
import com.smarttvremote.app.ui.components.RemoteBackground
import com.smarttvremote.app.ui.components.ScreenTopBar
import com.smarttvremote.app.ui.components.SectionTitle
import com.smarttvremote.app.ui.components.SpacerHeight
import com.smarttvremote.app.ui.components.StatusPill
import com.smarttvremote.app.ui.icons.Lucide

/**
 * Phone-IR remote for Tata Play / Tata Sky HD set-top boxes.
 *
 * This screen talks to the phone's own IR LED through Android's
 * ConsumerIrManager. It does not use the network or the paired-TV connection.
 * When the phone has no IR emitter, Android's report is shown honestly and no
 * controls are offered.
 */
@Composable
fun IrRemoteScreen(viewModel: AppViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val lastSent by viewModel.irLastSent.collectAsStateWithLifecycle()
    val hasEmitter = viewModel.irHasEmitter
    val haptics = settings.hapticsEnabled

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
                        text = if (hasEmitter) "IR ready" else "No IR emitter",
                        tone = if (hasEmitter) PillTone.SUCCESS else PillTone.ERROR,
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
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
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
        }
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
