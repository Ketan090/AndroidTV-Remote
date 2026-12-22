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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.smarttvremote.app.BuildConfig
import com.smarttvremote.app.connection.ConnectionState
import com.smarttvremote.app.connection.QualityGrade
import com.smarttvremote.app.connection.QualityScore
import com.smarttvremote.app.network.AdbLinkState
import com.smarttvremote.app.data.PairedDevice
import com.smarttvremote.app.data.RemoteLayout
import com.smarttvremote.app.data.ThemeMode
import com.smarttvremote.app.protocol.RemoteFeatures
import com.smarttvremote.app.ui.components.FeatureUnavailableCard
import com.smarttvremote.app.ui.components.GlassCard
import com.smarttvremote.app.ui.components.PillTone
import com.smarttvremote.app.ui.components.RemoteBackground
import com.smarttvremote.app.ui.components.ScreenTopBar
import com.smarttvremote.app.ui.components.SectionTitle
import com.smarttvremote.app.ui.components.SegmentedOptions
import com.smarttvremote.app.ui.components.SpacerHeight
import com.smarttvremote.app.ui.components.StatusPill
import kotlinx.coroutines.delay
import com.smarttvremote.app.ui.icons.Lucide

@Composable
fun SettingsScreen(viewModel: AppViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val metrics by viewModel.metrics.collectAsStateWithLifecycle()
    val devices by viewModel.devices.collectAsStateWithLifecycle()
    val tvState by viewModel.tvState.collectAsStateWithLifecycle()
    val adbState by viewModel.adbState.collectAsStateWithLifecycle()
    val adbLogs by viewModel.adbLogs.collectAsStateWithLifecycle()
    val adbFingerprint by viewModel.adbKeyFingerprint.collectAsStateWithLifecycle()
    val connected = connection as? ConnectionState.Connected

    var pendingForget by remember { mutableStateOf<PairedDevice?>(null) }
    var confirmForgetAll by remember { mutableStateOf(false) }

    RemoteBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            ScreenTopBar(
                title = "Settings",
                subtitle = "Version ${BuildConfig.VERSION_NAME}",
                onBack = { viewModel.back() },
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(top = 6.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                SectionTitle("This connection")
                if (connected == null) {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text("No TV connected", style = MaterialTheme.typography.titleMedium)
                        SpacerHeight(4.dp)
                        Text(
                            text = "Connect to a TV to see link quality, handshake timing and the capabilities it reports.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    ConnectionDetailsCard(
                        connected = connected,
                        metrics = metrics,
                        uptimeText = rememberUptime(connected.connectedAt),
                    )
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text("TV capabilities", style = MaterialTheme.typography.titleMedium)
                        SpacerHeight(8.dp)
                        val supported = RemoteFeatures.describe(connected.supportedFeatures)
                        val active = RemoteFeatures.describe(connected.activeFeatures)
                        Text(
                            text = "Offered by the TV",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        SpacerHeight(6.dp)
                        FeatureChips(supported.ifEmpty { listOf("none reported") }, PillTone.SUCCESS)
                        SpacerHeight(10.dp)
                        Text(
                            text = "Active for this remote",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        SpacerHeight(6.dp)
                        FeatureChips(active.ifEmpty { listOf("none") }, PillTone.INFO)
                        val missing = buildList {
                            if (connected.supportedFeatures and RemoteFeatures.VOICE == 0) add("voice search")
                            if (connected.supportedFeatures and RemoteFeatures.IME == 0) add("text input")
                            if (connected.supportedFeatures and RemoteFeatures.APP_LINK == 0) add("app links")
                            if (connected.supportedFeatures and RemoteFeatures.VOLUME == 0) add("volume control")
                            if (connected.supportedFeatures and RemoteFeatures.POWER == 0) add("power control")
                        }
                        if (missing.isNotEmpty()) {
                            SpacerHeight(10.dp)
                            Text(
                                text = "Not offered by this TV: ${missing.joinToString(", ")}. Those controls tell you so instead of pretending to work.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        tvState.currentAppLabel?.let { label ->
                            SpacerHeight(10.dp)
                            Text(
                                text = "Last focused app reported by TV: $label",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                SectionTitle("TV debugging bridge", modifier = Modifier.padding(top = 6.dp))
                AdbBridgeCard(
                    state = adbState,
                    fingerprint = adbFingerprint,
                    logs = adbLogs,
                )

                SectionTitle("Appearance", modifier = Modifier.padding(top = 6.dp))
                SegmentedOptions(
                    options = ThemeMode.entries.map { it to it.label },
                    selected = settings.themeMode,
                    onSelect = viewModel::setTheme,
                )
                Text(
                    text = "System follows your phone's light or dark setting. Material uses the clean Material palette from the reference design, in light and dark.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SpacerHeight(4.dp)
                Text(
                    text = "Remote arrangement",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SpacerHeight(6.dp)
                SegmentedOptions(
                    options = listOf(
                        RemoteLayout.EXACT to "Exact",
                        RemoteLayout.STANDARD to "Standard",
                    ),
                    selected = settings.remoteLayout,
                    onSelect = viewModel::setRemoteLayout,
                )
                Text(
                    text = "Exact places volume to the left of the D-pad and brightness to the right, like the reference layout. Standard keeps the D-pad first with both rockers on its right.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                SectionTitle("Control", modifier = Modifier.padding(top = 6.dp))
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    SettingSwitchRow(
                        title = "Haptics",
                        description = "A light tick when a remote button is pressed.",
                        checked = settings.hapticsEnabled,
                        onCheckedChange = viewModel::setHaptics,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    )
                    SettingSwitchRow(
                        title = "Auto-reconnect",
                        description = "If the TV drops the link while the app is open, retry briefly with backoff.",
                        checked = settings.autoReconnect,
                        onCheckedChange = viewModel::setAutoReconnect,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    )
                    SettingSwitchRow(
                        title = "Show other devices",
                        description = "List Chromecast and legacy-remote devices on Wi-Fi too, clearly marked as unsupported.",
                        checked = settings.showOtherDevices,
                        onCheckedChange = viewModel::setShowOtherDevices,
                    )
                }

                SectionTitle("Paired TVs", modifier = Modifier.padding(top = 6.dp))
                if (devices.isEmpty()) {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "No TVs paired yet. Pairing happens from the home screen.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    devices.forEach { device ->
                        PairedDeviceRow(
                            device = device,
                            active = connected?.deviceId == device.id,
                            onForget = { pendingForget = device },
                        )
                    }
                    TextButton(
                        onClick = { confirmForgetAll = true },
                        modifier = Modifier.align(Alignment.End),
                    ) {
                        Text("Forget all TVs", color = MaterialTheme.colorScheme.error)
                    }
                }

                SectionTitle("Privacy & security", modifier = Modifier.padding(top = 6.dp))
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    PrivacyRow(
                        icon = Lucide.Smartphone,
                        title = "Keys stay on this phone",
                        body = "Each paired TV gets its own RSA-2048 client key and certificate, generated on this device. The private key is sealed with an AES-256-GCM key held by Android Keystore and stored in app-private storage.",
                    )
                    SpacerHeight(12.dp)
                    PrivacyRow(
                        icon = Lucide.Lock,
                        title = "Pinned TV certificates",
                        body = "After pairing, the TV's certificate fingerprint is pinned for every control connection. If it changes, the app refuses to connect rather than trusting a different device.",
                    )
                    SpacerHeight(12.dp)
                    PrivacyRow(
                        icon = Lucide.Tv,
                        title = "No cloud, accounts or ads",
                        body = "There is no backend, analytics or advertising SDK. Network traffic goes only to TVs on your local network over mutually authenticated TLS (ports 6467 and 6466). The microphone is opened only while you hold the voice button.",
                    )
                }

                SectionTitle("How it works & limits", modifier = Modifier.padding(top = 6.dp))
                FeatureUnavailableCard(
                    title = "Measured quality, not a ping",
                    message = "Real Android TVs reject client-initiated ping requests, so link quality is scored from the measured TLS + protocol handshake time, reconnects and observed failures. Server keep-alive pings are answered and counted.",
                )
                SpacerHeight(10.dp)
                FeatureUnavailableCard(
                    title = "Not offered by the Remote Service",
                    message = "Waking a TV that is fully off, listing installed apps, now-playing info or screenshots, casting/mirroring, and QR pairing for third-party remotes are not available to phone clients. Voice search and text entry depend on TV firmware and the active screen.",
                )
                SpacerHeight(10.dp)
                FeatureUnavailableCard(
                    title = "Fonts & licenses",
                    message = "Uses the Manrope typeface under the SIL Open Font License 1.1. Protocol details follow the Android TV Remote Service v2 wire protocol used by AOSP pairing and remote-message definitions.",
                )
                SpacerHeight(6.dp)
                Text(
                    text = "Smart TV Remote ${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    pendingForget?.let { device ->
        AlertDialog(
            onDismissRequest = { pendingForget = null },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Forget ${device.name}?") },
            text = {
                Text(
                    "Its pairing keys and certificate pin are deleted from this phone. You'll need the code shown on the TV to pair it again." +
                        if (connected?.deviceId == device.id) " The active remote connection will end." else "",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.forgetDevice(device.id)
                        pendingForget = null
                    },
                ) {
                    Text("Forget", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingForget = null }) { Text("Cancel") }
            },
        )
    }

    if (confirmForgetAll) {
        AlertDialog(
            onDismissRequest = { confirmForgetAll = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Forget all TVs?") },
            text = {
                Text("Every saved TV, pairing key and certificate pin on this phone will be removed. The TVs will need to be paired again.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmForgetAll = false
                        viewModel.forgetAllDevices()
                    },
                ) {
                    Text("Forget all", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmForgetAll = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun rememberUptime(connectedAt: Long): String {
    var now by remember(connectedAt) { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(connectedAt) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000L)
        }
    }
    val seconds = ((now - connectedAt) / 1000L).coerceAtLeast(0L)
    return when {
        seconds >= 3600 -> "%dh %02dm %02ds".format(seconds / 3600, (seconds % 3600) / 60, seconds % 60)
        seconds >= 60 -> "%dm %02ds".format(seconds / 60, seconds % 60)
        else -> "${seconds}s"
    }
}

@Composable
private fun AdbBridgeCard(
    state: AdbLinkState,
    fingerprint: String?,
    logs: List<String>,
) {
    val scheme = MaterialTheme.colorScheme
    val (statusText, statusTone) = when (state) {
        AdbLinkState.Disconnected -> "Not connected" to PillTone.NEUTRAL
        is AdbLinkState.Connecting -> "Connecting…" to PillTone.INFO
        is AdbLinkState.WaitingForApproval -> "Approval needed" to PillTone.WARNING
        is AdbLinkState.Connected -> "Connected" to PillTone.SUCCESS
        is AdbLinkState.Reconnecting -> "Reconnecting…" to PillTone.INFO
        is AdbLinkState.Failed -> "Failed" to PillTone.ERROR
    }
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "ADB (app list, shortcuts, now-playing)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            StatusPill(text = statusText, tone = statusTone)
        }
        SpacerHeight(8.dp)
        Text(
            text = when (state) {
                is AdbLinkState.Failed -> state.message
                is AdbLinkState.WaitingForApproval ->
                    "Tick \"Always allow from this computer\" and choose Allow on the TV. This is only needed once per phone."
                is AdbLinkState.Connected ->
                    "Connected to ${state.host}. One shared connection is reused for every ADB command, and the same key is sent after reconnects, so the TV doesn't ask again."
                is AdbLinkState.Reconnecting ->
                    "The connection dropped and is being restored with the saved key."
                else ->
                    "Optional. Used only for the app list, Wi-Fi/Bluetooth shortcuts and now-playing. The phone keeps one persistent ADB key, so each TV authorizes it once."
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (state is AdbLinkState.Failed) scheme.error else scheme.onSurfaceVariant,
        )
        if (fingerprint != null) {
            SpacerHeight(8.dp)
            Text(
                text = "ADB key MD5 (shown on the TV when it asks)",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
            )
            Text(
                text = fingerprint,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    letterSpacing = 0.sp,
                ),
                color = scheme.onSurfaceVariant,
            )
        }
        if (logs.isNotEmpty()) {
            SpacerHeight(8.dp)
            Text(
                text = "Recent diagnostics",
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
            )
            SpacerHeight(4.dp)
            Text(
                text = logs.takeLast(4).joinToString("\n"),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ConnectionDetailsCard(
    connected: ConnectionState.Connected,
    metrics: com.smarttvremote.app.connection.ConnectionMetrics,
    uptimeText: String,
) {
    val grade = QualityScore.grade(metrics)
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = connected.deviceName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = connected.deviceInfo.subtitle(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            StatusPill("Connected", PillTone.SUCCESS)
        }
        SpacerHeight(12.dp)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        SpacerHeight(10.dp)
        MetricRow("Link quality", grade.label)
        MetricRow("Handshake time", "${connected.handshakeMs} ms")
        MetricRow("Connected for", uptimeText)
        MetricRow("Server keep-alive pings answered", metrics.serverPings.toString())
        MetricRow("Commands sent", metrics.sentCommands.toString())
        MetricRow("Reconnects this session", metrics.reconnects.toString())
        MetricRow("Recorded connection failures", metrics.failures.toString())
        val info = connected.deviceInfo
        val details = buildList {
            if (info.model.isNotBlank()) add("Model ${info.model}")
            if (info.vendor.isNotBlank()) add(info.vendor)
            if (info.osVersion.isNotBlank()) add("Android ${info.osVersion}")
            if (info.appVersion.isNotBlank()) add("Remote Service ${info.appVersion}")
            if (info.packageName.isNotBlank()) add(info.packageName)
        }
        if (details.isNotEmpty()) {
            SpacerHeight(8.dp)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            SpacerHeight(10.dp)
            Text(
                text = "Reported by TV",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SpacerHeight(4.dp)
            Text(
                text = details.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

private fun com.smarttvremote.app.protocol.TvDeviceInfo.subtitle(): String =
    listOf(vendor, model).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Android TV" }

@Composable
private fun MetricRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun FeatureChips(labels: List<String>, tone: PillTone) {
    // Wrap manually: chips flow across rows without needing experimental FlowRow.
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { label ->
                    StatusPill(text = label, tone = tone, showDot = false)
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
        )
    }
}

@Composable
private fun PairedDeviceRow(
    device: PairedDevice,
    active: Boolean,
    onForget: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(scheme.surface.copy(alpha = 0.84f))
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.8f), shape)
            .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = device.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (active) StatusPill("Active", PillTone.SUCCESS)
            }
            Text(
                text = listOf(device.subtitle, device.host).distinct().joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TextButton(
            onClick = onForget,
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Icon(
                Lucide.Trash,
                contentDescription = "Forget ${device.name}",
                tint = scheme.error,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun PrivacyRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            SpacerHeight(2.dp)
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
