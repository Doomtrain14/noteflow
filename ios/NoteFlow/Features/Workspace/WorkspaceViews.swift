import SwiftUI

// MARK: - Folders

struct FoldersView: View {
    @ObservedObject var vm: NoteFlowViewModel
    @State private var newName = ""
    @Environment(\.nfAccent) private var accent

    var body: some View {
        let trimmed = newName.trimmingCharacters(in: .whitespaces)
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                NFScreenHeader(title: "Folders", subtitle: "\(vm.sections.count) \(vm.sections.count == 1 ? "folder" : "folders")")

                HStack(spacing: 8) {
                    NFTextField(placeholder: "New folder name…", text: $newName, systemImage: "folder.badge.plus") {
                        create()
                    }
                    Button("Add", action: create)
                        .buttonStyle(NFButtonStyle(kind: .primary, height: 44))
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

                ForEach(vm.sections) { section in
                    let count = vm.activeNotes.filter { $0.sectionId == section.id }.count
                    folderRow(
                        icon: "folder.fill",
                        title: section.name,
                        subtitle: "\(count) \(count == 1 ? "note" : "notes")",
                        onOpen: { open(sectionId: section.id) },
                        onDelete: { vm.deleteSection(section.id) }
                    )
                    .transition(.opacity.combined(with: .move(edge: .top)))
                }
            }
            .padding(16)
            .padding(.bottom, 110)
            .animation(.spring(response: 0.38, dampingFraction: 0.85), value: vm.sections.map(\.id))
        }
        .scrollDismissesKeyboard(.interactively)
        .nfMinimizeOnScroll { vm.setTabBarMinimized($0) }
        .background(NoteFlowColors.bgCanvas.ignoresSafeArea())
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

            if let onDelete {
                NFIconButton(systemImage: "trash", tint: NoteFlowColors.dangerRed, label: "Delete folder \(title)", action: onDelete)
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
                    ForEach(tags, id: \.tag) { item in
                        Button {
                            NoteFlowHaptics.tick()
                            vm.activeTag = item.tag
                            vm.activeSectionId = nil
                            vm.quickFilter = .all
                            vm.activeTab = .notes
                        } label: {
                            HStack(spacing: 12) {
                                NFTile(systemImage: "number", tint: accent, size: 36)
                                Text(item.tag)
                                    .font(.noteflow(15.5, weight: .semibold))
                                    .foregroundStyle(NoteFlowColors.ink)
                                    .lineLimit(1)
                                Spacer(minLength: 0)
                                NFChip(text: "\(item.count)")
                            }
                            .padding(12)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(alignment: .leading) {
                                GeometryReader { geo in
                                    Rectangle()
                                        .fill(accent.opacity(0.06))
                                        .frame(width: geo.size.width * max(0.08, CGFloat(item.count) / CGFloat(maxCount)))
                                }
                            }
                            .nfCard()
                        }
                        .buttonStyle(NFPressStyle(scale: 0.985))
                    }
                }
            }
            .padding(16)
            .padding(.bottom, 110)
        }
        .nfMinimizeOnScroll { vm.setTabBarMinimized($0) }
        .background(NoteFlowColors.bgCanvas.ignoresSafeArea())
    }
}

// MARK: - Locked vault

