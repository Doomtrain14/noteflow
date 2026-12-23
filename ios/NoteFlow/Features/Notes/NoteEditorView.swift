import PhotosUI
import SwiftUI
import UIKit
import UniformTypeIdentifiers

private let codeLanguages = ["plaintext", "typescript", "javascript", "python", "swift", "kotlin", "go", "sql", "bash", "json", "html", "css"]

/// Stores live cursor/selection offsets without forcing SwiftUI view re-renders on every keystroke.
private final class EditorSelectionTracker {
    var activeBlockId: String?
    var selectionStart: Int = 0
    var selectionEnd: Int = 0
    private var capturedAnchor: (blockId: String?, cursorOffset: Int)?

    func setActiveText(blockId: String, start: Int, end: Int) {
        activeBlockId = blockId
        selectionStart = start
        selectionEnd = end
    }

    func setActiveNonText(blockId: String) {
        activeBlockId = blockId
        selectionStart = 0
        selectionEnd = 0
    }

    func captureAnchor() {
        capturedAnchor = (activeBlockId, selectionStart)
    }

    func consumeAnchor() -> (blockId: String?, cursorOffset: Int) {
        let result = capturedAnchor ?? (activeBlockId, selectionStart)
        capturedAnchor = nil
        return result
    }
}

final class NFBlockTextView: UITextView {
    var wantsFocusOnAttach = false
    var pendingAttachCursorOffset: Int?
    var onAttachFocused: (() -> Void)?

    override func layoutSubviews() {
        super.layoutSubviews()
        if bounds.width > 0 && abs(textContainer.size.width - bounds.width) > 0.5 {
            textContainer.size = CGSize(width: bounds.width, height: .greatestFiniteMagnitude)
        }
    }

    override func didMoveToWindow() {
        super.didMoveToWindow()
        guard window != nil, wantsFocusOnAttach else { return }
        wantsFocusOnAttach = false
        let offset = pendingAttachCursorOffset
        pendingAttachCursorOffset = nil
        let callback = onAttachFocused
        onAttachFocused = nil
        DispatchQueue.main.async { [weak self] in
            guard let self, self.window != nil else { return }
            if !self.isFirstResponder {
                self.becomeFirstResponder()
            }
            if let offset {
                let clamped = max(0, min(offset, (self.text as NSString).length))
                self.selectedRange = NSRange(location: clamped, length: 0)
            }
            callback?()
        }
    }
}

/// Auto-sizing UITextView for inline text blocks: starts at 1 line (~26 pt), grows naturally with wrapped text,
/// and reports exact UTF-16 selection offsets for cursor-aware inline block and Markdown insertion.
struct NFTextBlockEditor: UIViewRepresentable {
    let blockId: String
    @Binding var text: String
    let placeholder: String
    let accentColor: UIColor
    let accessibilityId: String
    let shouldFocus: Bool
    let pendingCursorOffset: Int?
    let onFocusChange: (Bool) -> Void
    let onSelectionUpdate: (String, Int, Int) -> Void
    let onConsumedFocus: () -> Void
    let onConsumedCursor: () -> Void

    private static let inkColor = UIColor { tc in
        tc.userInterfaceStyle == .dark
            ? UIColor(red: 0xDC / 255.0, green: 0xDF / 255.0, blue: 0xE4 / 255.0, alpha: 1.0)
            : UIColor(red: 0x0F / 255.0, green: 0x13 / 255.0, blue: 0x1A / 255.0, alpha: 1.0)
    }

    func makeCoordinator() -> Coordinator {
        Coordinator(self)
    }

    func makeUIView(context: Context) -> NFBlockTextView {
        let tv = NFBlockTextView()
        tv.delegate = context.coordinator
        tv.isScrollEnabled = false
        tv.isEditable = true
        tv.isSelectable = true
        tv.allowsEditingTextAttributes = false
        tv.backgroundColor = .clear
        tv.textContainerInset = UIEdgeInsets(top: 2, left: 0, bottom: 2, right: 0)
        tv.textContainer.lineFragmentPadding = 0
        tv.font = UIFont.noteflow(16)
        tv.textColor = Self.inkColor
        tv.tintColor = accentColor
        tv.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)
        tv.setContentHuggingPriority(.required, for: .vertical)
        tv.text = text
        tv.accessibilityIdentifier = accessibilityId
        tv.accessibilityLabel = placeholder.isEmpty ? "Note text" : placeholder
        return tv
    }

    func updateUIView(_ uiView: NFBlockTextView, context: Context) {
        context.coordinator.parent = self
        uiView.tintColor = accentColor
        uiView.accessibilityIdentifier = accessibilityId

        if !context.coordinator.isUpdatingFromUIKit && uiView.text != text {
            uiView.text = text
            uiView.invalidateIntrinsicContentSize()
        }

        let targetOffset = pendingCursorOffset
        let consumedCursor = onConsumedCursor
        let consumedFocus = onConsumedFocus
        if shouldFocus {
            if uiView.window != nil {
                DispatchQueue.main.async {
                    if uiView.window != nil && !uiView.isFirstResponder {
                        uiView.becomeFirstResponder()
                    }
                    if let offset = targetOffset {
                        let clamped = max(0, min(offset, (uiView.text as NSString).length))
                        uiView.selectedRange = NSRange(location: clamped, length: 0)
                        consumedCursor()
                    }
                    consumedFocus()
                }
            } else {
                uiView.wantsFocusOnAttach = true
                uiView.pendingAttachCursorOffset = targetOffset
                uiView.onAttachFocused = {
                    if targetOffset != nil { consumedCursor() }
                    consumedFocus()
                }
            }
        } else if let offset = targetOffset {
            let clamped = max(0, min(offset, (uiView.text as NSString).length))
            let range = NSRange(location: clamped, length: 0)
            if uiView.selectedRange != range {
                uiView.selectedRange = range
            }
            DispatchQueue.main.async {
                consumedCursor()
            }
        }
    }

    func sizeThatFits(_ proposal: ProposedViewSize, uiView: NFBlockTextView, context: Context) -> CGSize? {
        if !context.coordinator.isUpdatingFromUIKit && uiView.text != text {
            uiView.text = text
        }
        guard let proposedWidth = proposal.width, proposedWidth.isFinite, proposedWidth > 0 else {
            return nil
        }
        if abs(uiView.textContainer.size.width - proposedWidth) > 0.5 {
            uiView.textContainer.size = CGSize(width: proposedWidth, height: .greatestFiniteMagnitude)
        }
        let fitting = uiView.sizeThatFits(CGSize(width: proposedWidth, height: .greatestFiniteMagnitude))
        let font = uiView.font ?? UIFont.noteflow(16)
        let sample = text.isEmpty ? " " : (text.hasSuffix("\n") ? text + " " : text)
        let measured = (sample as NSString).boundingRect(
            with: CGSize(width: proposedWidth, height: .greatestFiniteMagnitude),
            options: [.usesLineFragmentOrigin, .usesFontLeading],
            attributes: [.font: font],
            context: nil
        )
        let insetV = uiView.textContainerInset.top + uiView.textContainerInset.bottom
        let height = max(26, ceil(max(fitting.height, measured.height + insetV + 2)))
        return CGSize(width: proposedWidth, height: height)
    }

    final class Coordinator: NSObject, UITextViewDelegate {
        var parent: NFTextBlockEditor
        var isUpdatingFromUIKit = false

        init(_ parent: NFTextBlockEditor) {
            self.parent = parent
        }

        func textViewDidBeginEditing(_ textView: UITextView) {
            let r = textView.selectedRange
            parent.onSelectionUpdate(parent.blockId, r.location, r.location + r.length)
            DispatchQueue.main.async {
                self.parent.onFocusChange(true)
            }
        }

        func textViewDidEndEditing(_ textView: UITextView) {
            DispatchQueue.main.async {
                self.parent.onFocusChange(false)
            }
        }

        func textViewDidChangeSelection(_ textView: UITextView) {
            guard textView.isFirstResponder else { return }
            let r = textView.selectedRange
            parent.onSelectionUpdate(parent.blockId, r.location, r.location + r.length)
        }

        func textViewDidChange(_ textView: UITextView) {
            isUpdatingFromUIKit = true
            parent.text = textView.text
            let r = textView.selectedRange
            parent.onSelectionUpdate(parent.blockId, r.location, r.location + r.length)
            isUpdatingFromUIKit = false
            textView.invalidateIntrinsicContentSize()
        }
    }
}

