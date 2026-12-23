package com.noteflow.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.noteflow.app.ui.theme.NoteFlowColors

/** Shared radius scale (matches web Tailwind `rounded-*` and iOS NFRadius). */
object NfRadius {
    val xs = 4.dp
    val sm = 6.dp
    val md = 8.dp
    val lg = 10.dp
    val xl = 14.dp
    val bar = 16.dp
}

@Composable
fun isDarkCanvas(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

/** Border strong enough for interactive outlines (the theme `outline` is a faint hairline). */
@Composable
fun nfBorderStrong(): Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (isDarkCanvas()) 0.3f else 0.22f)

/** Tap handling without the Material ripple: a quick spring press-scale like the web and iOS apps. */
fun Modifier.nfClickable(enabled: Boolean = true, pressedScale: Float = 0.96f, onClick: () -> Unit): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 700f),
        label = "nfPress"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
}

enum class NfButtonStyle { Primary, Secondary, Danger, Ghost }

@Composable
fun NfButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: NfButtonStyle = NfButtonStyle.Primary,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    height: Dp = 44.dp
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(NfRadius.md)
    val danger = NoteFlowColors.DangerRed
    val bg: Brush
    val fg: Color
    val border: Color
    when (style) {
        NfButtonStyle.Primary -> {
            bg = Brush.verticalGradient(listOf(scheme.primary, lerp(scheme.primary, Color.Black, 0.14f)))
            fg = Color.White
            border = Color.White.copy(alpha = 0.16f)
        }
        NfButtonStyle.Secondary -> {
            bg = SolidColor(scheme.surfaceVariant)
            fg = scheme.onSurface
            border = nfBorderStrong()
        }
        NfButtonStyle.Danger -> {
            bg = SolidColor(danger.copy(alpha = 0.12f))
            fg = danger
            border = danger.copy(alpha = 0.3f)
        }
        NfButtonStyle.Ghost -> {
            bg = SolidColor(Color.Transparent)
            fg = scheme.primary
            border = Color.Transparent
        }
    }
    Row(
        modifier = modifier
            .nfClickable(enabled = enabled && !loading, onClick = onClick)
            .alpha(if (enabled) 1f else 0.5f)
            .height(height)
            .then(if (style == NfButtonStyle.Primary) Modifier.shadow(4.dp, shape, spotColor = scheme.primary) else Modifier)
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (loading) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = fg, strokeWidth = 2.dp)
        } else if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(17.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1)
    }
}

@Composable
fun NfIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    activeTint: Color = MaterialTheme.colorScheme.primary,
    size: Dp = 36.dp,
    iconSize: Dp = 19.dp
) {
    val bg by animateColorAsState(if (active) activeTint.copy(alpha = 0.15f) else Color.Transparent, label = "nfIconBg")
    val fg by animateColorAsState(if (active) activeTint else tint, label = "nfIconFg")
    Box(
        modifier = modifier
            .nfClickable(pressedScale = 0.9f, onClick = onClick)
            .size(size)
            .clip(RoundedCornerShape(NfRadius.md))
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDescription, tint = fg, modifier = Modifier.size(iconSize))
    }
}

@Composable
fun NfTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    leadingIcon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
    isPassword: Boolean = false,
    singleLine: Boolean = true,
    height: Dp = 46.dp,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(NfRadius.md)
    val border by animateColorAsState(if (focused) scheme.primary else scheme.outline, label = "nfFieldBorder")
    val bg by animateColorAsState(if (focused) scheme.surface else scheme.surfaceVariant, label = "nfFieldBg")
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        singleLine = singleLine,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
        cursorBrush = SolidColor(scheme.primary),
        visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        interactionSource = interaction,
        decorationBox = { inner ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = height)
                    .clip(shape)
                    .background(bg)
                    .border(if (focused) 1.5.dp else 1.dp, border, shape)
                    .padding(start = 12.dp, end = if (trailing != null) 4.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (leadingIcon != null) {
                    Icon(leadingIcon, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Box(modifier = Modifier.weight(1f).padding(vertical = 10.dp)) {
                    if (value.isEmpty()) {
                        Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant.copy(alpha = 0.7f), maxLines = 1)
                    }
                    inner()
                }
                trailing?.invoke()
            }
        }
    )
}

@Composable
fun NfSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(7.dp)
    val track by animateColorAsState(if (checked) scheme.primary else scheme.surfaceVariant, animationSpec = tween(220), label = "nfSwitchTrack")
    val border by animateColorAsState(if (checked) Color.Transparent else nfBorderStrong(), label = "nfSwitchBorder")
    val offset by animateDpAsState(
        targetValue = if (checked) 18.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 520f),
        label = "nfSwitchThumb"
    )
    Box(
        modifier = modifier
            .size(width = 42.dp, height = 24.dp)
            .clip(shape)
            .background(track)
            .border(1.dp, border, shape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onCheckedChange(!checked) }
            .padding(3.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            Modifier
                .offset(x = offset)
                .size(18.dp)
                .shadow(1.5.dp, RoundedCornerShape(5.dp))
                .clip(RoundedCornerShape(5.dp))
                .background(Color.White)
        )
    }
}

