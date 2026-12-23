import PhotosUI
import SwiftUI
import UniformTypeIdentifiers

struct NotesListView: View {
    @ObservedObject var vm: NoteFlowViewModel
    let isTablet: Bool
    var onOpenNote: (String) -> Void
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let accent = Color(hex: vm.accentHex)
        let activeSec = vm.sections.first { $0.id == vm.activeSectionId }
        let heading = activeSec?.name ?? vm.activeTag.map { "#\($0)" } ?? "Notes"

        ZStack(alignment: .bottomTrailing) {
            VStack(spacing: 10) {
                HStack(alignment: .firstTextBaseline) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(heading)
                            .font(.noteflow(26, weight: .bold))
                            .foregroundStyle(NoteFlowColors.ink)
                        if activeSec != nil || vm.activeTag != nil {
                            Button("Clear filter") {
                                vm.activeSectionId = nil
                                vm.activeTag = nil
                            }
                            .font(.noteflow(12, weight: .semibold))
                            .foregroundStyle(accent)
                        }
                    }
                    Spacer()
                    if vm.isOffline || vm.pendingOpsCount > 0 {
                        Label(vm.pendingOpsCount > 0 ? "\(vm.pendingOpsCount)" : "Offline", systemImage: "icloud.slash")
                            .font(.noteflow(11, weight: .semibold))
                            .foregroundStyle(Color(hex: "#F59E0B"))
                            .padding(.horizontal, 10)
                            .padding(.vertical, 5)
                            .background(Color(hex: "#F59E0B").opacity(0.15), in: Capsule())
                    }
                    Button {
                        vm.sortOrder = vm.sortOrder == .updatedAt ? .createdAt : (vm.sortOrder == .createdAt ? .title : .updatedAt)
                    } label: {
                        Image(systemName: "arrow.up.arrow.down")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(NoteFlowColors.muted)
                            .frame(width: 36, height: 36)
                            .background(NoteFlowColors.bgElevated, in: Circle())
                    }
                }
                .padding(.horizontal, 16)
                .padding(.top, 8)

