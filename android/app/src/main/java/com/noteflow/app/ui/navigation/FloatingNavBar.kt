package com.noteflow.app.ui.navigation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noteflow.app.data.NoteFlowTab
import com.noteflow.app.ui.components.LocalShellHaze
import com.noteflow.app.ui.components.noteflowGlass
import com.noteflow.app.ui.theme.NoteFlowColors

class FloatingNavState {
    var minimized by mutableStateOf(false)
    var hidden by mutableStateOf(false)
}

val LocalFloatingNav = staticCompositionLocalOf { FloatingNavState() }
val LocalBottomBarClearance = compositionLocalOf { 0.dp }

val FloatingNavBarHeight: Dp = 64.dp
val FloatingNavBarBottomMargin: Dp = 10.dp

data class FloatingNavItem(
    val tab: NoteFlowTab,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

@Composable
fun rememberFloatingNavScrollConnection(state: FloatingNavState): NestedScrollConnection = remember(state) {
    object : NestedScrollConnection {
        private var accumulated = 0f

        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
            if ((available.y < 0f) != (accumulated < 0f)) accumulated = 0f
            accumulated += available.y
            if (accumulated < -42f) {
                state.minimized = true
                accumulated = 0f
            } else if (accumulated > 42f) {
                state.minimized = false
                accumulated = 0f
            }
            return Offset.Zero
        }
    }
}

@Composable
fun NoteFlowFloatingNavBar(
    items: List<FloatingNavItem>,
    activeTab: NoteFlowTab,
    badges: Map<NoteFlowTab, Int> = emptyMap(),
    minimized: Boolean,
    darkTheme: Boolean,
    onSelect: (NoteFlowTab) -> Unit,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val primary = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val glassBg = if (darkTheme) Color(0xFF21252B).copy(alpha = 0.95f) else Color.White.copy(alpha = 0.97f)
    val activeIndex = items.indexOfFirst { it.tab == activeTab }.coerceAtLeast(0)
    val activeItem = items.getOrNull(activeIndex)

    AnimatedContent(
        targetState = minimized && activeItem != null,
        transitionSpec = {
            (fadeIn(tween(200, delayMillis = 70)) + scaleIn(initialScale = 0.9f, animationSpec = tween(260, delayMillis = 40))) togetherWith
                fadeOut(tween(110)) using SizeTransform(clip = false) { _, _ ->
                spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow)
            }
        },
        contentAlignment = Alignment.BottomCenter,
        modifier = modifier,
        label = "floatingNavMinimize"
    ) { isMinimized ->
        if (isMinimized && activeItem != null) {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Surface(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onExpand()
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.noteflowGlass(LocalShellHaze.current, RoundedCornerShape(14.dp), darkTheme)
                ) {
                    Row(
                        modifier = Modifier.height(50.dp).padding(start = 7.dp, end = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box {
                            Box(
                                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(primary),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(activeItem.selectedIcon, contentDescription = activeItem.label, tint = Color.White, modifier = Modifier.size(19.dp))
                            }
                            if (badges.values.any { it > 0 }) {
                                Box(
                                    Modifier
                                        .align(Alignment.TopEnd)
                                        .size(11.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(glassBg)
                                        .padding(2.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(NoteFlowColors.DangerRed)
                                )
                            }
                        }
                        Spacer(Modifier.width(9.dp))
                        Text(activeItem.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Show tabs", tint = muted, modifier = Modifier.size(20.dp))
                    }
                }
            }
        } else {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .noteflowGlass(LocalShellHaze.current, RoundedCornerShape(16.dp), darkTheme)
            ) {
                BoxWithConstraints(modifier = Modifier.height(FloatingNavBarHeight).padding(horizontal = 6.dp)) {
                    val itemWidth = maxWidth / items.size.coerceAtLeast(1)
                    val indicatorX by animateDpAsState(
                        targetValue = itemWidth * activeIndex,
                        animationSpec = spring(dampingRatio = 0.76f, stiffness = Spring.StiffnessMediumLow),
                        label = "navIndicator"
                    )
                    Box(
                        modifier = Modifier
                            .offset(x = indicatorX)
                            .width(itemWidth)
                            .fillMaxHeight()
                            .padding(horizontal = 3.dp, vertical = 7.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(primary.copy(alpha = 0.15f))
                    )
                    Row(modifier = Modifier.fillMaxSize()) {
                        items.forEachIndexed { i, item ->
                            val selected = i == activeIndex
                            val tint by animateColorAsState(if (selected) primary else muted, label = "navTint")
                            val iconScale by animateFloatAsState(
                                targetValue = if (selected) 1.10f else 1f,
                                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                                label = "navIconScale"
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) {
                                        if (!selected) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelect(item.tab)
                                    },
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                val badge = badges[item.tab] ?: 0
                                Box {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label,
                                        tint = tint,
                                        modifier = Modifier.size(23.dp).scale(iconScale)
                                    )
                                    androidx.compose.animation.AnimatedVisibility(
                                        visible = badge > 0,
                                        enter = scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy)) + fadeIn(),
                                        exit = fadeOut(tween(150)),
                                        modifier = Modifier.align(Alignment.TopEnd).offset(x = 9.dp, y = (-5).dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(glassBg)
                                                .padding(1.5.dp)
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(NoteFlowColors.DangerRed)
                                                .widthIn(min = 16.dp)
                                                .height(16.dp)
                                                .padding(horizontal = 4.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                if (badge > 99) "99+" else badge.toString(),
                                                color = Color.White,
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                lineHeight = 10.sp
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = item.label,
                                    fontSize = 10.5.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = tint,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
