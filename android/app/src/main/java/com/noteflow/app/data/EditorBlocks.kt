package com.noteflow.app.data

import java.util.UUID

data class InsertionAnchor(
    val blockId: String? = null,
    val cursorOffset: Int? = null
)

data class BlockInsertionResult(
    val blocks: List<NoteBlock>,
    val focusTarget: String
)

data class TextSlotResult(
    val blocks: List<NoteBlock>,
    val textBlockId: String
)

data class MarkdownApplyResult(
    val blocks: List<NoteBlock>,
    val targetBlockId: String,
    val newCursorOffset: Int
)

object EditorBlocks {
    fun newTextBlock(content: String = "", id: String = UUID.randomUUID().toString()): NoteBlock =
        NoteBlock(id = id, type = "text", content = content)

    fun blockNeedsRemoveConfirmation(block: NoteBlock): Boolean = when (block.type) {
        "photo", "file" -> true
        "checklist" -> block.items.orEmpty().any { it.text.isNotBlank() }
        "bullet" -> {
            val items = block.bulletItems ?: block.items?.map { BulletItem(it.id, it.text) }.orEmpty()
            items.any { it.text.isNotBlank() }
        }
        "code" -> !block.code.isNullOrBlank()
        else -> false
    }

    private fun isEditableNonText(type: String): Boolean =
        type == "checklist" || type == "bullet" || type == "code"

    fun insertBlockAtCursor(
        blocks: List<NoteBlock>,
        activeBlockId: String?,
        cursorOffset: Int?,
        newBlock: NoteBlock,
        makeTextBlock: (String) -> NoteBlock = { content -> newTextBlock(content) }
    ): BlockInsertionResult {
        val idx = activeBlockId?.let { id -> blocks.indexOfFirst { it.id == id } } ?: -1

        if (idx >= 0 && blocks[idx].type == "text") {
            val active = blocks[idx]
            val content = active.content.orEmpty()
            val offset = (cursorOffset ?: content.length).coerceIn(0, content.length)
            val rawBefore = content.substring(0, offset)
            val rawAfter = content.substring(offset)
            val before = if (rawBefore.endsWith("\n")) rawBefore.dropLast(1) else rawBefore
            val after = if (rawAfter.startsWith("\n")) rawAfter.drop(1) else rawAfter

            val head = blocks.subList(0, idx)
            val tail = blocks.subList(idx + 1, blocks.size)
            val nextIsText = tail.firstOrNull()?.type == "text"

            return when {
                before.isEmpty() && after.isEmpty() -> {
                    val trailing = if (nextIsText) tail.first() else makeTextBlock("")
                    val inserted = if (nextIsText) listOf(newBlock) else listOf(newBlock, trailing)
                    val focus = if (isEditableNonText(newBlock.type)) newBlock.id else trailing.id
                    BlockInsertionResult(head + inserted + tail, focus)
                }

                before.isEmpty() -> {
                    val updatedAfter = active.copy(content = after)
                    val focus = if (isEditableNonText(newBlock.type)) newBlock.id else updatedAfter.id
                    BlockInsertionResult(head + listOf(newBlock, updatedAfter) + tail, focus)
                }

                after.isEmpty() -> {
                    val updatedBefore = active.copy(content = before)
                    val trailing = if (nextIsText) tail.first() else makeTextBlock("")
                    val inserted = if (nextIsText) listOf(updatedBefore, newBlock) else listOf(updatedBefore, newBlock, trailing)
                    val focus = if (isEditableNonText(newBlock.type)) newBlock.id else trailing.id
                    BlockInsertionResult(head + inserted + tail, focus)
                }

                else -> {
                    val updatedBefore = active.copy(content = before)
                    val afterBlock = makeTextBlock(after)
                    val focus = if (isEditableNonText(newBlock.type)) newBlock.id else afterBlock.id
                    BlockInsertionResult(head + listOf(updatedBefore, newBlock, afterBlock) + tail, focus)
                }
            }
        }

        if (idx >= 0) {
            val head = blocks.subList(0, idx + 1)
            val tail = blocks.subList(idx + 1, blocks.size)
            val nextBlock = tail.firstOrNull()
            return if (nextBlock == null) {
                val trailing = makeTextBlock("")
                val focus = if (isEditableNonText(newBlock.type)) newBlock.id else trailing.id
                BlockInsertionResult(head + listOf(newBlock, trailing), focus)
            } else {
                val focus = when {
                    isEditableNonText(newBlock.type) -> newBlock.id
                    nextBlock.type == "text" -> nextBlock.id
                    else -> newBlock.id
                }
                BlockInsertionResult(head + listOf(newBlock) + tail, focus)
            }
        }

        val trailing = makeTextBlock("")
        val focus = if (isEditableNonText(newBlock.type)) newBlock.id else trailing.id
        val last = blocks.lastOrNull()
        val updated = if (last != null && last.type == "text" && last.content.isNullOrEmpty()) {
            blocks.dropLast(1) + listOf(newBlock, trailing)
        } else {
            blocks + listOf(newBlock, trailing)
        }
        return BlockInsertionResult(updated, focus)
    }

