package com.noteflow.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.noteflow.app.data.NoteBlock
import com.noteflow.app.data.photoViewerItems
import com.noteflow.app.data.photoViewerStartIndex
import com.noteflow.app.ui.components.NfReveal
import com.noteflow.app.ui.screens.ViewerMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoViewerAndMotionTest {
    private val resolve: (String?) -> String = { url ->
        if (url!!.startsWith("http")) url else "http://127.0.0.1:8090$url"
    }

    /** Offset equality compares raw bits, so -0f would not equal 0f. */
    private fun assertOffset(expected: Offset, actual: Offset) {
        assertEquals(expected.x, actual.x, 0.001f)
        assertEquals(expected.y, actual.y, 0.001f)
    }

    @Test
    fun viewerItemsAreTheNotesPhotoBlocksWithAFileInBlockOrder() {
        val blocks = listOf(
            NoteBlock(id = "t1", type = "text", content = "Walk"),
            NoteBlock(id = "p1", type = "photo", url = "/api/files/note_photos/a/one.jpg", caption = "  Sunrise  "),
            NoteBlock(id = "p2", type = "photo", url = "  "),
            NoteBlock(id = "f1", type = "file", url = "/api/files/note_files/b/doc.pdf"),
            NoteBlock(id = "p3", type = "photo", url = "https://cdn.example.com/two.jpg", caption = ""),
            NoteBlock(id = "p4", type = "photo", url = null)
        )

        val photos = photoViewerItems(blocks, resolve)

        assertEquals(listOf("p1", "p3"), photos.map { it.id })
        assertEquals("http://127.0.0.1:8090/api/files/note_photos/a/one.jpg", photos[0].url)
        assertEquals("https://cdn.example.com/two.jpg", photos[1].url)
        assertEquals("Sunrise", photos[0].caption)
        assertEquals(null, photos[1].caption)
        assertEquals(1, photoViewerStartIndex(photos, "p3"))
        assertEquals(0, photoViewerStartIndex(photos, "missing"))
    }

    @Test
    fun zoomIsClampedBetweenOneAndFourTimes() {
        assertEquals(1f, ViewerMath.clampScale(0.4f))
        assertEquals(2.5f, ViewerMath.clampScale(2.5f))
        assertEquals(4f, ViewerMath.clampScale(9f))
    }

    @Test
    fun panIsClampedSoTheImageEdgeNeverEntersTheViewport() {
        val container = Size(1000f, 2000f)
        // A 2:1 landscape photo fits the width: 1000 × 500.
        val content = ViewerMath.fittedSize(container, Size(4000f, 2000f))
        assertEquals(Size(1000f, 500f), content)

        // At 2× the image is 2000 × 1000: it can move 500 sideways but not vertically (still shorter than the screen).
        assertOffset(Offset(500f, 0f), ViewerMath.clampOffset(Offset(900f, 300f), 2f, container, content))
        assertOffset(Offset(-500f, 0f), ViewerMath.clampOffset(Offset(-900f, -300f), 2f, container, content))
        // At 4× it is 4000 × 2000: vertical panning is possible but still bounded.
        assertOffset(Offset(1500f, 0f), ViewerMath.clampOffset(Offset(5000f, 10f), 4f, container, content))
        assertOffset(Offset.Zero, ViewerMath.clampOffset(Offset(200f, 200f), 1f, container, content))
        // Unknown image size falls back to the container.
        assertEquals(container, ViewerMath.fittedSize(container, Size.Unspecified))
    }

    @Test
    fun zoomingKeepsThePointUnderTheFingerInPlace() {
        val focus = Offset(200f, -100f)
        val offset = ViewerMath.zoomAbout(Offset.Zero, 1f, 2.5f, focus)
        // The image point under the focus (focus / 1) is drawn at point * 2.5 + offset == focus.
        assertEquals(focus.x, focus.x * 2.5f + offset.x, 0.001f)
        assertEquals(focus.y, focus.y * 2.5f + offset.y, 0.001f)

        val container = Size(1000f, 2000f)
        val tapNearEdge = ViewerMath.doubleTapOffset(Offset(-500f, 0f), container, container)
        assertOffset(Offset(750f, 0f), tapNearEdge)
    }

    @Test
    fun swipeDownDismissFollowsThePiksCurves() {
        val distance = 448f
        assertEquals(0f, ViewerMath.dismissFraction(-50f, distance))
        assertEquals(0.5f, ViewerMath.dismissFraction(224f, distance))
        assertEquals(1f, ViewerMath.dismissFraction(2000f, distance))

        assertEquals(1f, ViewerMath.dismissBackdropAlpha(0f))
        assertEquals(0.61f, ViewerMath.dismissBackdropAlpha(0.5f), 0.0001f)
        assertEquals(0.22f, ViewerMath.dismissBackdropAlpha(1f), 0.0001f)
        assertEquals(0.93f, ViewerMath.dismissContentScale(0.5f), 0.0001f)
        assertEquals(0.86f, ViewerMath.dismissContentScale(1f), 0.0001f)
        assertEquals(0.5f, ViewerMath.dismissChromeAlpha(0.2f), 0.0001f)
        assertEquals(0f, ViewerMath.dismissChromeAlpha(0.5f))

        assertTrue(ViewerMath.shouldDismiss(130f, 0f, 120f, 1000f))
        assertFalse(ViewerMath.shouldDismiss(80f, 300f, 120f, 1000f))
        assertTrue(ViewerMath.shouldDismiss(40f, 1800f, 120f, 1000f))
        assertFalse(ViewerMath.shouldDismiss(0f, 1800f, 120f, 1000f))
    }

    @Test
    fun revealStaggersTheFirstFifteenCardsBy24ms() {
        assertEquals(0, NfReveal.staggerIndex(0))
        assertEquals(14, NfReveal.staggerIndex(14))
        assertEquals(0, NfReveal.staggerIndex(15))
        assertEquals(0, NfReveal.staggerIndex(-1))

        assertEquals(0L, NfReveal.delayMillis(0, fast = false))
        assertEquals(24L, NfReveal.delayMillis(1, fast = false))
        assertEquals(336L, NfReveal.delayMillis(14, fast = false))
        assertEquals(0L, NfReveal.delayMillis(15, fast = false))
        assertEquals(0L, NfReveal.delayMillis(5, fast = true))
    }
}
