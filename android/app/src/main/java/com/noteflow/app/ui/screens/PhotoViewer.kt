package com.noteflow.app.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import coil.size.Precision
import com.noteflow.app.data.ViewerPhoto
import com.noteflow.app.ui.components.nfPressFeedback
import com.noteflow.app.ui.components.rememberSystemAnimationsDisabled
import com.noteflow.app.ui.theme.NoteFlowSystemBars
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max

private val ViewerGlass = Color.Black.copy(alpha = 0.35f)
private val ViewerStroke = Color.White.copy(alpha = 0.14f)
private val PagePlaceholder = Color(0xFF1E2228)
private val TilePlaceholder = Color(0xFF2C313A)
private val StripFill = Color(0xFF14161B).copy(alpha = 0.78f)

/** Request to show the viewer: the note's photos and the page to start on. */
data class PhotoViewerRequest(val photos: List<ViewerPhoto>, val startIndex: Int)

/**
 * Full-screen photo viewer (port of the Piks lightbox): pager with pinch/double-tap zoom, film strip,
 * caption, tap to toggle chrome and swipe down to dismiss. Always dark, whatever the app theme.
 */
@Composable
fun PhotoViewerOverlay(request: PhotoViewerRequest, onDismiss: () -> Unit) {
    val photos = request.photos
    if (photos.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val reduceMotion = rememberSystemAnimationsDisabled()
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val accent = MaterialTheme.colorScheme.primary
    val pagerState = rememberPagerState(initialPage = request.startIndex.coerceIn(0, photos.lastIndex)) { photos.size }

    var chromeVisible by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    var closing by remember { mutableStateOf(false) }

    val backdropIn = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val photoAlpha = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val photoScale = remember { Animatable(if (reduceMotion) 1f else ViewerMath.OPEN_START_SCALE) }
    val chromeIn = remember { Animatable(if (reduceMotion) 1f else 0f) }

    val dismissDistancePx = with(density) { ViewerMath.DISMISS_DISTANCE_DP.dp.toPx() }
    val dismissThresholdPx = with(density) { ViewerMath.DISMISS_THRESHOLD_DP.dp.toPx() }
    val flingVelocityPx = with(density) { ViewerMath.DISMISS_FLING_DP_PER_SECOND.dp.toPx() }
    val chromeShiftPx = with(density) { 12.dp.toPx() }

    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        focusManager.clearFocusSafely()
        keyboard?.hide()
        if (!reduceMotion) {
            launch { backdropIn.animateTo(1f, tween(200)) }
            launch { photoAlpha.animateTo(1f, tween(200)) }
            launch { photoScale.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 385f)) }
            launch {
                delay(60)
                chromeIn.animateTo(1f, tween(220, easing = FastOutSlowInEasing))
            }
        }
    }

    // Light haptic tick whenever a swipe or a film-strip tap lands on another photo.
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .drop(1)
            .collect { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    }
    LaunchedEffect(pagerState.currentPage) { zoomed = false }

    // Light status-bar icons on the black backdrop; system bars hide together with the chrome.
    val view = LocalView.current
    DisposableEffect(Unit) {
        NoteFlowSystemBars.forceLightIcons = true
        onDispose {
            NoteFlowSystemBars.forceLightIcons = false
            view.context.findActivity()?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
    LaunchedEffect(chromeVisible) {
        val window = view.context.findActivity()?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (chromeVisible) controller.show(WindowInsetsCompat.Type.systemBars()) else controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    fun close() {
        if (closing) return
        closing = true
        settleJob?.cancel()
        if (reduceMotion) {
            onDismiss()
            return
        }
        scope.launch {
            val spec = tween<Float>(180, easing = FastOutSlowInEasing)
            coroutineScope {
                launch { backdropIn.animateTo(0f, spec) }
                launch { photoAlpha.animateTo(0f, spec) }
                launch { photoScale.animateTo(ViewerMath.OPEN_START_SCALE, spec) }
                launch { chromeIn.animateTo(0f, tween(120)) }
                if (dragY > 0f) {
                    launch { animate(dragY, dragY + dismissThresholdPx, animationSpec = spec) { v, _ -> dragY = v } }
                }
            }
            onDismiss()
        }
    }

    BackHandler { close() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            // Keeps touches from reaching the screen underneath.
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } }
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val f = ViewerMath.dismissFraction(dragY, dismissDistancePx)
                    alpha = backdropIn.value * ViewerMath.dismissBackdropAlpha(f)
                }
                .background(Color.Black)
        )

        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !zoomed && !dragging,
            beyondViewportPageCount = 1,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val f = ViewerMath.dismissFraction(dragY, dismissDistancePx)
                    translationY = dragY
                    val s = photoScale.value * ViewerMath.dismissContentScale(f)
                    scaleX = s
                    scaleY = s
                    alpha = photoAlpha.value.coerceIn(0f, 1f)
                }
        ) { page ->
            ZoomablePhotoPage(
                photo = photos[page],
                active = page == pagerState.currentPage,
                reduceMotion = reduceMotion,
                onTap = { chromeVisible = !chromeVisible },
                onZoomChanged = { isZoomed -> if (page == pagerState.currentPage) zoomed = isZoomed },
                onDismissDrag = { dy ->
                    settleJob?.cancel()
                    dragging = true
                    dragY = dy
                },
                onDismissEnd = { dy, velocityY ->
                    dragging = false
                    if (ViewerMath.shouldDismiss(dy, velocityY, dismissThresholdPx, flingVelocityPx)) {
                        close()
                    } else {
                        settleJob?.cancel()
                        settleJob = scope.launch {
                            animate(dragY, 0f, animationSpec = spring(dampingRatio = 0.85f, stiffness = 500f)) { v, _ -> dragY = v }
                        }
                    }
                }
            )
        }

        val currentPhoto = photos.getOrNull(pagerState.currentPage)

        androidx.compose.animation.AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val f = ViewerMath.dismissFraction(dragY, dismissDistancePx)
                        alpha = (chromeIn.value * ViewerMath.dismissChromeAlpha(f)).coerceIn(0f, 1f)
                        translationY = -(1f - chromeIn.value) * chromeShiftPx
                    }
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ViewerCloseButton(onClick = { close() })
                Spacer(Modifier.weight(1f))
                if (photos.size > 1) {
                    Text(
                        text = "${pagerState.currentPage + 1} / ${photos.size}",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(ViewerGlass)
                            .border(1.dp, ViewerStroke, RoundedCornerShape(50))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val f = ViewerMath.dismissFraction(dragY, dismissDistancePx)
                        alpha = (chromeIn.value * ViewerMath.dismissChromeAlpha(f)).coerceIn(0f, 1f)
                        translationY = (1f - chromeIn.value) * chromeShiftPx
                    }
                    .navigationBarsPadding()
                    .padding(bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AnimatedContent(
                    targetState = currentPhoto?.caption,
                    transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(150)) },
                    contentAlignment = Alignment.BottomCenter,
                    label = "viewerCaption"
                ) { caption ->
                    if (!caption.isNullOrBlank()) {
                        Text(
                            text = caption,
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 14.sp,
                            lineHeight = 19.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(ViewerGlass)
                                .border(1.dp, ViewerStroke, RoundedCornerShape(12.dp))
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
                if (photos.size > 1) {
                    ViewerFilmstrip(
                        photos = photos,
                        currentIndex = pagerState.currentPage,
                        accent = accent,
                        onSelect = { target ->
                            if (target != pagerState.currentPage) {
                                scope.launch {
                                    if (reduceMotion) {
                                        pagerState.scrollToPage(target)
                                    } else {
                                        pagerState.animateScrollToPage(target, animationSpec = spring(dampingRatio = 0.82f, stiffness = 500f))
                                    }
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ViewerCloseButton(onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .nfPressFeedback(interaction, pressedScale = 0.96f)
            .size(40.dp)
            .clip(CircleShape)
            .background(ViewerGlass)
            .border(1.dp, ViewerStroke, CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Rounded.Close, contentDescription = "Close photo viewer", tint = Color.White, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun ZoomablePhotoPage(
    photo: ViewerPhoto,
    active: Boolean,
    reduceMotion: Boolean,
    onTap: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
    onDismissDrag: (Float) -> Unit,
    onDismissEnd: (Float, Float) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var container by remember { mutableStateOf(IntSize.Zero) }
    var intrinsic by remember { mutableStateOf(Size.Unspecified) }
    var zoomJob by remember { mutableStateOf<Job?>(null) }
    var loadState by remember { mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty) }

    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnDismissDrag by rememberUpdatedState(onDismissDrag)
    val currentOnDismissEnd by rememberUpdatedState(onDismissEnd)

    val isZoomed = scale > ViewerMath.ZOOMED_THRESHOLD
    LaunchedEffect(active, isZoomed) { if (active) onZoomChanged(isZoomed) }
    LaunchedEffect(active) {
        if (!active) {
            zoomJob?.cancel()
            scale = 1f
            offset = Offset.Zero
        }
    }

    fun contentSize(): Size = ViewerMath.fittedSize(container.toSize(), intrinsic)

    fun animateZoomTo(targetScale: Float, targetOffset: Offset) {
        zoomJob?.cancel()
        if (reduceMotion) {
            scale = targetScale
            offset = targetOffset
            return
        }
        val startScale = scale
        val startOffset = offset
        zoomJob = scope.launch {
            animate(0f, 1f, animationSpec = tween(250, easing = FastOutSlowInEasing)) { p, _ ->
                scale = lerp(startScale, targetScale, p)
                offset = lerp(startOffset, targetOffset, p)
            }
        }
    }

    val request = remember(photo.url) { ImageRequest.Builder(context).data(photo.url).build() }
    val loaded = loadState is AsyncImagePainter.State.Success
    val imageAlpha by animateFloatAsState(
        targetValue = if (loaded) 1f else 0f,
        animationSpec = tween(if (reduceMotion) 0 else 180),
        label = "viewerImageFade"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { container = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { currentOnTap() },
                    onDoubleTap = { tap ->
                        if (scale > ViewerMath.ZOOMED_THRESHOLD) {
                            animateZoomTo(1f, Offset.Zero)
                        } else {
                            val focus = tap - Offset(size.width / 2f, size.height / 2f)
                            animateZoomTo(ViewerMath.DOUBLE_TAP_SCALE, ViewerMath.doubleTapOffset(focus, container.toSize(), contentSize()))
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                val slop = 8.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val tracker = VelocityTracker()
                    tracker.addPointerInputChange(down)
                    var dismissActive = false
                    var horizontalLocked = false
                    var totalX = 0f
                    var totalY = 0f
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        if (pressed >= 2 || scale > ViewerMath.ZOOMED_THRESHOLD) {
                            if (dismissActive) {
                                dismissActive = false
                                currentOnDismissEnd(0f, 0f)
                            }
                            zoomJob?.cancel()
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = true)
                            val nextScale = ViewerMath.clampScale(scale * zoom)
                            var next = offset
                            if (centroid.isSpecified) {
                                next = ViewerMath.zoomAbout(offset, scale, nextScale, centroid - Offset(size.width / 2f, size.height / 2f))
                            }
                            next += pan
                            scale = nextScale
                            offset = if (nextScale > ViewerMath.ZOOMED_THRESHOLD) {
                                ViewerMath.clampOffset(next, nextScale, container.toSize(), contentSize())
                            } else {
                                Offset.Zero
                            }
                            if (pressed >= 2 || pan != Offset.Zero) {
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        } else if (pressed == 1) {
                            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.first()
                            tracker.addPointerInputChange(change)
                            totalX += change.position.x - change.previousPosition.x
                            totalY += change.position.y - change.previousPosition.y
                            if (!dismissActive && !horizontalLocked) {
                                if (totalY > slop && totalY > abs(totalX) * 1.35f) {
                                    dismissActive = true
                                } else if (abs(totalX) > slop && abs(totalX) >= abs(totalY)) {
                                    horizontalLocked = true
                                }
                            }
                            if (dismissActive) {
                                if (change.positionChanged()) change.consume()
                                currentOnDismissDrag(max(0f, totalY))
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    if (dismissActive) {
                        currentOnDismissEnd(max(0f, totalY), tracker.calculateVelocity().y)
                    }
                }
            }
            .semantics { contentDescription = photo.caption ?: "Photo" },
        contentAlignment = Alignment.Center
    ) {
        when (loadState) {
            is AsyncImagePainter.State.Success -> Unit
            is AsyncImagePainter.State.Error -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.BrokenImage, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(40.dp))
                Text("Couldn't load photo", color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp)
            }
            else -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f)
                    .background(PagePlaceholder),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = Color.White.copy(alpha = 0.7f), strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
            }
        }
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            onState = { state ->
                loadState = state
                if (state is AsyncImagePainter.State.Success) intrinsic = state.painter.intrinsicSize
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                    alpha = imageAlpha
                }
        )
    }
}

@Composable
private fun ViewerFilmstrip(
    photos: List<ViewerPhoto>,
    currentIndex: Int,
    accent: Color,
    onSelect: (Int) -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (currentIndex - 3).coerceAtLeast(0))
    val placeholder = remember { ColorPainter(TilePlaceholder) }
    val activeWidthPx = with(density) { 50.dp.roundToPx() }

    // Keep the active tile centred (as far as the strip can scroll).
    LaunchedEffect(currentIndex) {
        val info = listState.layoutInfo
        val viewport = info.viewportEndOffset - info.viewportStartOffset
        val centerOffset = (activeWidthPx - viewport) / 2 - info.viewportStartOffset
        runCatching { listState.animateScrollToItem(index = currentIndex, scrollOffset = centerOffset) }
    }

    Box(
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .height(56.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(StripFill)
            .border(1.dp, ViewerStroke, RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center
    ) {
        LazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            itemsIndexed(photos) { index, photo ->
                val isActive = index == currentIndex
                val tileWidth by animateDpAsState(
                    targetValue = if (isActive) 50.dp else 38.dp,
                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
                    label = "filmstripW"
                )
                val tileHeight by animateDpAsState(
                    targetValue = if (isActive) 44.dp else 40.dp,
                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
                    label = "filmstripH"
                )
                val tileAlpha by animateFloatAsState(
                    targetValue = if (isActive) 1f else 0.58f,
                    animationSpec = tween(160),
                    label = "filmstripAlpha"
                )
                val interaction = remember { MutableInteractionSource() }
                val thumb = remember(photo.url) {
                    ImageRequest.Builder(context)
                        .data(photo.url)
                        .size(112, 112)
                        .precision(Precision.INEXACT)
                        .build()
                }
                Box(
                    modifier = Modifier
                        .nfPressFeedback(interaction, pressedScale = 0.96f, dim = false)
                        .size(width = tileWidth, height = tileHeight)
                        .graphicsLayer { alpha = tileAlpha }
                        .clip(RoundedCornerShape(7.dp))
                        .background(TilePlaceholder)
                        .border(
                            width = if (isActive) 2.dp else 1.dp,
                            color = if (isActive) accent else Color.White.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(7.dp)
                        )
                        .clickable(interactionSource = interaction, indication = null) { onSelect(index) }
                        .semantics { contentDescription = "Photo ${index + 1} of ${photos.size}" }
                ) {
                    AsyncImage(
                        model = thumb,
                        contentDescription = null,
                        placeholder = placeholder,
                        error = placeholder,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

private fun FocusManager.clearFocusSafely() {
    runCatching { clearFocus(force = true) }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
