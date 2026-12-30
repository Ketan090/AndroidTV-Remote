package com.smarttvremote.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.smarttvremote.app.BuildConfig
import com.smarttvremote.app.connection.ConnectionState
import com.smarttvremote.app.connection.MessageTone
import com.smarttvremote.app.connection.QualityGrade
import com.smarttvremote.app.connection.QualityScore
import com.smarttvremote.app.network.AdbLinkState
import com.smarttvremote.app.data.IrRemoteMode
import com.smarttvremote.app.data.PairedDevice
import com.smarttvremote.app.data.RemoteLayout
import com.smarttvremote.app.data.ThemeMode
import com.smarttvremote.app.protocol.RemoteFeatures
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
    val context = LocalContext.current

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
                    Text("No TV connected", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    ConnectionDetailsCard(
                        connected = connected,
                        device = devices.firstOrNull { it.id == connected.deviceId },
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
                                text = "Unavailable: ${missing.joinToString(", ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        tvState.currentAppLabel?.let { label ->
                            SpacerHeight(10.dp)
                            Text(
                                text = "Last app: $label",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                SectionTitle("TV debugging bridge", modifier = Modifier.padding(top = 4.dp))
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

                SectionTitle("IR remote", modifier = Modifier.padding(top = 6.dp))
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Tata Play remote mode",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    SpacerHeight(8.dp)
                    SegmentedOptions(
                        options = IrRemoteMode.entries.map { it to it.label },
                        selected = settings.irRemoteMode,
                        onSelect = viewModel::setIrRemoteMode,
                    )
                    SpacerHeight(8.dp)
                    Text(
                        text = if (settings.irRemoteMode == IrRemoteMode.EXACT) {
                            "Exact: remote photo at original ratio, length fills screen height, centred both ways, Back/Settings in top corners, LED blinks on send"
                        } else {
                            "Keys: all 40 verified RC6 keys listed"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                SectionTitle("Control", modifier = Modifier.padding(top = 6.dp))
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    SettingSwitchRow(
                        title = "Haptics",
                        checked = settings.hapticsEnabled,
                        onCheckedChange = viewModel::setHaptics,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    )
                    SettingSwitchRow(
                        title = "Auto-reconnect",
                        checked = settings.autoReconnect,
                        onCheckedChange = viewModel::setAutoReconnect,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    )
                    SettingSwitchRow(
                        title = "Show other devices",
                        checked = settings.showOtherDevices,
                        onCheckedChange = viewModel::setShowOtherDevices,
                    )
                }

                SectionTitle("Paired TVs", modifier = Modifier.padding(top = 6.dp))
                if (devices.isEmpty()) {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "No TVs paired",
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

                SectionTitle("Security", modifier = Modifier.padding(top = 6.dp))
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    PrivacyRow(
                        icon = Lucide.Smartphone,
                        title = "RSA-2048 keys",
                        body = "Generated on this phone · sealed with Android Keystore",
                    )
                    SpacerHeight(8.dp)
                    PrivacyRow(
                        icon = Lucide.Lock,
                        title = "Pinned TV certificates",
                        body = "SHA-256 fingerprint checked on every connection",
                    )
                    SpacerHeight(8.dp)
                    PrivacyRow(
                        icon = Lucide.Tv,
                        title = "Local only",
                        body = "No cloud, accounts or ads",
                    )
                }

                SectionTitle("About", modifier = Modifier.padding(top = 6.dp))
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // Creator badge
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Lucide.Tv,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(32.dp),
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = "Smart TV Remote",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                SpacerHeight(4.dp)
                                Text(
                                    text = "Built by Ketan Mahajan",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        SpacerHeight(8.dp)
                        // Description
                        Text(
                            text = "Phone-only remote for Android TV and Tata Play HD. All pairing, control, voice and screen view run entirely on your phone and local network. Nothing leaves your home, and nothing is installed on the TV.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        SpacerHeight(8.dp)
                        // Source & version
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MetricRow("Version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                            MetricRow("Phone support", "Android 8.0 and newer")
                        }
                        SpacerHeight(8.dp)
                        // Source code link
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Lucide.Link,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "Source code",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = "github.com/Ketan090/AndroidTV-Remote",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(
                                imageVector = Lucide.OpenInNew,
                                contentDescription = "Open source code in a browser",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        SpacerHeight(10.dp)
                        // Privacy chips
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            AboutPrivacyItem(Lucide.CircleCheck, "No cloud", Modifier.weight(1f))
                            AboutPrivacyItem(Lucide.CircleCheck, "No accounts", Modifier.weight(1f))
                        }
                        SpacerHeight(6.dp)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            AboutPrivacyItem(Lucide.CircleCheck, "No ads", Modifier.weight(1f))
                            AboutPrivacyItem(Lucide.CircleCheck, "No analytics", Modifier.weight(1f))
                        }
                    }
                }
                SpacerHeight(10.dp)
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
                    "Deletes this TV's keys and certificate pin from this phone." +
                        if (connected?.deviceId == device.id) " The active connection will end." else "",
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
            text = { Text("Deletes every saved TV, key and certificate pin from this phone.") },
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
                text = "ADB debugging",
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
                is AdbLinkState.WaitingForApproval -> "Allow debugging on the TV"
                is AdbLinkState.Connected -> "Connected to ${state.host}"
                is AdbLinkState.Reconnecting -> "Reconnecting…"
                else -> "Not connected"
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (state is AdbLinkState.Failed) scheme.error else scheme.onSurfaceVariant,
        )
        if (fingerprint != null) {
            SpacerHeight(8.dp)
            Text(
                text = "ADB key MD5",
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
    device: PairedDevice?,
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
        device?.let { MetricRow("IP address", it.host) }
        MetricRow("Link quality", grade.label)
        MetricRow("Handshake time", "${connected.handshakeMs} ms")
        MetricRow("Connected for", uptimeText)
        device?.pinSha256?.takeIf { it.isNotBlank() }?.let { pin ->
            SpacerHeight(8.dp)
            Text(
                text = "TV certificate SHA-256",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = pin,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    letterSpacing = 0.sp,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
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

private const val SOURCE_URL = "https://github.com/Ketan090/AndroidTV-Remote"

@Composable
private fun AboutCard(onOpenSource: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(scheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Lucide.Tv,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(26.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Smart TV Remote",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                SpacerHeight(2.dp)
                Text(
                    text = "Phone-only remote for Android TV and Tata Play HD",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            StatusPill(
                text = if (BuildConfig.DEBUG) "Debug" else "Release",
                tone = if (BuildConfig.DEBUG) PillTone.WARNING else PillTone.SUCCESS,
                showDot = false,
            )
        }
        SpacerHeight(14.dp)
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.6f))
        SpacerHeight(12.dp)
        Text(
            text = "Pairing, remote control, voice search and live screen view run entirely on your phone and local network. Nothing leaves your home, and nothing is installed on the TV.",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
        SpacerHeight(12.dp)
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.6f))
        SpacerHeight(8.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Lucide.CircleCheck,
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = "Built by Ketan Mahajan",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
            )
        }
        MetricRow("Version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        MetricRow("Phone support", "Android 8.0 and newer")
        MetricRow("Connectivity", "Local Wi-Fi · IR blaster")
        SpacerHeight(8.dp)
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.6f))
        SpacerHeight(8.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onOpenSource)
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(scheme.primary.copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Lucide.Link,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Source code",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = "github.com/Ketan090/AndroidTV-Remote",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Lucide.OpenInNew,
                contentDescription = "Open source code in a browser",
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        SpacerHeight(10.dp)
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.6f))
        SpacerHeight(10.dp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AboutPrivacyItem(Lucide.CircleCheck, "No cloud", Modifier.weight(1f))
            AboutPrivacyItem(Lucide.CircleCheck, "No accounts", Modifier.weight(1f))
        }
        SpacerHeight(6.dp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AboutPrivacyItem(Lucide.CircleCheck, "No ads", Modifier.weight(1f))
            AboutPrivacyItem(Lucide.CircleCheck, "No analytics", Modifier.weight(1f))
        }
    }
}

@Composable
private fun AboutPrivacyItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = scheme.tertiary,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurface.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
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
