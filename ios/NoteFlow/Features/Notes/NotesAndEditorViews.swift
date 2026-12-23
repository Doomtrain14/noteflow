import PhotosUI
import SwiftUI
import UniformTypeIdentifiers

private let codeLanguages = ["plaintext", "typescript", "javascript", "python", "swift", "kotlin", "go", "sql", "bash", "json", "html", "css"]

// MARK: - Notes list

struct NotesListView: View {
    @ObservedObject var vm: NoteFlowViewModel
    let isTablet: Bool
    var onOpenNote: (String) -> Void

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.nfAccent) private var accent

    private var sortLabel: String {
        switch vm.sortOrder {
        case .updatedAt: return "Updated"
        case .createdAt: return "Created"
        case .title: return "Title"
        }
    }

    private func filterIcon(_ filter: QuickFilter) -> String? {
        switch filter {
        case .all: return nil
        case .pinned: return "pin"
        case .checklists: return "checklist"
        case .attachments: return "paperclip"
        case .trash: return "trash"
        }
    }

    var body: some View {
        let activeSection = vm.sections.first { $0.id == vm.activeSectionId }
        let heading = activeSection?.name ?? vm.activeTag.map { "#\($0)" } ?? "Notes"
        let list = vm.filteredNotes
        let total = vm.quickFilter == .trash ? vm.trashedNotes.count : vm.activeNotes.count

        VStack(spacing: 0) {
            VStack(alignment: .leading, spacing: 12) {
                NFScreenHeader(title: heading, subtitle: "\(list.count) of \(total) notes") {
                    HStack(spacing: 8) {
                        if vm.isOffline || vm.pendingOpsCount > 0 {
                            NFChip(
                                text: vm.pendingOpsCount > 0 ? "\(vm.pendingOpsCount) queued" : "Offline",
                                systemImage: "icloud.slash",
                                tint: NoteFlowColors.warningAmber
                            )
                        }
                        NFFilterChip(text: sortLabel, systemImage: "arrow.up.arrow.down") {
                            NoteFlowHaptics.tick()
                            withAnimation(.spring(response: 0.4, dampingFraction: 0.85)) {
                                switch vm.sortOrder {
                                case .updatedAt: vm.sortOrder = .createdAt
                                case .createdAt: vm.sortOrder = .title
                                case .title: vm.sortOrder = .updatedAt
                                }
                            }
                        }
                    }
                }

                if activeSection != nil || vm.activeTag != nil {
                    Button {
                        withAnimation(.easeOut(duration: 0.2)) {
                            vm.activeSectionId = nil
                            vm.activeTag = nil
                        }
                    } label: {
                        Label("Clear filter", systemImage: "xmark")
                    }
                    .buttonStyle(NFButtonStyle(kind: .ghost, height: 26, horizontalPadding: 0, fontSize: 12.5))
                }

                NFTextField(
                    placeholder: "Search notes, checklists, tags…",
                    text: $vm.searchQuery,
                    systemImage: "magnifyingglass",
                    clearable: true
                )

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(QuickFilter.allCases) { filter in
                            let label = filter == .trash && !vm.trashedNotes.isEmpty ? "Trash (\(vm.trashedNotes.count))" : filter.rawValue
                            NFFilterChip(text: label, systemImage: filterIcon(filter), active: vm.quickFilter == filter) {
                                NoteFlowHaptics.tick()
                                withAnimation(.spring(response: 0.4, dampingFraction: 0.85)) {
                                    vm.quickFilter = filter
                                }
                            }
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 1)
                }
                .padding(.horizontal, -16)
            }
            .padding(.horizontal, 16)
            .padding(.top, 8)
            .padding(.bottom, 10)

            if list.isEmpty {
                Spacer(minLength: 0)
                emptyState
                    .padding(.horizontal, 24)
                Spacer(minLength: 0)
                Spacer(minLength: 0)
            } else {
                ScrollView {
                    LazyVStack(spacing: 10) {
                        ForEach(list) { note in
                            NoteCardRow(
                                note: note,
                                section: vm.sections.first { $0.id == note.sectionId },
                                selected: isTablet && note.id == vm.activeNoteId,
                                dark: colorScheme == .dark,
                                vaultUnlocked: vm.pinUnlocked,
                                isTrash: vm.quickFilter == .trash,
                                accent: accent,
                                resolveURL: vm.api.resolveFileURL,
                                onTap: { onOpenNote(note.id) },
                                onRestore: { vm.restoreNote(note.id) },
                                onPermanentDelete: { vm.permanentlyDeleteNote(note.id) }
                            )
                            .transition(.opacity.combined(with: .scale(scale: 0.97)))
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.top, 2)
                    .padding(.bottom, isTablet ? 24 : 130)
                    .animation(.spring(response: 0.4, dampingFraction: 0.85), value: list.map(\.id))
                }
                .scrollDismissesKeyboard(.interactively)
                .refreshable { await vm.syncNow() }
                .nfMinimizeOnScroll { vm.setTabBarMinimized($0) }
            }
        }
        .background(NoteFlowColors.bgCanvas.ignoresSafeArea())
    }

    @ViewBuilder
    private var emptyState: some View {
        if vm.quickFilter == .trash {
            NFEmptyState(systemImage: "trash", tint: NoteFlowColors.muted, title: "Trash is empty", message: "Deleted notes stay here until you remove them for good.")
        } else if !vm.searchQuery.trimmingCharacters(in: .whitespaces).isEmpty {
            NFEmptyState(systemImage: "magnifyingglass", tint: accent, title: "No matches", message: "Try a different word, tag, or checklist item.")
        } else {
            NFEmptyState(
                systemImage: "note.text",
                tint: accent,
                title: "No notes yet",
                message: "Capture ideas, checklists, code and photos. They sync everywhere.",
                actionTitle: "New note",
                action: {
                    if let created = vm.createNote() { onOpenNote(created.id) }
                }
            )
        }
    }
}

