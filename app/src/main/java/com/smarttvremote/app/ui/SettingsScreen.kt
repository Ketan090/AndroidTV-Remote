package com.smarttvremote.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.smarttvremote.app.BuildConfig
import com.smarttvremote.app.connection.ConnectionState
import com.smarttvremote.app.connection.MessageTone
import com.smarttvremote.app.connection.QualityScore
import com.smarttvremote.app.data.IrRemoteMode
import com.smarttvremote.app.data.PairedDevice
import com.smarttvremote.app.data.RemoteLayout
import com.smarttvremote.app.data.ThemeMode
import com.smarttvremote.app.network.AdbLinkState
import com.smarttvremote.app.protocol.RemoteFeatures
import com.smarttvremote.app.ui.components.GlassCard
import com.smarttvremote.app.ui.components.PillTone
import com.smarttvremote.app.ui.components.RemoteBackground
import com.smarttvremote.app.ui.components.ScreenTopBar
import com.smarttvremote.app.ui.components.SectionTitle
import com.smarttvremote.app.ui.components.SegmentedOptions
import com.smarttvremote.app.ui.components.SpacerHeight
import com.smarttvremote.app.ui.components.StatusPill
import com.smarttvremote.app.ui.icons.Lucide
import kotlinx.coroutines.delay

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
    var connectionExpanded by remember { mutableStateOf(false) }
    var adbExpanded by remember { mutableStateOf(false) }

    RemoteBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            ScreenTopBar(
                title = "Settings",
                onBack = { viewModel.back() },
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(top = 2.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                SettingsSection("Appearance") {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        SettingCaption("Theme")
                        SpacerHeight(6.dp)
                        SegmentedOptions(
                            options = ThemeMode.entries.map { it to it.label },
                            selected = settings.themeMode,
                            onSelect = viewModel::setTheme,
                        )
                        SpacerHeight(14.dp)
                        SettingCaption("Remote layout")
                        SpacerHeight(6.dp)
                        SegmentedOptions(
                            options = listOf(
                                RemoteLayout.EXACT to "Normal",
                                RemoteLayout.STANDARD to "Standard",
                            ),
                            selected = settings.remoteLayout,
                            onSelect = viewModel::setRemoteLayout,
                        )
                    }
                }

                SettingsSection("IR remote") {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        SettingCaption("Tata Play remote mode")
                        SpacerHeight(6.dp)
                        SegmentedOptions(
                            options = IrRemoteMode.entries.map { it to it.label },
                            selected = settings.irRemoteMode,
                            onSelect = viewModel::setIrRemoteMode,
                        )
                        SpacerHeight(10.dp)
                        Text(
                            text = if (settings.irRemoteMode == IrRemoteMode.EXACT) {
                                "Normal: remote photo at its original ratio, space above matching the phone's bottom bezel, running to the bottom edge, centred horizontally."
                            } else {
                                "Keys: all 40 verified Tata Play RC6 keys grouped for quick access."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                SettingsSection("Control") {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        SettingSwitchRow(
                            title = "Haptics",
                            checked = settings.hapticsEnabled,
                            onCheckedChange = viewModel::setHaptics,
                        )
                        SettingsDivider()
                        SettingSwitchRow(
                            title = "Auto-reconnect",
                            checked = settings.autoReconnect,
                            onCheckedChange = viewModel::setAutoReconnect,
                        )
                        SettingsDivider()
                        SettingSwitchRow(
                            title = "Show other devices",
                            checked = settings.showOtherDevices,
                            onCheckedChange = viewModel::setShowOtherDevices,
                        )
                    }
                }

                SettingsSection(
                    title = "Paired TVs",
                    trailing = if (devices.isNotEmpty()) {
                        {
                            Text(
                                text = "Forget all",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { confirmForgetAll = true }
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    } else {
                        null
                    },
                ) {
                    if (devices.isEmpty()) {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "No TVs paired",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            devices.forEachIndexed { index, device ->
                                if (index > 0) SettingsDivider()
                                PairedDeviceRow(
                                    device = device,
                                    active = connected?.deviceId == device.id,
                                    onForget = { pendingForget = device },
                                )
                            }
                        }
                    }
                }

                SettingsSection("This connection") {
                    if (connected == null) {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "No TV connected",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        ConnectionCard(
                            connected = connected,
                            device = devices.firstOrNull { it.id == connected.deviceId },
                            metrics = metrics,
                            uptimeText = rememberUptime(connected.connectedAt),
                            lastAppLabel = tvState.currentAppLabel,
                            expanded = connectionExpanded,
                            onToggle = { connectionExpanded = !connectionExpanded },
                        )
                    }
                }

                SettingsSection("TV debugging bridge") {
                    AdbBridgeCard(
                        state = adbState,
                        fingerprint = adbFingerprint,
                        logs = adbLogs,
                        expanded = adbExpanded,
                        onToggle = { adbExpanded = !adbExpanded },
                    )
                }

                SettingsSection("Security") {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        PrivacyRow(
                            icon = Lucide.Smartphone,
                            title = "RSA-2048 keys",
                            body = "Generated on this phone · sealed with Android Keystore",
                        )
                        SettingsDivider()
                        PrivacyRow(
                            icon = Lucide.Lock,
                            title = "Pinned TV certificates",
                            body = "SHA-256 fingerprint checked on every connection",
                        )
                        SettingsDivider()
                        PrivacyRow(
                            icon = Lucide.Tv,
                            title = "Local only",
                            body = "No cloud, accounts or ads",
                        )
                    }
                }

                SettingsSection("About") {
                    AboutCard(
                        onOpenSource = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(SOURCE_URL)).addFlags(
                                        Intent.FLAG_ACTIVITY_NEW_TASK,
                                    ),
                                )
                            }.onFailure {
                                viewModel.show("No browser is available to open the source page.", MessageTone.ERROR)
                            }
                        },
                    )
                }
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
private fun SettingsSection(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SectionTitle(text = title, trailing = trailing)
        content()
    }
}