struct LockedVaultView: View {
    @ObservedObject var vm: NoteFlowViewModel
    var onOpenNote: (String) -> Void
    var onCreateNote: () -> Void
    var onRequestUnlock: () -> Void
    var onRequestPinSetup: () -> Void

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.nfAccent) private var accent

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                NFScreenHeader(title: "Locked", subtitle: vm.pinUnlocked ? "Vault unlocked" : "Protected with your Vault PIN")
                    .padding(.bottom, 4)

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
                        .buttonStyle(NFButtonStyle(kind: .secondary, height: 34, horizontalPadding: 12, fontSize: 13))
                        Button(action: onCreateNote) {
                            Label("New", systemImage: "plus")
                        }
                        .buttonStyle(NFButtonStyle(kind: .primary, height: 34, horizontalPadding: 12, fontSize: 13))
                    }

                    if vm.lockedNotes.isEmpty {
                        NFEmptyState(systemImage: "lock.doc", tint: NoteFlowColors.vaultViolet, title: "No locked notes", message: "Lock any note from its editor toolbar to keep it here.")
                            .frame(maxWidth: .infinity)
                            .padding(.top, 16)
                    }

                    ForEach(vm.lockedNotes) { note in
                        NoteCardRow(
                            note: note,
                            section: vm.sections.first { $0.id == note.sectionId },
                            selected: false,
                            dark: colorScheme == .dark,
                            vaultUnlocked: true,
                            accent: accent,
                            resolveURL: vm.api.resolveFileURL,
                            onTap: { onOpenNote(note.id) }
                        )
                    }
                }
            }
            .padding(16)
            .padding(.bottom, 110)
            .animation(.spring(response: 0.4, dampingFraction: 0.85), value: vm.pinUnlocked)
        }
        .nfMinimizeOnScroll { vm.setTabBarMinimized($0) }
        .background(NoteFlowColors.bgCanvas.ignoresSafeArea())
    }

    private func unlockWithBiometrics() {
        Task { await vm.unlockWithBiometrics() }
    }
}

// MARK: - Settings

struct SettingsView: View {
    @ObservedObject var vm: NoteFlowViewModel
    var onRequestPinSetup: () -> Void

    @State private var serverDraft = ""
    @Environment(\.nfAccent) private var accent

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                NFScreenHeader(title: "Settings")
                    .padding(.bottom, 4)
                accountCard
                appearanceCard
                securityCard
                syncCard