@Composable
fun NfSwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, subtitle: String? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(12.dp))
        NfSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun NfCheckbox(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, size: Dp = 22.dp) {
    val primary = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(5.dp)
    val bg by animateColorAsState(if (checked) primary else Color.Transparent, label = "nfCheckBg")
    val border by animateColorAsState(if (checked) primary else nfBorderStrong(), label = "nfCheckBorder")
    val checkScale by animateFloatAsState(
        targetValue = if (checked) 1f else 0.3f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 650f),
        label = "nfCheckScale"
    )
    Box(
        modifier = modifier
            .nfClickable(pressedScale = 0.86f) { onCheckedChange(!checked) }
            .size(size)
            .clip(shape)
            .background(bg)
            .border(1.5.dp, border, shape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Rounded.Check,
            contentDescription = if (checked) "Checked" else "Unchecked",
            tint = Color.White,
            modifier = Modifier
                .size(size * 0.78f)
                .graphicsLayer {
                    scaleX = checkScale
                    scaleY = checkScale
                    alpha = if (checked) 1f else 0f
                }
        )
    }
}

/** Segmented control with a spring-sliding thumb (same as web `Segmented` and iOS `NFSegmented`). */
@Composable
fun <T> NfSegmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkCanvas()
    val index = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(RoundedCornerShape(NfRadius.md))
            .background(scheme.surfaceVariant)
            .border(1.dp, scheme.outline, RoundedCornerShape(NfRadius.md))
            .padding(3.dp)
    ) {
        val segment = maxWidth / options.size.coerceAtLeast(1)
        val x by animateDpAsState(
            targetValue = segment * index,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
            label = "nfSegThumb"
        )
        Box(
            Modifier
                .offset(x = x)
                .width(segment)
                .fillMaxHeight()
                .shadow(1.5.dp, RoundedCornerShape(6.dp))
                .clip(RoundedCornerShape(6.dp))
                .background(if (dark) Color(0xFF3A414C) else scheme.surface)
        )
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { i, (value, label) ->
                val color by animateColorAsState(if (i == index) scheme.onSurface else scheme.onSurfaceVariant, label = "nfSegText")
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onSelect(value) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(label, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
fun NfChip(
    text: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    icon: ImageVector? = null,
    tint: Color? = null,
    outlined: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(NfRadius.sm)
    val bg by animateColorAsState(
        when {
            selected -> scheme.primary
            tint != null -> tint.copy(alpha = 0.14f)
            outlined -> Color.Transparent
            else -> scheme.surfaceVariant
        },
        label = "nfChipBg"
    )
    val fg by animateColorAsState(
        when {
            selected -> Color.White
            tint != null -> tint
            else -> scheme.onSurfaceVariant
        },
        label = "nfChipFg"
    )
    Row(
        modifier = modifier
            .then(if (onClick != null) Modifier.nfClickable(pressedScale = 0.94f, onClick = onClick) else Modifier)
            .clip(shape)
            .background(bg)
            .then(if (outlined || (!selected && tint == null && onClick != null)) Modifier.border(1.dp, scheme.outline, shape) else Modifier)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(13.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = fg, maxLines = 1)
    }
}

@Composable
fun NfCard(
    modifier: Modifier = Modifier,
    background: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = MaterialTheme.colorScheme.outline,
    borderWidth: Dp = 1.dp,
    onClick: (() -> Unit)? = null,
    stripe: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(NfRadius.lg)
    Column(
        modifier = modifier
            .then(if (onClick != null) Modifier.nfClickable(pressedScale = 0.985f, onClick = onClick) else Modifier)
            .clip(shape)
            .background(background)
            .then(if (stripe != null) Modifier.drawBehind { drawRect(stripe, size = Size(3.dp.toPx(), size.height)) } else Modifier)
            .border(BorderStroke(borderWidth, borderColor), shape),
        content = content
    )
}

@Composable
fun NfTile(icon: ImageVector, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.primary, size: Dp = 40.dp) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(NfRadius.md))
            .background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}

@Composable
fun NfFab(onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 54.dp, contentDescription: String = "New note") {
    val primary = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(NfRadius.xl)
    Box(
        modifier = modifier
            .nfClickable(pressedScale = 0.9f, onClick = onClick)
            .size(size)
            .shadow(10.dp, shape, spotColor = primary, ambientColor = primary)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(primary, lerp(primary, Color.Black, 0.14f))))
            .border(1.dp, Color.White.copy(alpha = 0.18f), shape),
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Rounded.Add, contentDescription = contentDescription, tint = Color.White, modifier = Modifier.size(size * 0.46f))
    }
}

@Composable
fun NfEmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    NfCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            NfTile(icon = icon, tint = tint, size = 52.dp)
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(4.dp))
                NfButton(text = actionLabel, onClick = onAction, height = 40.dp)
            }
        }
    }
}

@Composable
fun NfProgressBar(fraction: Float, modifier: Modifier = Modifier) {
    val animated by animateFloatAsState(fraction.coerceIn(0f, 1f), animationSpec = tween(450), label = "nfProgress")
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(animated)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.primary)
        )
    }
}

/** Themed list picker used instead of Material dropdown menus. */
@Composable
fun <T> NfSelectDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(NfRadius.xl))
                .background(scheme.surface)
                .border(1.dp, scheme.outline, RoundedCornerShape(NfRadius.xl))
                .padding(8.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = scheme.onSurface, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp))
            options.forEach { (value, label) ->
                val active = value == selected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(NfRadius.sm))
                        .background(if (active) scheme.primary.copy(alpha = 0.12f) else Color.Transparent)
                        .clickable {
                            onSelect(value)
                            onDismiss()
                        }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        label,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active) scheme.primary else scheme.onSurface
                    )
                    if (active) Icon(Icons.Rounded.Check, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