@Composable
private fun SettingCaption(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 12.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
    )
}

@Composable
private fun DetailsToggle(
    expanded: Boolean,
    onClick: () -> Unit,
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(
            durationMillis = MOTION_ENTER_MS - 60,
            easing = FastOutSlowInEasing,
        ),
        label = "detailsChevron",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = if (expanded) "Hide details" else "Show details",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Icon(
            imageVector = Lucide.ChevronDown,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .size(18.dp)
                .rotate(chevronRotation),
        )
    }
}

/** Shared expand/collapse motion for the Settings detail panels. */
@Composable
private fun AnimatedDetails(
    expanded: Boolean,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = expanded,
        enter = expandVertically(
            animationSpec = tween(MOTION_ENTER_MS - 40, easing = FastOutSlowInEasing),
            expandFrom = Alignment.Top,
        ) + fadeIn(tween(MOTION_ENTER_MS - 80, easing = FastOutSlowInEasing)),
        exit = shrinkVertically(
            animationSpec = tween(MOTION_EXIT_MS - 20, easing = FastOutLinearInEasing),
            shrinkTowards = Alignment.Top,
        ) + fadeOut(tween(MOTION_EXIT_MS - 60, easing = FastOutLinearInEasing)),
    ) {
        Column(content = { content() })
    }
}

@Composable
private fun MonoValue(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                lineHeight = 14.sp,
                letterSpacing = 0.sp,
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    expanded: Boolean,
    onToggle: () -> Unit,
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
    val hasDetails = fingerprint != null || logs.isNotEmpty()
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
        SpacerHeight(6.dp)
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
        if (hasDetails) {
            SpacerHeight(8.dp)
            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.6f))
            SpacerHeight(4.dp)
            DetailsToggle(expanded = expanded, onClick = onToggle)
            AnimatedDetails(expanded = expanded) {
                SpacerHeight(4.dp)
                fingerprint?.let { MonoValue("ADB key MD5", it) }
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
    }
}

