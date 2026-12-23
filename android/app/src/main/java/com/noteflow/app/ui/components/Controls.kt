package com.noteflow.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.Surface
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.foundation.clickable

/** Shared radius scale (Sanka): chips 8, buttons 10, fields/cards/menus 12, sheets 14. */
object NfRadius {
    val chip = 8.dp
    val button = 10.dp
    val field = 12.dp
    val card = 12.dp
    val sheet = 14.dp
}

@Composable
fun isDarkCanvas(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

/** Border strong enough for interactive outlines (the theme `outline` is a faint hairline). */
@Composable
fun nfBorderStrong(): Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (isDarkCanvas()) 0.3f else 0.22f)

/** Clears focus and hides the soft keyboard when tapping a non-interactive area without consuming events. */
fun Modifier.nfDismissKeyboardOnTapOutside(): Modifier = composed {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    pointerInput(focusManager, keyboardController) {
        val slop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            if (down.isConsumed) return@awaitEachGesture
            val downPos = down.position
            var moved = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Final)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (change.isConsumed) return@awaitEachGesture
                if ((change.position - downPos).getDistance() > slop) moved = true
                if (!change.pressed) {
                    if (!moved) {
                        focusManager.clearFocus()
                        keyboardController?.hide()
                    }
                    break
                }
            }
        }
    }
}

/** Tap handling without the Material ripple: a quick spring press-scale (used for swatches). */
fun Modifier.nfClickable(enabled: Boolean = true, pressedScale: Float = 0.94f, onClick: () -> Unit): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = NfMotion.snappy(),
        label = "nfPress"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
}

@Composable
fun NfPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    height: Dp = 44.dp
) {
    val interaction = remember { MutableInteractionSource() }

    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        interactionSource = interaction,
        modifier = modifier.height(height).nfPressFeedback(interaction),
        shape = RoundedCornerShape(NfRadius.button),
        contentPadding = PaddingValues(horizontal = 14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        )
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.2.dp,
                color = MaterialTheme.colorScheme.onPrimary
            )
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (icon != null) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** Elevated fill + 1 dp outline. Pass `tint = MaterialTheme.colorScheme.error` for the danger variant. */
@Composable
fun NfSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    height: Dp = 44.dp
) {
    val interaction = remember { MutableInteractionSource() }

    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        modifier = modifier.height(height).nfPressFeedback(interaction),
        shape = RoundedCornerShape(NfRadius.button),
        contentPadding = PaddingValues(horizontal = 14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = tint
        )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Sanka card: surface fill, 1 dp hairline, radius 12, animated size changes. */
@Composable
fun NfCard(
    modifier: Modifier = Modifier,
    padding: Dp = 14.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val body: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .animateContentSize(
                    animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
                )
                .padding(padding),
            content = content
        )
    }
    val shape = RoundedCornerShape(NfRadius.card)
    val border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    if (onClick != null) {
        val interaction = remember { MutableInteractionSource() }
        Surface(
            onClick = onClick,
            modifier = modifier.nfPressFeedback(interaction).fillMaxWidth(),
            shape = shape,
            color = MaterialTheme.colorScheme.surface,
            border = border,
            interactionSource = interaction,
            content = body
        )
    } else {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = MaterialTheme.colorScheme.surface,
            border = border,
            content = body
        )
    }
}

/** 44×44 square header button: accent for the primary action ([+]), outlined surface otherwise. */
@Composable
fun NfSquareButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    size: Dp = 44.dp
) {
    val interaction = remember { MutableInteractionSource() }
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.size(size).nfPressFeedback(interaction, pressedScale = 0.96f),
        shape = RoundedCornerShape(NfRadius.field),
        color = if (primary) scheme.primary else scheme.surface,
        contentColor = if (primary) scheme.onPrimary else scheme.onSurface,
        border = if (primary) null else BorderStroke(1.dp, nfBorderStrong()),
        interactionSource = interaction
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(if (primary) 24.dp else 21.dp))
        }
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
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp
) {
    val interaction = remember { MutableInteractionSource() }
    IconButton(
        onClick = onClick,
        modifier = modifier.size(size).nfPressFeedback(interaction, pressedScale = 0.96f),
        interactionSource = interaction,
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = if (active) activeTint.copy(alpha = 0.14f) else Color.Transparent,
            contentColor = if (active) activeTint else tint
        )
    ) {
        Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(iconSize))
    }
}

