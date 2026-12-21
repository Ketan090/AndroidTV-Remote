package com.smarttvremote.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.smarttvremote.app.connection.ConnectionState
import com.smarttvremote.app.data.PairedDevice
import com.smarttvremote.app.network.DiscoveredTv
import com.smarttvremote.app.network.DiscoveryKind
import com.smarttvremote.app.ui.components.DiscoveryRadar
import com.smarttvremote.app.ui.components.FeatureUnavailableCard
import com.smarttvremote.app.ui.components.GlassCard
import com.smarttvremote.app.ui.components.IconSurfaceButton
import com.smarttvremote.app.ui.components.PillTone
import com.smarttvremote.app.ui.components.RemoteBackground
import com.smarttvremote.app.ui.components.SectionTitle
import com.smarttvremote.app.ui.components.SpacerHeight
import com.smarttvremote.app.ui.components.StatusPill
import com.smarttvremote.app.ui.icons.Lucide

@Composable
fun HomeScreen(viewModel: AppViewModel) {
    val devices by viewModel.devices.collectAsStateWithLifecycle()
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val discovered by viewModel.discovered.collectAsStateWithLifecycle()
    val scanning by viewModel.scanning.collectAsStateWithLifecycle()
    val scanState by viewModel.scanState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var manualHost by remember { mutableStateOf("") }
    val keyboard = LocalSoftwareKeyboardController.current

    val connected = connection as? ConnectionState.Connected
    val connectingId = (connection as? ConnectionState.Connecting)?.deviceId
    val pairedHosts = remember(devices) { devices.associateBy { it.host.lowercase() } }

    RemoteBackground {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { HomeHeader(onSettings = viewModel::openSettings) }

            if (connected != null) {
                item {
                    ConnectedBanner(
                        name = connected.deviceName,
                        onOpen = viewModel::openActiveRemote,
                    )
                }
            }

            if (devices.isNotEmpty()) {
                item {
                    SectionTitle(
                        text = "Your TVs",
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                items(devices.size, key = { "paired-${devices[it].id}" }) { index ->
                    val device = devices[index]
                    PairedDeviceCard(
                        device = device,
                        connected = connected?.deviceId == device.id,
                        connecting = connectingId == device.id,
                        onClick = { viewModel.openRemote(device.id) },
                    )
                }
            }

            item {
                SectionTitle(
                    text = "Found on this Wi-Fi",
                    modifier = Modifier.padding(top = 8.dp),
                    trailing = {
                        if (scanning) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(12.dp),
                                    strokeWidth = 2.dp,
                                )
                                Text(
                                    text = "Searching",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            TextButton(onClick = viewModel::restartDiscovery) {
                                Icon(
                                    Lucide.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Refresh")
                            }
                        }
                    },
                )
            }

            if (discovered.isEmpty()) {
                item {
                    DiscoveryEmptyCard(scanning = scanning, showOthers = settings.showOtherDevices)
                }
            } else {
                items(discovered.size, key = { "found-${discovered[it].key}" }) { index ->
                    val tv = discovered[index]
                    val alreadyPaired = tv.supported && pairedHosts.containsKey(tv.host.lowercase())
                    DiscoveredTvCard(
                        tv = tv,
                        alreadyPaired = alreadyPaired,
                        connecting = connectingId != null && pairedHosts[tv.host.lowercase()]?.id == connectingId,
                        onPair = {
                            keyboard?.hide()
                            viewModel.startPairing(tv.host, tv.name)
                        },
                        onOpenPaired = {
                            pairedHosts[tv.host.lowercase()]?.let { viewModel.openRemote(it.id) }
                        },
                    )
                }
            }

            item {
                SectionTitle(
                    text = "Connect by address",
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            item {
                GlassCard {
                    Text(
                        text = "TV IP address",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    SpacerHeight(4.dp)
                    Text(
                        text = "Find it on the TV under Settings → Network & Internet (or Settings → About → Status).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SpacerHeight(12.dp)
                    OutlinedTextField(
                        value = manualHost,
                        onValueChange = { value ->
                            manualHost = value.take(253).filterNot { it.isWhitespace() }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("192.168.1.50") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Go,
                        ),
                        keyboardActions = KeyboardActions(
                            onGo = {
                                if (manualHost.isNotBlank()) {
                                    keyboard?.hide()
                                    viewModel.startPairing(manualHost)
                                }
                            },
                        ),
                        leadingIcon = {
                            Icon(Lucide.Link, contentDescription = null)
                        },
                    )
                    SpacerHeight(12.dp)
                    Button(
                        onClick = {
                            keyboard?.hide()
                            viewModel.startPairing(manualHost)
                        },
                        enabled = manualHost.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(vertical = 14.dp),
                    ) {
                        Icon(Lucide.Tv, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Pair with this TV")
                    }
                }
            }

            item {
                SubnetScanCard(
                    state = scanState,
                    onStart = viewModel::startSubnetScan,
                    onCancel = viewModel::cancelSubnetScan,
                    onPair = { host ->
                        viewModel.startPairing(host)
                    },
                )
            }

            item {
                FeatureUnavailableCard(
                    title = "Before you start",
                    message = "The TV must be awake and on the same Wi-Fi network. This phone controls Android TV / Google TV through the TV's built-in Remote Service — nothing is installed on the TV, and no account or cloud service is involved.",
                )
            }
            item {
                FeatureUnavailableCard(
                    title = "Not supported by the protocol",
                    message = "Turning the TV on from fully off over Wi-Fi, listing installed apps, QR pairing for third-party remotes, screen mirroring and screenshots are not offered by the Remote Service to phone clients. Voice search and text entry depend on the TV's firmware and the current screen.",
                )
            }
        }
    }
}

@Composable
private fun HomeHeader(onSettings: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Smart TV",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "Remote",
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = "Private, local control for Android TV",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconSurfaceButton(onClick = onSettings) {
            Icon(Lucide.Settings, contentDescription = "Settings")
        }
    }
}

@Composable
private fun ConnectedBanner(name: String, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(scheme.tertiary.copy(alpha = 0.12f))
            .border(1.dp, scheme.tertiary.copy(alpha = 0.3f), RoundedCornerShape(20.dp))
            .clickable(onClick = onOpen)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            Lucide.CircleCheck,
            contentDescription = null,
            tint = scheme.tertiary,
            modifier = Modifier.size(24.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = "Connected to $name",
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "Tap to open the remote",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        Icon(
            Lucide.ChevronRight,
            contentDescription = null,
            tint = scheme.tertiary,
        )
    }
}

@Composable
private fun PairedDeviceCard(
    device: PairedDevice,
    connected: Boolean,
    connecting: Boolean,
    onClick: () -> Unit,
) {
    GlassCard(onClick = onClick) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Lucide.Tv,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = device.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOf(device.subtitle, device.host).distinct().joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            when {
                connected -> StatusPill("Connected", PillTone.SUCCESS)
                connecting -> StatusPill("Connecting", PillTone.INFO)
                else -> StatusPill("Paired", PillTone.NEUTRAL)
            }
        }
    }
}

@Composable
private fun DiscoveryEmptyCard(scanning: Boolean, showOthers: Boolean) {
    GlassCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            DiscoveryRadar(active = scanning, size = 150.dp)
            SpacerHeight(8.dp)
            Text(
                text = if (scanning) "Looking for Android TVs on your Wi-Fi…" else "No TVs found yet",
                style = MaterialTheme.typography.titleMedium,
            )
            SpacerHeight(4.dp)
            Text(
                text = if (showOthers) {
                    "Make sure the TV is on and connected to the same network as this phone. You can also enter the TV's IP address below or scan the network."
                } else {
                    "Make sure the TV is on and connected to the same network as this phone. Other device types are hidden in Settings."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DiscoveredTvCard(
    tv: DiscoveredTv,
    alreadyPaired: Boolean,
    connecting: Boolean,
    onPair: () -> Unit,
    onOpenPaired: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val supported = tv.supported
    val container = if (supported) {
        scheme.surface.copy(alpha = 0.84f)
    } else {
        scheme.surface.copy(alpha = 0.45f)
    }
    val shape = RoundedCornerShape(26.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(container)
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.8f), shape)
            .then(
                if (supported) Modifier.clickable(onClick = { if (alreadyPaired) onOpenPaired() else onPair() })
                else Modifier,
            )
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    (if (supported) scheme.primary else scheme.onSurfaceVariant).copy(alpha = 0.14f),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = when (tv.kind) {
                    DiscoveryKind.ANDROID_TV_V2 -> Lucide.Tv
                    DiscoveryKind.LEGACY -> Lucide.RadioTower
                    DiscoveryKind.CHROMECAST -> Lucide.Cast
                },
                contentDescription = null,
                tint = if (supported) scheme.primary else scheme.onSurfaceVariant,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = tv.name,
                style = MaterialTheme.typography.titleMedium,
                color = if (supported) scheme.onSurface else scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = buildString {
                    append(tv.host)
                    tv.model?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                },
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!supported) {
                SpacerHeight(4.dp)
                Text(
                    text = tv.unsupportedReason.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            } else if (tv.standby == true) {
                SpacerHeight(4.dp)
                Text(
                    text = "Reported in standby — wake the TV before pairing.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.secondary,
                )
            }
        }
        when {
            !supported -> {
                Icon(
                    Lucide.Info,
                    contentDescription = "Not supported",
                    tint = scheme.onSurfaceVariant.copy(alpha = 0.7f),
                )
            }

            connecting -> CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)

            alreadyPaired -> StatusPill("Open", PillTone.SUCCESS, showDot = false)

            else -> Button(
                onClick = onPair,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text("Pair", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun SubnetScanCard(
    state: ScanUi,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onPair: (String) -> Unit,
) {
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Lucide.Network,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Wi-Fi network scan",
                style = MaterialTheme.typography.titleMedium,
            )
        }
        SpacerHeight(6.dp)
        Text(
            text = "If the TV doesn't appear above (some routers block mDNS), probe the local network for the TV's pairing port. Devices are listed even before pairing proves what they are.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SpacerHeight(12.dp)
        when (state) {
            is ScanUi.Idle -> {
                Button(
                    onClick = onStart,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    contentPadding = PaddingValues(vertical = 13.dp),
                ) {
                    Icon(Lucide.Network, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Scan this Wi-Fi network")
                }
            }

            is ScanUi.Running -> {
                val progress = if (state.total > 0) state.scanned.toFloat() / state.total else 0f
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (state.label.isBlank()) "Starting scan…" else "Scanning ${state.label}",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${state.scanned}/${state.total}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                SpacerHeight(8.dp)
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape),
                )
                SpacerHeight(10.dp)
                FoundHosts(state.found, onPair)
                TextButton(onClick = onCancel, modifier = Modifier.align(Alignment.End)) {
                    Text("Cancel scan")
                }
            }

            is ScanUi.Done -> {
                Text(
                    text = if (state.found.isEmpty()) {
                        "Nothing answered on port 6467 in ${state.label}. Check that the TV is on and on this same Wi-Fi."
                    } else {
                        "Found ${state.found.size} device${if (state.found.size == 1) "" else "s"} on ${state.label}:"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.found.isNotEmpty()) {
                    SpacerHeight(8.dp)
                    FoundHosts(state.found, onPair)
                }
                SpacerHeight(8.dp)
                OutlinedButton(
                    onClick = onStart,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Lucide.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Scan again")
                }
            }

            is ScanUi.Error -> {
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                SpacerHeight(8.dp)
                OutlinedButton(
                    onClick = onStart,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text("Try again")
                }
            }
        }
    }
}

@Composable
private fun FoundHosts(hosts: List<String>, onPair: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        hosts.forEach { host ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                    .clickable { onPair(host) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Lucide.Tv,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(host, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Device with port 6467 open · tap to pair",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Pair",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