@Composable
private fun ConnectionCard(
    connected: ConnectionState.Connected,
    device: PairedDevice?,
    metrics: com.smarttvremote.app.connection.ConnectionMetrics,
    uptimeText: String,
    lastAppLabel: String?,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val grade = QualityScore.grade(metrics)
    val info = connected.deviceInfo
    val subtitle = listOfNotNull(
        device?.subtitle?.takeIf { it.isNotBlank() },
        device?.host?.takeIf { it.isNotBlank() },
    ).joinToString(" · ").ifBlank { info.subtitle() }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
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
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            StatusPill("Connected", PillTone.SUCCESS)
        }
        SpacerHeight(10.dp)
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.6f))
        SpacerHeight(4.dp)
        DetailsToggle(expanded = expanded, onClick = onToggle)
        AnimatedDetails(expanded = expanded) {
            SpacerHeight(4.dp)
            MetricRow("Link quality", grade.label)
            MetricRow("Handshake time", "${connected.handshakeMs} ms")
            MetricRow("Connected for", uptimeText)
            device?.pinSha256?.takeIf { it.isNotBlank() }?.let { pin ->
                SpacerHeight(8.dp)
                MonoValue("TV certificate SHA-256", pin)
            }
            val reported = buildList {
                if (info.model.isNotBlank()) add("Model ${info.model}")
                if (info.vendor.isNotBlank()) add(info.vendor)
                if (info.osVersion.isNotBlank()) add("Android ${info.osVersion}")
                if (info.appVersion.isNotBlank()) add("Remote Service ${info.appVersion}")
                if (info.packageName.isNotBlank()) add(info.packageName)
            }
            if (reported.isNotEmpty()) {
                SpacerHeight(10.dp)
                Text(
                    text = "Reported by TV",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
                SpacerHeight(4.dp)
                Text(
                    text = reported.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurface,
                )
            }
            SpacerHeight(12.dp)
            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.6f))
            SpacerHeight(12.dp)
            Text(
                text = "TV capabilities",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            SpacerHeight(8.dp)
            val supported = RemoteFeatures.describe(connected.supportedFeatures)
            val active = RemoteFeatures.describe(connected.activeFeatures)
            Text(
                text = "Offered by the TV",
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
            )
            SpacerHeight(6.dp)
            FeatureChips(supported.ifEmpty { listOf("none reported") }, PillTone.SUCCESS)
            SpacerHeight(10.dp)
            Text(
                text = "Active for this remote",
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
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
                    color = scheme.onSurfaceVariant,
                )
            }
            lastAppLabel?.let { label ->
                SpacerHeight(10.dp)
                Text(
                    text = "Last app: $label",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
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
            Text(title, style = MaterialTheme.typography.titleSmall)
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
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
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (active) StatusPill("Active", PillTone.SUCCESS)
            }
            SpacerHeight(2.dp)
            Text(
                text = listOf(device.subtitle, device.host).distinct().joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable(onClick = onForget),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Lucide.Trash,
                contentDescription = "Forget ${device.name}",
                tint = scheme.error,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private const val SOURCE_URL = "https://github.com/Ketan090/AndroidTV-Remote"

@Composable
private fun AboutCard(onOpenSource: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        // App identity
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(scheme.primary.copy(alpha = 0.12f)),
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
                    text = "Version ${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        SpacerHeight(16.dp)

        // Creator credit with the name highlighted
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(scheme.primary.copy(alpha = 0.10f))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = buildAnnotatedString {
                    withStyle(
                        SpanStyle(
                            color = scheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium,
                        ),
                    ) {
                        append("Built with \u2665 by ")
                    }
                    withStyle(
                        SpanStyle(
                            color = scheme.primary,
                            fontWeight = FontWeight.Bold,
                        ),
                    ) {
                        append("Ketan Kishor Mahajan")
                    }
                },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "Designed and developed as an independent, local-only Android project.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }

        SpacerHeight(14.dp)

        Text(
            text = "Pairing, remote control, voice search and live screen view run entirely on your phone and local network. Nothing leaves your home, and nothing is installed on the TV.",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )

        SpacerHeight(10.dp)
        MetricRow("Phone support", "Android 8.0 and newer")
        MetricRow("Connectivity", "Local Wi-Fi · IR blaster")

        SpacerHeight(6.dp)
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.6f))
        SpacerHeight(8.dp)

        // Source code link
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

        SpacerHeight(8.dp)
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
    icon: ImageVector,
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
    icon: ImageVector,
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