/// Note editor. On phones it is pushed on the tab's NavigationStack (native back button and
/// toolbar); on iPad it fills the split view's detail column.
struct NoteEditorView: View {
    private enum EditorField: Hashable {
        case title
        case tag
        case checklistItem(blockId: String, itemId: String)
        case bulletItem(blockId: String, itemId: String)
        case code(blockId: String)
        case caption(blockId: String)
    }

    private struct PendingBlockRemoval: Identifiable {
        let id: String
        let title: String
        let message: String
    }

    let noteId: String
    @ObservedObject var vm: NoteFlowViewModel
    let isTablet: Bool
    var onClose: () -> Void
    var onRequestUnlock: () -> Void
    var onRequestPinSetup: (@escaping () -> Void) -> Void

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.nfAccent) private var accent
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @State private var tagInput = ""
    @State private var showColors = false
    @State private var selectedPhotoItem: PhotosPickerItem?
    @State private var showFileImporter = false
    @State private var viewerRequest: NFViewerRequest?

    @State private var confirmTrashNote = false
    @State private var pendingBlockRemoval: PendingBlockRemoval?

    @State private var selection = EditorSelectionTracker()
    @State private var focusedTextBlockId: String?
    @State private var focusTextBlockId: String?
    @State private var pendingCursor: (blockId: String, offset: Int)?
    @FocusState private var focusedField: EditorField?

    private var note: Note? { vm.notes.first { $0.id == noteId } }
    private var isAnyInputFocused: Bool { focusedField != nil || focusedTextBlockId != nil }

    var body: some View {
        Group {
            if let current = note, current.deletedAt == nil {
                if current.isLocked && !vm.pinUnlocked {
                    lockedView(current)
                } else {
                    editor(current)
                }
            } else {
                missingView
            }
        }
        .navigationTitle("")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(isTablet ? Visibility.automatic : Visibility.hidden, for: .tabBar)
        .fullScreenCover(item: $viewerRequest) { request in
            NFPhotoViewer(photos: request.photos, initialIndex: request.index, accent: accent) {
                var instant = Transaction()
                instant.disablesAnimations = true
                withTransaction(instant) { viewerRequest = nil }
            }
        }
        .onChange(of: focusedField) { _, field in
            switch field {
            case .checklistItem(let bid, _), .bulletItem(let bid, _), .code(let bid), .caption(let bid):
                selection.setActiveNonText(blockId: bid)
            default:
                break
            }
        }
    }

    private func dismissEditorKeyboard() {
        focusedField = nil
        focusTextBlockId = nil
        focusedTextBlockId = nil
        NFKeyboard.dismiss()
    }

    // MARK: Photo viewer

    private func openViewer(_ blockId: String) {
        guard let current = note else { return }
        let photos = NFPhotoViewerModel.photos(in: current.blocks, resolve: vm.api.resolveFileURL)
        guard !photos.isEmpty else { return }
        NoteFlowHaptics.tap()
        let request = NFViewerRequest(photos: photos, index: NFPhotoViewerModel.index(of: blockId, in: photos))
        // The viewer runs its own open animation instead of the cover's slide-up.
        var instant = Transaction()
        instant.disablesAnimations = true
        withTransaction(instant) { viewerRequest = request }
    }

    // MARK: Mutations (always applied to the latest copy of the note)

    private func mutate(_ debounce: Bool = true, _ change: (inout Note) -> Void) {
        guard var copy = note else { return }
        change(&copy)
        guard copy != note else { return }
        vm.updateNote(copy, debounce: debounce)
    }

    private func mutateBlock(_ id: String, debounce: Bool = true, _ change: (inout NoteBlock) -> Void) {
        mutate(debounce) { n in
            if let idx = n.blocks.firstIndex(where: { $0.id == id }) {
                change(&n.blocks[idx])
            }
        }
    }

    private func requestRemoveBlock(_ block: NoteBlock) {
        if let copy = EditorBlocks.removalConfirmationCopy(block) {
            NoteFlowHaptics.tick()
            pendingBlockRemoval = PendingBlockRemoval(id: block.id, title: copy.title, message: copy.message)
        } else {
            removeBlock(block.id)
        }
    }

    private func removeBlock(_ id: String) {
        NoteFlowHaptics.tap()
        if selection.activeBlockId == id {
            selection.activeBlockId = nil
        }
        mutate(false) { $0.blocks.removeAll { $0.id == id } }
    }

    private func applyMarkdown(prefix: String, suffix: String = "") {
        var applied: MarkdownApplyResult?
        mutate(false) { n in
            let res = EditorBlocks.applyMarkdownAtCursor(
                blocks: n.blocks,
                activeBlockId: selection.activeBlockId,
                selectionStart: selection.selectionStart,
                selectionEnd: selection.selectionEnd,
                prefix: prefix,
                suffix: suffix
            )
            n.blocks = res.blocks
            applied = res
        }
        if let applied {
            selection.setActiveText(blockId: applied.targetBlockId, start: applied.newCursorOffset, end: applied.newCursorOffset)
            focusedField = nil
            pendingCursor = (applied.targetBlockId, applied.newCursorOffset)
            focusTextBlockId = applied.targetBlockId
        }
    }

    private func insertBlock(_ block: NoteBlock) {
        var inserted: BlockInsertionResult?
        mutate(false) { n in
            let res = EditorBlocks.insertBlockAtCursor(
                blocks: n.blocks,
                activeBlockId: selection.activeBlockId,
                cursorOffset: selection.selectionStart,
                newBlock: block
            )
            n.blocks = res.blocks
            inserted = res
        }
        guard let inserted, let targetId = inserted.focusBlockId else { return }
        focusInsertedTarget(targetId: targetId, insertedBlock: block)
    }

    private func focusInsertedTarget(targetId: String, insertedBlock: NoteBlock) {
        if targetId == insertedBlock.id {
            selection.setActiveNonText(blockId: targetId)
            focusTextBlockId = nil
            switch insertedBlock.type {
            case "checklist":
                if let firstId = insertedBlock.items?.first?.id {
                    focusedField = .checklistItem(blockId: targetId, itemId: firstId)
                }
            case "bullet":
                if let firstId = insertedBlock.bulletItems?.first?.id {
                    focusedField = .bulletItem(blockId: targetId, itemId: firstId)
                }
            case "code":
                focusedField = .code(blockId: targetId)
            default:
                break
            }
        } else {
            selection.setActiveText(blockId: targetId, start: 0, end: 0)
            focusedField = nil
            focusTextBlockId = targetId
        }
    }

    private func insertTextAt(afterIndex: Int) {
        NoteFlowHaptics.tick()
        var targetId: String?
        mutate(false) { n in
            let res = EditorBlocks.ensureTextBetween(blocks: n.blocks, afterIndex: afterIndex)
            n.blocks = res.blocks
            targetId = res.textBlockId
        }
        if let targetId {
            selection.setActiveText(blockId: targetId, start: 0, end: 0)
            focusedField = nil
            focusTextBlockId = targetId
        }
    }

    private func addTag() {
        let clean = tagInput.trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "#", with: "")
        tagInput = ""
        guard !clean.isEmpty else { return }
        mutate(false) { n in
            if !n.tags.contains(clean) { n.tags.append(clean) }
        }
    }

    private func toggleLock(_ current: Note) {
        NoteFlowHaptics.tick()
        if !current.isLocked && !vm.hasPinCode {
            onRequestPinSetup {
                mutate(false) { $0.isLocked = true }
            }
        } else {
            mutate(false) { $0.isLocked.toggle() }
        }
    }

    private func unlockWithBiometrics() {
        Task { await vm.unlockWithBiometrics() }
    }

    private func newId() -> String { UUID().uuidString.lowercased() }

    // MARK: Screens

    private var missingView: some View {
        VStack {
            Spacer()
            NFEmptyState(systemImage: "note.text", tint: accent, title: "Note unavailable", message: "This note was moved to trash or deleted on another device.")
                .padding(24)
            Spacer()
            Spacer()
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(NoteFlowColors.bgCanvas.ignoresSafeArea())
    }

    private func lockedView(_ current: Note) -> some View {
        VStack {
            Spacer()
            NFEmptyState(
                systemImage: "lock.fill",
                tint: NoteFlowColors.vaultViolet,
                title: current.title.isEmpty ? "Locked note" : current.title,
                message: "Enter your Vault PIN or use Face ID to view this note.",
                actionTitle: "Unlock note",
                action: onRequestUnlock,
                secondaryTitle: vm.biometricEnabled ? "Face ID" : nil,
                secondaryImage: "faceid",
                secondaryAction: vm.biometricEnabled ? unlockWithBiometrics : nil
            )
            .padding(24)
            Spacer()
            Spacer()
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(NoteFlowColors.bgCanvas.ignoresSafeArea())
    }

    private func editor(_ current: Note) -> some View {
        let tint = NoteFlowColors.noteTint(current.color, dark: colorScheme == .dark)
        let titleBinding = Binding<String>(
            get: { note?.title ?? "" },
            set: { value in mutate { $0.title = value } }
        )
        let photoOrder: [String: Int] = Dictionary(
            NFPhotoViewerModel.photos(in: current.blocks, resolve: vm.api.resolveFileURL).enumerated().map { ($1.id, $0) },
            uniquingKeysWith: { first, _ in first }
        )
        let blockTransition: AnyTransition = reduceMotion
            ? .opacity
            : .opacity.combined(with: .scale(scale: 0.96, anchor: .top))
        let blocks = current.blocks
        return ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                if showColors {
                    colorRow(current)
                        .transition(.move(edge: .top).combined(with: .opacity))
                }

                TextField("", text: titleBinding, prompt: Text("Note title…").foregroundColor(NoteFlowColors.muted))
                    .font(.noteflow(26, weight: .bold))
                    .foregroundStyle(NoteFlowColors.ink)
                    .tint(accent)
                    .focused($focusedField, equals: .title)
                    .submitLabel(.done)
                    .accessibilityIdentifier("noteTitle")

                metaRow(current)

                VStack(alignment: .leading, spacing: 6) {
                    if let first = blocks.first, first.type != "text" {
                        insertTextSlot(afterIndex: -1)
                    }

                    ForEach(Array(blocks.enumerated()), id: \.element.id) { index, block in
                        blockView(block, index: index, totalBlocks: blocks.count, photoOrder: photoOrder)
                            .transition(blockTransition)

                        if block.type != "text",
                           index + 1 < blocks.count,
                           blocks[index + 1].type != "text" {
                            insertTextSlot(afterIndex: index)
                        }
                    }

                    if blocks.isEmpty || blocks.last?.type != "text" {
                        trailingWriteSlot(afterIndex: blocks.count - 1)
                    }
                }
            }
            .padding(.horizontal, 18)
            .padding(.top, 8)
            .padding(.bottom, 32)
            .frame(maxWidth: 760)
            .frame(maxWidth: .infinity)
            .animation(reduceMotion ? NFMotion.quick : .easeOut(duration: 0.2), value: blocks.map(\.id))
            .animation(.spring(response: 0.32, dampingFraction: 0.85), value: showColors)
        }
        .scrollDismissesKeyboard(.interactively)
        .nfDismissKeyboardOnTap()
        .safeAreaInset(edge: .bottom, spacing: 0) {
            formatBar
                .padding(.horizontal, 10)
                .padding(.top, 6)
                .padding(.bottom, 8)
                .nfEntrance(offset: CGSize(width: 0, height: 16), delay: 0.08, animation: NFMotion.snappy)
        }
        .background {
            ZStack {
                NoteFlowColors.bgCanvas
                if current.color != "default" { tint.bg }
            }
            .ignoresSafeArea()
        }
        .toolbar { editorToolbar(current) }
        .alert("Move to Trash?", isPresented: $confirmTrashNote) {
            Button("Cancel", role: .cancel) {}
            Button("Move to Trash", role: .destructive) {
                NoteFlowHaptics.tap()
                dismissEditorKeyboard()
                vm.trashNote(current.id)
                onClose()
            }
        } message: {
            Text("Move \"\(NoteOrganizer.displayTitle(current))\" to Trash? You can restore it from Trash later.")
        }
        .alert(
            pendingBlockRemoval?.title ?? "",
            isPresented: Binding(
                get: { pendingBlockRemoval != nil },
                set: { if !$0 { pendingBlockRemoval = nil } }
            ),
            presenting: pendingBlockRemoval
        ) { item in
            Button("Cancel", role: .cancel) { pendingBlockRemoval = nil }
            Button("Remove", role: .destructive) {
                let id = item.id
                pendingBlockRemoval = nil
                removeBlock(id)
            }
        } message: { item in
            Text(item.message)
        }
        .onChange(of: selectedPhotoItem) { _, item in
            guard let item else { return }
            let anchor = selection.consumeAnchor()
            Task {
                if let data = try? await item.loadTransferable(type: Data.self) {
                    let focusId = await vm.uploadPhoto(
                        to: noteId,
                        filename: "photo-\(Int(Date().timeIntervalSince1970)).jpg",
                        mimeType: "image/jpeg",
                        data: data,
                        activeBlockId: anchor.blockId,
                        cursorOffset: anchor.cursorOffset
                    )
                    if let focusId {
                        selection.setActiveText(blockId: focusId, start: 0, end: 0)
                        focusTextBlockId = focusId
                    }
                }
                selectedPhotoItem = nil
            }
        }
        .fileImporter(isPresented: $showFileImporter, allowedContentTypes: [.data]) { result in
            let anchor = selection.consumeAnchor()
            guard case .success(let url) = result else { return }
            let secured = url.startAccessingSecurityScopedResource()
            defer { if secured { url.stopAccessingSecurityScopedResource() } }
            if let data = try? Data(contentsOf: url) {
                Task {
                    let focusId = await vm.uploadAttachment(
                        to: noteId,
                        filename: url.lastPathComponent,
                        mimeType: "application/octet-stream",
                        data: data,
                        activeBlockId: anchor.blockId,
                        cursorOffset: anchor.cursorOffset
                    )
                    if let focusId {
                        selection.setActiveText(blockId: focusId, start: 0, end: 0)
                        focusTextBlockId = focusId
                    }
                }
            }
        }
    }

    // MARK: Toolbar

    private func statusInfo() -> (text: String, icon: String, tint: Color?) {
        if vm.isSyncing { return ("Saving…", "arrow.triangle.2.circlepath", nil) }
        if vm.isOffline {
            let text = vm.pendingOpsCount > 0 ? "Offline · \(vm.pendingOpsCount)" : "Offline"
            return (text, "icloud.slash", NoteFlowColors.warningAmber)
        }
        return ("Saved", "checkmark.icloud", nil)
    }

    @ToolbarContentBuilder
    private func editorToolbar(_ current: Note) -> some ToolbarContent {
        ToolbarItem(placement: .principal) {
            let status = statusInfo()
            ZStack {
                NFChip(text: status.text, systemImage: status.icon, tint: status.tint)
                    .id(status.text)
                    .transition(.opacity)
            }
            .animation(NFMotion.quick, value: status.text)
            .accessibilityElement(children: .combine)
            .accessibilityIdentifier("saveStatus")
        }
        ToolbarItemGroup(placement: .topBarTrailing) {
            Button {
                NoteFlowHaptics.tick()
                mutate(false) { $0.isPinned.toggle() }
            } label: {
                Image(systemName: current.isPinned ? "pin.fill" : "pin")
            }
            .accessibilityLabel(current.isPinned ? "Unpin" : "Pin")

            Button {
                toggleLock(current)
            } label: {
                Image(systemName: current.isLocked ? "lock.fill" : "lock.open")
            }
            .accessibilityLabel(current.isLocked ? "Unlock note" : "Lock note")

            Button {
                NoteFlowHaptics.tick()
                withAnimation(.spring(response: 0.32, dampingFraction: 0.85)) { showColors.toggle() }
            } label: {
                Image(systemName: showColors ? "paintpalette.fill" : "paintpalette")
            }
            .accessibilityLabel("Note color")

            Button(role: .destructive) {
                NoteFlowHaptics.tick()
                confirmTrashNote = true
            } label: {
                Image(systemName: "trash")
            }
            .accessibilityLabel("Move to trash")
            .accessibilityIdentifier("trashNoteButton")
        }
    }

    // MARK: Format bar

    private var formatBar: some View {
        HStack(spacing: 6) {
            ViewThatFits(in: .horizontal) {
                formatBarTools
                ScrollView(.horizontal, showsIndicators: false) {
                    formatBarTools
                        .padding(.horizontal, 2)
                        .padding(.vertical, 4)
                }
                .fixedSize(horizontal: false, vertical: true)
            }
            .frame(maxWidth: .infinity)

            Rectangle()
                .fill(NoteFlowColors.borderStrong)
                .frame(width: 1, height: 22)
                .accessibilityHidden(true)

            hideKeyboardButton
        }
        .frame(maxWidth: .infinity)
        .frame(height: 52)
        .nfKeepKeyboardZone()
    }

    @ViewBuilder
    private var formatBarTools: some View {
        if #available(iOS 26.0, *) {
            GlassEffectContainer(spacing: 6) {
                HStack(spacing: 6) {
                    textTools
                        .padding(.horizontal, 3)
                        .glassEffect(.regular.interactive(), in: Capsule())
                    blockTools
                        .padding(.horizontal, 3)
                        .glassEffect(.regular.interactive(), in: Capsule())
                }
            }
        } else {
            HStack(spacing: 6) {
                textTools
                    .padding(.horizontal, 3)
                    .background(.ultraThinMaterial, in: Capsule())
                    .overlay(Capsule().strokeBorder(NoteFlowColors.borderSubtle, lineWidth: 1))
                    .shadow(color: .black.opacity(0.12), radius: 8, y: 3)
                blockTools
                    .padding(.horizontal, 3)
                    .background(.ultraThinMaterial, in: Capsule())
                    .overlay(Capsule().strokeBorder(NoteFlowColors.borderSubtle, lineWidth: 1))
                    .shadow(color: .black.opacity(0.12), radius: 8, y: 3)
            }
        }
    }

    @ViewBuilder
    private var hideKeyboardButton: some View {
        let button = Button {
            NoteFlowHaptics.tick()
            dismissEditorKeyboard()
        } label: {
            Image(systemName: "keyboard.chevron.compact.down")
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(isAnyInputFocused ? NoteFlowColors.ink : NoteFlowColors.muted)
                .frame(width: 40, height: 42)
                .contentShape(Capsule())
        }
        .buttonStyle(NFPressStyle(scale: 0.88))
        .accessibilityLabel("Hide keyboard")
        .accessibilityIdentifier("hideKeyboard")

        if #available(iOS 26.0, *) {
            button
                .glassEffect(.regular.interactive(), in: Capsule())
        } else {
            button
                .background(.ultraThinMaterial, in: Capsule())
                .overlay(Capsule().strokeBorder(NoteFlowColors.borderSubtle, lineWidth: 1))
                .shadow(color: .black.opacity(0.12), radius: 8, y: 3)
        }
    }

    private var textTools: some View {
        HStack(spacing: 0) {
            toolButton("textformat.size", label: "Heading", id: "toolHeading") { applyMarkdown(prefix: "## ") }
            toolButton("bold", label: "Bold", id: "toolBold") { applyMarkdown(prefix: "**", suffix: "**") }
            toolButton("italic", label: "Italic", id: "toolItalic") { applyMarkdown(prefix: "_", suffix: "_") }
            toolButton("text.quote", label: "Quote", id: "toolQuote") { applyMarkdown(prefix: "> ") }
        }
    }

    private var blockTools: some View {
        HStack(spacing: 0) {
            toolButton("checklist", tint: accent, label: "Add checklist", id: "toolChecklist") {
                insertBlock(NoteBlock(type: "checklist", items: [ChecklistItem(id: newId(), text: "", checked: false)]))
            }
            toolButton("list.bullet", tint: accent, label: "Add bullet list", id: "toolBullet") {
                insertBlock(NoteBlock(type: "bullet", bulletItems: [BulletItem(id: newId(), text: "")]))
            }
            toolButton("chevron.left.forwardslash.chevron.right", tint: accent, label: "Add code block", id: "toolCode") {
                insertBlock(NoteBlock(type: "code", code: "", language: "swift"))
            }
            PhotosPicker(selection: $selectedPhotoItem, matching: .images) {
                Image(systemName: "photo")
                    .font(.system(size: 15.5, weight: .semibold))
                    .foregroundStyle(accent)
                    .frame(width: 31, height: 42)
                    .contentShape(Rectangle())
            }
            .simultaneousGesture(TapGesture().onEnded { selection.captureAnchor() })
            .buttonStyle(NFPressStyle(scale: 0.86))
            .accessibilityLabel("Add photo")
            .accessibilityIdentifier("toolPhoto")
            toolButton("paperclip", tint: accent, label: "Attach file", id: "toolFile") {
                selection.captureAnchor()
                showFileImporter = true
            }
        }
    }

    private func toolButton(_ systemImage: String, tint: Color? = nil, label: String, id: String, action: @escaping () -> Void) -> some View {
        Button {
            NoteFlowHaptics.tick()
            action()
        } label: {
            Image(systemName: systemImage)
                .font(.system(size: 15.5, weight: .semibold))
                .foregroundStyle(tint ?? NoteFlowColors.ink)
                .frame(width: 31, height: 42)
                .contentShape(Rectangle())
        }
        .buttonStyle(NFPressStyle(scale: 0.86))
        .accessibilityLabel(label)
        .accessibilityIdentifier(id)
    }

    // MARK: Meta row

    private func colorRow(_ current: Note) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 12) {
                ForEach(NoteFlowColors.noteColorSwatches, id: \.0) { key, swatch in
                    let active = current.color == key
                    Button {
                        NoteFlowHaptics.tick()
                        mutate(false) { $0.color = key }
                    } label: {
                        Circle()
                            .fill(swatch)
                            .frame(width: 28, height: 28)
                            .overlay {
                                if active {
                                    Image(systemName: "checkmark")
                                        .font(.system(size: 12, weight: .bold))
                                        .foregroundStyle(.white)
                                }
                            }
                            .padding(3)
                            .overlay(Circle().strokeBorder(active ? NoteFlowColors.ink : Color.clear, lineWidth: 2))
                    }
                    .buttonStyle(NFPressStyle(scale: 0.88))
                    .accessibilityLabel(key)
                }
            }
            .padding(10)
        }
        .nfCard()
    }

    private func metaRow(_ current: Note) -> some View {
        let chipShape = RoundedRectangle(cornerRadius: NFRadius.chip, style: .continuous)
        return ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                folderMenu(current)

                ForEach(current.tags, id: \.self) { tag in
                    Button {
                        NoteFlowHaptics.tick()
                        mutate(false) { $0.tags.removeAll { $0 == tag } }
                    } label: {
                        HStack(spacing: 4) {
                            Text("#\(tag)")
                            Image(systemName: "xmark")
                                .font(.system(size: 8.5, weight: .bold))
                        }
                        .font(.noteflow(12.5, weight: .semibold))
                        .foregroundStyle(accent)
                        .padding(.horizontal, 10)
                        .frame(height: 30)
                        .background(accent.opacity(0.14), in: chipShape)
                    }
                    .buttonStyle(NFPressStyle(scale: 0.94))
                    .accessibilityLabel("Remove tag \(tag)")
                }

                HStack(spacing: 5) {
                    Image(systemName: "number")
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundStyle(NoteFlowColors.muted)
                    TextField("", text: $tagInput, prompt: Text("Add tag").foregroundColor(NoteFlowColors.muted))
                        .font(.noteflow(12.5))
                        .foregroundStyle(NoteFlowColors.ink)
                        .tint(accent)
                        .focused($focusedField, equals: .tag)
                        .frame(width: 84)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .submitLabel(.done)
                        .onSubmit(addTag)
                }
                .padding(.horizontal, 10)
                .frame(height: 30)
                .overlay(chipShape.strokeBorder(NoteFlowColors.borderStrong, style: StrokeStyle(lineWidth: 1, dash: [4, 3])))
                .nfKeepKeyboardZone()
            }
            .padding(.vertical, 1)
        }
    }

    private func folderMenu(_ current: Note) -> some View {
        let folderName = vm.sections.first { $0.id == current.sectionId }?.name ?? "Unfiled"
        let chipShape = RoundedRectangle(cornerRadius: NFRadius.chip, style: .continuous)
        let selection = Binding<String>(
            get: { note?.sectionId ?? "" },
            set: { picked in
                let currentValue = note?.sectionId ?? ""
                guard picked != currentValue else { return }
                NoteFlowHaptics.tick()
                mutate(false) { $0.sectionId = picked.isEmpty ? nil : picked }
            }
        )
        return Menu {
            Picker("Move to folder", selection: selection) {
                Label("Unfiled", systemImage: "tray").tag("")
                ForEach(vm.sections) { section in
                    Label(section.name, systemImage: "folder").tag(section.id)
                }
            }
            .pickerStyle(.inline)
        } label: {
            HStack(spacing: 5) {
                Image(systemName: current.sectionId == nil ? "tray.fill" : "folder.fill")
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundStyle(accent)
                Text(folderName)
                    .font(.noteflow(12.5, weight: .semibold))
                    .foregroundStyle(NoteFlowColors.ink)
                Image(systemName: "chevron.up.chevron.down")
                    .font(.system(size: 9, weight: .bold))
                    .foregroundStyle(NoteFlowColors.muted)
            }
            .padding(.horizontal, 10)
            .frame(height: 30)
            .background(NoteFlowColors.bgSurface, in: chipShape)
            .overlay(chipShape.strokeBorder(NoteFlowColors.borderStrong, lineWidth: 1))
        }
        .accessibilityLabel("Folder: \(folderName)")
        .accessibilityIdentifier("folderMenu")
    }

    // MARK: Inline text insertion slots

    private func insertTextSlot(afterIndex: Int) -> some View {
        Button {
            insertTextAt(afterIndex: afterIndex)
        } label: {
            HStack(spacing: 6) {
                Rectangle()
                    .fill(NoteFlowColors.borderSubtle)
                    .frame(height: 1)
                Text("+ Text")
                    .font(.noteflow(11, weight: .medium))
                    .foregroundStyle(NoteFlowColors.muted.opacity(0.72))
                Rectangle()
                    .fill(NoteFlowColors.borderSubtle)
                    .frame(height: 1)
            }
            .frame(maxWidth: .infinity)
            .frame(height: 20)
            .contentShape(Rectangle())
        }
        .buttonStyle(NFPressStyle(scale: 0.98))
        .nfKeepKeyboardZone()
        .accessibilityLabel("Insert text")
        .accessibilityIdentifier("insertTextSlot-\(afterIndex)")
    }

    private func trailingWriteSlot(afterIndex: Int) -> some View {
        Button {
            insertTextAt(afterIndex: afterIndex)
        } label: {
            Text("Tap to write…")
                .font(.noteflow(15))
                .foregroundStyle(NoteFlowColors.muted.opacity(0.65))
                .frame(maxWidth: .infinity, minHeight: 32, alignment: .leading)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .nfKeepKeyboardZone()
        .accessibilityLabel("Write text")
        .accessibilityIdentifier("trailingWriteSlot")
    }

    // MARK: Blocks

    @ViewBuilder
    private func blockView(_ block: NoteBlock, index: Int, totalBlocks: Int, photoOrder: [String: Int]) -> some View {
        switch block.type {
        case "text":
            textBlock(block, index: index, totalBlocks: totalBlocks)
        case "checklist":
            checklistBlock(block)
        case "bullet":
            bulletBlock(block)
        case "code":
            codeBlock(block)
        case "photo":
            photoBlock(block, order: photoOrder[block.id])
        case "file":
            fileBlock(block)
        default:
            EmptyView()
        }
    }

    private func removeButton(_ block: NoteBlock) -> some View {
        Button {
            requestRemoveBlock(block)
        } label: {
            Image(systemName: "xmark")
                .font(.system(size: 11, weight: .bold))
                .foregroundStyle(NoteFlowColors.muted)
                .frame(width: 26, height: 26)
                .contentShape(Rectangle())
        }
        .buttonStyle(NFPressStyle(scale: 0.85))
        .accessibilityLabel("Remove block")
    }

    private func blockHeader<Trailing: View>(icon: String, title: String, block: NoteBlock, @ViewBuilder trailing: () -> Trailing) -> some View {
        HStack(spacing: 6) {
            Image(systemName: icon)
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(accent)
            Text(title)
                .font(.noteflow(12.5, weight: .semibold))
                .foregroundStyle(NoteFlowColors.muted)
            Spacer()
            trailing()
            removeButton(block)
        }
    }

    private func textBlock(_ block: NoteBlock, index: Int, totalBlocks: Int) -> some View {
        let text = block.content ?? ""
        let binding = Binding<String>(
            get: { note?.blocks.first(where: { $0.id == block.id })?.content ?? text },
            set: { value in mutateBlock(block.id) { $0.content = value } }
        )
        let isFocused = focusedTextBlockId == block.id
        let isTrailing = index == totalBlocks - 1
        let placeholder: String
        if totalBlocks == 1 {
            placeholder = "Start writing… Markdown works too."
        } else if isFocused || isTrailing {
            placeholder = "Write text…"
        } else {
            placeholder = ""
        }
        let cursorOffset = (pendingCursor?.blockId == block.id) ? pendingCursor?.offset : nil

        return NFTextBlockEditor(
            blockId: block.id,
            text: binding,
            placeholder: placeholder,
            accentColor: UIColor(accent),
            accessibilityId: "textBlock-\(index)",
            shouldFocus: focusTextBlockId == block.id,
            pendingCursorOffset: cursorOffset,
            onFocusChange: { focused in
                if focused {
                    focusedField = nil
                    focusedTextBlockId = block.id
                } else if focusedTextBlockId == block.id {
                    focusedTextBlockId = nil
                }
            },
            onSelectionUpdate: { bid, start, end in
                selection.setActiveText(blockId: bid, start: start, end: end)
            },
            onConsumedFocus: {
                if focusTextBlockId == block.id { focusTextBlockId = nil }
            },
            onConsumedCursor: {
                if pendingCursor?.blockId == block.id { pendingCursor = nil }
            }
        )
        .overlay(alignment: .topLeading) {
            if text.isEmpty && !placeholder.isEmpty {
                Text(placeholder)
                    .font(.noteflow(16))
                    .foregroundStyle(NoteFlowColors.muted)
                    .padding(.top, 2)
                    .allowsHitTesting(false)
            }
        }
    }

    private func checklistBlock(_ block: NoteBlock) -> some View {
        let items = block.items ?? []
        let done = items.filter(\.checked).count
        let progress = items.isEmpty ? 0 : Double(done) / Double(items.count)
        let complete = !items.isEmpty && done == items.count

        return VStack(alignment: .leading, spacing: 6) {
            blockHeader(icon: "checklist", title: "Checklist · \(done)/\(items.count)", block: block) {
                if done > 0 {
                    Button("Clear done") {
                        mutateBlock(block.id, debounce: false) { $0.items = ($0.items ?? []).filter { !$0.checked } }
                    }
                    .buttonStyle(NFGhostButtonStyle(height: 26, fontSize: 12.5))
                }
            }
            NFProgressBar(value: progress, tint: complete ? NoteFlowColors.successGreen : accent)
                .padding(.bottom, 4)

            ForEach(items) { item in
                checklistRow(block: block, item: item)
            }

            Button {
                let nextId = newId()
                mutateBlock(block.id, debounce: false) { b in
                    b.items = (b.items ?? []) + [ChecklistItem(id: nextId, text: "", checked: false)]
                }
                focusedField = .checklistItem(blockId: block.id, itemId: nextId)
            } label: {
                Label("Add item", systemImage: "plus")
            }
            .buttonStyle(NFGhostButtonStyle())
            .nfKeepKeyboardZone()
        }
        .padding(12)
        .nfCard()
    }

    private func checklistRow(block: NoteBlock, item: ChecklistItem) -> some View {
        let binding = Binding<String>(
            get: { item.text },
            set: { value in
                mutateBlock(block.id) { b in
                    if let i = b.items?.firstIndex(where: { $0.id == item.id }) { b.items?[i].text = value }
                }
            }
        )
        return HStack(spacing: 6) {
            Button {
                NoteFlowHaptics.tick()
                mutateBlock(block.id, debounce: false) { b in
                    if let i = b.items?.firstIndex(where: { $0.id == item.id }) { b.items?[i].checked.toggle() }
                }
            } label: {
                Image(systemName: item.checked ? "checkmark.square.fill" : "square")
                    .font(.system(size: 21, weight: .regular))
                    .foregroundStyle(item.checked ? accent : NoteFlowColors.muted)
                    .contentTransition(.symbolEffect(.replace))
                    .nfPop(trigger: item.checked)
                    .frame(width: 30, height: 30)
                    .contentShape(Rectangle())
            }
            .buttonStyle(NFPressStyle(scale: 0.85))
            .accessibilityLabel(item.checked ? "Checked" : "Unchecked")

            TextField("", text: binding, prompt: Text("To-do item…").foregroundColor(NoteFlowColors.muted))
                .font(.noteflow(15))
                .strikethrough(item.checked, color: NoteFlowColors.muted)
                .foregroundStyle(item.checked ? NoteFlowColors.muted : NoteFlowColors.ink)
                .animation(NFMotion.quick, value: item.checked)
                .tint(accent)
                .focused($focusedField, equals: .checklistItem(blockId: block.id, itemId: item.id))
                .submitLabel(.next)
                .onSubmit { handleChecklistSubmit(block: block, item: item) }

            Button {
                mutateBlock(block.id, debounce: false) { $0.items?.removeAll { $0.id == item.id } }
            } label: {
                Image(systemName: "minus")
                    .font(.system(size: 10, weight: .bold))
                    .foregroundStyle(NoteFlowColors.muted)
                    .frame(width: 24, height: 24)
                    .contentShape(Rectangle())
            }
            .buttonStyle(NFPressStyle(scale: 0.85))
            .accessibilityLabel("Remove item")
        }
    }

    private func handleChecklistSubmit(block: NoteBlock, item: ChecklistItem) {
        let items = block.items ?? []
        let isEmptyLast = items.last?.id == item.id && item.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        if isEmptyLast {
            var exitResult: ListExitResult?
            mutate(false) { n in
                if let res = EditorBlocks.exitListBlock(blocks: n.blocks, blockId: block.id, emptyItemId: item.id) {
                    n.blocks = res.blocks
                    exitResult = res
                }
            }
            if let exitResult {
                selection.setActiveText(blockId: exitResult.focusBlockId, start: 0, end: 0)
                focusedField = nil
                focusTextBlockId = exitResult.focusBlockId
            }
        } else {
            let nextId = newId()
            mutateBlock(block.id, debounce: false) { b in
                var list = b.items ?? []
                let at = (list.firstIndex(where: { $0.id == item.id }) ?? (list.count - 1)) + 1
                list.insert(ChecklistItem(id: nextId, text: "", checked: false), at: min(at, list.count))
                b.items = list
            }
            focusedField = .checklistItem(blockId: block.id, itemId: nextId)
        }
    }

    private func bulletBlock(_ block: NoteBlock) -> some View {
        let items = block.bulletItems ?? []
        return VStack(alignment: .leading, spacing: 8) {
            blockHeader(icon: "list.bullet", title: "Bullet list", block: block) { EmptyView() }
            ForEach(items) { item in
                bulletRow(block: block, item: item)
            }
            Button {
                let nextId = newId()
                mutateBlock(block.id, debounce: false) { b in
                    b.bulletItems = (b.bulletItems ?? []) + [BulletItem(id: nextId, text: "")]
                }
                focusedField = .bulletItem(blockId: block.id, itemId: nextId)
            } label: {
                Label("Add bullet", systemImage: "plus")
            }
            .buttonStyle(NFGhostButtonStyle())
            .nfKeepKeyboardZone()
        }
        .padding(12)
        .nfCard()
    }

    private func bulletRow(block: NoteBlock, item: BulletItem) -> some View {
        let binding = Binding<String>(
            get: { item.text },
            set: { value in
                mutateBlock(block.id) { b in
                    if let i = b.bulletItems?.firstIndex(where: { $0.id == item.id }) { b.bulletItems?[i].text = value }
                }
            }
        )
        return HStack(spacing: 10) {
            Circle()
                .fill(accent)
                .frame(width: 6, height: 6)
            TextField("", text: binding, prompt: Text("List item…").foregroundColor(NoteFlowColors.muted))
                .font(.noteflow(15))
                .foregroundStyle(NoteFlowColors.ink)
                .tint(accent)
                .focused($focusedField, equals: .bulletItem(blockId: block.id, itemId: item.id))
                .submitLabel(.next)
                .onSubmit { handleBulletSubmit(block: block, item: item) }
        }
        .padding(.leading, 4)
    }

    private func handleBulletSubmit(block: NoteBlock, item: BulletItem) {
        let items = block.bulletItems ?? []
        let isEmptyLast = items.last?.id == item.id && item.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        if isEmptyLast {
            var exitResult: ListExitResult?
            mutate(false) { n in
                if let res = EditorBlocks.exitListBlock(blocks: n.blocks, blockId: block.id, emptyItemId: item.id) {
                    n.blocks = res.blocks
                    exitResult = res
                }
            }
            if let exitResult {
                selection.setActiveText(blockId: exitResult.focusBlockId, start: 0, end: 0)
                focusedField = nil
                focusTextBlockId = exitResult.focusBlockId
            }
        } else {
            let nextId = newId()
            mutateBlock(block.id, debounce: false) { b in
                var list = b.bulletItems ?? []
                let at = (list.firstIndex(where: { $0.id == item.id }) ?? (list.count - 1)) + 1
                list.insert(BulletItem(id: nextId, text: ""), at: min(at, list.count))
                b.bulletItems = list
            }
            focusedField = .bulletItem(blockId: block.id, itemId: nextId)
        }
    }

    private func codeBlock(_ block: NoteBlock) -> some View {
        let language = block.language ?? "plaintext"
        let languageBinding = Binding<String>(
            get: { language },
            set: { picked in
                guard picked != language else { return }
                mutateBlock(block.id, debounce: false) { $0.language = picked }
            }
        )
        let codeBinding = Binding<String>(
            get: { block.code ?? "" },
            set: { value in mutateBlock(block.id) { $0.code = value } }
        )
        return VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 6) {
                Menu {
                    Picker("Code language", selection: languageBinding) {
                        ForEach(codeLanguages, id: \.self) { lang in
                            Text(lang).tag(lang)
                        }
                    }
                    .pickerStyle(.inline)
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "chevron.left.forwardslash.chevron.right")
                            .font(.system(size: 10, weight: .bold))
                        Text(language)
                            .font(.noteflow(12, weight: .semibold))
                        Image(systemName: "chevron.up.chevron.down")
                            .font(.system(size: 8, weight: .bold))
                    }
                    .foregroundStyle(accent)
                    .padding(.horizontal, 8)
                    .frame(height: 26)
                    .background(accent.opacity(0.14), in: RoundedRectangle(cornerRadius: NFRadius.chip, style: .continuous))
                }
                .accessibilityLabel("Code language: \(language)")
                Spacer()
                removeButton(block)
            }
            TextEditor(text: codeBinding)
                .font(.system(size: 13.5, design: .monospaced))
                .foregroundStyle(NoteFlowColors.ink)
                .tint(accent)
                .focused($focusedField, equals: .code(blockId: block.id))
                .scrollContentBackground(.hidden)
                .scrollDisabled(true)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .frame(minHeight: 64, alignment: .topLeading)
        }
        .padding(12)
        .nfCard(background: NoteFlowColors.bgElevated)
    }

    private func photoBlock(_ block: NoteBlock, order: Int?) -> some View {
        let captionBinding = Binding<String>(
            get: { block.caption ?? "" },
            set: { value in mutateBlock(block.id) { $0.caption = value } }
        )
        let caption = (block.caption ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        return VStack(alignment: .leading, spacing: 0) {
            ZStack(alignment: .topTrailing) {
                if let url = vm.api.resolveFileURL(block.url) {
                    Button {
                        openViewer(block.id)
                    } label: {
                        NFRemoteImage(url: url, maxPixel: NFImageSize.inline) { phase in
                            ZStack {
                                switch phase {
                                case .loading:
                                    ProgressView()
                                        .tint(accent)
                                        .frame(maxWidth: .infinity, minHeight: 160)
                                case .success(let image):
                                    Image(uiImage: image)
                                        .resizable()
                                        .scaledToFill()
                                        .transition(.opacity)
                                case .failure:
                                    VStack(spacing: 6) {
                                        Image(systemName: "photo.badge.exclamationmark")
                                            .font(.system(size: 22))
                                        Text("Couldn't load photo")
                                            .font(.noteflow(12.5, weight: .medium))
                                    }
                                    .foregroundStyle(NoteFlowColors.muted)
                                    .frame(maxWidth: .infinity, minHeight: 160)
                                    .background(NoteFlowColors.bgElevated)
                                }
                            }
                        }
                        .frame(maxWidth: .infinity)
                        .frame(maxHeight: 280)
                        .clipped()
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(NFPressStyle(scale: 0.985))
                    .accessibilityLabel(caption.isEmpty ? "Open photo" : "Open photo: \(caption)")
                    .accessibilityIdentifier("notePhoto-\(order ?? -1)")
                }
                removeButton(block)
                    .background(.ultraThinMaterial, in: Circle())
                    .padding(8)
            }
            TextField("", text: captionBinding, prompt: Text("Add a caption…").foregroundColor(NoteFlowColors.muted))
                .font(.noteflow(13))
                .foregroundStyle(NoteFlowColors.muted)
                .tint(accent)
                .focused($focusedField, equals: .caption(blockId: block.id))
                .padding(.horizontal, 12)
                .padding(.vertical, 10)
        }
        .nfCard()
    }

    private func fileBlock(_ block: NoteBlock) -> some View {
        HStack(spacing: 12) {
            NFTile(systemImage: "doc.fill", tint: accent, size: 40)
            VStack(alignment: .leading, spacing: 2) {
                Text(block.filename ?? "Attachment")
                    .font(.noteflow(14, weight: .semibold))
                    .foregroundStyle(NoteFlowColors.ink)
                    .lineLimit(1)
                Text("\(max(1, (block.size ?? 0) / 1024)) KB")
                    .font(.noteflow(11.5))
                    .foregroundStyle(NoteFlowColors.muted)
            }
            Spacer()
            if let url = vm.api.resolveFileURL(block.url) {
                Link(destination: url) {
                    Image(systemName: "arrow.down.circle")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(accent)
                        .frame(width: 30, height: 30)
                }
                .accessibilityLabel("Open attachment")
            }
            removeButton(block)
        }
        .padding(12)
        .nfCard()
    }
}
