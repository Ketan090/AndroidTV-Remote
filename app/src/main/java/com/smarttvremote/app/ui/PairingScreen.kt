package com.smarttvremote.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smarttvremote.app.ui.components.DiscoveryRadar
import com.smarttvremote.app.ui.components.GlassCard
import com.smarttvremote.app.ui.components.RemoteBackground
import com.smarttvremote.app.ui.components.ScreenTopBar
import com.smarttvremote.app.ui.components.SpacerHeight
import com.smarttvremote.app.ui.icons.Lucide

@Composable
fun PairingScreen(viewModel: AppViewModel, state: PairingUi) {
    var code by remember(state.host) { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(state.phase) {
        if (state.phase == PairingPhase.AWAITING_CODE) {
            runCatching { focusRequester.requestFocus() }
        }
        if (state.phase == PairingPhase.SUCCESS || state.phase == PairingPhase.VERIFYING) {
            keyboard?.hide()
        }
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
                title = "Pair with TV",
                subtitle = state.host,
                onBack = viewModel::cancelPairing,
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AnimatedContent(
                    targetState = state.phase,
                    transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) },
                    label = "pairingPhase",
                ) { phase ->
                    when (phase) {
                        PairingPhase.CONNECTING -> ConnectingBlock(state)
                        PairingPhase.AWAITING_CODE, PairingPhase.VERIFYING -> CodeBlock(
                            state = state,
                            code = code,
                            onCodeChange = { raw ->
                                code = raw.uppercase()
                                    .filter { it in '0'..'9' || it in 'A'..'F' }
                                    .take(6)
                            },
                            verifying = phase == PairingPhase.VERIFYING,
                            focusRequester = focusRequester,
                            onSubmit = { viewModel.submitPairingCode(code) },
                            onCancel = viewModel::cancelPairing,
                        )

                        PairingPhase.SUCCESS -> SuccessBlock(state)
                        PairingPhase.FAILED -> FailedBlock(
                            state = state,
                            onRetry = { viewModel.retryPairing() },
                            onCancel = viewModel::cancelPairing,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectingBlock(state: PairingUi) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(104.dp),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(104.dp),
                strokeWidth = 3.dp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
            Icon(
                Lucide.Tv,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(42.dp),
            )
        }
        SpacerHeight(26.dp)
        Text(
            text = "Connecting to ${state.suggestedName ?: "your TV"}",
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
        )
        SpacerHeight(8.dp)
        Text(
            text = "Opening a secure connection to ${state.host} on port 6467. Keep the TV awake.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        SpacerHeight(22.dp)
        Text(
            text = "Waiting for the TV to answer…",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CodeBlock(
    state: PairingUi,
    code: String,
    onCodeChange: (String) -> Unit,
    verifying: Boolean,
    focusRequester: FocusRequester,
    onSubmit: () -> Unit,
    onCancel: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        DiscoveryRadar(active = !verifying, size = 136.dp)
        SpacerHeight(18.dp)
        Text(
            text = "Enter the code on your TV",
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
        )
        SpacerHeight(8.dp)
        Text(
            text = "A pairing request from this phone is waiting on ${state.serverName ?: "the TV"}. The TV shows a 6-character code — letters A–F and digits.",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        SpacerHeight(22.dp)
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = code,
                onValueChange = onCodeChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                enabled = !verifying,
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                textStyle = MaterialTheme.typography.headlineLarge.copy(
                    textAlign = TextAlign.Center,
                    letterSpacing = 10.sp,
                    fontSize = 30.sp,
                ),
                placeholder = {
                    Text(
                        text = "ABC123",
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.headlineLarge.copy(
                            letterSpacing = 10.sp,
                            fontSize = 30.sp,
                            color = scheme.onSurfaceVariant.copy(alpha = 0.45f),
                        ),
                    )
                },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    keyboardType = KeyboardType.Ascii,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { if (code.length == 6) onSubmit() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = scheme.primary,
                    unfocusedBorderColor = scheme.outline,
                ),
            )
            SpacerHeight(8.dp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "6 characters",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                Text(
                    text = "${code.length}/6",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (code.length == 6) scheme.tertiary else scheme.onSurfaceVariant,
                )
            }
            if (state.error != null) {
                SpacerHeight(10.dp)
                Text(
                    text = state.error,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.error,
                )
            }
            SpacerHeight(14.dp)
            Button(
                onClick = onSubmit,
                enabled = code.length == 6 && !verifying,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                if (verifying) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = scheme.onPrimary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(if (verifying) "Checking with TV…" else "Pair")
                } else {
                    Icon(Lucide.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Pair")
                }
            }
        }
        SpacerHeight(18.dp)
        Text(
            text = "The TV may show a confirmation prompt after the code is accepted. Keep this screen open until the remote appears.",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        SpacerHeight(8.dp)
        TextButton(onClick = onCancel, enabled = !verifying) {
            Text("Cancel pairing")
        }
    }
}

@Composable
private fun SuccessBlock(state: PairingUi) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .clip(CircleShape)
                .background(scheme.tertiary.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Lucide.CircleCheck,
                contentDescription = null,
                tint = scheme.tertiary,
                modifier = Modifier.size(52.dp),
            )
        }
        SpacerHeight(22.dp)
        Text(
            text = "Paired",
            style = MaterialTheme.typography.displayMedium,
        )
        SpacerHeight(8.dp)
        Text(
            text = "${state.serverName ?: "Your TV"} is now saved on this phone. Opening the remote…",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        SpacerHeight(24.dp)
        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
    }
}

@Composable
private fun FailedBlock(state: PairingUi, onRetry: () -> Unit, onCancel: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .clip(CircleShape)
                .background(scheme.error.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Lucide.CircleAlert,
                contentDescription = null,
                tint = scheme.error,
                modifier = Modifier.size(48.dp),
            )
        }
        SpacerHeight(22.dp)
        Text(
            text = "Pairing didn't finish",
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
        )
        SpacerHeight(8.dp)
        Text(
            text = state.error ?: "Something went wrong while pairing with ${state.host}.",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        SpacerHeight(24.dp)
        if (state.canRetryConnection) {
            Button(
                onClick = onRetry,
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
        }
        OutlinedButton(
            onClick = onCancel,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = RoundedCornerShape(14.dp),
        ) {
            Text(if (state.canRetryConnection) "Back to TVs" else "Close")
        }
    }
}
