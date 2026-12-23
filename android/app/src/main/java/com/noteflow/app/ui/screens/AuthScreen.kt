package com.noteflow.app.ui.screens

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.noteflow.app.BuildConfig
import com.noteflow.app.R
import com.noteflow.app.data.ServerConfig
import com.noteflow.app.data.ServerMode
import com.noteflow.app.ui.NoteFlowUiState
import com.noteflow.app.ui.components.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun AuthScreen(
    state: NoteFlowUiState,
    onLogin: (String, String) -> Unit,
    onRegister: (String, String, String) -> Unit,
    onUseCloud: () -> Unit,
    onConnectCustom: (String) -> Unit,
    onClearServerCheck: () -> Unit
) {
    var isRegister by rememberSaveable { mutableStateOf(false) }
    var identifier by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var selfHosted by rememberSaveable { mutableStateOf(state.serverMode == ServerMode.CUSTOM) }
    var serverDraft by rememberSaveable { mutableStateOf(state.customServerUrl) }

    val scheme = MaterialTheme.colorScheme
    val darkTheme = isDarkCanvas()
    val clock = rememberAuthClockSeconds()
    val canSubmit = !state.isLoading && password.length >= 6 &&
        (if (isRegister) username.isNotBlank() && email.isNotBlank() else identifier.isNotBlank())

    fun submit() {
        if (!canSubmit) return
        if (selfHosted) {
            if (serverDraft.isBlank()) {
                onConnectCustom("")
                return
            }
            // Use the typed address even if Connect wasn't tapped first.
            if (state.serverMode != ServerMode.CUSTOM || ServerConfig.normalize(serverDraft) != state.customServerUrl) {
                onConnectCustom(serverDraft)
            }
        }
        if (isRegister) onRegister(username, email, password) else onLogin(identifier, password)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AuthBackdrop(clock = clock, darkTheme = darkTheme, modifier = Modifier.fillMaxSize())

        Box(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 28.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Image(
                    painter = painterResource(R.drawable.noteflow_logo),
                    contentDescription = "NoteFlow",
                    modifier = Modifier
                        .graphicsLayer {
                            // Gentle ±2 dp float with a 3 s period.
                            translationY = sin(clock.value * 2f * PI.toFloat() / 3f) * 2.dp.toPx()
                        }
                        .size(88.dp)
                        .shadow(if (darkTheme) 0.dp else 6.dp, RoundedCornerShape(percent = 22))
                )
                Spacer(Modifier.height(14.dp))
                Text("NoteFlow", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Fast, private notes synced across iOS, Android & Web.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(20.dp))

                NfCard(padding = 16.dp) {
                    ServerModeDropdown(
                        mode = if (selfHosted) ServerMode.CUSTOM else ServerMode.CLOUD,
                        onSelect = { mode ->
                            if (mode == ServerMode.CLOUD) {
                                selfHosted = false
                                onUseCloud()
                            } else {
                                selfHosted = true
                                if (serverDraft.isBlank()) serverDraft = state.customServerUrl
                                onClearServerCheck()
                            }
                        }
                    )
                    AnimatedVisibility(
                        visible = selfHosted,
                        enter = expandVertically(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                        exit = shrinkVertically(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeOut()
                    ) {
                        Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = serverDraft,
                                onValueChange = { serverDraft = it },
                                placeholder = { Text(ServerConfig.PLACEHOLDER) },
                                leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                                singleLine = true,
                                shape = NfFieldShape,
                                colors = nfOutlinedFieldColors(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { onConnectCustom(serverDraft) }),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ServerCheckStatus(
                                    isChecking = state.isCheckingServer,
                                    result = state.serverCheck,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                                NfSecondaryButton(
                                    text = "Connect",
                                    icon = Icons.Rounded.Link,
                                    onClick = { onConnectCustom(serverDraft) },
                                    height = 40.dp
                                )
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 14.dp), color = scheme.outline)

                    NfChoiceChips(
                        options = listOf(false to "Sign in", true to "Create account"),
                        selected = isRegister,
                        onSelect = { isRegister = it }
                    )
                    Spacer(Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (!isRegister) {
                            OutlinedTextField(
                                value = identifier,
                                onValueChange = { identifier = it },
                                label = { Text("Email or username") },
                                singleLine = true,
                                shape = NfFieldShape,
                                colors = nfOutlinedFieldColors(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            OutlinedTextField(
                                value = username,
                                onValueChange = { username = it },
                                label = { Text("Username") },
                                singleLine = true,
                                shape = NfFieldShape,
                                colors = nfOutlinedFieldColors(),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = email,
                                onValueChange = { email = it },
                                label = { Text("Email") },
                                singleLine = true,
                                shape = NfFieldShape,
                                colors = nfOutlinedFieldColors(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text(if (isRegister) "Password (min 8 chars)" else "Password") },
                            singleLine = true,
                            shape = NfFieldShape,
                            colors = nfOutlinedFieldColors(),
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { submit() }),
                            trailingIcon = {
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    Icon(
                                        if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = if (showPassword) "Hide password" else "Show password"
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )

                        AnimatedVisibility(visible = !state.errorMessage.isNullOrBlank()) {
                            Text(
                                state.errorMessage.orEmpty(),
                                color = scheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        AnimatedVisibility(visible = state.errorMessage.isNullOrBlank() && !state.bannerMessage.isNullOrBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.Info, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(16.dp))
                                Text(state.bannerMessage.orEmpty(), color = scheme.primary, style = MaterialTheme.typography.bodySmall)
                            }
                        }

                        NfPrimaryButton(
                            text = if (isRegister) "Create account" else "Sign in",
                            icon = if (isRegister) Icons.Rounded.PersonAdd else Icons.AutoMirrored.Rounded.Login,
                            onClick = { submit() },
                            enabled = canSubmit,
                            loading = state.isLoading,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    "NoteFlow v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Gentle 30 fps clock that only runs while the sign-in screen is resumed. Stays at 0 when system
 * animations are off (animator duration scale 0), which leaves the backdrop static.
 */
@Composable
private fun rememberAuthClockSeconds(): State<Float> {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val seconds = remember { mutableFloatStateOf(0f) }
    val animationsOn = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    if (animationsOn) {
        LaunchedEffect(lifecycleOwner) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                val resumedAt = seconds.floatValue
                val startNs = System.nanoTime()
                while (isActive) {
                    seconds.floatValue = resumedAt + ((System.nanoTime() - startNs) / 1_000_000_000.0).toFloat()
                    delay(33L)
                }
            }
        }
    }
    return seconds
}

private class AuroraBlob(
    val color: Color,
    val radius: Float,
    val cx: Float,
    val cy: Float,
    val ax: Float,
    val ay: Float,
    val periodX: Float,
    val periodY: Float,
    val phase: Float,
    val alphaLight: Float,
    val alphaDark: Float
)

private class NoteSilhouette(
    val x: Float,
    val period: Float,
    val phase: Float,
    val swayPeriod: Float,
    val alpha: Float,
    val scale: Float,
    val lines: Int
)

private val AURORA = listOf(
    AuroraBlob(Color(0xFF448AFF), 0.78f, 0.22f, 0.22f, 0.20f, 0.12f, 22f, 29f, 0.0f, 0.16f, 0.20f),
    AuroraBlob(Color(0xFF0D9488), 0.70f, 0.82f, 0.48f, 0.16f, 0.16f, 26f, 19f, 1.7f, 0.12f, 0.16f),
    AuroraBlob(Color(0xFFF43F5E), 0.62f, 0.38f, 0.86f, 0.22f, 0.10f, 30f, 24f, 3.1f, 0.10f, 0.14f)
)

private val SILHOUETTES = listOf(
    NoteSilhouette(0.07f, 32f, 0.00f, 7.0f, 0.12f, 1.00f, 3),
    NoteSilhouette(0.21f, 27f, 0.55f, 8.5f, 0.10f, 0.86f, 2),
    NoteSilhouette(0.36f, 38f, 0.30f, 6.5f, 0.14f, 1.08f, 3),
    NoteSilhouette(0.52f, 29f, 0.82f, 9.0f, 0.11f, 0.92f, 2),
    NoteSilhouette(0.66f, 35f, 0.14f, 7.5f, 0.16f, 1.00f, 3),
    NoteSilhouette(0.80f, 25f, 0.66f, 8.0f, 0.12f, 0.82f, 2),
    NoteSilhouette(0.93f, 40f, 0.42f, 6.8f, 0.13f, 0.96f, 3)
)

/** Aurora blobs drifting on Lissajous paths plus floating note-card silhouettes. Draw-only, no touch handling. */
@Composable
private fun AuthBackdrop(clock: State<Float>, darkTheme: Boolean, modifier: Modifier = Modifier) {
    val canvas = MaterialTheme.colorScheme.background
    val ink = if (darkTheme) Color.White else Color(0xFF0F131A)
    val card = MaterialTheme.colorScheme.surface
    Canvas(modifier = modifier) {
        drawRect(canvas)
        val t = clock.value
        val w = size.width
        val h = size.height
        val minSide = minOf(w, h)
        val twoPi = 2f * PI.toFloat()

        for (b in AURORA) {
            val center = Offset(
                x = w * (b.cx + b.ax * sin(twoPi * t / b.periodX + b.phase)),
                y = h * (b.cy + b.ay * sin(twoPi * t / b.periodY + b.phase * 1.3f))
            )
            val radius = minSide * b.radius
            val alpha = if (darkTheme) b.alphaDark else b.alphaLight
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(b.color.copy(alpha = alpha), b.color.copy(alpha = alpha * 0.45f), Color.Transparent),
                    center = center,
                    radius = radius
                ),
                radius = radius,
                center = center
            )
        }

        val baseW = 44.dp.toPx()
        val baseH = 56.dp.toPx()
        val corner = 8.dp.toPx()
        val stroke = 1.2.dp.toPx()
        for (s in SILHOUETTES) {
            val noteW = baseW * s.scale
            val noteH = baseH * s.scale
            val travel = h + noteH * 2f
            val progress = ((t / s.period) + s.phase) % 1f
            val cy = h + noteH - progress * travel
            val cx = w * s.x + sin(twoPi * t / (s.swayPeriod * 2f) + s.phase * 6f) * 8.dp.toPx()
            val angle = 6f * sin(twoPi * t / s.swayPeriod + s.phase * 4f)
            val topLeft = Offset(cx - noteW / 2f, cy - noteH / 2f)
            rotate(angle, pivot = Offset(cx, cy)) {
                drawRoundRect(card.copy(alpha = 0.35f), topLeft, Size(noteW, noteH), CornerRadius(corner))
                drawRoundRect(ink.copy(alpha = s.alpha), topLeft, Size(noteW, noteH), CornerRadius(corner), style = Stroke(stroke))
                val inset = 9.dp.toPx() * s.scale
                val widths = listOf(0.62f, 0.48f, 0.34f).take(s.lines)
                widths.forEachIndexed { i, frac ->
                    val y = topLeft.y + inset + i * 8.dp.toPx() * s.scale + 4.dp.toPx() * s.scale
                    drawLine(
                        color = ink.copy(alpha = s.alpha),
                        start = Offset(topLeft.x + inset, y),
                        end = Offset(topLeft.x + inset + (noteW - inset * 2f) * frac / 0.62f, y),
                        strokeWidth = 2.dp.toPx() * s.scale,
                        cap = androidx.compose.ui.graphics.StrokeCap.Round
                    )
                }
            }
        }
    }
}
