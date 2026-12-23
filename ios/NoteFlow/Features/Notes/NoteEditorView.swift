import PhotosUI
import SwiftUI
import UniformTypeIdentifiers

private let codeLanguages = ["plaintext", "typescript", "javascript", "python", "swift", "kotlin", "go", "sql", "bash", "json", "html", "css"]

/// Note editor. On phones it is pushed on the tab's NavigationStack (native back button and
/// toolbar); on iPad it fills the split view's detail column.
struct NoteEditorView: View {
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
        return ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                if showColors {
                    colorRow(current)
                        .transition(.move(edge: .top).combined(with: .opacity))
                }

                TextField("", text: titleBinding, prompt: Text("Note title…").foregroundColor(NoteFlowColors.muted))
                    .font(.noteflow(26, weight: .bold))
                    .foregroundStyle(NoteFlowColors.ink)
                    .tint(accent)
                    .submitLabel(.done)
                    .accessibilityIdentifier("noteTitle")

                metaRow(current)

                ForEach(current.blocks) { block in
                    blockView(block, photoOrder: photoOrder)
                        .transition(blockTransition)
                }
            }
            .padding(.horizontal, 18)
            .padding(.top, 8)
            .padding(.bottom, 24)
            .frame(maxWidth: 760)
            .frame(maxWidth: .infinity)
            .animation(reduceMotion ? NFMotion.quick : .easeOut(duration: 0.2), value: current.blocks.map(\.id))
            .animation(.spring(response: 0.32, dampingFraction: 0.85), value: showColors)
        }
        .scrollDismissesKeyboard(.interactively)
        .safeAreaInset(edge: .bottom, spacing: 0) {
            formatBar
                .padding(.horizontal, 12)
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
                NoteFlowHaptics.tap()
                vm.trashNote(current.id)
                onClose()
            } label: {
                Image(systemName: "trash")
            }
            .accessibilityLabel("Move to trash")
        }
    }

    // MARK: Format bar

    private var formatBar: some View {
        ViewThatFits(in: .horizontal) {
            formatBarContent
            ScrollView(.horizontal, showsIndicators: false) {
                formatBarContent
                    .padding(.horizontal, 2)
                    .padding(.vertical, 4)
            }
        }
        .frame(maxWidth: .infinity)
    }

    @ViewBuilder
    private var formatBarContent: some View {
        if #available(iOS 26.0, *) {
            GlassEffectContainer(spacing: 10) {
                HStack(spacing: 10) {
                    textTools
                        .padding(.horizontal, 6)
                        .glassEffect(.regular.interactive(), in: Capsule())
                    blockTools
                        .padding(.horizontal, 6)
                        .glassEffect(.regular.interactive(), in: Capsule())
                }
            }
        } else {
            HStack(spacing: 10) {
                textTools
                    .padding(.horizontal, 6)
                    .background(.ultraThinMaterial, in: Capsule())
                    .overlay(Capsule().strokeBorder(NoteFlowColors.borderSubtle, lineWidth: 1))
                    .shadow(color: .black.opacity(0.12), radius: 8, y: 3)
                blockTools
                    .padding(.horizontal, 6)
                    .background(.ultraThinMaterial, in: Capsule())
                    .overlay(Capsule().strokeBorder(NoteFlowColors.borderSubtle, lineWidth: 1))
                    .shadow(color: .black.opacity(0.12), radius: 8, y: 3)
            }
        }
    }

    private var textTools: some View {
        HStack(spacing: 0) {
            toolButton("textformat.size", label: "Heading") { appendMarkdown("\n## ") }
            toolButton("bold", label: "Bold") { appendMarkdown("**bold**") }
            toolButton("italic", label: "Italic") { appendMarkdown("_italic_") }
            toolButton("text.quote", label: "Quote") { appendMarkdown("\n> ") }
        }
    }

    private var blockTools: some View {
        HStack(spacing: 0) {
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
                    .frame(width: 36, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(NFPressStyle(scale: 0.86))
            .accessibilityLabel("Add photo")
            toolButton("paperclip", tint: accent, label: "Attach file") { showFileImporter = true }
        }
    }

    private func toolButton(_ systemImage: String, tint: Color? = nil, label: String, action: @escaping () -> Void) -> some View {
        Button {
            NoteFlowHaptics.tick()
            action()
        } label: {
            Image(systemName: systemImage)
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(tint ?? NoteFlowColors.ink)
                .frame(width: 36, height: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(NFPressStyle(scale: 0.86))
        .accessibilityLabel(label)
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

    // MARK: Blocks

    @ViewBuilder
    private func blockView(_ block: NoteBlock, photoOrder: [String: Int]) -> some View {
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
            photoBlock(block, order: photoOrder[block.id])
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
        let binding = Binding<String>(
            get: { text },
            set: { value in mutateBlock(block.id) { $0.content = value } }
        )
        return TextEditor(text: binding)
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
            .accessibilityIdentifier("textBlock")
    }

    private func checklistBlock(_ block: NoteBlock) -> some View {
        let items = block.items ?? []
        let done = items.filter(\.checked).count
        let progress = items.isEmpty ? 0 : Double(done) / Double(items.count)
        let complete = !items.isEmpty && done == items.count

        return VStack(alignment: .leading, spacing: 6) {
            blockHeader(icon: "checklist", title: "Checklist · \(done)/\(items.count)", blockId: block.id) {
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
                mutateBlock(block.id, debounce: false) { b in
                    b.items = (b.items ?? []) + [ChecklistItem(id: newId(), text: "", checked: false)]
                }
            } label: {
                Label("Add item", systemImage: "plus")
            }
            .buttonStyle(NFGhostButtonStyle())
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

    private func bulletBlock(_ block: NoteBlock) -> some View {
        let items = block.bulletItems ?? []
        return VStack(alignment: .leading, spacing: 8) {
            blockHeader(icon: "list.bullet", title: "Bullet list", blockId: block.id) { EmptyView() }
            ForEach(items) { item in
                bulletRow(block: block, item: item)
            }
            Button {
                mutateBlock(block.id, debounce: false) { b in
                    b.bulletItems = (b.bulletItems ?? []) + [BulletItem(id: newId(), text: "")]
                }
            } label: {
                Label("Add bullet", systemImage: "plus")
            }
            .buttonStyle(NFGhostButtonStyle())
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
                removeButton(block.id)
            }
            TextEditor(text: codeBinding)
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
                removeButton(block.id)
                    .background(.ultraThinMaterial, in: Circle())
                    .padding(8)
            }
            TextField("", text: captionBinding, prompt: Text("Add a caption…").foregroundColor(NoteFlowColors.muted))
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
