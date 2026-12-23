package com.noteflow.app.data

/** One page of the photo viewer. */
data class ViewerPhoto(
    val id: String,
    val url: String,
    val caption: String?
)

/** Every photo block that has a file, in block order, with its URL resolved against the server. */
fun photoViewerItems(blocks: List<NoteBlock>, resolveUrl: (String?) -> String): List<ViewerPhoto> =
    blocks
        .filter { it.type == "photo" && !it.url.isNullOrBlank() }
        .map { block ->
            ViewerPhoto(
                id = block.id,
                url = resolveUrl(block.url),
                caption = block.caption?.trim()?.takeIf { it.isNotEmpty() }
            )
        }

/** Page to open for a tapped photo block (falls back to the first photo). */
fun photoViewerStartIndex(photos: List<ViewerPhoto>, blockId: String): Int =
    photos.indexOfFirst { it.id == blockId }.coerceAtLeast(0)
