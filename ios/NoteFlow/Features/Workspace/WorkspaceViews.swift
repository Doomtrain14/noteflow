import SwiftUI

// MARK: - Folders

struct FoldersView: View {
    @ObservedObject var vm: NoteFlowViewModel
    @State private var newName = ""
    @State private var pendingDeleteSection: NoteSection?
    @Environment(\.nfAccent) private var accent
    @Environment(\.nfRevealEpoch) private var revealEpoch

    var body: some View {
        let trimmed = newName.trimmingCharacters(in: .whitespaces)
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                NFScreenHeader(title: "Folders", subtitle: "\(vm.sections.count) \(vm.sections.count == 1 ? "folder" : "folders")")

                HStack(spacing: 8) {
                    NFTextField(placeholder: "New folder name…", text: $newName, systemImage: "folder.badge.plus", identifier: "newFolderField") {
                        create()
                    }
                    Button("Add", action: create)
                        .buttonStyle(NFPrimaryButtonStyle(fullWidth: false))
                        .disabled(trimmed.isEmpty)
                }
                .padding(.bottom, 4)

                folderRow(
                    icon: "tray.full.fill",
                    title: "All notes",
                    subtitle: "\(vm.activeNotes.count) total notes",
                    onOpen: { open(sectionId: nil) },
                    onDelete: nil
                )
                .nfBubbleReveal(itemKey: "folder|all", revealKey: "folders-\(revealEpoch)", staggerIndex: 0)

                ForEach(Array(vm.sections.enumerated()), id: \.element.id) { index, section in
                    let count = vm.activeNotes.filter { $0.sectionId == section.id }.count
                    folderRow(
                        icon: "folder.fill",
                        title: section.name,
                        subtitle: "\(count) \(count == 1 ? "note" : "notes")",
                        onOpen: { open(sectionId: section.id) },
                        onDelete: { pendingDeleteSection = section }
                    )
                    .nfBubbleReveal(
                        itemKey: "folder|\(section.id)",
                        revealKey: "folders-\(revealEpoch)",
                        staggerIndex: NFReveal.staggerIndex(forPosition: index + 1)
                    )
                    .transition(.opacity.combined(with: .scale(scale: 0.42)))
                }
            }
            .padding(16)
            .padding(.bottom, 24)
            .frame(maxWidth: 720)
            .frame(maxWidth: .infinity)
            .animation(NFMotion.snappy, value: vm.sections.map(\.id))
        }
        .scrollDismissesKeyboard(.immediately)
        .nfDismissKeyboardOnTap()
        .background(NoteFlowColors.bgCanvas.ignoresSafeArea())
        .alert(
            "Delete folder?",
            isPresented: Binding(
                get: { pendingDeleteSection != nil },
                set: { if !$0 { pendingDeleteSection = nil } }
            ),
            presenting: pendingDeleteSection
        ) { section in
            Button("Cancel", role: .cancel) { pendingDeleteSection = nil }
            Button("Delete", role: .destructive) {
                NoteFlowHaptics.tap()
                vm.deleteSection(section.id)
                pendingDeleteSection = nil
            }
        } message: { section in
            Text("Delete \"\(section.name)\"? Notes inside will stay in Unfiled.")
        }
    }

    private func create() {
        let trimmed = newName.trimmingCharacters(in: .whitespaces)
        guard !trimmed.isEmpty else { return }
        NoteFlowHaptics.tap()
        vm.createSection(name: trimmed)
        newName = ""
    }

    private func open(sectionId: String?) {
        NoteFlowHaptics.tick()
        vm.activeSectionId = sectionId
        vm.activeTag = nil
        vm.quickFilter = .all
        vm.activeTab = .notes
    }

    private func folderRow(icon: String, title: String, subtitle: String, onOpen: @escaping () -> Void, onDelete: (() -> Void)?) -> some View {
        HStack(spacing: 12) {
            Button(action: onOpen) {
                HStack(spacing: 12) {
                    NFTile(systemImage: icon, tint: accent, size: 40)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(title)
                            .font(.noteflow(15.5, weight: .semibold))
                            .foregroundStyle(NoteFlowColors.ink)
                            .lineLimit(1)
                        Text(subtitle)
                            .font(.noteflow(12.5))
                            .foregroundStyle(NoteFlowColors.muted)
                    }
                    Spacer(minLength: 0)
                    Image(systemName: "chevron.right")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(NoteFlowColors.muted)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(NFPressStyle(scale: 0.98))
            .accessibilityIdentifier("openFolder-\(title)")

            if let onDelete {
                NFIconButton(systemImage: "trash", tint: NoteFlowColors.dangerRed, label: "Delete folder \(title)", action: onDelete)
                    .accessibilityIdentifier("deleteFolder-\(title)")
            }
        }
        .padding(12)
        .nfCard()
    }
}

