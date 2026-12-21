package com.smarttvremote.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.smarttvremote.app.connection.TvState
import com.smarttvremote.app.protocol.RemoteFeatures
import com.smarttvremote.app.protocol.RemoteKeys
import com.smarttvremote.app.ui.components.FeatureUnavailableCard
import com.smarttvremote.app.ui.components.HoldKey
import kotlinx.coroutines.delay
import com.smarttvremote.app.ui.icons.Lucide

/**
 * The TV keyboard box. Opened from the keyboard button beside the voice pill
 * or automatically when the TV sends `remote_ime_show_request` for a focused
 * text field. Text is inserted into the TV's focused field at the cursor.
 */
@Composable
fun TvKeyboardDialog(
    viewModel: AppViewModel,
    tvState: TvState,
    features: Int,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val supported = features and RemoteFeatures.IME != 0
    val field = tvState.textField
    var draft by rememberSaveable { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val softwareKeyboard = LocalSoftwareKeyboardController.current

    fun sendDraft() {
        if (draft.isNotEmpty() && viewModel.sendText(draft)) draft = ""
    }

    LaunchedEffect(supported) {
        if (supported) {
            delay(200)
            runCatching { focusRequester.requestFocus() }
            softwareKeyboard?.show()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
        ) {
            // Dimmed scrim; tapping outside the box closes it.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(Color.Black.copy(alpha = 0.46f))
                    .pointerInput(Unit) {
                        detectTapGestures { onDismiss() }
                    },
            )
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 16.dp, vertical = 24.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                color = scheme.background,
                contentColor = scheme.onBackground,
                border = BorderStroke(1.dp, scheme.outlineVariant),
                shadowElevation = 0.dp,
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "TV keyboard",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = when {
                                    field != null -> "${field.label ?: "Text field"} on the TV"
                                    else -> "Waiting for a text field on the TV"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Lucide.Close, contentDescription = "Close keyboard")
                        }
                    }

                    if (!supported) {
                        FeatureUnavailableCard(
                            title = "Text input isn't available on this TV",
                            message = "This TV doesn't advertise the IME feature in the Remote Service handshake, so the phone can't type into TV text fields. You can still navigate with the Remote or Trackpad tabs.",
                        )
                    } else {
                        if (field != null) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = scheme.surfaceVariant,
                                contentColor = scheme.onSurface,
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = field.label ?: "Focused field on the TV",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = scheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = field.value.ifBlank { "(empty)" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "Cursor ${field.start}–${field.end} of ${field.value.length}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it.take(MAX_TEXT_LENGTH) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester),
                            placeholder = { Text("Type for the TV…") },
                            shape = RoundedCornerShape(16.dp),
                            minLines = 2,
                            maxLines = 4,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = { sendDraft() }),
                            trailingIcon = {
                                IconButton(
                                    onClick = { sendDraft() },
                                    enabled = draft.isNotEmpty(),
                                ) {
                                    Icon(
                                        Lucide.Enter,
                                        contentDescription = "Send text to TV",
                                        tint = if (draft.isNotEmpty()) {
                                            scheme.primary
                                        } else {
                                            scheme.onSurfaceVariant.copy(alpha = 0.4f)
                                        },
                                    )
                                }
                            },
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            KeyboardTapKey(
                                label = "Backspace",
                                icon = Lucide.Backspace,
                                code = RemoteKeys.DEL,
                                viewModel = viewModel,
                                modifier = Modifier.weight(1f),
                            )
                            KeyboardTapKey(
                                label = "Enter",
                                icon = Lucide.Enter,
                                code = RemoteKeys.ENTER,
                                viewModel = viewModel,
                                modifier = Modifier.weight(1f),
                            )
                            KeyboardTapKey(
                                label = "Clear",
                                icon = Lucide.Backspace,
                                code = null,
                                viewModel = viewModel,
                                modifier = Modifier.weight(1f),
                                onTap = { draft = "" },
                            )
                        }

                        Button(
                            onClick = { sendDraft() },
                            enabled = draft.isNotEmpty(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Text("Send to TV")
                        }

                        Text(
                            text = "Text is inserted at the cursor of the focused field on the TV. If no text field is open on the TV, the TV may reject it.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyboardTapKey(
    label: String,
    icon: ImageVector,
    code: Int?,
    viewModel: AppViewModel,
    modifier: Modifier = Modifier,
    onTap: (() -> Unit)? = null,
) {
    HoldKey(
        onDown = {
            if (onTap != null) onTap() else if (code != null) viewModel.keyTap(code)
        },
        onUp = {},
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(14.dp),
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (label != "Clear") {
                Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            }
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

private const val MAX_TEXT_LENGTH = 500