                // Search bar
                HStack(spacing: 8) {
                    Image(systemName: "magnifyingglass")
                        .foregroundStyle(NoteFlowColors.muted)
                    TextField("Search notes, checklists, tags…", text: $vm.searchQuery)
                        .font(.noteflow(14))
                    if !vm.searchQuery.isEmpty {
                        Button { vm.searchQuery = "" } label: {
                            Image(systemName: "xmark.circle.fill")
                                .foregroundStyle(NoteFlowColors.muted)
                        }
                    }
                }
                .padding(.horizontal, 12)
                .frame(height: 40)
                .background(NoteFlowColors.bgElevated, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .padding(.horizontal, 16)

                // Quick filter chips
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(QuickFilter.allCases) { filter in
                            let active = vm.quickFilter == filter
                            Button {
                                NoteFlowHaptics.tick()
                                vm.quickFilter = filter
                            } label: {
                                Text(filter == .trash && !vm.trashedNotes.isEmpty ? "Trash (\(vm.trashedNotes.count))" : filter.rawValue)
                                    .font(.noteflow(12, weight: .semibold))
                                    .foregroundStyle(active ? .white : NoteFlowColors.muted)
                                    .padding(.horizontal, 13)
                                    .padding(.vertical, 7)
                                    .background(active ? accent : NoteFlowColors.bgElevated, in: Capsule())
                            }
                        }
                    }
                    .padding(.horizontal, 16)
                }

                let list = vm.filteredNotes
                if list.isEmpty {
                    Spacer()
                    VStack(spacing: 10) {
                        Image(systemName: "note.text")
                            .font(.system(size: 38))
                            .foregroundStyle(accent)
                        Text(vm.quickFilter == .trash ? "Trash is empty" : "No notes yet")
                            .font(.noteflow(16, weight: .semibold))
                            .foregroundStyle(NoteFlowColors.ink)
                        if vm.quickFilter != .trash {
                            Button {
                                if let created = vm.createNote() { onOpenNote(created.id) }
                            } label: {
                                Label("New Note", systemImage: "plus")
                                    .font(.noteflow(14, weight: .semibold))
                                    .padding(.horizontal, 18)
                                    .padding(.vertical, 10)
                                    .background(accent, in: Capsule())
                                    .foregroundStyle(.white)
                            }
                        }
                    }
                    Spacer()
                } else {
                    ScrollView {
                        LazyVStack(spacing: 10) {
                            ForEach(list) { note in
                                NoteCardRow(
                                    note: note,
                                    section: vm.sections.first { $0.id == note.sectionId },
                                    selected: note.id == vm.activeNoteId,
                                    dark: colorScheme == .dark,
                                    vaultUnlocked: vm.pinUnlocked,
                                    isTrash: vm.quickFilter == .trash,
                                    accent: accent,
                                    resolveURL: vm.api.resolveFileURL,
                                    onTap: { if vm.quickFilter != .trash { onOpenNote(note.id) } },
                                    onRestore: { vm.restoreNote(note.id) },
                                    onPermanentDelete: { vm.permanentlyDeleteNote(note.id) }
                                )
                            }
                        }
                        .padding(.horizontal, 16)
                        .padding(.bottom, 96)
                    }
                    .refreshable { await vm.syncNow() }
                }
            }
            .background(NoteFlowColors.bgCanvas.ignoresSafeArea())

            if !isTablet {
                Button {
                    NoteFlowHaptics.tap()
                    if let created = vm.createNote() { onOpenNote(created.id) }
                } label: {
                    Image(systemName: "plus")
                        .font(.system(size: 22, weight: .bold))
                        .foregroundStyle(.white)
                        .frame(width: 54, height: 54)
                        .background(accent, in: Circle())
                        .shadow(color: accent.opacity(0.35), radius: 10, y: 5)
                }
                .padding(.trailing, 20)
                .padding(.bottom, 20)
            }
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
        let lockedHidden = note.isLocked && !vaultUnlocked
        let tint = NoteFlowColors.noteTint(note.color, dark: dark)
        let progress = lockedHidden ? (done: 0, total: 0) : note.checklistProgress
        let excerpt = lockedHidden ? "" : note.plainTextSummary

        Button(action: onTap) {
            VStack(alignment: .leading, spacing: 7) {
                HStack(alignment: .top, spacing: 10) {
                    VStack(alignment: .leading, spacing: 2) {
                        HStack(spacing: 5) {
                            if note.isPinned {
                                Image(systemName: "pin.fill")
                                    .font(.system(size: 11))
                                    .foregroundStyle(accent)
                            }
                            if note.isLocked {
                                Image(systemName: "lock.fill")
                                    .font(.system(size: 11))
                                    .foregroundStyle(NoteFlowColors.vaultViolet)
                            }
                            Text(note.title.isEmpty ? "Untitled Note" : note.title)
                                .font(.noteflow(15.5, weight: .semibold))
                                .foregroundStyle(NoteFlowColors.ink)
                                .lineLimit(1)
                        }
                        if let section {
                            Text(section.name)
                                .font(.noteflow(11.5, weight: .medium))
                                .foregroundStyle(NoteFlowColors.muted)
                        }
                    }
                    Spacer()
                    if !lockedHidden, let photoURL = resolveURL(note.firstPhotoUrl) {
                        AsyncImage(url: photoURL) { img in
                            img.resizable().scaledToFill()
                        } placeholder: {
                            Color.gray.opacity(0.15)
                        }
                        .frame(width: 46, height: 46)
                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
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
                    .padding(.vertical, 6)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(NoteFlowColors.bgElevated, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                } else if !excerpt.isEmpty {
                    Text(excerpt)
                        .font(.noteflow(13.5))
                        .foregroundStyle(NoteFlowColors.muted)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                }

                if !lockedHidden && (progress.total > 0 || !note.tags.isEmpty) {
                    HStack(spacing: 6) {
                        if progress.total > 0 {
                            let doneColor = progress.done == progress.total ? NoteFlowColors.successGreen : accent
                            Text("\(progress.done)/\(progress.total) done")
                                .font(.noteflow(11, weight: .semibold))
                                .foregroundStyle(doneColor)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 3)
                                .background(doneColor.opacity(0.14), in: Capsule())
                        }
                        ForEach(note.tags.prefix(3), id: \.self) { tag in
                            Text("#\(tag)")
                                .font(.noteflow(11, weight: .medium))
                                .foregroundStyle(NoteFlowColors.muted)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 3)
                                .background(NoteFlowColors.bgElevated, in: Capsule())
                        }
                    }
                }

                if isTrash {
                    HStack(spacing: 8) {
                        Button("Restore", action: onRestore)
                            .font(.noteflow(12, weight: .semibold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 8)
                            .background(NoteFlowColors.bgElevated, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                            .foregroundStyle(NoteFlowColors.ink)
                        Button("Delete", action: onPermanentDelete)
                            .font(.noteflow(12, weight: .semibold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 8)
                            .background(NoteFlowColors.dangerRed.opacity(0.14), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                            .foregroundStyle(NoteFlowColors.dangerRed)
                    }
                }
            }
            .padding(14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(tint.bg, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .stroke(selected ? accent : tint.border, lineWidth: selected ? 1.5 : 1)
            )
        }
        .buttonStyle(.plain)
    }
}

struct NoteEditorView: View {
    let noteId: String
    @ObservedObject var vm: NoteFlowViewModel
    var onRequestUnlock: () -> Void
    var onRequestPinSetup: (@escaping () -> Void) -> Void
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.dismiss) private var dismiss

    @State private var tagInput = ""
    @State private var showColors = false
    @State private var selectedPhotoItem: PhotosPickerItem?
    @State private var showFileImporter = false

    private var note: Note? { vm.notes.first { $0.id == noteId } }

    var body: some View {
        let accent = Color(hex: vm.accentHex)
        guard let currentNote = note else {
            return AnyView(ContentUnavailableView("No Note Selected", systemImage: "note.text"))
        }

        if currentNote.isLocked && !vm.pinUnlocked {
            return AnyView(
                VStack(spacing: 14) {
                    Image(systemName: "lock.shield.fill")
                        .font(.system(size: 46))
                        .foregroundStyle(NoteFlowColors.vaultViolet)
                    Text(currentNote.title.isEmpty ? "Locked Note" : currentNote.title)
                        .font(.noteflow(20, weight: .bold))
                    Text("Unlock with your Vault PIN or Face ID to view.")
                        .font(.noteflow(13.5))
                        .foregroundStyle(NoteFlowColors.muted)
                    HStack(spacing: 10) {
                        Button("Unlock with PIN", action: onRequestUnlock)
                            .font(.noteflow(14, weight: .semibold))
                            .padding(.horizontal, 18)
                            .padding(.vertical, 11)
                            .background(accent, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                            .foregroundStyle(.white)
                        if vm.biometricEnabled {
                            Button {
                                Task { await vm.unlockWithBiometrics() }
                            } label: {
                                Label("Face ID", systemImage: "faceid")
                                    .font(.noteflow(14, weight: .semibold))
                                    .padding(.horizontal, 14)
                                    .padding(.vertical, 11)
                                    .background(NoteFlowColors.bgElevated, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                                    .foregroundStyle(NoteFlowColors.ink)
                            }
                        }
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(NoteFlowColors.bgCanvas.ignoresSafeArea())
            )
        }

        let tint = NoteFlowColors.noteTint(currentNote.color, dark: colorScheme == .dark)
        let editorBg = currentNote.color == "default" ? NoteFlowColors.bgCanvas : tint.bg

        return AnyView(
            ZStack(alignment: .bottom) {
                ScrollView {
                    VStack(alignment: .leading, spacing: 14) {
                        if showColors {
                            ScrollView(.horizontal, showsIndicators: false) {
                                HStack(spacing: 10) {
                                    ForEach(NoteFlowColors.noteColorSwatches, id: \.0) { key, swatch in
                                        Button {
                                            var copy = currentNote
                                            copy.color = key
                                            vm.updateNote(copy, debounce: false)
                                            showColors = false
                                        } label: {
                                            Circle()
                                                .fill(swatch)
                                                .frame(width: 28, height: 28)
                                                .overlay(
                                                    Circle().stroke(currentNote.color == key ? NoteFlowColors.ink : .clear, lineWidth: 2)
                                                )
                                        }
                                    }
                                }
                                .padding(.vertical, 4)
                            }
                        }

                        TextField("Note title…", text: Binding(
                            get: { currentNote.title },
                            set: { val in
                                var copy = currentNote
                                copy.title = val
                                vm.updateNote(copy)
                            }
                        ))
                        .font(.noteflow(24, weight: .bold))
                        .foregroundStyle(NoteFlowColors.ink)

                        // Folder + Tags row
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 8) {
                                Menu {
                                    Button("Unfiled") {
                                        var copy = currentNote
                                        copy.sectionId = nil
                                        vm.updateNote(copy, debounce: false)
                                    }
                                    ForEach(vm.sections) { sec in
                                        Button(sec.name) {
                                            var copy = currentNote
                                            copy.sectionId = sec.id
                                            vm.updateNote(copy, debounce: false)
                                        }
                                    }
                                } label: {
                                    let secName = vm.sections.first { $0.id == currentNote.sectionId }?.name ?? "Unfiled"
                                    Label(secName, systemImage: "folder.fill")
                                        .font(.noteflow(12, weight: .semibold))
                                        .foregroundStyle(NoteFlowColors.ink)
                                        .padding(.horizontal, 10)
                                        .padding(.vertical, 6)
                                        .background(NoteFlowColors.bgElevated, in: Capsule())
                                }

                                ForEach(currentNote.tags, id: \.self) { tag in
                                    Button {
                                        var copy = currentNote
                                        copy.tags.removeAll { $0 == tag }
                                        vm.updateNote(copy, debounce: false)
                                    } label: {
                                        HStack(spacing: 4) {
                                            Text("#\(tag)")
                                            Image(systemName: "xmark").font(.system(size: 9, weight: .bold))
                                        }
                                        .font(.noteflow(12, weight: .semibold))
                                        .foregroundStyle(accent)
                                        .padding(.horizontal, 10)
                                        .padding(.vertical, 6)
                                        .background(accent.opacity(0.14), in: Capsule())
                                    }
                                }

                                HStack(spacing: 4) {
                                    TextField("+ tag", text: $tagInput)
                                        .font(.noteflow(12))
                                        .frame(width: 66)
                                        .onSubmit {
                                            let clean = tagInput.trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "#", with: "")
                                            if !clean.isEmpty && !currentNote.tags.contains(clean) {
                                                var copy = currentNote
                                                copy.tags.append(clean)
                                                vm.updateNote(copy, debounce: false)
                                            }
                                            tagInput = ""
                                        }
                                }
                                .padding(.horizontal, 10)
                                .padding(.vertical, 6)
                                .background(NoteFlowColors.bgElevated, in: Capsule())
                            }
                        }

                        // Ordered Blocks
                        ForEach(currentNote.blocks) { block in
                            blockView(block: block, note: currentNote, accent: accent)
                        }
                    }
                    .padding(.horizontal, 18)
                    .padding(.top, 12)
                    .padding(.bottom, 100)
                }
                .background(editorBg.ignoresSafeArea())

                // Floating Glass Quick-Format & Block Bar (matches Android & Web)
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 14) {
                        Button {
                            appendMarkdown(to: currentNote, snippet: "\n## ")
                        } label: { Image(systemName: "textformat.size").foregroundStyle(NoteFlowColors.ink) }

                        Button {
                            appendMarkdown(to: currentNote, snippet: "**bold**")
                        } label: { Image(systemName: "bold").foregroundStyle(NoteFlowColors.ink) }

                        Button {
                            var copy = currentNote
                            copy.blocks.append(NoteBlock(type: "checklist", items: [ChecklistItem(id: UUID().uuidString.lowercased(), text: "", checked: false)]))
                            vm.updateNote(copy, debounce: false)
                        } label: { Image(systemName: "checklist").foregroundStyle(accent) }

                        Button {
                            var copy = currentNote
                            copy.blocks.append(NoteBlock(type: "bullet", bulletItems: [BulletItem(id: UUID().uuidString.lowercased(), text: "")]))
                            vm.updateNote(copy, debounce: false)
                        } label: { Image(systemName: "list.bullet").foregroundStyle(accent) }

                        Button {
                            var copy = currentNote
                            copy.blocks.append(NoteBlock(type: "code", code: "", language: "swift"))
                            vm.updateNote(copy, debounce: false)
                        } label: { Image(systemName: "chevron.left.forwardslash.chevron.right").foregroundStyle(accent) }

                        PhotosPicker(selection: $selectedPhotoItem, matching: .images) {
                            Image(systemName: "photo").foregroundStyle(accent)
                        }

                        Button { showFileImporter = true } label: {
                            Image(systemName: "paperclip").foregroundStyle(accent)
                        }
                    }
                    .font(.system(size: 16, weight: .semibold))
                    .padding(.horizontal, 18)
                    .padding(.vertical, 12)
                }
                .noteflowGlass(Capsule(), interactive: true)
                .padding(.horizontal, 16)
                .padding(.bottom, 12)
            }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItemGroup(placement: .topBarTrailing) {
                    Button {
                        var copy = currentNote
                        copy.isPinned.toggle()
                        vm.updateNote(copy, debounce: false)
                    } label: {
                        Image(systemName: currentNote.isPinned ? "pin.fill" : "pin")
                            .foregroundStyle(currentNote.isPinned ? accent : NoteFlowColors.muted)
                    }

                    Button {
                        if !currentNote.isLocked && !vm.hasPinCode {
                            onRequestPinSetup {
                                var copy = currentNote
                                copy.isLocked = true
                                vm.updateNote(copy, debounce: false)
                            }
                        } else {
                            var copy = currentNote
                            copy.isLocked.toggle()
                            vm.updateNote(copy, debounce: false)
                        }
                    } label: {
                        Image(systemName: currentNote.isLocked ? "lock.fill" : "lock.open")
                            .foregroundStyle(currentNote.isLocked ? NoteFlowColors.vaultViolet : NoteFlowColors.muted)
                    }

                    Button { showColors.toggle() } label: {
                        Image(systemName: "paintpalette")
                    }

                    Button(role: .destructive) {
                        vm.trashNote(currentNote.id)
                        dismiss()
                    } label: {
                        Image(systemName: "trash").foregroundStyle(NoteFlowColors.dangerRed)
                    }
                }
            }
            .onChange(of: selectedPhotoItem) { _, item in
                guard let item else { return }
                Task {
                    if let data = try? await item.loadTransferable(type: Data.self) {
                        await vm.uploadPhoto(to: currentNote.id, filename: "photo-\(Int(Date().timeIntervalSince1970)).jpg", mimeType: "image/jpeg", data: data)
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
                        await vm.uploadAttachment(to: currentNote.id, filename: url.lastPathComponent, mimeType: "application/octet-stream", data: data)
                    }
                }
            }
        )
    }

    private func appendMarkdown(to note: Note, snippet: String) {
        var copy = note
        if let idx = copy.blocks.lastIndex(where: { $0.type == "text" }) {
            copy.blocks[idx].content = (copy.blocks[idx].content ?? "") + snippet
        } else {
            copy.blocks.append(NoteBlock(type: "text", content: snippet))
        }
        vm.updateNote(copy, debounce: false)
    }

    @ViewBuilder
    private func blockView(block: NoteBlock, note: Note, accent: Color) -> some View {
        switch block.type {
        case "text":
            TextEditor(text: Binding(
                get: { block.content ?? "" },
                set: { val in
                    var copy = note
                    if let idx = copy.blocks.firstIndex(where: { $0.id == block.id }) {
                        copy.blocks[idx].content = val
                        vm.updateNote(copy)
                    }
                }
            ))
            .font(.noteflow(15.5))
            .foregroundStyle(NoteFlowColors.ink)
            .scrollContentBackground(.hidden)
            .frame(minHeight: 110)

        case "checklist":
            let items = block.items ?? []
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    Text("Checklist · \(items.filter(\.checked).count)/\(items.count)")
                        .font(.noteflow(12, weight: .semibold))
                        .foregroundStyle(NoteFlowColors.muted)
                    Spacer()
                    Button {
                        var copy = note
                        copy.blocks.removeAll { $0.id == block.id }
                        vm.updateNote(copy, debounce: false)
                    } label: { Image(systemName: "xmark").font(.caption).foregroundStyle(NoteFlowColors.muted) }
                }
                ForEach(items) { item in
                    HStack(spacing: 10) {
                        Button {
                            var copy = note
                            if let bi = copy.blocks.firstIndex(where: { $0.id == block.id }),
                               var list = copy.blocks[bi].items,
                               let ii = list.firstIndex(where: { $0.id == item.id }) {
                                list[ii].checked.toggle()
                                copy.blocks[bi].items = list
                                vm.updateNote(copy, debounce: false)
                            }
                        } label: {
                            Image(systemName: item.checked ? "checkmark.square.fill" : "square")
                                .foregroundStyle(item.checked ? accent : NoteFlowColors.muted)
                        }
                        TextField("To-do item…", text: Binding(
                            get: { item.text },
                            set: { val in
                                var copy = note
                                if let bi = copy.blocks.firstIndex(where: { $0.id == block.id }),
                                   var list = copy.blocks[bi].items,
                                   let ii = list.firstIndex(where: { $0.id == item.id }) {
                                    list[ii].text = val
                                    copy.blocks[bi].items = list
                                    vm.updateNote(copy)
                                }
                            }
                        ))
                        .font(.noteflow(15))
                        .strikethrough(item.checked)
                        .foregroundStyle(item.checked ? NoteFlowColors.muted : NoteFlowColors.ink)
                    }
                }
                Button {
                    var copy = note
                    if let bi = copy.blocks.firstIndex(where: { $0.id == block.id }) {
                        var list = copy.blocks[bi].items ?? []
                        list.append(ChecklistItem(id: UUID().uuidString.lowercased(), text: "", checked: false))
                        copy.blocks[bi].items = list
                        vm.updateNote(copy, debounce: false)
                    }
                } label: {
                    Label("Add item", systemImage: "plus")
                        .font(.noteflow(12.5, weight: .semibold))
                        .foregroundStyle(accent)
                }
            }
            .padding(12)
            .background(NoteFlowColors.bgSurface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(NoteFlowColors.borderSubtle, lineWidth: 1))

        case "bullet":
            let items = block.bulletItems ?? []
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    Text("Bullet List")
                        .font(.noteflow(12, weight: .semibold))
                        .foregroundStyle(NoteFlowColors.muted)
                    Spacer()
                    Button {
                        var copy = note
                        copy.blocks.removeAll { $0.id == block.id }
                        vm.updateNote(copy, debounce: false)
                    } label: { Image(systemName: "xmark").font(.caption).foregroundStyle(NoteFlowColors.muted) }
                }
                ForEach(items) { item in
                    HStack(spacing: 8) {
                        Circle().fill(accent).frame(width: 6, height: 6)
                        TextField("List item…", text: Binding(
                            get: { item.text },
                            set: { val in
                                var copy = note
                                if let bi = copy.blocks.firstIndex(where: { $0.id == block.id }),
                                   var list = copy.blocks[bi].bulletItems,
                                   let ii = list.firstIndex(where: { $0.id == item.id }) {
                                    list[ii].text = val
                                    copy.blocks[bi].bulletItems = list
                                    vm.updateNote(copy)
                                }
                            }
                        ))
                        .font(.noteflow(15))
                    }
                }
                Button {
                    var copy = note
                    if let bi = copy.blocks.firstIndex(where: { $0.id == block.id }) {
                        var list = copy.blocks[bi].bulletItems ?? []
                        list.append(BulletItem(id: UUID().uuidString.lowercased(), text: ""))
                        copy.blocks[bi].bulletItems = list
                        vm.updateNote(copy, debounce: false)
                    }
                } label: {
                    Label("Add bullet", systemImage: "plus")
                        .font(.noteflow(12.5, weight: .semibold))
                        .foregroundStyle(accent)
                }
            }
            .padding(12)
            .background(NoteFlowColors.bgSurface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(NoteFlowColors.borderSubtle, lineWidth: 1))

        case "code":
            VStack(alignment: .leading, spacing: 6) {
                HStack {
                    Text(block.language ?? "code")
                        .font(.noteflow(12, weight: .semibold))
                        .foregroundStyle(accent)
                    Spacer()
                    Button {
                        var copy = note
                        copy.blocks.removeAll { $0.id == block.id }
                        vm.updateNote(copy, debounce: false)
                    } label: { Image(systemName: "xmark").font(.caption).foregroundStyle(NoteFlowColors.muted) }
                }
                TextEditor(text: Binding(
                    get: { block.code ?? "" },
                    set: { val in
                        var copy = note
                        if let bi = copy.blocks.firstIndex(where: { $0.id == block.id }) {
                            copy.blocks[bi].code = val
                            vm.updateNote(copy)
                        }
                    }
                ))
                .font(.system(size: 13, design: .monospaced))
                .scrollContentBackground(.hidden)
                .frame(minHeight: 74)
            }
            .padding(12)
            .background(NoteFlowColors.bgElevated, in: RoundedRectangle(cornerRadius: 14, style: .continuous))

        case "photo":
            VStack(alignment: .leading, spacing: 6) {
                if let url = vm.api.resolveFileURL(block.url) {
                    AsyncImage(url: url) { img in
                        img.resizable().scaledToFill()
                    } placeholder: {
                        ProgressView().frame(maxWidth: .infinity, minHeight: 160)
                    }
                    .frame(maxHeight: 260)
                    .clipped()
                }
                TextField("Caption…", text: Binding(
                    get: { block.caption ?? "" },
                    set: { val in
                        var copy = note
                        if let bi = copy.blocks.firstIndex(where: { $0.id == block.id }) {
                            copy.blocks[bi].caption = val
                            vm.updateNote(copy)
                        }
                    }
                ))
                .font(.noteflow(12.5))
                .foregroundStyle(NoteFlowColors.muted)
                .padding(.horizontal, 10)
                .padding(.bottom, 8)
            }
            .background(NoteFlowColors.bgSurface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(NoteFlowColors.borderSubtle, lineWidth: 1))

        case "file":
            HStack(spacing: 12) {
                Image(systemName: "doc.fill")
                    .font(.title3)
                    .foregroundStyle(accent)
                VStack(alignment: .leading) {
                    Text(block.filename ?? "Attachment")
                        .font(.noteflow(14, weight: .semibold))
                        .lineLimit(1)
                    Text("\(max(1, (block.size ?? 0) / 1024)) KB")
                        .font(.noteflow(11.5))
                        .foregroundStyle(NoteFlowColors.muted)
                }
                Spacer()
                Button {
                    var copy = note
                    copy.blocks.removeAll { $0.id == block.id }
                    vm.updateNote(copy, debounce: false)
                } label: { Image(systemName: "xmark").foregroundStyle(NoteFlowColors.muted) }
            }
            .padding(12)
            .background(NoteFlowColors.bgSurface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(NoteFlowColors.borderSubtle, lineWidth: 1))

        default:
            EmptyView()
        }
    }
}