// MARK: - Tags

struct TagsView: View {
    @ObservedObject var vm: NoteFlowViewModel
    @Environment(\.nfAccent) private var accent
    @Environment(\.nfRevealEpoch) private var revealEpoch

    var body: some View {
        let tags = vm.allTags
        let maxCount = max(1, tags.map(\.count).max() ?? 1)

        ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                NFScreenHeader(title: "Tags", subtitle: "\(tags.count) \(tags.count == 1 ? "tag" : "tags")")
                    .padding(.bottom, 4)

                if tags.isEmpty {
                    NFEmptyState(systemImage: "number", tint: accent, title: "No tags yet", message: "Add #tags inside any note to group ideas here.")
                        .frame(maxWidth: .infinity)
                        .padding(.top, 40)
                } else {
                    ForEach(Array(tags.enumerated()), id: \.element.tag) { index, item in
                        tagRow(tag: item.tag, count: item.count, maxCount: maxCount)
                            .nfBubbleReveal(
                                itemKey: "tag|\(item.tag)",
                                revealKey: "tags-\(revealEpoch)",
                                staggerIndex: NFReveal.staggerIndex(forPosition: index)
                            )
                    }
                }
            }
            .padding(16)
            .padding(.bottom, 24)
            .frame(maxWidth: 720)
            .frame(maxWidth: .infinity)
        }
        .background(NoteFlowColors.bgCanvas.ignoresSafeArea())
    }

    private func tagRow(tag: String, count: Int, maxCount: Int) -> some View {
        let share = max(0.08, CGFloat(count) / CGFloat(maxCount))
        return Button {
            NoteFlowHaptics.tick()
            vm.activeTag = tag
            vm.activeSectionId = nil
            vm.quickFilter = .all
            vm.activeTab = .notes
        } label: {
            HStack(spacing: 12) {
                NFTile(systemImage: "number", tint: accent, size: 36)
                Text(tag)
                    .font(.noteflow(15.5, weight: .semibold))
                    .foregroundStyle(NoteFlowColors.ink)
                    .lineLimit(1)
                Spacer(minLength: 0)
                NFChip(text: "\(count)")
            }
            .padding(12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(alignment: .leading) {
                GeometryReader { geo in
                    Rectangle()
                        .fill(accent.opacity(0.06))
                        .frame(width: geo.size.width * share)
                }
            }
            .nfCard()
        }
        .buttonStyle(NFPressStyle(scale: 0.985))
    }
}

// MARK: - Locked vault

