import Foundation

struct BlockInsertionResult: Equatable {
    let blocks: [NoteBlock]
    let focusBlockId: String?
}

struct TextBetweenResult: Equatable {
    let blocks: [NoteBlock]
    let textBlockId: String
}

struct MarkdownApplyResult: Equatable {
    let blocks: [NoteBlock]
    let targetBlockId: String
    let newCursorOffset: Int
}

struct ListExitResult: Equatable {
    let blocks: [NoteBlock]
    let focusBlockId: String
}

/// Pure block-manipulation rules shared by the editor UI and unit tests.
/// Offsets are UTF-16 code-unit offsets so they align directly with `UITextView.selectedRange`.
enum EditorBlocks {
    private static func isEditableStructuredBlock(_ block: NoteBlock) -> Bool {
        block.type == "checklist" || block.type == "bullet" || block.type == "code"
    }

    private static func isBlank(_ text: String?) -> Bool {
        (text ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    private static func stripOneTrailingNewline(_ s: String) -> String {
        if s.hasSuffix("\r\n") { return String(s.dropLast()) }
        if s.hasSuffix("\n") { return String(s.dropLast()) }
        return s
    }

    private static func stripOneLeadingNewline(_ s: String) -> String {
        if s.hasPrefix("\r\n") { return String(s.dropFirst()) }
        if s.hasPrefix("\n") { return String(s.dropFirst()) }
        return s
    }

    private static func splitUTF16(_ text: String, at offset: Int) -> (String, String) {
        let ns = text as NSString
        let clamped = max(0, min(offset, ns.length))
        if let range = Range(NSRange(location: 0, length: clamped), in: text) {
            return (String(text[..<range.upperBound]), String(text[range.upperBound...]))
        }
        return (ns.substring(to: clamped), ns.substring(from: clamped))
    }

    static func insertBlockAtCursor(
        blocks: [NoteBlock],
        activeBlockId: String?,
        cursorOffset: Int,
        newBlock: NoteBlock,
        makeTextBlock: (String) -> NoteBlock = { NoteBlock(type: "text", content: $0) }
    ) -> BlockInsertionResult {
        var result = blocks

        if let activeId = activeBlockId, let idx = result.firstIndex(where: { $0.id == activeId }) {
            let active = result[idx]
            let hasFollowingText = idx + 1 < result.count && result[idx + 1].type == "text"
            let followingTextId = hasFollowingText ? result[idx + 1].id : nil

            if active.type == "text" {
                let content = active.content ?? ""
                let (rawBefore, rawAfter) = splitUTF16(content, at: cursorOffset)
                let before = stripOneTrailingNewline(rawBefore)
                let after = stripOneLeadingNewline(rawAfter)

                if before.isEmpty && after.isEmpty {
                    // Case 1: empty text block — replace in place and ensure trailing text.
                    if hasFollowingText {
                        result.replaceSubrange(idx...idx, with: [newBlock])
                        let focus = isEditableStructuredBlock(newBlock) ? newBlock.id : followingTextId
                        return BlockInsertionResult(blocks: result, focusBlockId: focus)
                    } else {
                        let trailing = makeTextBlock("")
                        result.replaceSubrange(idx...idx, with: [newBlock, trailing])
                        let focus = isEditableStructuredBlock(newBlock) ? newBlock.id : trailing.id
                        return BlockInsertionResult(blocks: result, focusBlockId: focus)
                    }
                } else if before.isEmpty {
                    // Case 2: cursor at start — insert newBlock before the text block.
                    var kept = active
                    kept.content = after
                    result.replaceSubrange(idx...idx, with: [newBlock, kept])
                    let focus = isEditableStructuredBlock(newBlock) ? newBlock.id : kept.id
                    return BlockInsertionResult(blocks: result, focusBlockId: focus)
                } else if after.isEmpty {
                    // Case 3: cursor at end — keep text before, insert newBlock after, ensure trailing text.
                    var kept = active
                    kept.content = before
                    if hasFollowingText {
                        result.replaceSubrange(idx...idx, with: [kept, newBlock])
                        let focus = isEditableStructuredBlock(newBlock) ? newBlock.id : followingTextId
                        return BlockInsertionResult(blocks: result, focusBlockId: focus)
                    } else {
                        let trailing = makeTextBlock("")
                        result.replaceSubrange(idx...idx, with: [kept, newBlock, trailing])
                        let focus = isEditableStructuredBlock(newBlock) ? newBlock.id : trailing.id
                        return BlockInsertionResult(blocks: result, focusBlockId: focus)
                    }
                } else {
                    // Case 4: cursor in middle — split text around newBlock.
                    var top = active
                    top.content = before
                    let bottom = makeTextBlock(after)
                    result.replaceSubrange(idx...idx, with: [top, newBlock, bottom])
                    let focus = isEditableStructuredBlock(newBlock) ? newBlock.id : bottom.id
                    return BlockInsertionResult(blocks: result, focusBlockId: focus)
                }
            } else {
                // Non-text block focused — insert immediately after it.
                let insertPos = idx + 1
                if insertPos == result.count {
                    let trailing = makeTextBlock("")
                    result.insert(contentsOf: [newBlock, trailing], at: insertPos)
                    let focus = isEditableStructuredBlock(newBlock) ? newBlock.id : trailing.id
                    return BlockInsertionResult(blocks: result, focusBlockId: focus)
                } else {
                    result.insert(newBlock, at: insertPos)
                    let focus: String? = isEditableStructuredBlock(newBlock) ? newBlock.id : followingTextId
                    return BlockInsertionResult(blocks: result, focusBlockId: focus)
                }
            }
        }

        // No block focused (or active block not found).
        let trailing = makeTextBlock("")
        if let last = result.last, last.type == "text", isBlank(last.content) {
            result.removeLast()
        }
        result.append(newBlock)
        result.append(trailing)
        let focus = isEditableStructuredBlock(newBlock) ? newBlock.id : trailing.id
        return BlockInsertionResult(blocks: result, focusBlockId: focus)
    }

    static func ensureTextBetween(
        blocks: [NoteBlock],
        afterIndex: Int,
        makeTextBlock: (String) -> NoteBlock = { NoteBlock(type: "text", content: $0) }
    ) -> TextBetweenResult {
        let insertIndex = max(0, min(afterIndex + 1, blocks.count))
        if insertIndex < blocks.count && blocks[insertIndex].type == "text" {
            return TextBetweenResult(blocks: blocks, textBlockId: blocks[insertIndex].id)
        }
        var updated = blocks
        let textBlock = makeTextBlock("")
        updated.insert(textBlock, at: insertIndex)
        return TextBetweenResult(blocks: updated, textBlockId: textBlock.id)
    }

    static func applyMarkdownAtCursor(
        blocks: [NoteBlock],
        activeBlockId: String?,
        selectionStart: Int,
        selectionEnd: Int,
        prefix: String,
        suffix: String = "",
        makeTextBlock: (String) -> NoteBlock = { NoteBlock(type: "text", content: $0) }
    ) -> MarkdownApplyResult {
        var result = blocks
        let targetIndex: Int
        var start: Int
        var end: Int

        if let activeId = activeBlockId,
           let idx = result.firstIndex(where: { $0.id == activeId && $0.type == "text" }) {
            targetIndex = idx
            start = min(selectionStart, selectionEnd)
            end = max(selectionStart, selectionEnd)
        } else if let idx = result.lastIndex(where: { $0.type == "text" }) {
            targetIndex = idx
            let len = ((result[idx].content ?? "") as NSString).length
            start = len
            end = len
        } else {
            let created = makeTextBlock("")
            if let activeId = activeBlockId, let idx = result.firstIndex(where: { $0.id == activeId }) {
                result.insert(created, at: idx + 1)
                targetIndex = idx + 1
            } else {
                result.append(created)
                targetIndex = result.count - 1
            }
            start = 0
            end = 0
        }

        let content = result[targetIndex].content ?? ""
        let ns = content as NSString
        start = max(0, min(start, ns.length))
        end = max(start, min(end, ns.length))

        let before = ns.substring(to: start)
        let selected = ns.substring(with: NSRange(location: start, length: end - start))
        let after = ns.substring(from: end)

        let isLinePrefix = suffix.isEmpty && (prefix == "## " || prefix == "> ")
        let effectivePrefix: String
        if isLinePrefix && !before.isEmpty && !before.hasSuffix("\n") {
            effectivePrefix = "\n" + prefix
        } else {
            effectivePrefix = prefix
        }

        let newContent = before + effectivePrefix + selected + suffix + after
        result[targetIndex].content = newContent

        let newOffset: Int
        if selected.isEmpty {
            newOffset = (before as NSString).length + (effectivePrefix as NSString).length
        } else {
            newOffset = (before as NSString).length
                + (effectivePrefix as NSString).length
                + (selected as NSString).length
                + (suffix as NSString).length
        }

        return MarkdownApplyResult(
            blocks: result,
            targetBlockId: result[targetIndex].id,
            newCursorOffset: newOffset
        )
    }

    /// Exits a checklist or bullet block when pressing Return on an empty last item.
    static func exitListBlock(
        blocks: [NoteBlock],
        blockId: String,
        emptyItemId: String,
        makeTextBlock: (String) -> NoteBlock = { NoteBlock(type: "text", content: $0) }
    ) -> ListExitResult? {
        guard let idx = blocks.firstIndex(where: { $0.id == blockId }) else { return nil }
        var updated = blocks
        var block = updated[idx]

        switch block.type {
        case "checklist":
            var items = block.items ?? []
            guard items.last?.id == emptyItemId, isBlank(items.last?.text) else { return nil }
            items.removeLast()
            if items.isEmpty {
                updated.remove(at: idx)
                let ensured = ensureTextBetween(blocks: updated, afterIndex: idx - 1, makeTextBlock: makeTextBlock)
                return ListExitResult(blocks: ensured.blocks, focusBlockId: ensured.textBlockId)
            } else {
                block.items = items
                updated[idx] = block
                let ensured = ensureTextBetween(blocks: updated, afterIndex: idx, makeTextBlock: makeTextBlock)
                return ListExitResult(blocks: ensured.blocks, focusBlockId: ensured.textBlockId)
            }
        case "bullet":
            var items = block.bulletItems ?? []
            guard items.last?.id == emptyItemId, isBlank(items.last?.text) else { return nil }
            items.removeLast()
            if items.isEmpty {
                updated.remove(at: idx)
                let ensured = ensureTextBetween(blocks: updated, afterIndex: idx - 1, makeTextBlock: makeTextBlock)
                return ListExitResult(blocks: ensured.blocks, focusBlockId: ensured.textBlockId)
            } else {
                block.bulletItems = items
                updated[idx] = block
                let ensured = ensureTextBetween(blocks: updated, afterIndex: idx, makeTextBlock: makeTextBlock)
                return ListExitResult(blocks: ensured.blocks, focusBlockId: ensured.textBlockId)
            }
        default:
            return nil
        }
    }

    static func blockNeedsRemovalConfirmation(_ block: NoteBlock) -> Bool {
        removalConfirmationCopy(block) != nil
    }

    static func removalConfirmationCopy(_ block: NoteBlock) -> (title: String, message: String)? {
        switch block.type {
        case "photo":
            return (
                title: "Remove photo?",
                message: "This photo will be removed from the note."
            )
        case "file":
            let name = (block.filename ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            let displayName = name.isEmpty ? "this attachment" : name
            return (
                title: "Remove attachment?",
                message: "Remove \"\(displayName)\" from this note?"
            )
        case "checklist":
            let hasContent = (block.items ?? []).contains { !isBlank($0.text) }
            guard hasContent else { return nil }
            return (
                title: "Remove Checklist?",
                message: "This block's content will be removed from the note."
            )
        case "bullet":
            let hasContent = (block.bulletItems ?? []).contains { !isBlank($0.text) }
            guard hasContent else { return nil }
            return (
                title: "Remove Bullet list?",
                message: "This block's content will be removed from the note."
            )
        case "code":
            guard !isBlank(block.code) else { return nil }
            return (
                title: "Remove Code block?",
                message: "This block's content will be removed from the note."
            )
        default:
            return nil
        }
    }
}
