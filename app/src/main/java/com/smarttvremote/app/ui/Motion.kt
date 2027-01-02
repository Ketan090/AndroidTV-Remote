package com.smarttvremote.app.ui

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith

/**
 * Shared motion tokens: every screen, overlay and mode switch uses the same
 * tempo and easing so the whole app moves as one.
 */
internal const val MOTION_ENTER_MS = 260
internal const val MOTION_EXIT_MS = 180

/**
 * How long a full-screen overlay waits before hiding the system bars. Longer
 * than [MOTION_EXIT_MS] so the screen underneath has finished leaving before
 * its window insets change, which avoids a visible jump during the transition.
 */
internal const val IMMERSIVE_BAR_HIDE_DELAY_MS = 220L

/** Fade in with a subtle scale-up; the photo/overlay settles instead of popping in. */
internal fun smoothFadeIn(
    durationMillis: Int = MOTION_ENTER_MS,
    initialScale: Float = 0.97f,
): EnterTransition =
    fadeIn(tween(durationMillis, easing = FastOutSlowInEasing)) +
        scaleIn(
            initialScale = initialScale,
            animationSpec = tween(durationMillis + 40, easing = FastOutSlowInEasing),
        )

/** Fade out with a subtle scale-down so closing never feels abrupt. */
internal fun smoothFadeOut(
    durationMillis: Int = MOTION_EXIT_MS,
    targetScale: Float = 0.985f,
): ExitTransition =
    fadeOut(tween(durationMillis, easing = FastOutLinearInEasing)) +
        scaleOut(
            targetScale = targetScale,
            animationSpec = tween(durationMillis + 20, easing = FastOutLinearInEasing),
        )

/**
 * Cross-fade + scale transition for [androidx.compose.animation.AnimatedContent].
 * Callers are inside the AnimatedContent transition scope, so they can chain
 * `.using(SizeTransform(clip = false))` when a full-screen canvas must animate
 * without being cropped by an intermediate size.
 */
internal fun smoothContentTransform(
    initialScale: Float = 0.97f,
    targetScale: Float = 0.985f,
): ContentTransform =
    smoothFadeIn(initialScale = initialScale) togetherWith smoothFadeOut(targetScale = targetScale)
