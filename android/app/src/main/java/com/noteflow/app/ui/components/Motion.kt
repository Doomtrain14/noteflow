package com.noteflow.app.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridItemScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The shared motion vocabulary (same durations and springs as the web and iOS apps). */
object NfMotion {
    const val QUICK_MS = 150
    const val STANDARD_MS = 240
    const val EXIT_MS = 120

    val EaseOut: Easing = CubicBezierEasing(0f, 0f, 0.58f, 1f)

    /** Colour / opacity changes. */
    fun <T> quick(): TweenSpec<T> = tween(QUICK_MS, easing = EaseOut)

    /** Enter / exit transitions. */
    fun <T> standard(delayMillis: Int = 0): TweenSpec<T> = tween(STANDARD_MS, delayMillis, FastOutSlowInEasing)

    fun <T> exit(): TweenSpec<T> = tween(EXIT_MS, easing = FastOutLinearInEasing)

    /** iOS `.spring(response: 0.28, dampingFraction: 0.82)`. */
    fun <T> snappy(visibilityThreshold: T? = null): SpringSpec<T> = spring(dampingRatio = 0.82f, stiffness = 500f, visibilityThreshold = visibilityThreshold)

    /** iOS `.spring(response: 0.38, dampingFraction: 0.64)`. */
    fun <T> bouncy(visibilityThreshold: T? = null): SpringSpec<T> = spring(dampingRatio = 0.64f, stiffness = 340f, visibilityThreshold = visibilityThreshold)
}

/** Stagger rules of the Piks bubble reveal. */
object NfReveal {
    const val STAGGER_STEP_MS = 24L
    const val MAX_STAGGER_INDEX = 14

    /** Flat card position → stagger slot; positions past the first 15 cards reveal without delay. */
    fun staggerIndex(flatIndex: Int): Int = if (flatIndex in 0..MAX_STAGGER_INDEX) flatIndex else 0

    fun delayMillis(staggerIndex: Int, fast: Boolean): Long =
        if (!fast && staggerIndex in 1..MAX_STAGGER_INDEX) staggerIndex * STAGGER_STEP_MS else 0L
}

/** True when the user turned system animations off (Developer options / accessibility "Remove animations"). */
@Composable
fun rememberSystemAnimationsDisabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
}

/**
 * GPU-composited spring "bubble-grow" entrance reveal & bubble-shrink exit for note cards and tiles.
 * Plays on initial load (with capped wave stagger), tab switch, filter/layout change and scroll-in,
 * and shrinks smoothly away when `isDeleting` becomes true. Uses a faster, subtler variant while
 * the list is scrolling and respects system reduced motion (ANIMATOR_DURATION_SCALE == 0).
 */
@Composable
fun Modifier.nfBubbleReveal(
    itemKey: Any,
    revealKey: Any,
    staggerIndex: Int = 0,
    isScrolling: () -> Boolean = { false },
    isDeleting: Boolean = false,
): Modifier {
    if (rememberSystemAnimationsDisabled()) return this

    val fast = remember(itemKey, revealKey) { isScrolling() }
    val initialScale = if (fast) 0.86f else 0.62f
    val initialAlpha = if (fast) 0.25f else 0f

    val scale = remember(itemKey, revealKey) { Animatable(initialScale) }
    val alpha = remember(itemKey, revealKey) { Animatable(initialAlpha) }

    LaunchedEffect(itemKey, revealKey) {
        val wait = NfReveal.delayMillis(staggerIndex, fast)
        if (wait > 0) delay(wait)
        launch {
            alpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = if (fast) 120 else 220),
            )
        }
        scale.animateTo(
            targetValue = 1f,
            animationSpec = if (fast) {
                spring(dampingRatio = 0.85f, stiffness = 560f)
            } else {
                spring(dampingRatio = 0.64f, stiffness = 340f)
            },
        )
    }

    LaunchedEffect(isDeleting) {
        if (isDeleting) {
            launch {
                alpha.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing),
                )
            }
            scale.animateTo(
                targetValue = 0.42f,
                animationSpec = tween(durationMillis = 210, easing = FastOutSlowInEasing),
            )
        }
    }

    return this.graphicsLayer {
        val s = scale.value
        scaleX = s
        scaleY = s
        this.alpha = alpha.value
        transformOrigin = TransformOrigin.Center
    }
}

/** Group headers: fade + slide up 8 dp, timed with the first card of their group. */
@Composable
fun Modifier.nfHeaderReveal(
    itemKey: Any,
    revealKey: Any,
    staggerIndex: Int = 0,
    isScrolling: () -> Boolean = { false },
): Modifier {
    if (rememberSystemAnimationsDisabled()) return this

    val fast = remember(itemKey, revealKey) { isScrolling() }
    val alpha = remember(itemKey, revealKey) { Animatable(if (fast) 0.25f else 0f) }
    val shift = remember(itemKey, revealKey) { Animatable(1f) }

    LaunchedEffect(itemKey, revealKey) {
        val wait = NfReveal.delayMillis(staggerIndex, fast)
        if (wait > 0) delay(wait)
        launch { alpha.animateTo(1f, tween(if (fast) 120 else 220)) }
        shift.animateTo(0f, if (fast) spring(dampingRatio = 0.85f, stiffness = 560f) else NfMotion.snappy())
    }

    return this.graphicsLayer {
        this.alpha = alpha.value
        translationY = shift.value * 8.dp.toPx()
    }
}

/** Subtle staggered entrance for settings sections: scale 0.96 → 1 and fade in. */
@Composable
fun Modifier.nfSubtleReveal(staggerIndex: Int, revealKey: Any = Unit): Modifier {
    if (rememberSystemAnimationsDisabled()) return this

    val scale = remember(revealKey) { Animatable(0.96f) }
    val alpha = remember(revealKey) { Animatable(0f) }

    LaunchedEffect(revealKey) {
        val wait = NfReveal.delayMillis(staggerIndex, fast = false)
        if (wait > 0) delay(wait)
        launch { alpha.animateTo(1f, tween(220)) }
        scale.animateTo(1f, NfMotion.bouncy())
    }

    return this.graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
        this.alpha = alpha.value
    }
}

/** Empty states and banners: fade in while floating up 8 dp. */
@Composable
fun Modifier.nfFloatIn(): Modifier {
    if (rememberSystemAnimationsDisabled()) return this

    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, NfMotion.standard()) }

    return this.graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 8.dp.toPx()
    }
}

/** Press feedback for every tappable: a snappy scale-down with a slight dim. */
@Composable
fun Modifier.nfPressFeedback(interactionSource: InteractionSource, pressedScale: Float = 0.97f, dim: Boolean = true): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val progress by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = NfMotion.snappy(),
        label = "nfPress"
    )
    return this.graphicsLayer {
        val p = progress.coerceIn(0f, 1f)
        val s = 1f - (1f - pressedScale) * p
        scaleX = s
        scaleY = s
        if (dim) alpha = 1f - 0.1f * p
    }
}

/** Placement animation for lazy rows; the entrance itself is handled by the bubble reveal. */
fun LazyItemScope.nfAnimateItem(): Modifier = Modifier.animateItem(
    fadeInSpec = null,
    placementSpec = spring(dampingRatio = 1f, stiffness = 400f, visibilityThreshold = IntOffset(1, 1)),
    fadeOutSpec = tween(200),
)

fun LazyStaggeredGridItemScope.nfAnimateItem(): Modifier = Modifier.animateItem(
    fadeInSpec = null,
    placementSpec = spring(dampingRatio = 1f, stiffness = 400f, visibilityThreshold = IntOffset(1, 1)),
    fadeOutSpec = tween(200),
)
