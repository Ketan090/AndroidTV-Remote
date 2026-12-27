package com.smarttvremote.app.ui.components

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.LocalContentColor
import com.smarttvremote.app.ui.icons.Lucide
import kotlin.math.cos
import kotlin.math.sin

/** Flat backdrop used by every screen: AMOLED black in dark mode, soft white in light mode. */
@Composable
fun RemoteBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        content = content,
    )
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = MaterialTheme.shapes.large
    Column(
        modifier = modifier
            .clip(shape)
            .background(containerColor)
            .border(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant,
                shape,
            )
            .then(
                if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
            )
            .padding(18.dp),
        content = content,
    )
}

enum class PillTone { NEUTRAL, SUCCESS, WARNING, ERROR, INFO }

@Composable
fun StatusPill(
    text: String,
    tone: PillTone = PillTone.NEUTRAL,
    modifier: Modifier = Modifier,
    showDot: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val accent = when (tone) {
        PillTone.NEUTRAL -> colors.onSurfaceVariant
        PillTone.SUCCESS -> colors.tertiary
        PillTone.WARNING -> colors.secondary
        PillTone.ERROR -> colors.error
        PillTone.INFO -> colors.primary
    }
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = accent.copy(alpha = 0.12f),
        contentColor = accent,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (showDot) {
                Box(
                    Modifier
                        .size(6.dp)
                        .background(accent, CircleShape),
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun SectionTitle(
    text: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

@Composable
fun rememberHaptics(enabled: Boolean): () -> Unit {
    val view = LocalView.current
    val context = LocalContext.current
    return remember(enabled, view, context) {
        {
            if (enabled) playHaptic(view, context, HapticFeedbackConstants.VIRTUAL_KEY, clockTick = false)
        }
    }
}

/**
 * Scroll-wheel detent feedback for the Volume and Brightness rockers.
 *
 * Uses the platform's crisp clock tick so every adjustment step feels like one
 * notch of a physical wheel. Falls back to the standard virtual-key click only
 * on devices that report the clock tick as unsupported.
 */
@Composable
fun rememberRockerTick(enabled: Boolean): () -> Unit {
    val view = LocalView.current
    val context = LocalContext.current
    return remember(enabled, view, context) {
        {
            if (enabled) playHaptic(view, context, HapticFeedbackConstants.CLOCK_TICK, clockTick = true)
        }
    }
}

/**
 * Plays one haptic tick for an in-app control when the user turned haptics on.
 *
 * Android 13+ can ignore the phone's global touch-feedback switch
 * ([HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING]) so the app's own
 * Haptics mode really vibrates even when system touch feedback is off. On older
 * versions [View.performHapticFeedback] is silently dropped when the global
 * switch is off, so the Vibrator is used directly as the reliable path.
 */
private fun playHaptic(
    view: View,
    context: Context,
    constant: Int,
    clockTick: Boolean,
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val played = runCatching {
            view.performHapticFeedback(constant, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)
        }.getOrDefault(false)
        if (played) return
    }
    val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
    if (!vibrator.hasVibrator()) return
    val durationMs = when {
        clockTick -> 8L
        constant == HapticFeedbackConstants.LONG_PRESS -> 24L
        else -> 14L
    }
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(
                VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE),
            )
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(durationMs)
        }
    }
}

/**
 * A button that sends key-down on press and key-up on release.
 *
 * This is what makes a quick tap a click and a held button a long press with
 * the TV's native repeat, as validated against a real Android TV.
 */
@Composable
fun HoldKey(
    onDown: () -> Unit,
    onUp: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    hapticsEnabled: Boolean = true,
    shape: Shape = CircleShape,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    content: @Composable BoxScope.() -> Unit,
) {
    var pressed by remember { mutableStateOf(false) }
    val haptics = rememberHaptics(hapticsEnabled && enabled)
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 700f),
        label = "holdKeyScale",
    )
    val background by animateColorAsState(
        targetValue = if (pressed) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
        } else {
            containerColor
        },
        animationSpec = tween(120),
        label = "holdKeyColor",
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .alpha(if (enabled) 1f else 0.34f)
            .clip(shape)
            .background(background)
            .semantics {
                role = Role.Button
                if (!enabled) disabled()
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = {
                        pressed = true
                        haptics()
                        onDown()
                        try {
                            tryAwaitRelease()
                        } finally {
                            pressed = false
                            onUp()
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
        content = {
            androidx.compose.runtime.CompositionLocalProvider(
                LocalContentColor provides contentColor,
            ) {
                content()
            }
        },
    )
}

@Composable
fun IconSurfaceButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Box(
            modifier = Modifier.size(44.dp),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

@Composable
fun FeatureUnavailableCard(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Lucide.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun <T> SegmentedOptions(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.background)
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.62f),
                shape,
            )
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, (value, label) ->
            if (index > 0) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(40.dp)
                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                )
            }
            val isSelected = value == selected
            val background by animateColorAsState(
                targetValue = if (isSelected) {
                    MaterialTheme.colorScheme.surfaceVariant
                } else {
                    Color.Transparent
                },
                animationSpec = tween(180),
                label = "segmentBackground",
            )
            val foreground by animateColorAsState(
                targetValue = if (isSelected) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                animationSpec = tween(180),
                label = "segmentForeground",
            )
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(background)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onSelect(value) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isSelected) {
                    androidx.compose.material3.Icon(
                        imageVector = Lucide.Check,
                        contentDescription = null,
                        tint = foreground,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, letterSpacing = 0.sp),
                    color = foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Quiet concentric-ring radar used for empty discovery states (flat, no glow). */
@Composable
fun DiscoveryRadar(
    active: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 168.dp,
) {
    val colors = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "radar")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (active) 2_600 else 9_000, easing = androidx.compose.animation.core.LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "radarAngle",
    )
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val radius = this.size.minDimension / 2f
            for (ring in 1..3) {
                drawCircle(
                    color = colors.outlineVariant,
                    radius = radius * ring / 3f,
                    center = center,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()),
                )
            }
            // One calm orbiting dot shows the scan is live — no glow, no gradient.
            val rad = Math.toRadians(angle.toDouble())
            val ringRadius = radius * 2f / 3f
            drawCircle(
                color = colors.primary,
                radius = 3.dp.toPx(),
                center = Offset(
                    center.x + (ringRadius * cos(rad)).toFloat(),
                    center.y + (ringRadius * sin(rad)).toFloat(),
                ),
            )
        }
        Surface(
            shape = CircleShape,
            color = colors.surface,
            border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Lucide.Tv,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

@Composable
fun SpacerHeight(height: Dp) {
    Spacer(Modifier.height(height))
}

@Composable
fun SpacerWidth(width: Dp) {
    Spacer(Modifier.width(width))
}

/** Two-letter monogram shown for apps without a real icon. */
fun appMonogram(label: String): String {
    val words = label.split(Regex("\\s+")).filter { it.isNotBlank() }
    return when {
        words.isEmpty() -> "?"
        words.size >= 2 -> (words[0].take(1) + words[1].take(1)).uppercase()
        else -> words[0].take(2).uppercase()
    }
}

/** Stable accent colour for an app monogram, derived from the package name. */
@Composable
fun appMonogramColor(packageName: String, scheme: ColorScheme): Color {
    val palette = listOf(scheme.primary, scheme.secondary, scheme.tertiary)
    val index = (packageName.hashCode() and 0x7fffffff) % palette.size
    return palette[index]
}