/** Small read-only (or tappable) chip, radius 8. */
@Composable
fun NfChip(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    tint: Color? = null,
    onClick: (() -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    val bg = tint?.copy(alpha = 0.14f) ?: scheme.surfaceVariant
    val fg = tint ?: scheme.onSurfaceVariant
    val content: @Composable () -> Unit = {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(13.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    if (onClick != null) {
        val interaction = remember { MutableInteractionSource() }
        Surface(
            onClick = onClick,
            modifier = modifier.nfPressFeedback(interaction, pressedScale = 0.96f),
            shape = RoundedCornerShape(NfRadius.chip),
            color = bg,
            interactionSource = interaction,
            content = content
        )
    } else {
        Surface(modifier = modifier, shape = RoundedCornerShape(NfRadius.chip), color = bg, content = content)
    }
}

/** Material FilterChip row used for segmented choices (theme mode, PIN length, sign-in mode). */
@Composable
fun <T> NfChoiceChips(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            val interaction = remember { MutableInteractionSource() }
            val isSelected = value == selected
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(value) },
                label = { Text(label, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, maxLines = 1) },
                shape = RoundedCornerShape(NfRadius.chip),
                colors = nfFilterChipColors(isSelected),
                interactionSource = interaction,
                modifier = Modifier.weight(1f).nfPressFeedback(interaction, pressedScale = 0.96f)
            )
        }
    }
}

/** Filter chip colours; the selection fill and label colour cross-fade in 150 ms. */
@Composable
fun nfFilterChipColors(selected: Boolean): SelectableChipColors {
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(if (selected) scheme.primary.copy(alpha = 0.14f) else scheme.primary.copy(alpha = 0f), NfMotion.quick(), label = "chipFill")
    val label by animateColorAsState(if (selected) scheme.primary else scheme.onSurface, NfMotion.quick(), label = "chipLabel")
    val icon by animateColorAsState(if (selected) scheme.primary else scheme.onSurfaceVariant, NfMotion.quick(), label = "chipIcon")
    return FilterChipDefaults.filterChipColors(
        containerColor = container,
        selectedContainerColor = container,
        labelColor = label,
        selectedLabelColor = label,
        iconColor = icon,
        selectedLeadingIconColor = icon
    )
}

/** Material Switch with the scheme colours, plus a visible unchecked thumb on the faint hairline palette. */
@Composable
fun nfSwitchColors(): SwitchColors = SwitchDefaults.colors(
    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
    uncheckedBorderColor = nfBorderStrong()
)

/** Anchored dropdown with the Sanka menu look (radius 12, hairline, soft shadow) that scales from 0.92 + fades from its anchor. */
@Composable
fun NfDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val expandedState = remember { MutableTransitionState(false) }
    expandedState.targetState = expanded
    if (!expandedState.currentState && !expandedState.targetState) return

    val density = LocalDensity.current
    var transformOrigin by remember { mutableStateOf(TransformOrigin.Center) }
    val positionProvider = remember(density) {
        NfMenuPositionProvider(verticalMarginPx = with(density) { 48.dp.roundToPx() }) { anchor, menu ->
            transformOrigin = nfMenuTransformOrigin(anchor, menu)
        }
    }
    Popup(
        onDismissRequest = onDismissRequest,
        popupPositionProvider = positionProvider,
        properties = PopupProperties(focusable = true)
    ) {
        val transition = rememberTransition(expandedState, label = "nfMenu")
        val scale by transition.animateFloat(
            transitionSpec = { if (targetState) tween(160, easing = NfMotion.EaseOut) else tween(110, easing = FastOutLinearInEasing) },
            label = "nfMenuScale"
        ) { open -> if (open) 1f else 0.92f }
        val alpha by transition.animateFloat(
            transitionSpec = { if (targetState) tween(160, easing = NfMotion.EaseOut) else tween(110) },
            label = "nfMenuAlpha"
        ) { open -> if (open) 1f else 0f }
        Surface(
            modifier = Modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
                this.transformOrigin = transformOrigin
            },
            shape = RoundedCornerShape(NfRadius.field),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            shadowElevation = 8.dp
        ) {
            Column(
                modifier = modifier
                    .padding(vertical = 8.dp)
                    .width(IntrinsicSize.Max)
                    .verticalScroll(rememberScrollState()),
                content = content
            )
        }
    }
}

/** Places the menu below its anchor (start-aligned), flipping above or clamping when it doesn't fit. */
private class NfMenuPositionProvider(
    private val verticalMarginPx: Int,
    private val onPositioned: (IntRect, IntRect) -> Unit
) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val width = popupContentSize.width
        val height = popupContentSize.height
        val startAligned = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.left else anchorBounds.right - width
        val endAligned = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.right - width else anchorBounds.left
        val edge = if (layoutDirection == LayoutDirection.Ltr) windowSize.width - width else 0
        val x = sequenceOf(startAligned, endAligned, edge).firstOrNull { it >= 0 && it + width <= windowSize.width } ?: endAligned

        val below = maxOf(anchorBounds.bottom, verticalMarginPx)
        val above = anchorBounds.top - height
        val centered = anchorBounds.top - height / 2
        val bottomEdge = windowSize.height - height - verticalMarginPx
        val y = sequenceOf(below, above, centered, bottomEdge).firstOrNull {
            it >= verticalMarginPx && it + height <= windowSize.height - verticalMarginPx
        } ?: above

        onPositioned(anchorBounds, IntRect(x, y, x + width, y + height))
        return IntOffset(x, y)
    }
}