struct LockedVaultView: View {
    @ObservedObject var vm: NoteFlowViewModel
    let isTablet: Bool
    var onOpenNote: (String) -> Void
    var onCreateNote: () -> Void
    var onRequestUnlock: () -> Void
    var onRequestPinSetup: () -> Void

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.nfAccent) private var accent
    @Environment(\.nfRevealEpoch) private var revealEpoch

    private func cardContext(positions: [String: Int]) -> NoteCardContext {
        NoteCardContext(
            sections: vm.sections,
            dark: colorScheme == .dark,
            vaultUnlocked: true,
            isTrash: false,
            accent: accent,
            selectedId: isTablet ? vm.activeNoteId : nil,
            resolveURL: vm.api.resolveFileURL,
            onRestore: { _ in },
            onDelete: { _ in },
            revealKey: "locked-\(revealEpoch)-\(vm.pinUnlocked)",
            revealPositions: positions
        )
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                NFScreenHeader(title: "Locked", subtitle: vm.pinUnlocked ? "Vault unlocked" : "Protected with your Vault PIN")
                    .padding(.bottom, 4)
                content
            }
            .padding(16)
            .padding(.bottom, 24)
            .animation(.spring(response: 0.4, dampingFraction: 0.85), value: vm.pinUnlocked)
        }
        .background(NoteFlowColors.bgCanvas.ignoresSafeArea())
    }

    @ViewBuilder
    private var content: some View {
        if !vm.hasPinCode {
            NFEmptyState(
                systemImage: "lock.shield.fill",
                tint: NoteFlowColors.vaultViolet,
                title: "Set up your Vault PIN",
                message: "Protect sensitive notes with a 4 or 6-digit PIN synced across iOS, Android, and Web.",
                actionTitle: "Create Vault PIN",
                action: onRequestPinSetup
            )
            .frame(maxWidth: .infinity)
            .padding(.top, 24)
        } else if !vm.pinUnlocked {
            NFEmptyState(
                systemImage: "lock.fill",
                tint: NoteFlowColors.vaultViolet,
                title: "Vault is locked",
                message: "\(vm.lockedNotes.count) protected \(vm.lockedNotes.count == 1 ? "note is" : "notes are") hidden.",
                actionTitle: "Unlock with PIN",
                action: onRequestUnlock,
                secondaryTitle: vm.biometricEnabled ? "Face ID" : nil,
                secondaryImage: "faceid",
                secondaryAction: vm.biometricEnabled ? unlockWithBiometrics : nil
            )
            .frame(maxWidth: .infinity)
            .padding(.top, 24)
        } else {
            HStack(spacing: 8) {
                NFChip(text: "Unlocked · \(vm.lockedNotes.count)", systemImage: "lock.open.fill", tint: NoteFlowColors.successGreen)
                Spacer()
                Button {
                    NoteFlowHaptics.tap()
                    vm.pinUnlocked = false
                } label: {
                    Label("Lock", systemImage: "lock.fill")
                }
                .buttonStyle(NFSecondaryButtonStyle(height: 36, fullWidth: false))
                Button(action: onCreateNote) {
                    Label("New", systemImage: "plus")
                }
                .buttonStyle(NFPrimaryButtonStyle(height: 36, fullWidth: false))
            }

            if vm.lockedNotes.isEmpty {
                NFEmptyState(systemImage: "lock.doc", tint: NoteFlowColors.vaultViolet, title: "No locked notes", message: "Lock any note from its editor toolbar to keep it here.")
                    .frame(maxWidth: .infinity)
                    .padding(.top, 16)
            }

            let sorted = NoteOrganizer.sorted(vm.lockedNotes, by: vm.sortOrder)
            let context = cardContext(positions: NFReveal.flatPositions([(id: "locked", items: sorted.map(\.id))]))
            ForEach(sorted) { note in
                NoteCard(note: note, style: .list, context: context) { onOpenNote(note.id) }
                    .nfNoteReveal(group: "locked", noteId: note.id, context: context)
            }
        }
    }

    private func unlockWithBiometrics() {
        Task { await vm.unlockWithBiometrics() }
    }
}

// MARK: - PIN sheet

struct PinSheetView: View {
    let isSetup: Bool
    let expectedLength: Int
    let onSubmit: (String) async -> Bool

    @Environment(\.dismiss) private var dismiss
    @Environment(\.nfAccent) private var accent

    @State private var targetLen: Int = 4
    @State private var pin = ""
    @State private var firstPin: String?
    @State private var error: String?
    @State private var shakes: CGFloat = 0

    private var activeLen: Int { isSetup ? targetLen : (expectedLength == 6 ? 6 : 4) }

    private static let keypad: [[String]] = [["1", "2", "3"], ["4", "5", "6"], ["7", "8", "9"], ["", "0", "DEL"]]