struct NoteCardRow: View {
    let note: Note
    let section: NoteSection?
    let selected: Bool
    let dark: Bool
    let vaultUnlocked: Bool
    var isTrash: Bool = false
    let accent: Color
    let resolveURL: (String?) -> URL?
    let onTap: () -> Void
    var onRestore: () -> Void = {}
    var onPermanentDelete: () -> Void = {}

    var body: some View {
        let tint = NoteFlowColors.noteTint(note.color, dark: dark)
        let card = VStack(alignment: .leading, spacing: 10) {
            content
            if isTrash {
                HStack(spacing: 8) {
                    Button(action: onRestore) {
                        Label("Restore", systemImage: "arrow.uturn.backward")
                    }
                    .buttonStyle(NFButtonStyle(kind: .secondary, height: 34, fullWidth: true, fontSize: 13))
                    Button(action: onPermanentDelete) {
                        Label("Delete", systemImage: "trash")
                    }
                    .buttonStyle(NFButtonStyle(kind: .danger, height: 34, fullWidth: true, fontSize: 13))
                }
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .nfCard(
            background: tint.bg,
            border: selected ? accent : tint.border,
            lineWidth: selected ? 1.5 : 1,
            stripe: note.color == "default" ? nil : tint.border
        )

        if isTrash {
            card
        } else {
            Button(action: onTap) { card }
                .buttonStyle(NFPressStyle(scale: 0.985))
        }
    }

    @ViewBuilder
    private var content: some View {
        let lockedHidden = note.isLocked && !vaultUnlocked
        let progress = lockedHidden ? (done: 0, total: 0) : note.checklistProgress
        let excerpt = lockedHidden ? "" : note.plainTextSummary
        let updated = NFTime.relative(note.updatedAt)

        HStack(alignment: .top, spacing: 10) {
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 5) {
                    if note.isPinned {
                        Image(systemName: "pin.fill")
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundStyle(accent)
                    }
                    if note.isLocked {
                        Image(systemName: "lock.fill")
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundStyle(NoteFlowColors.vaultViolet)
                    }
                    Text(note.title.isEmpty ? "Untitled Note" : note.title)
                        .font(.noteflow(16, weight: .semibold))
                        .foregroundStyle(NoteFlowColors.ink)
                        .lineLimit(1)
                }
                if !updated.isEmpty {
                    Text(updated)
                        .font(.noteflow(11.5, weight: .medium))
                        .foregroundStyle(NoteFlowColors.muted)
                }
            }
            Spacer(minLength: 0)
            if !lockedHidden, let photoURL = resolveURL(note.firstPhotoUrl) {
                AsyncImage(url: photoURL) { img in
                    img.resizable().scaledToFill()
                } placeholder: {
                    NoteFlowColors.bgElevated
                }
                .frame(width: 48, height: 48)
                .clipShape(RoundedRectangle(cornerRadius: NFRadius.sm, style: .continuous))
            }
        }

        if lockedHidden {
            HStack(spacing: 6) {
                Image(systemName: "lock.fill")
                    .font(.system(size: 11))
                    .foregroundStyle(NoteFlowColors.vaultViolet)
                Text("Locked note — enter PIN to view")
                    .font(.noteflow(12.5, weight: .medium))
                    .foregroundStyle(NoteFlowColors.muted)
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(NoteFlowColors.bgElevated, in: RoundedRectangle(cornerRadius: NFRadius.sm, style: .continuous))
        } else if !excerpt.isEmpty {
            Text(excerpt)
                .font(.noteflow(14))
                .foregroundStyle(NoteFlowColors.muted)
                .lineLimit(2)
                .multilineTextAlignment(.leading)
        }

        if !lockedHidden && (progress.total > 0 || !note.tags.isEmpty || section != nil) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 6) {
                    if progress.total > 0 {
                        NFChip(
                            text: "\(progress.done)/\(progress.total)",
                            systemImage: "checkmark.square.fill",
                            tint: progress.done == progress.total ? NoteFlowColors.successGreen : accent
                        )
                    }
                    if let section {
                        NFChip(text: section.name, systemImage: "folder.fill")
                    }
                    ForEach(note.tags.prefix(3), id: \.self) { tag in
                        NFChip(text: "#\(tag)")
                    }
                }
            }
            .scrollDisabled(true)
        }
    }
}

