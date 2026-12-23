package com.noteflow.app.ui.components

import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SCRIM_ALPHA = 0.5f

/**
 * Dialog whose card scales 0.94 → 1 and fades in over a fading scrim, and reverses before it is
 * dismissed. [content] receives the animated dismiss to use for its own Cancel/Done actions.
 */
@Composable
fun NfDialog(
    onDismissRequest: () -> Unit,
    dismissOnClickOutside: Boolean = true,
    content: @Composable (dismiss: () -> Unit) -> Unit
) {
    val reduceMotion = rememberSystemAnimationsDisabled()
    val progress = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!reduceMotion) progress.animateTo(1f, NfMotion.snappy())
    }

    val dismiss: () -> Unit = {
        if (!closing) {
            closing = true
            if (reduceMotion) {
                onDismissRequest()
            } else {
                scope.launch {
                    progress.animateTo(0f, tween(140, easing = FastOutLinearInEasing))
                    onDismissRequest()
                }
            }
        }
    }

    Dialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                // The scrim and the card animate in Compose; the window itself must not dim or animate.
                window.setDimAmount(0f)
                window.setWindowAnimations(0)
                // Like the edge-to-edge activity, let the scrim reach under the status bar / cutout.
                val attrs = window.attributes
                var changed = false
                if (attrs.layoutInDisplayCutoutMode != WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES) {
                    attrs.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    changed = true
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    if (attrs.fitInsetsTypes != 0) {
                        attrs.fitInsetsTypes = 0
                        changed = true
                    }
                } else if (attrs.flags and WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN == 0) {
                    attrs.flags = attrs.flags or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    changed = true
                }
                if (changed) window.attributes = attrs
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = false
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = progress.value.coerceIn(0f, 1f) }
                .background(Color.Black.copy(alpha = SCRIM_ALPHA))
                .pointerInput(dismissOnClickOutside) {
                    detectTapGestures { if (dismissOnClickOutside) dismiss() }
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .systemBarsPadding()
                    .imePadding()
                    .padding(horizontal = 24.dp, vertical = 24.dp)
                    .widthIn(max = 420.dp)
                    .graphicsLayer {
                        val p = progress.value
                        val s = 0.94f + 0.06f * p
                        scaleX = s
                        scaleY = s
                        alpha = p.coerceIn(0f, 1f)
                    }
                    // Swallow taps on the card so they don't reach the scrim.
                    .pointerInput(Unit) { detectTapGestures { } }
            ) {
                content(dismiss)
            }
        }
    }
}

/** Themed Sanka confirmation dialog (scale 0.94 -> 1 + scrim fade) with styled destructive confirm action. */
@Composable
fun NfConfirmDialog(
    onDismissRequest: () -> Unit,
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    dismissLabel: String = "Cancel",
    destructive: Boolean = true,
    icon: ImageVector? = null
) {
    val scheme = MaterialTheme.colorScheme
    var acted by remember { mutableStateOf(false) }
    NfDialog(onDismissRequest = onDismissRequest) { dismiss ->
        Surface(
            shape = RoundedCornerShape(NfRadius.sheet),
            color = scheme.surface,
            border = BorderStroke(1.dp, scheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (icon != null) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = if (destructive) scheme.error else scheme.primary,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    color = scheme.onSurface,
                    textAlign = if (icon != null) TextAlign.Center else TextAlign.Start,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(message, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = dismiss) { Text(dismissLabel) }
                    Button(
                        onClick = {
                            if (!acted) {
                                acted = true
                                onConfirm()
                                dismiss()
                            }
                        },
                        shape = RoundedCornerShape(NfRadius.button),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (destructive) scheme.error else scheme.primary,
                            contentColor = if (destructive) scheme.onError else scheme.onPrimary
                        )
                    ) {
                        Text(confirmLabel, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

/** Confirmation dialog (icon, title, message, two text actions) on top of [NfDialog]. */
@Composable
fun NfAlertDialog(
    onDismissRequest: () -> Unit,
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    dismissLabel: String = "Cancel",
    icon: ImageVector? = null
) {
    val scheme = MaterialTheme.colorScheme
    NfDialog(onDismissRequest = onDismissRequest) { dismiss ->
        Surface(
            shape = RoundedCornerShape(NfRadius.sheet),
            color = scheme.surface,
            border = BorderStroke(1.dp, scheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (icon != null) {
                    Icon(icon, contentDescription = null, tint = scheme.primary, modifier = Modifier.align(Alignment.CenterHorizontally))
                }
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    color = scheme.onSurface,
                    textAlign = if (icon != null) TextAlign.Center else TextAlign.Start,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(text, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = dismiss) { Text(dismissLabel) }
                    TextButton(onClick = {
                        onConfirm()
                        dismiss()
                    }) { Text(confirmLabel) }
                }
            }
        }
    }
}

/** Snackbar host whose snackbars slide in from the top edge + fade, and slide back out. */
@Composable
fun NfSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    snackbar: @Composable (SnackbarData) -> Unit
) {
    val current = hostState.currentSnackbarData
    val accessibilityManager = LocalAccessibilityManager.current
    LaunchedEffect(current) {
        if (current != null) {
            val millis = when (current.visuals.duration) {
                SnackbarDuration.Short -> 4000L
                SnackbarDuration.Long -> 10000L
                SnackbarDuration.Indefinite -> Long.MAX_VALUE
            }
            val timeout = accessibilityManager?.calculateRecommendedTimeoutMillis(
                millis,
                containsIcons = true,
                containsText = true,
                containsControls = current.visuals.actionLabel != null
            ) ?: millis
            delay(timeout)
            current.dismiss()
        }
    }
    AnimatedContent(
        targetState = current,
        transitionSpec = {
            (slideInVertically(NfMotion.snappy()) { -it } + fadeIn(tween(180))) togetherWith
                (slideOutVertically(tween(180)) { -it } + fadeOut(tween(150))) using SizeTransform(clip = false)
        },
        contentAlignment = Alignment.TopCenter,
        modifier = modifier,
        label = "nfSnackbar"
    ) { data ->
        if (data != null) snackbar(data) else Box(Modifier)
    }
}