    var body: some View {
        VStack(spacing: 14) {
            NFTile(systemImage: isSetup ? "lock.shield.fill" : "lock.fill", tint: NoteFlowColors.vaultViolet, size: 48)
            Text(isSetup ? (firstPin == nil ? "Create vault PIN" : "Confirm vault PIN") : "Unlock vault")
                .font(.noteflow(20, weight: .bold))
                .foregroundStyle(NoteFlowColors.ink)
            Text(isSetup && firstPin == nil ? "Protect private notes with a PIN synced across devices." : "Enter your \(activeLen)-digit PIN.")
                .font(.noteflow(13))
                .foregroundStyle(NoteFlowColors.muted)
                .multilineTextAlignment(.center)

            if isSetup && firstPin == nil {
                Picker("PIN length", selection: $targetLen) {
                    Text("4-digit").tag(4)
                    Text("6-digit").tag(6)
                }
                .pickerStyle(.segmented)
                .frame(width: 220)
                .onChange(of: targetLen) { _, _ in pin = "" }
            }

            dots
                .padding(.vertical, 6)
                .modifier(NFShake(animatableData: shakes))

            Text(error ?? " ")
                .font(.noteflow(12.5, weight: .semibold))
                .foregroundStyle(NoteFlowColors.dangerRed)

            VStack(spacing: 8) {
                ForEach(Self.keypad, id: \.self) { row in
                    HStack(spacing: 8) {
                        ForEach(row, id: \.self) { key in
                            keyButton(key)
                        }
                    }
                }
            }

            Button("Cancel") { dismiss() }
                .buttonStyle(NFGhostButtonStyle(height: 36, fontSize: 14))
        }
        .padding(.horizontal, 24)
        .padding(.top, 24)
        .padding(.bottom, 12)
        .frame(maxWidth: 420)
        .onAppear { targetLen = expectedLength == 6 ? 6 : 4 }
        .presentationDetents([.height(640), .large])
        .presentationDragIndicator(.visible)
        .presentationBackground(NoteFlowColors.bgSurface)
    }

    private var dots: some View {
        HStack(spacing: 14) {
            ForEach(0..<activeLen, id: \.self) { idx in
                let filled = idx < pin.count
                Circle()
                    .fill(filled ? accent : NoteFlowColors.bgElevated)
                    .overlay(Circle().strokeBorder(filled ? accent : NoteFlowColors.borderStrong, lineWidth: 1.5))
                    .frame(width: 14, height: 14)
                    .scaleEffect(filled ? 1.12 : 1)
                    .animation(.spring(response: 0.3, dampingFraction: 0.5), value: filled)
            }
        }
    }

    @ViewBuilder
    private func keyButton(_ key: String) -> some View {
        if key.isEmpty {
            Color.clear.frame(maxWidth: .infinity, maxHeight: 52)
        } else {
            let shape = RoundedRectangle(cornerRadius: NFRadius.card, style: .continuous)
            Button {
                handleKey(key)
            } label: {
                Group {
                    if key == "DEL" {
                        Image(systemName: "delete.left")
                            .font(.system(size: 18, weight: .semibold))
                            .foregroundStyle(NoteFlowColors.muted)
                    } else {
                        Text(key)
                            .font(.noteflow(22, weight: .semibold))
                            .foregroundStyle(NoteFlowColors.ink)
                    }
                }
                .frame(maxWidth: .infinity)
                .frame(height: 52)
                .background(NoteFlowColors.bgElevated, in: shape)
                .overlay(shape.strokeBorder(NoteFlowColors.borderSubtle, lineWidth: 1))
            }
            .buttonStyle(NFPressStyle(scale: 0.92))
            .accessibilityLabel(key == "DEL" ? "Delete" : key)
        }
    }

    private func fail(_ message: String) {
        error = message
        pin = ""
        NoteFlowHaptics.error()
        withAnimation(.linear(duration: 0.42)) { shakes += 1 }
    }

    private func handleKey(_ key: String) {
        NoteFlowHaptics.tick()
        if key == "DEL" {
            if !pin.isEmpty { pin.removeLast() }
            return
        }
        guard pin.count < activeLen else { return }
        pin.append(key)
        error = nil
        guard pin.count == activeLen else { return }

        if isSetup && firstPin == nil {
            firstPin = pin
            pin = ""
        } else if isSetup && firstPin != pin {
            firstPin = nil
            fail("PINs do not match")
        } else {
            let candidate = pin
            Task {
                let ok = await onSubmit(candidate)
                if ok {
                    dismiss()
                } else {
                    fail("Incorrect PIN")
                }
            }
        }
    }
}