// MARK: - Editor

struct NoteEditorView: View {
    let noteId: String
    @ObservedObject var vm: NoteFlowViewModel
    var showBack: Bool
    var onClose: () -> Void
    var onRequestUnlock: () -> Void
    var onRequestPinSetup: (@escaping () -> Void) -> Void

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.nfAccent) private var accent

    @State private var tagInput = ""
    @State private var showColors = false
    @State private var showFolderPicker = false
    @State private var languagePickerBlockId: String?
    @State private var selectedPhotoItem: PhotosPickerItem?
    @State private var showFileImporter = false

    private var note: Note? { vm.notes.first { $0.id == noteId } }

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
        .simultaneousGesture(backSwipe)
    }

    /// Edge swipe from the left closes the phone editor (replaces the system back gesture).
    private var backSwipe: some Gesture {
        DragGesture(minimumDistance: 24, coordinateSpace: .global)
            .onEnded { value in
                guard showBack, value.startLocation.x < 28, value.translation.width > 90, abs(value.translation.height) < 80 else { return }
                onClose()
            }
    }

    // MARK: Mutations (always applied to the latest copy of the note)

    private func mutate(_ debounce: Bool = true, _ change: (inout Note) -> Void) {
        guard var copy = note else { return }
        change(&copy)
        vm.updateNote(copy, debounce: debounce)
    }

    private func mutateBlock(_ id: String, debounce: Bool = true, _ change: (inout NoteBlock) -> Void) {
        mutate(debounce) { n in
            if let idx = n.blocks.firstIndex(where: { $0.id == id }) {
                change(&n.blocks[idx])
            }
        }
    }

    private func removeBlock(_ id: String) {
        NoteFlowHaptics.tap()
        mutate(false) { $0.blocks.removeAll { $0.id == id } }
    }

    private func appendMarkdown(_ snippet: String) {
        mutate(false) { n in
            if let idx = n.blocks.lastIndex(where: { $0.type == "text" }) {
                n.blocks[idx].content = (n.blocks[idx].content ?? "") + snippet
            } else {
                n.blocks.append(NoteBlock(type: "text", content: snippet))
            }
        }
    }

    private func addBlock(_ block: NoteBlock) {
        mutate(false) { $0.blocks.append(block) }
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
        VStack(spacing: 0) {
            HStack {
                if showBack {
                    NFIconButton(systemImage: "chevron.left", tint: NoteFlowColors.ink, size: 36, label: "Back", action: onClose)
                }
                Spacer()
            }
            .padding(.horizontal, 10)
            .frame(height: 52)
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
        VStack(spacing: 0) {
            HStack {
                if showBack {
                    NFIconButton(systemImage: "chevron.left", tint: NoteFlowColors.ink, size: 36, label: "Back", action: onClose)
                }
                Spacer()
            }
            .padding(.horizontal, 10)
            .frame(height: 52)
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
        return VStack(spacing: 0) {
            header(current)
            ZStack(alignment: .bottom) {
                ScrollView {
                    VStack(alignment: .leading, spacing: 14) {
                        if showColors {
                            colorRow(current)
                                .transition(.move(edge: .top).combined(with: .opacity))
                        }

                        TextField("", text: Binding(
                            get: { note?.title ?? "" },
                            set: { value in mutate { $0.title = value } }
                        ), prompt: Text("Note title…").foregroundColor(NoteFlowColors.muted))
                        .font(.noteflow(26, weight: .bold))
                        .foregroundStyle(NoteFlowColors.ink)
                        .tint(accent)

                        metaRow(current)

                        ForEach(current.blocks) { block in
                            blockView(block)
                                .transition(.opacity.combined(with: .move(edge: .bottom)))
                        }
                    }
                    .padding(.horizontal, 18)
                    .padding(.top, 14)
                    .padding(.bottom, 110)
                    .animation(.spring(response: 0.38, dampingFraction: 0.85), value: current.blocks.map(\.id))
                    .animation(.spring(response: 0.32, dampingFraction: 0.85), value: showColors)
                }
                .scrollDismissesKeyboard(.interactively)

                toolbar
                    .padding(.horizontal, 14)
                    .padding(.bottom, 10)
            }
        }
        .background {
            ZStack {
                NoteFlowColors.bgCanvas
                if current.color != "default" { tint.bg }
            }
            .ignoresSafeArea()
        }
        .onChange(of: selectedPhotoItem) { _, item in
            guard let item else { return }
            Task {
                if let data = try? await item.loadTransferable(type: Data.self) {
                    await vm.uploadPhoto(to: noteId, filename: "photo-\(Int(Date().timeIntervalSince1970)).jpg", mimeType: "image/jpeg", data: data)
                }
                selectedPhotoItem = nil
            }
        }
        .fileImporter(isPresented: $showFileImporter, allowedContentTypes: [.data]) { result in
            guard case .success(let url) = result else { return }
            let secured = url.startAccessingSecurityScopedResource()
            defer { if secured { url.stopAccessingSecurityScopedResource() } }
            if let data = try? Data(contentsOf: url) {
                Task {
                    await vm.uploadAttachment(to: noteId, filename: url.lastPathComponent, mimeType: "application/octet-stream", data: data)
                }
            }
        }
        .sheet(isPresented: $showFolderPicker) {
            NFPickerSheet(
                title: "Move to folder",
                options: [("", "Unfiled")] + vm.sections.map { ($0.id, $0.name) },
                selected: current.sectionId ?? ""
            ) { picked in
                mutate(false) { $0.sectionId = picked.isEmpty ? nil : picked }
            }
            .environment(\.nfAccent, accent)
        }
        .sheet(isPresented: Binding(
            get: { languagePickerBlockId != nil },
            set: { if !$0 { languagePickerBlockId = nil } }
        )) {
            let blockId = languagePickerBlockId ?? ""
            let currentLanguage = current.blocks.first { $0.id == blockId }?.language ?? "plaintext"
            NFPickerSheet(
                title: "Code language",
                options: codeLanguages.map { ($0, $0) },
                selected: currentLanguage
            ) { picked in
                mutateBlock(blockId, debounce: false) { $0.language = picked }
            }
            .environment(\.nfAccent, accent)
        }
    }

    private func statusInfo() -> (text: String, icon: String, tint: Color?) {
        if vm.isSyncing { return ("Saving…", "arrow.triangle.2.circlepath", nil) }
        if vm.isOffline {
            return (vm.pendingOpsCount > 0 ? "Offline · \(vm.pendingOpsCount)" : "Offline", "icloud.slash", NoteFlowColors.warningAmber)
        }
        return ("Saved", "checkmark.icloud", nil)
    }

    private func header(_ current: Note) -> some View {
        let status = statusInfo()

        return HStack(spacing: 4) {
            if showBack {
                NFIconButton(systemImage: "chevron.left", tint: NoteFlowColors.ink, size: 36, label: "Back", action: onClose)
            }
            NFChip(text: status.text, systemImage: status.icon, tint: status.tint)
                .padding(.leading, showBack ? 2 : 6)
            Spacer()
            NFIconButton(systemImage: current.isPinned ? "pin.fill" : "pin", active: current.isPinned, size: 36, label: current.isPinned ? "Unpin" : "Pin") {
                NoteFlowHaptics.tick()
                mutate(false) { $0.isPinned.toggle() }
            }
            NFIconButton(
                systemImage: current.isLocked ? "lock.fill" : "lock.open",
                tint: current.isLocked ? NoteFlowColors.vaultViolet : nil,
                size: 36,
                label: current.isLocked ? "Unlock note" : "Lock note"
            ) {
                toggleLock(current)
            }
            NFIconButton(systemImage: "paintpalette", active: showColors, size: 36, label: "Note color") {
                withAnimation(.spring(response: 0.32, dampingFraction: 0.85)) { showColors.toggle() }
            }
            NFIconButton(systemImage: "trash", tint: NoteFlowColors.dangerRed, size: 36, label: "Move to trash") {
                NoteFlowHaptics.tap()
                vm.trashNote(current.id)
                onClose()
            }
        }
        .padding(.horizontal, 8)
        .frame(height: 52)
        .background(NoteFlowColors.bgChrome.ignoresSafeArea(edges: .top))
        .overlay(alignment: .bottom) {
            Rectangle().fill(NoteFlowColors.borderSubtle).frame(height: 1)
        }
    }

    private func colorRow(_ current: Note) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 12) {
                ForEach(NoteFlowColors.noteColorSwatches, id: \.0) { key, swatch in
                    let active = current.color == key
                    Button {
                        NoteFlowHaptics.tick()
                        mutate(false) { $0.color = key }
                    } label: {
                        RoundedRectangle(cornerRadius: NFRadius.sm, style: .continuous)
                            .fill(swatch)
                            .frame(width: 30, height: 30)
                            .overlay {
                                if active {
                                    Image(systemName: "checkmark")
                                        .font(.system(size: 12, weight: .bold))
                                        .foregroundStyle(.white)
                                }
                            }
                            .padding(3)
                            .overlay(
                                RoundedRectangle(cornerRadius: NFRadius.md, style: .continuous)
                                    .strokeBorder(active ? NoteFlowColors.ink : Color.clear, lineWidth: 2)
                            )
                    }
                    .buttonStyle(NFPressStyle(scale: 0.88))
                    .accessibilityLabel(key)
                }
            }
            .padding(8)
        }
        .nfCard()
    }

    private func metaRow(_ current: Note) -> some View {
        let folderName = vm.sections.first { $0.id == current.sectionId }?.name ?? "Unfiled"
        let chipShape = RoundedRectangle(cornerRadius: NFRadius.md, style: .continuous)
        return ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                Button {
                    showFolderPicker = true
                } label: {
                    HStack(spacing: 5) {
                        Image(systemName: "folder.fill")
                            .font(.system(size: 11, weight: .semibold))
                        Text(folderName)
                            .font(.noteflow(12.5, weight: .semibold))
                        Image(systemName: "chevron.down")
                            .font(.system(size: 9, weight: .bold))
                            .foregroundStyle(NoteFlowColors.muted)
                    }
                    .foregroundStyle(NoteFlowColors.ink)
                    .padding(.horizontal, 10)
                    .frame(height: 30)
                    .background(NoteFlowColors.bgSurface, in: chipShape)
                    .overlay(chipShape.strokeBorder(NoteFlowColors.borderStrong, lineWidth: 1))
                }
                .buttonStyle(NFPressStyle(scale: 0.95))
                .accessibilityLabel("Folder: \(folderName)")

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
                        .frame(width: 84)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .submitLabel(.done)
                        .onSubmit(addTag)
                }
                .padding(.horizontal, 10)
                .frame(height: 30)
                .overlay(chipShape.strokeBorder(NoteFlowColors.borderStrong, style: StrokeStyle(lineWidth: 1, dash: [4, 3])))
            }
            .padding(.vertical, 1)
        }
    }

    private var toolbar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 2) {
                toolButton("textformat.size", label: "Heading") { appendMarkdown("\n## ") }
                toolButton("bold", label: "Bold") { appendMarkdown("**bold**") }
                toolButton("italic", label: "Italic") { appendMarkdown("_italic_") }
                toolButton("text.quote", label: "Quote") { appendMarkdown("\n> ") }
                Rectangle()
                    .fill(NoteFlowColors.borderStrong)
                    .frame(width: 1, height: 22)
                    .padding(.horizontal, 5)
                toolButton("checklist", tint: accent, label: "Add checklist") {
                    addBlock(NoteBlock(type: "checklist", items: [ChecklistItem(id: newId(), text: "", checked: false)]))
                }
                toolButton("list.bullet", tint: accent, label: "Add bullet list") {
                    addBlock(NoteBlock(type: "bullet", bulletItems: [BulletItem(id: newId(), text: "")]))
                }
                toolButton("chevron.left.forwardslash.chevron.right", tint: accent, label: "Add code block") {
                    addBlock(NoteBlock(type: "code", code: "", language: "swift"))
                }
                PhotosPicker(selection: $selectedPhotoItem, matching: .images) {
                    Image(systemName: "photo")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(accent)
                        .frame(width: 38, height: 40)
                        .contentShape(Rectangle())
                }
                .buttonStyle(NFPressStyle(scale: 0.86))
                .accessibilityLabel("Add photo")
                toolButton("paperclip", tint: accent, label: "Attach file") { showFileImporter = true }
            }
            .padding(.horizontal, 8)
            .padding(.vertical, 4)
        }
        .frame(maxWidth: 560)
        .noteflowGlass(RoundedRectangle(cornerRadius: NFRadius.xl, style: .continuous), interactive: true)
    }

    private func toolButton(_ systemImage: String, tint: Color? = nil, label: String, action: @escaping () -> Void) -> some View {
        Button {
            NoteFlowHaptics.tick()
            action()
        } label: {
            Image(systemName: systemImage)
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(tint ?? NoteFlowColors.ink)
                .frame(width: 38, height: 40)
                .contentShape(Rectangle())
        }
        .buttonStyle(NFPressStyle(scale: 0.86))
        .accessibilityLabel(label)
    }

    // MARK: Blocks

    @ViewBuilder
    private func blockView(_ block: NoteBlock) -> some View {
        switch block.type {
        case "text":
            textBlock(block)
        case "checklist":
            checklistBlock(block)
        case "bullet":
            bulletBlock(block)
        case "code":
            codeBlock(block)
        case "photo":
            photoBlock(block)
        case "file":
            fileBlock(block)
        default:
            EmptyView()
        }
    }

    private func removeButton(_ blockId: String) -> some View {
        Button {
            removeBlock(blockId)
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

    private func blockHeader<Trailing: View>(icon: String, title: String, blockId: String, @ViewBuilder trailing: () -> Trailing) -> some View {
        HStack(spacing: 6) {
            Image(systemName: icon)
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(accent)
            Text(title)
                .font(.noteflow(12.5, weight: .semibold))
                .foregroundStyle(NoteFlowColors.muted)
            Spacer()
            trailing()
            removeButton(blockId)
        }
    }

    private func textBlock(_ block: NoteBlock) -> some View {
        let text = block.content ?? ""
        return TextEditor(text: Binding(
            get: { text },
            set: { value in mutateBlock(block.id) { $0.content = value } }
        ))
        .font(.noteflow(16))
        .foregroundStyle(NoteFlowColors.ink)
        .tint(accent)
        .scrollContentBackground(.hidden)
        .scrollDisabled(true)
        .frame(minHeight: 120, alignment: .topLeading)
        .padding(.horizontal, -5)
        .overlay(alignment: .topLeading) {
            if text.isEmpty {
                Text("Start writing… Markdown works too.")
                    .font(.noteflow(16))
                    .foregroundStyle(NoteFlowColors.muted)
                    .padding(.top, 8)
                    .allowsHitTesting(false)
            }
        }
    }

    private func checklistBlock(_ block: NoteBlock) -> some View {
        let items = block.items ?? []
        let done = items.filter(\.checked).count
        let progress = items.isEmpty ? 0 : Double(done) / Double(items.count)
        let complete = !items.isEmpty && done == items.count

        return VStack(alignment: .leading, spacing: 8) {
            blockHeader(icon: "checklist", title: "Checklist · \(done)/\(items.count)", blockId: block.id) {
                if done > 0 {
                    Button("Clear done") {
                        mutateBlock(block.id, debounce: false) { $0.items = ($0.items ?? []).filter { !$0.checked } }
                    }
                    .buttonStyle(NFButtonStyle(kind: .ghost, height: 26, horizontalPadding: 6, fontSize: 12.5))
                }
            }
            NFProgressBar(value: progress, tint: complete ? NoteFlowColors.successGreen : accent)
                .padding(.bottom, 2)

            ForEach(items) { item in
                HStack(spacing: 4) {
                    NFCheckbox(checked: item.checked) {
                        mutateBlock(block.id, debounce: false) { b in
                            if let i = b.items?.firstIndex(where: { $0.id == item.id }) { b.items?[i].checked.toggle() }
                        }
                    }
                    TextField("", text: Binding(
                        get: { item.text },
                        set: { value in
                            mutateBlock(block.id) { b in
                                if let i = b.items?.firstIndex(where: { $0.id == item.id }) { b.items?[i].text = value }
                            }
                        }
                    ), prompt: Text("To-do item…").foregroundColor(NoteFlowColors.muted))
                    .font(.noteflow(15))
                    .strikethrough(item.checked, color: NoteFlowColors.muted)
                    .foregroundStyle(item.checked ? NoteFlowColors.muted : NoteFlowColors.ink)
                    .tint(accent)
                    .submitLabel(.next)
                    .onSubmit {
                        mutateBlock(block.id, debounce: false) { b in
                            var list = b.items ?? []
                            let at = (list.firstIndex(where: { $0.id == item.id }) ?? (list.count - 1)) + 1
                            list.insert(ChecklistItem(id: newId(), text: "", checked: false), at: min(at, list.count))
                            b.items = list
                        }
                    }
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

            Button {
                mutateBlock(block.id, debounce: false) { b in
                    b.items = (b.items ?? []) + [ChecklistItem(id: newId(), text: "", checked: false)]
                }
            } label: {
                Label("Add item", systemImage: "plus")
            }
            .buttonStyle(NFButtonStyle(kind: .ghost, height: 30, horizontalPadding: 6, fontSize: 13))
        }
        .padding(12)
        .nfCard()
    }

    private func bulletBlock(_ block: NoteBlock) -> some View {
        let items = block.bulletItems ?? []
        return VStack(alignment: .leading, spacing: 8) {
            blockHeader(icon: "list.bullet", title: "Bullet list", blockId: block.id) { EmptyView() }
            ForEach(items) { item in
                HStack(spacing: 10) {
                    RoundedRectangle(cornerRadius: 2, style: .continuous)
                        .fill(accent)
                        .frame(width: 6, height: 6)
                    TextField("", text: Binding(
                        get: { item.text },
                        set: { value in
                            mutateBlock(block.id) { b in
                                if let i = b.bulletItems?.firstIndex(where: { $0.id == item.id }) { b.bulletItems?[i].text = value }
                            }
                        }
                    ), prompt: Text("List item…").foregroundColor(NoteFlowColors.muted))
                    .font(.noteflow(15))
                    .foregroundStyle(NoteFlowColors.ink)
                    .tint(accent)
                    .submitLabel(.next)
                    .onSubmit {
                        mutateBlock(block.id, debounce: false) { b in
                            var list = b.bulletItems ?? []
                            let at = (list.firstIndex(where: { $0.id == item.id }) ?? (list.count - 1)) + 1
                            list.insert(BulletItem(id: newId(), text: ""), at: min(at, list.count))
                            b.bulletItems = list
                        }
                    }
                }
                .padding(.leading, 4)
            }
            Button {
                mutateBlock(block.id, debounce: false) { b in
                    b.bulletItems = (b.bulletItems ?? []) + [BulletItem(id: newId(), text: "")]
                }
            } label: {
                Label("Add bullet", systemImage: "plus")
            }
            .buttonStyle(NFButtonStyle(kind: .ghost, height: 30, horizontalPadding: 6, fontSize: 13))
        }
        .padding(12)
        .nfCard()
    }

    private func codeBlock(_ block: NoteBlock) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 6) {
                Button {
                    languagePickerBlockId = block.id
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "chevron.left.forwardslash.chevron.right")
                            .font(.system(size: 10, weight: .bold))
                        Text(block.language ?? "plaintext")
                            .font(.noteflow(12, weight: .semibold))
                        Image(systemName: "chevron.down")
                            .font(.system(size: 8, weight: .bold))
                    }
                    .foregroundStyle(accent)
                    .padding(.horizontal, 8)
                    .frame(height: 26)
                    .background(accent.opacity(0.14), in: RoundedRectangle(cornerRadius: NFRadius.sm, style: .continuous))
                }
                .buttonStyle(NFPressStyle(scale: 0.94))
                Spacer()
                removeButton(block.id)
            }
            TextEditor(text: Binding(
                get: { block.code ?? "" },
                set: { value in mutateBlock(block.id) { $0.code = value } }
            ))
            .font(.system(size: 13.5, design: .monospaced))
            .foregroundStyle(NoteFlowColors.ink)
            .tint(accent)
            .scrollContentBackground(.hidden)
            .scrollDisabled(true)
            .textInputAutocapitalization(.never)
            .autocorrectionDisabled()
            .frame(minHeight: 80, alignment: .topLeading)
        }
        .padding(12)
        .nfCard(background: NoteFlowColors.bgElevated)
    }

    private func photoBlock(_ block: NoteBlock) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            ZStack(alignment: .topTrailing) {
                if let url = vm.api.resolveFileURL(block.url) {
                    AsyncImage(url: url) { img in
                        img.resizable().scaledToFill()
                    } placeholder: {
                        ProgressView()
                            .tint(accent)
                            .frame(maxWidth: .infinity, minHeight: 160)
                    }
                    .frame(maxWidth: .infinity)
                    .frame(maxHeight: 280)
                    .clipped()
                }
                removeButton(block.id)
                    .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: NFRadius.sm, style: .continuous))
                    .padding(8)
            }
            TextField("", text: Binding(
                get: { block.caption ?? "" },
                set: { value in mutateBlock(block.id) { $0.caption = value } }
            ), prompt: Text("Add a caption…").foregroundColor(NoteFlowColors.muted))
            .font(.noteflow(13))
            .foregroundStyle(NoteFlowColors.muted)
            .tint(accent)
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
            removeButton(block.id)
        }
        .padding(12)
        .nfCard()
    }
}