                let ver = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "0.1.0"
                Text("NoteFlow v\(ver)")
                    .font(.noteflow(12))
                    .foregroundStyle(NoteFlowColors.muted)
                    .frame(maxWidth: .infinity, alignment: .center)
                    .padding(.top, 4)
            }
            .padding(16)
            .padding(.bottom, 110)
            .frame(maxWidth: 720)
            .frame(maxWidth: .infinity)
        }
        .scrollDismissesKeyboard(.interactively)
        .nfMinimizeOnScroll { vm.setTabBarMinimized($0) }
        .background(NoteFlowColors.bgCanvas.ignoresSafeArea())
        .onAppear { serverDraft = vm.serverURL }
    }

    private func sectionHeader(icon: String, title: String, subtitle: String?) -> some View {
        HStack(spacing: 12) {
            NFTile(systemImage: icon, tint: accent, size: 36)
            VStack(alignment: .leading, spacing: 1) {
                Text(title)
                    .font(.noteflow(16, weight: .bold))
                    .foregroundStyle(NoteFlowColors.ink)
                if let subtitle {
                    Text(subtitle)
                        .font(.noteflow(12.5))
                        .foregroundStyle(NoteFlowColors.muted)
                }
            }
            Spacer(minLength: 0)
        }
    }

    private var accountCard: some View {
        HStack(spacing: 12) {
            Text(String((vm.user?.username ?? "U").prefix(2)).uppercased())
                .font(.noteflow(16, weight: .bold))
                .foregroundStyle(.white)
                .frame(width: 46, height: 46)
                .background(accent, in: RoundedRectangle(cornerRadius: NFRadius.lg, style: .continuous))
            VStack(alignment: .leading, spacing: 2) {
                Text(vm.user?.username ?? "")
                    .font(.noteflow(16, weight: .bold))
                    .foregroundStyle(NoteFlowColors.ink)
                Text(vm.user?.email ?? "")
                    .font(.noteflow(12.5))
                    .foregroundStyle(NoteFlowColors.muted)
                    .lineLimit(1)
            }
            Spacer(minLength: 8)
            Button {
                vm.logout()
            } label: {
                Label("Sign out", systemImage: "rectangle.portrait.and.arrow.right")
            }
            .buttonStyle(NFButtonStyle(kind: .danger, height: 36, horizontalPadding: 12, fontSize: 13))
        }
        .padding(14)
        .nfCard()
    }

    private var appearanceCard: some View {
        VStack(alignment: .leading, spacing: 14) {
            sectionHeader(icon: "paintpalette.fill", title: "Appearance", subtitle: "Gallery Daylight and One Dark Pro with 9 accents.")
            NFSegmented(
                options: [(NoteFlowThemeMode.light, "Light"), (NoteFlowThemeMode.dark, "Dark"), (NoteFlowThemeMode.system, "System")],
                selection: Binding(get: { vm.themeMode }, set: { vm.setThemeMode($0) })
            )
            Text("Accent color")
                .font(.noteflow(12.5, weight: .semibold))
                .foregroundStyle(NoteFlowColors.muted)
            HStack(spacing: 0) {
                ForEach(NOTEFLOW_ACCENT_PRESETS) { preset in
                    let selected = vm.accentHex.lowercased() == preset.hex.lowercased()
                    Button {
                        NoteFlowHaptics.tick()
                        withAnimation(.easeOut(duration: 0.2)) { vm.setAccentHex(preset.hex) }
                    } label: {
                        RoundedRectangle(cornerRadius: NFRadius.md, style: .continuous)
                            .fill(Color(hex: preset.hex))
                            .frame(width: 30, height: 30)
                            .overlay {
                                if selected {
                                    Image(systemName: "checkmark")
                                        .font(.system(size: 12, weight: .bold))
                                        .foregroundStyle(.white)
                                }
                            }
                            .padding(3)
                            .overlay(
                                RoundedRectangle(cornerRadius: NFRadius.lg, style: .continuous)
                                    .strokeBorder(selected ? NoteFlowColors.ink : Color.clear, lineWidth: 2)
                            )
                            .scaleEffect(selected ? 1.06 : 1)
                            .animation(.spring(response: 0.3, dampingFraction: 0.6), value: selected)
                    }
                    .buttonStyle(NFPressStyle(scale: 0.88))
                    .frame(maxWidth: .infinity)
                    .accessibilityLabel(preset.name)
                }
            }
        }
        .padding(14)
        .nfCard()
    }

    private var securityCard: some View {
        let pinSubtitle = vm.hasPinCode ? "Vault PIN set (\(vm.pinCodeLength ?? 4)-digit)." : "No vault PIN configured yet."
        return VStack(alignment: .leading, spacing: 12) {
            sectionHeader(icon: "lock.fill", title: "Note lock & biometrics", subtitle: pinSubtitle)
            HStack(spacing: 8) {
                Button(action: onRequestPinSetup) {
                    Label(vm.hasPinCode ? "Change PIN" : "Set vault PIN", systemImage: "key.fill")
                }
                .buttonStyle(NFButtonStyle(kind: .secondary, height: 38, horizontalPadding: 14, fontSize: 13.5))
                if vm.hasPinCode {
                    Button {
                        Task { await vm.removePinCode() }
                    } label: {
                        Label("Remove PIN", systemImage: "trash")
                    }
                    .buttonStyle(NFButtonStyle(kind: .danger, height: 38, horizontalPadding: 14, fontSize: 13.5))
                }
            }
            Rectangle()
                .fill(NoteFlowColors.borderSubtle)
                .frame(height: 1)
            Toggle(isOn: Binding(get: { vm.biometricEnabled }, set: { vm.setBiometricEnabled($0) })) {
                toggleLabel("Face ID / Touch ID unlock", "Open the vault with device biometrics.")
            }
            .toggleStyle(NFSwitchStyle())
            Toggle(isOn: Binding(get: { vm.user?.autoRelock == true }, set: { vm.setAutoRelock($0) })) {
                toggleLabel("Auto-relock vault", "Lock protected notes when you leave the app.")
            }
            .toggleStyle(NFSwitchStyle())
        }
        .padding(14)
        .nfCard()
    }

    private func toggleLabel(_ title: String, _ subtitle: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(title)
                .font(.noteflow(15, weight: .medium))
                .foregroundStyle(NoteFlowColors.ink)
            Text(subtitle)
                .font(.noteflow(12.5))
                .foregroundStyle(NoteFlowColors.muted)
        }
    }

    private var syncCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            sectionHeader(icon: "server.rack", title: "Server & offline sync", subtitle: nil)
            HStack {
                NFChip(
                    text: vm.isOffline ? "Offline" : "Connected",
                    systemImage: vm.isOffline ? "icloud.slash" : "checkmark.icloud.fill",
                    tint: vm.isOffline ? NoteFlowColors.warningAmber : NoteFlowColors.successGreen
                )
                Spacer()
                Text(vm.pendingOpsCount > 0 ? "\(vm.pendingOpsCount) change(s) queued" : "All notes synced")
                    .font(.noteflow(12.5))
                    .foregroundStyle(NoteFlowColors.muted)
            }
            HStack(spacing: 8) {
                NFTextField(placeholder: "https://notes.yourdomain.com", text: $serverDraft, keyboard: .URL, height: 42, fontSize: 14) {
                    Task { await vm.updateServerURL(serverDraft) }
                }
                Button("Save") {
                    Task { await vm.updateServerURL(serverDraft) }
                }
                .buttonStyle(NFButtonStyle(kind: .secondary, height: 42))
            }
            Button {
                Task { await vm.syncNow() }
            } label: {
                HStack(spacing: 8) {
                    Image(systemName: "arrow.triangle.2.circlepath")
                        .rotationEffect(.degrees(vm.isSyncing ? 360 : 0))
                        .animation(vm.isSyncing ? Animation.linear(duration: 0.9).repeatForever(autoreverses: false) : Animation.default, value: vm.isSyncing)
                    Text(vm.isSyncing ? "Syncing…" : "Sync now")
                }
            }
            .buttonStyle(NFButtonStyle(kind: .primary, height: 44, fullWidth: true))
            .disabled(vm.isSyncing)
        }
        .padding(14)
        .nfCard()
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
                NFSegmented(options: [(4, "4-digit"), (6, "6-digit")], selection: $targetLen)
                    .frame(width: 210)
                    .onChange(of: targetLen) { _, _ in pin = "" }
            }

            HStack(spacing: 14) {
                ForEach(0..<activeLen, id: \.self) { idx in
                    let filled = idx < pin.count
                    RoundedRectangle(cornerRadius: 3, style: .continuous)
                        .fill(filled ? accent : NoteFlowColors.bgElevated)
                        .overlay(
                            RoundedRectangle(cornerRadius: 3, style: .continuous)
                                .strokeBorder(filled ? accent : NoteFlowColors.borderStrong, lineWidth: 1.5)
                        )
                        .frame(width: 14, height: 14)
                        .rotationEffect(.degrees(filled ? 45 : 0))
                        .scaleEffect(filled ? 1.12 : 1)
                        .animation(.spring(response: 0.3, dampingFraction: 0.5), value: filled)
                }
            }
            .padding(.vertical, 6)
            .modifier(NFShake(animatableData: shakes))

            Text(error ?? " ")
                .font(.noteflow(12.5, weight: .semibold))
                .foregroundStyle(NoteFlowColors.dangerRed)

            let grid = [["1", "2", "3"], ["4", "5", "6"], ["7", "8", "9"], ["", "0", "DEL"]]
            VStack(spacing: 8) {
                ForEach(grid, id: \.self) { row in
                    HStack(spacing: 8) {
                        ForEach(row, id: \.self) { key in
                            if key.isEmpty {
                                Color.clear.frame(maxWidth: .infinity, maxHeight: 52)
                            } else {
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
                                    .background(NoteFlowColors.bgElevated, in: RoundedRectangle(cornerRadius: NFRadius.md, style: .continuous))
                                    .overlay(RoundedRectangle(cornerRadius: NFRadius.md, style: .continuous).strokeBorder(NoteFlowColors.borderSubtle, lineWidth: 1))
                                }
                                .buttonStyle(NFPressStyle(scale: 0.92))
                                .accessibilityLabel(key == "DEL" ? "Delete" : key)
                            }
                        }
                    }
                }
            }

            Button("Cancel") { dismiss() }
                .buttonStyle(NFButtonStyle(kind: .ghost, height: 36))
        }
        .padding(.horizontal, 24)
        .padding(.top, 24)
        .padding(.bottom, 12)
        .frame(maxWidth: 420)
        .onAppear { targetLen = expectedLength == 6 ? 6 : 4 }
        .presentationDetents([.height(640), .large])
        .presentationDragIndicator(.visible)
        .presentationCornerRadius(NFRadius.xl)
        .presentationBackground(NoteFlowColors.bgSurface)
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