/** Transform origin at the part of the menu that overlaps (or touches) its anchor. */
private fun nfMenuTransformOrigin(anchor: IntRect, menu: IntRect): TransformOrigin {
    val pivotX = when {
        menu.left >= anchor.right -> 0f
        menu.right <= anchor.left -> 1f
        menu.width == 0 -> 0f
        else -> {
            val center = (maxOf(anchor.left, menu.left) + minOf(anchor.right, menu.right)) / 2
            (center - menu.left).toFloat() / menu.width
        }
    }
    val pivotY = when {
        menu.top >= anchor.bottom -> 0f
        menu.bottom <= anchor.top -> 1f
        menu.height == 0 -> 0f
        else -> {
            val center = (maxOf(anchor.top, menu.top) + minOf(anchor.bottom, menu.bottom)) / 2
            (center - menu.top).toFloat() / menu.height
        }
    }
    return TransformOrigin(pivotX, pivotY)
}

@Composable
fun NfMenuHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp)
    )
}

@Composable
fun NfMenuItem(text: String, selected: Boolean, onClick: () -> Unit, icon: ImageVector? = null) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    DropdownMenuItem(
        text = {
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) scheme.primary else scheme.onSurface
            )
        },
        onClick = onClick,
        leadingIcon = icon?.let { ic -> { Icon(ic, contentDescription = null, tint = if (selected) scheme.primary else scheme.onSurfaceVariant, modifier = Modifier.size(20.dp)) } },
        trailingIcon = if (selected) {
            { Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = scheme.primary, modifier = Modifier.size(18.dp)) }
        } else {
            null
        },
        contentPadding = MenuDefaults.DropdownMenuItemContentPadding,
        interactionSource = interaction,
        modifier = Modifier.height(44.dp).nfPressFeedback(interaction, pressedScale = 0.97f)
    )
}

/** Colours for Material OutlinedTextField: visible resting outline, accent focus ring, surface fill. */
@Composable
fun nfOutlinedFieldColors() = OutlinedTextFieldDefaults.colors(
    unfocusedBorderColor = nfBorderStrong(),
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
    focusedContainerColor = MaterialTheme.colorScheme.surface
)

val NfFieldShape = RoundedCornerShape(12.dp)

/** Compact (44 dp) outlined search field: Material outlined container, radius 12, accent focus ring. */
@Composable
fun NfSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    NfCompactField(
        value = value,
        onValueChange = onValueChange,
        placeholder = placeholder,
        modifier = modifier,
        leadingIcon = Icons.Rounded.Search,
        clearable = true,
        imeAction = ImeAction.Search,
        onImeAction = {
            focusManager.clearFocus()
            keyboardController?.hide()
        }
    )
}

/** 44 dp single-line field with the Material outlined look, for rows that pair a field with a 44 dp button. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NfCompactField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    clearable: Boolean = false,
    imeAction: ImeAction = ImeAction.Done,
    onImeAction: () -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val colors = OutlinedTextFieldDefaults.colors(
        unfocusedBorderColor = nfBorderStrong(),
        focusedBorderColor = scheme.primary,
        unfocusedContainerColor = scheme.surface,
        focusedContainerColor = scheme.surface
    )
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.height(44.dp),
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
        cursorBrush = SolidColor(scheme.primary),
        interactionSource = interaction,
        keyboardOptions = KeyboardOptions(imeAction = imeAction),
        keyboardActions = KeyboardActions(onAny = { onImeAction() }),
        decorationBox = { inner ->
            OutlinedTextFieldDefaults.DecorationBox(
                value = value,
                innerTextField = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (leadingIcon != null) {
                            Icon(leadingIcon, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(19.dp))
                            Spacer(Modifier.width(8.dp))
                        }
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (value.isEmpty()) {
                                Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            inner()
                        }
                        if (clearable && value.isNotEmpty()) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Clear",
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(start = 6.dp)
                                    .size(20.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onValueChange("") }
                            )
                        }
                    }
                },
                enabled = true,
                singleLine = true,
                visualTransformation = VisualTransformation.None,
                interactionSource = interaction,
                colors = colors,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                container = {
                    OutlinedTextFieldDefaults.Container(
                        enabled = true,
                        isError = false,
                        interactionSource = interaction,
                        colors = colors,
                        shape = RoundedCornerShape(NfRadius.field)
                    )
                }
            )
        }
    )
}

@Composable
fun NfTile(icon: ImageVector, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.primary, size: Dp = 40.dp) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(NfRadius.button))
            .background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.5f))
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
    NfCard(modifier = modifier.nfFloatIn().fillMaxWidth(), padding = 24.dp) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            NfTile(icon = icon, tint = tint, size = 52.dp)
            Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(4.dp))
                NfPrimaryButton(text = actionLabel, onClick = onAction, height = 40.dp)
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

/** Title + subtitle row used by the simple tab headers (Folders, Tags, Locked, Settings). */
@Composable
fun NfScreenHeader(title: String, subtitle: String?, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = trailing)
    }
}