    fun ensureTextBetween(
        blocks: List<NoteBlock>,
        afterIndex: Int,
        makeTextBlock: () -> NoteBlock = { newTextBlock("") }
    ): TextSlotResult {
        val insertAt = (afterIndex + 1).coerceIn(0, blocks.size)
        if (insertAt < blocks.size && blocks[insertAt].type == "text") {
            return TextSlotResult(blocks, blocks[insertAt].id)
        }
        if (afterIndex in blocks.indices && blocks[afterIndex].type == "text") {
            return TextSlotResult(blocks, blocks[afterIndex].id)
        }
        val textBlock = makeTextBlock()
        val updated = blocks.toMutableList().apply { add(insertAt, textBlock) }
        return TextSlotResult(updated, textBlock.id)
    }

    fun applyMarkdownAtCursor(
        blocks: List<NoteBlock>,
        activeBlockId: String?,
        selectionStart: Int?,
        selectionEnd: Int?,
        prefix: String,
        suffix: String = "",
        makeTextBlock: (String) -> NoteBlock = { content -> newTextBlock(content) }
    ): MarkdownApplyResult {
        val activeIdx = activeBlockId?.let { id -> blocks.indexOfFirst { it.id == id && it.type == "text" } } ?: -1
        if (activeIdx >= 0) {
            val target = blocks[activeIdx]
            val content = target.content.orEmpty()
            val rawStart = (selectionStart ?: content.length).coerceIn(0, content.length)
            val rawEnd = (selectionEnd ?: rawStart).coerceIn(0, content.length)
            val start = minOf(rawStart, rawEnd)
            val end = maxOf(rawStart, rawEnd)
            val (nextContent, nextCursor) = wrapText(content, start, end, prefix, suffix)
            val updated = blocks.mapIndexed { i, b -> if (i == activeIdx) b.copy(content = nextContent) else b }
            return MarkdownApplyResult(updated, target.id, nextCursor)
        }

        val lastTextIdx = blocks.indexOfLast { it.type == "text" }
        if (lastTextIdx >= 0) {
            val target = blocks[lastTextIdx]
            val content = target.content.orEmpty()
            val (nextContent, nextCursor) = wrapText(content, content.length, content.length, prefix, suffix)
            val updated = blocks.mapIndexed { i, b -> if (i == lastTextIdx) b.copy(content = nextContent) else b }
            return MarkdownApplyResult(updated, target.id, nextCursor)
        }

        val (nextContent, nextCursor) = wrapText("", 0, 0, prefix, suffix)
        val created = makeTextBlock(nextContent)
        return MarkdownApplyResult(blocks + created, created.id, nextCursor)
    }

    private fun wrapText(content: String, start: Int, end: Int, prefix: String, suffix: String): Pair<String, Int> {
        val before = content.substring(0, start)
        val after = content.substring(end)
        return if (start < end) {
            val selected = content.substring(start, end)
            val next = before + prefix + selected + suffix + after
            next to (start + prefix.length + selected.length + suffix.length)
        } else {
            val next = before + prefix + suffix + after
            next to (start + prefix.length)
        }
    }
}
