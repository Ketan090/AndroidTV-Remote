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
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.smarttvremote.app.connection.ConnectionState
import com.smarttvremote.app.connection.TvAppsState
import com.smarttvremote.app.data.AppCatalog
import com.smarttvremote.app.data.AppCategory
import com.smarttvremote.app.data.LaunchableApp
import com.smarttvremote.app.data.TvApp
import com.smarttvremote.app.protocol.RemoteFeatures
import com.smarttvremote.app.ui.components.FeatureUnavailableCard
import com.smarttvremote.app.ui.components.GlassCard
import com.smarttvremote.app.ui.components.RemoteBackground
import com.smarttvremote.app.ui.components.ScreenTopBar
import com.smarttvremote.app.ui.components.SectionTitle
import com.smarttvremote.app.ui.components.SpacerHeight
import com.smarttvremote.app.ui.icons.Lucide

@Composable
fun AppsScreen(viewModel: AppViewModel) {
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val device by viewModel.activeDevice.collectAsStateWithLifecycle()
    val tvApps by viewModel.tvApps.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val connected = connection as? ConnectionState.Connected
    val linkSupported = connected != null && connected.supportedFeatures and RemoteFeatures.APP_LINK != 0
    var customLink by remember { mutableStateOf("") }
    var appFilter by remember { mutableStateOf("") }
    val keyboard = LocalSoftwareKeyboardController.current

    // Once the TV has approved this phone's debugging key, refresh the real
    // app list automatically when the screen opens. The first time stays
    // manual so no unexpected dialog appears on the TV.
    LaunchedEffect(connected?.deviceId, settings.adbApprovedDeviceId) {
        val id = connected?.deviceId ?: return@LaunchedEffect
        if (settings.adbApprovedDeviceId != id) return@LaunchedEffect
        val state = tvApps
        val needsLoad = state is TvAppsState.Idle ||
            (state is TvAppsState.Loaded && state.deviceId != id) ||
            (state is TvAppsState.Error && state.deviceId != id)
        if (needsLoad) viewModel.loadTvApps()
    }

    RemoteBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            ScreenTopBar(
                title = "Apps & links",
                subtitle = device?.name?.let { "Launch on $it" } ?: "No TV connected",
                onBack = { viewModel.back() },
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(top = 6.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (connected == null) {
                    FeatureUnavailableCard(
                        title = "Connect to a TV first",
                        message = "Connect to your TV from the home screen or the remote, then come back here to see its apps and launch links.",
                    )
                } else {
                    SectionTitle("Every app on your TV")
                    when (val state = tvApps) {
                        is TvAppsState.Loaded -> if (state.deviceId == connected.deviceId) {
                            TvAppsList(
                                apps = state.apps,
                                filter = appFilter,
                                onFilterChange = { appFilter = it.take(40) },
                                onRefresh = {
                                    keyboard?.hide()
                                    viewModel.loadTvApps()
                                },
                                onLaunch = { app ->
                                    keyboard?.hide()
                                    viewModel.launchTvApp(app)
                                },
                            )
                        } else {
                            TvAppsIntroCard(onLoad = viewModel::loadTvApps)
                        }

                        is TvAppsState.Loading -> if (state.deviceId == connected.deviceId) {
                            TvAppsLoadingCard(
                                waitingForApproval = state.waitingForApproval,
                                onCancel = viewModel::cancelTvAppsLoad,
                            )
                        } else {
                            TvAppsIntroCard(onLoad = viewModel::loadTvApps)
                        }

                        is TvAppsState.Error -> if (state.deviceId == connected.deviceId) {
                            TvAppsErrorCard(
                                message = state.message,
                                onRetry = viewModel::loadTvApps,
                            )
                        } else {
                            TvAppsIntroCard(onLoad = viewModel::loadTvApps)
                        }

                        else -> TvAppsIntroCard(onLoad = viewModel::loadTvApps)
                    }

                    SectionTitle("Quick links", modifier = Modifier.padding(top = 8.dp))
                    if (!linkSupported) {
                        FeatureUnavailableCard(
                            title = "App launching isn't offered by this TV",
                            message = "This TV doesn't advertise app-link launching in its Remote Service capabilities. The app list above works over the debugging bridge and isn't affected.",
                        )
                    } else {
                        Text(
                            text = "Fallback shortcuts that ask the TV to open a link directly, without the debugging bridge. The TV decides how to handle each link and reports an error here if it can't.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        AppCategory.entries.forEach { category ->
                            val apps = AppCatalog.apps.filter { it.category == category }
                            if (apps.isNotEmpty()) {
                                SectionTitle(
                                    text = category.label,
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                                apps.forEach { app ->
                                    AppRow(
                                        app = app,
                                        onLaunch = { link ->
                                            keyboard?.hide()
                                            viewModel.launchApp(link)
                                        },
                                    )
                                }
                            }
                        }

                        SectionTitle(
                            text = "Open any link",
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Paste a deep link, URL or package link. It is sent to the TV exactly as entered.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            SpacerHeight(10.dp)
                            OutlinedTextField(
                                value = customLink,
                                onValueChange = { customLink = it.take(512).filterNot { c -> c == '\n' || c == '\r' } },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("netflix://  or  market://launch?id=.") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                leadingIcon = { Icon(Lucide.Link, contentDescription = null) },
                            )
                            SpacerHeight(10.dp)
                            Button(
                                onClick = {
                                    keyboard?.hide()
                                    if (viewModel.launchApp(customLink.trim())) customLink = ""
                                },
                                enabled = customLink.isNotBlank(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Text("Open on TV")
                            }
                        }
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------------------------
// Full TV app list (ADB)
// ----------------------------------------------------------------------

@Composable
private fun TvAppsIntroCard(onLoad: () -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "Show every app installed on your TV",
            style = MaterialTheme.typography.titleMedium,
        )
        SpacerHeight(6.dp)
        Text(
            text = "Android TV's Remote Service doesn't let remotes list installed apps. This reads your TV's real launcher list through its developer debugging bridge (ADB, port 5555). Nothing is installed on the TV.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SpacerHeight(8.dp)
        Text(
            text = "On the TV: Settings → System → About → tap the build number 7 times, then enable Developer options → USB/Network debugging. The first time, tick \"Always allow from this computer\" and choose Allow on the TV.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SpacerHeight(12.dp)
        Button(
            onClick = onLoad,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(14.dp),
        ) {
            Icon(Lucide.Apps, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Load apps from TV",
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun TvAppsLoadingCard(waitingForApproval: Boolean, onCancel: () -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.5.dp,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (waitingForApproval) "Approve the request on your TV" else "Reading apps from your TV…",
                    style = MaterialTheme.typography.titleMedium,
                )
                SpacerHeight(2.dp)
                Text(
                    text = if (waitingForApproval) {
                        "On the TV dialog, tick \"Always allow from this computer\" and choose Allow."
                    } else {
                        "Connecting to the TV's debugging bridge on port 5555."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        SpacerHeight(6.dp)
        TextButton(
            onClick = onCancel,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Text("Cancel")
        }
    }
}

@Composable
private fun TvAppsErrorCard(message: String, onRetry: () -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "Couldn't read the TV's apps",
            style = MaterialTheme.typography.titleMedium,
        )
        SpacerHeight(4.dp)
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SpacerHeight(10.dp)
        Button(
            onClick = onRetry,
            modifier = Modifier.height(44.dp),
            shape = RoundedCornerShape(13.dp),
        ) {
            Text("Try again")
        }
    }
}

@Composable
private fun TvAppsList(
    apps: List<TvApp>,
    filter: String,
    onFilterChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onLaunch: (TvApp) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val filtered = remember(apps, filter) {
        val query = filter.trim()
        if (query.isEmpty()) apps
        else apps.filter {
            it.label.contains(query, ignoreCase = true) ||
                it.packageName.contains(query, ignoreCase = true)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${apps.size} apps on this TV",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onRefresh,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Icon(
                    imageVector = Lucide.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Refresh",
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
        if (apps.size > 8) {
            OutlinedTextField(
                value = filter,
                onValueChange = onFilterChange,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search apps") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                leadingIcon = { Icon(Lucide.Search, contentDescription = null) },
            )
        }
        if (filtered.isEmpty()) {
            Text(
                text = "No app on the TV matches \"${filter.trim()}\".",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        } else {
            filtered.forEach { app ->
                TvAppRow(app = app, onLaunch = { onLaunch(app) })
            }
        }
        Text(
            text = "Read from the TV's launcher over ADB. Tap an app to open it on the TV.",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TvAppRow(app: TvApp, onLaunch: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(22.dp)
    val accent = monogramColor(app.packageName, scheme)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(scheme.surface.copy(alpha = 0.84f))
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.8f), shape)
            .clickable(onClick = onLaunch)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = monogram(app.label),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = app.label,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = app.packageName,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Lucide.OpenInNew,
            contentDescription = "Open ${app.label} on the TV",
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

private fun monogram(label: String): String {
    val words = label.split(Regex("\\s+")).filter { it.isNotBlank() }
    return when {
        words.isEmpty() -> "?"
        words.size >= 2 -> (words[0].take(1) + words[1].take(1)).uppercase()
        else -> words[0].take(2).uppercase()
    }
}

private fun monogramColor(packageName: String, scheme: androidx.compose.material3.ColorScheme): Color {
    val palette = listOf(scheme.primary, scheme.secondary, scheme.tertiary)
    val index = (packageName.hashCode() and 0x7fffffff) % palette.size
    return palette[index]
}

// ----------------------------------------------------------------------
// Curated quick links (protocol app-link launch)
// ----------------------------------------------------------------------

@Composable
private fun AppRow(app: LaunchableApp, onLaunch: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(scheme.surface.copy(alpha = 0.84f))
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.8f), shape)
            .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .clickable { onLaunch(app.deepLink) }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(scheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = app.category.icon(),
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = app.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = app.note.ifBlank { app.deepLink },
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (app.deepLink != app.marketLaunchLink) {
            TextButton(
                onClick = { onLaunch(app.marketLaunchLink) },
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text("Store", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

private fun AppCategory.icon(): ImageVector = when (this) {
    AppCategory.VIDEO -> Lucide.Play
    AppCategory.MUSIC -> Lucide.Music
    AppCategory.LIVE -> Lucide.LiveTv
}
