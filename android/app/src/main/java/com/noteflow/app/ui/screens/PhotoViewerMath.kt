package com.noteflow.app.ui.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import kotlin.math.max
import kotlin.math.min

/** Zoom, pan and swipe-to-dismiss maths of the photo viewer (pixels; offsets are relative to the page centre). */
object ViewerMath {
    const val MIN_SCALE = 1f
    const val MAX_SCALE = 4f
    const val DOUBLE_TAP_SCALE = 2.5f
    /** Above this the page counts as zoomed: paging is disabled and one finger pans. */
    const val ZOOMED_THRESHOLD = 1.01f
    const val OPEN_START_SCALE = 0.92f

    const val DISMISS_DISTANCE_DP = 448f
    const val DISMISS_THRESHOLD_DP = 120f
    const val DISMISS_FLING_DP_PER_SECOND = 1000f

    fun clampScale(scale: Float): Float = scale.coerceIn(MIN_SCALE, MAX_SCALE)

    /** Size of the aspect-fit image inside [container]; the container itself while the image size is unknown. */
    fun fittedSize(container: Size, intrinsic: Size): Size {
        if (container.width <= 0f || container.height <= 0f) return Size.Zero
        if (!intrinsic.isSpecified || intrinsic.width <= 0f || intrinsic.height <= 0f) return container
        val k = min(container.width / intrinsic.width, container.height / intrinsic.height)
        return Size(intrinsic.width * k, intrinsic.height * k)
    }

    /** How far the scaled image may move before one of its edges would enter the viewport. */
    fun maxPan(scale: Float, container: Size, content: Size): Offset = Offset(
        x = max(0f, (content.width * scale - container.width) / 2f),
        y = max(0f, (content.height * scale - container.height) / 2f)
    )

    fun clampOffset(offset: Offset, scale: Float, container: Size, content: Size): Offset {
        val limit = maxPan(scale, container, content)
        return Offset(offset.x.coerceIn(-limit.x, limit.x), offset.y.coerceIn(-limit.y, limit.y))
    }

    /** New pan offset that keeps the image point under [focus] in place while scaling from [scale] to [newScale]. */
    fun zoomAbout(offset: Offset, scale: Float, newScale: Float, focus: Offset): Offset {
        if (scale <= 0f) return offset
        val ratio = newScale / scale
        return Offset(focus.x - (focus.x - offset.x) * ratio, focus.y - (focus.y - offset.y) * ratio)
    }

    /** Pan offset for a double tap at [focus] that zooms to [DOUBLE_TAP_SCALE], clamped to the image bounds. */
    fun doubleTapOffset(focus: Offset, container: Size, content: Size): Offset =
        clampOffset(zoomAbout(Offset.Zero, MIN_SCALE, DOUBLE_TAP_SCALE, focus), DOUBLE_TAP_SCALE, container, content)

    fun dismissFraction(offsetY: Float, distancePx: Float): Float =
        if (distancePx <= 0f) 0f else (offsetY / distancePx).coerceIn(0f, 1f)

    fun dismissBackdropAlpha(fraction: Float): Float = max(0.22f, 1f - fraction * 0.78f)

    fun dismissContentScale(fraction: Float): Float = max(0.86f, 1f - fraction * 0.14f)

    fun dismissChromeAlpha(fraction: Float): Float = max(0f, 1f - fraction * 2.5f)

    fun shouldDismiss(offsetY: Float, velocityY: Float, thresholdPx: Float, flingVelocityPx: Float): Boolean =
        offsetY > thresholdPx || (offsetY > 0f && velocityY > flingVelocityPx)
}
