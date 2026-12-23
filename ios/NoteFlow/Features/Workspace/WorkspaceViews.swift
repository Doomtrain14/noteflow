import SwiftUI

struct FoldersView: View {
    @ObservedObject var vm: NoteFlowViewModel
    @State private var newName = ""

    var body: some View {
        let accent = Color(hex: vm.accentHex)
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("Folders")
                    .font(.noteflow(26, weight: .bold))
                    .foregroundStyle(NoteFlowColors.ink)

                HStack(spacing: 8) {
                    TextField("New folder name…", text: $newName)
                        .font(.noteflow(14))
                        .padding(12)
                        .background(NoteFlowColors.bgElevated, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    Button("Add") {
                        vm.createSection(name: newName)
                        newName = ""
                    }
                    .font(.noteflow(14, weight: .semibold))
                    .padding(.horizontal, 16)
                    .frame(height: 44)
                    .background(accent, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .foregroundStyle(.white)
                    .disabled(newName.trimmingCharacters(in: .whitespaces).isEmpty)
                }

                Button {
                    vm.activeSectionId = nil
                    vm.activeTag = nil
                    vm.quickFilter = .all
                    vm.activeTab = .notes
                } label: {
                    HStack(spacing: 12) {
                        Image(systemName: "tray.full.fill").foregroundStyle(accent)
                        VStack(alignment: .leading) {
                            Text("All Notes").font(.noteflow(15, weight: .semibold)).foregroundStyle(NoteFlowColors.ink)
                            Text("\(vm.activeNotes.count) total notes").font(.noteflow(12)).foregroundStyle(NoteFlowColors.muted)
                        }
                        Spacer()
                    }
                    .padding(14)
                    .background(NoteFlowColors.bgSurface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(NoteFlowColors.borderSubtle, lineWidth: 1))
                }
                .buttonStyle(.plain)

                ForEach(vm.sections) { sec in
                    let count = vm.activeNotes.filter { $0.sectionId == sec.id }.count
                    HStack(spacing: 12) {
                        Button {
                            vm.activeSectionId = sec.id
                            vm.activeTag = nil
                            vm.quickFilter = .all
                            vm.activeTab = .notes
                        } label: {
                            HStack(spacing: 12) {
                                Image(systemName: "folder.fill").foregroundStyle(accent)
                                VStack(alignment: .leading) {
                                    Text(sec.name).font(.noteflow(15, weight: .semibold)).foregroundStyle(NoteFlowColors.ink)
                                    Text("\(count) \(count == 1 ? "note" : "notes")").font(.noteflow(12)).foregroundStyle(NoteFlowColors.muted)
                                }
                                Spacer()
                            }
                        }
                        .buttonStyle(.plain)

                        Button(role: .destructive) {
                            vm.deleteSection(sec.id)
                        } label: {
                            Image(systemName: "trash").foregroundStyle(NoteFlowColors.dangerRed)
                        }
                    }
                    .padding(14)
                    .background(NoteFlowColors.bgSurface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(NoteFlowColors.borderSubtle, lineWidth: 1))
                }
            }
            .padding(16)
            .padding(.bottom, 80)
        }
        .background(NoteFlowColors.bgCanvas.ignoresSafeArea())
    }
}

struct TagsView: View {
    @ObservedObject var vm: NoteFlowViewModel

    var body: some View {
        let accent = Color(hex: vm.accentHex)
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text("Tags")
                    .font(.noteflow(26, weight: .bold))
                    .foregroundStyle(NoteFlowColors.ink)

                if vm.allTags.isEmpty {
                    Text("Add #tags inside any note to group ideas here.")
                        .font(.noteflow(14))
                        .foregroundStyle(NoteFlowColors.muted)
                        .padding(.top, 24)
                } else {
                    ForEach(vm.allTags, id: \.tag) { item in
                        Button {
                            vm.activeTag = item.tag
                            vm.activeSectionId = nil
                            vm.quickFilter = .all
                            vm.activeTab = .notes
                        } label: {
                            HStack {
                                Image(systemName: "number").foregroundStyle(accent)
                                Text(item.tag)
                                    .font(.noteflow(15, weight: .semibold))
                                    .foregroundStyle(NoteFlowColors.ink)
                                Spacer()
                                Text("\(item.count)")
                                    .font(.noteflow(12, weight: .semibold))
                                    .foregroundStyle(NoteFlowColors.muted)
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 4)
                                    .background(NoteFlowColors.bgElevated, in: Capsule())
                            }
                            .padding(14)
                            .background(NoteFlowColors.bgSurface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(NoteFlowColors.borderSubtle, lineWidth: 1))
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            .padding(16)
            .padding(.bottom, 80)
        }
        .background(NoteFlowColors.bgCanvas.ignoresSafeArea())
    }
}

struct LockedVaultView: View {
    @ObservedObject var vm: NoteFlowViewModel
    var onOpenNote: (String) -> Void
    var onRequestUnlock: () -> Void
    var onRequestPinSetup: () -> Void
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let accent = Color(hex: vm.accentHex)
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("Locked Vault")
                    .font(.noteflow(26, weight: .bold))
                    .foregroundStyle(NoteFlowColors.ink)

                if !vm.hasPinCode {
                    VStack(spacing: 12) {
                        Image(systemName: "lock.shield.fill")
                            .font(.system(size: 42))
                            .foregroundStyle(NoteFlowColors.vaultViolet)
                        Text("Set up your Vault PIN")
                            .font(.noteflow(18, weight: .bold))
                        Text("Protect sensitive notes with a 4 or 6-digit PIN synced across iOS, Android, and Web.")
                            .font(.noteflow(13.5))
                            .foregroundStyle(NoteFlowColors.muted)
                            .multilineTextAlignment(.center)
                        Button("Create Vault PIN", action: onRequestPinSetup)
                            .font(.noteflow(14, weight: .semibold))
                            .padding(.horizontal, 20)
                            .padding(.vertical, 11)
                            .background(accent, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                            .foregroundStyle(.white)
                    }
                    .padding(24)
                    .frame(maxWidth: .infinity)
                    .background(NoteFlowColors.bgSurface, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
                } else if !vm.pinUnlocked {
                    VStack(spacing: 12) {
                        Image(systemName: "lock.fill")
                            .font(.system(size: 42))
                            .foregroundStyle(NoteFlowColors.vaultViolet)
                        Text("Vault is Locked")
                            .font(.noteflow(18, weight: .bold))
                        Text("\(vm.lockedNotes.count) protected notes hidden.")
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
                    .padding(24)
                    .frame(maxWidth: .infinity)
                    .background(NoteFlowColors.bgSurface, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
                } else {
                    HStack {
                        Text("Vault unlocked · \(vm.lockedNotes.count) notes")
                            .font(.noteflow(13, weight: .semibold))
                            .foregroundStyle(NoteFlowColors.successGreen)
                        Spacer()
                        Button("Lock") { vm.pinUnlocked = false }
                            .font(.noteflow(13, weight: .semibold))
                        Button("New") {
                            if let created = vm.createNote(locked: true) { onOpenNote(created.id) }
                        }
                        .font(.noteflow(13, weight: .semibold))
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(accent, in: Capsule())
                        .foregroundStyle(.white)
                    }

                    ForEach(vm.lockedNotes) { note in
                        NoteCardRow(
                            note: note,
                            section: vm.sections.first { $0.id == note.sectionId },
                            selected: note.id == vm.activeNoteId,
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
            .padding(.bottom, 80)
        }
        .background(NoteFlowColors.bgCanvas.ignoresSafeArea())
    }
}

struct SettingsView: View {
    @ObservedObject var vm: NoteFlowViewModel
    var onRequestPinSetup: () -> Void
    @State private var serverDraft = ""

    var body: some View {
        let accent = Color(hex: vm.accentHex)
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("Settings")
                    .font(.noteflow(26, weight: .bold))
                    .foregroundStyle(NoteFlowColors.ink)

                // Account
                HStack(spacing: 12) {
                    Circle()
                        .fill(accent)
                        .frame(width: 46, height: 46)
                        .overlay(
                            Text(String((vm.user?.username ?? "U").prefix(2)).uppercased())
                                .font(.noteflow(16, weight: .bold))
                                .foregroundStyle(.white)
                        )
                    VStack(alignment: .leading) {
                        Text(vm.user?.username ?? "").font(.noteflow(15.5, weight: .bold))
                        Text(vm.user?.email ?? "").font(.noteflow(12)).foregroundStyle(NoteFlowColors.muted)
                    }
                    Spacer()
                    Button("Sign Out", role: .destructive) { vm.logout() }
                        .font(.noteflow(13, weight: .semibold))
                }
                .padding(16)
                .background(NoteFlowColors.bgSurface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))

                // Appearance
                VStack(alignment: .leading, spacing: 12) {
                    Text("Appearance").font(.noteflow(15, weight: .bold))
                    Picker("Theme", selection: Binding(
                        get: { vm.themeMode },
                        set: { vm.setThemeMode($0) }
                    )) {
                        ForEach(NoteFlowThemeMode.allCases) { mode in
                            Text(mode.rawValue).tag(mode)
                        }
                    }
                    .pickerStyle(.segmented)

                    HStack(spacing: 0) {
                        ForEach(NOTEFLOW_ACCENT_PRESETS) { preset in
                            let selected = vm.accentHex.lowercased() == preset.hex.lowercased()
                            Button {
                                NoteFlowHaptics.tick()
                                vm.setAccentHex(preset.hex)
                            } label: {
                                Circle()
                                    .fill(Color(hex: preset.hex))
                                    .frame(width: 28, height: 28)
                                    .overlay {
                                        if selected {
                                            Image(systemName: "checkmark")
                                                .font(.system(size: 12, weight: .bold))
                                                .foregroundStyle(.white)
                                        }
                                    }
                            }
                            .frame(maxWidth: .infinity)
                        }
                    }
                }
                .padding(16)
                .background(NoteFlowColors.bgSurface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))

                // Security
                VStack(alignment: .leading, spacing: 10) {
                    Text("Note Lock & Biometrics").font(.noteflow(15, weight: .bold))
                    HStack {
                        Button(vm.hasPinCode ? "Change PIN" : "Set Vault PIN", action: onRequestPinSetup)
                            .font(.noteflow(13, weight: .semibold))
                            .padding(.horizontal, 14)
                            .padding(.vertical, 8)
                            .background(NoteFlowColors.bgElevated, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        if vm.hasPinCode {
                            Button("Remove PIN", role: .destructive) {
                                Task { await vm.removePinCode() }
                            }
                            .font(.noteflow(13, weight: .semibold))
                        }
                    }
                    Toggle("Unlock vault with Face ID / Touch ID", isOn: Binding(
                        get: { vm.biometricEnabled },
                        set: { vm.setBiometricEnabled($0) }
                    ))
                    .font(.noteflow(14))
                    Toggle("Auto-relock when leaving app", isOn: Binding(
                        get: { vm.user?.autoRelock == true },
                        set: { vm.setAutoRelock($0) }
                    ))
                    .font(.noteflow(14))
                }
                .padding(16)
                .background(NoteFlowColors.bgSurface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))

                // Server & Sync
                VStack(alignment: .leading, spacing: 10) {
                    Text("Server & Offline Sync").font(.noteflow(15, weight: .bold))
                    HStack(spacing: 8) {
                        TextField("https://notes.yourdomain.com", text: $serverDraft)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .font(.noteflow(13))
                            .padding(10)
                            .background(NoteFlowColors.bgElevated, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        Button("Save") {
                            Task { await vm.updateServerURL(serverDraft) }
                        }
                        .font(.noteflow(13, weight: .semibold))
                        .padding(.horizontal, 14)
                        .frame(height: 40)
                        .background(accent, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        .foregroundStyle(.white)
                    }
                    HStack {
                        Text(vm.pendingOpsCount > 0 ? "\(vm.pendingOpsCount) offline change(s) queued" : "All notes synced")
                            .font(.noteflow(12.5))
                            .foregroundStyle(NoteFlowColors.muted)
                        Spacer()
                        Button("Sync Now") { Task { await vm.syncNow() } }
                            .font(.noteflow(13, weight: .semibold))
                    }
                }
                .padding(16)
                .background(NoteFlowColors.bgSurface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))

                let ver = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "0.1.0"
                Text("NoteFlow v\(ver)")
                    .font(.noteflow(12))
                    .foregroundStyle(NoteFlowColors.muted)
                    .frame(maxWidth: .infinity, alignment: .center)
            }
            .padding(16)
            .padding(.bottom, 80)
        }
        .background(NoteFlowColors.bgCanvas.ignoresSafeArea())
        .onAppear { serverDraft = vm.serverURL }
    }
}

struct PinSheetView: View {
    let isSetup: Bool
    let expectedLength: Int
    let accentHex: String
    let onSubmit: (String) async -> Bool
    @Environment(\.dismiss) private var dismiss

    @State private var targetLen: Int = 4
    @State private var pin = ""
    @State private var firstPin: String?
    @State private var error: String?

    private var activeLen: Int { isSetup ? targetLen : (expectedLength == 6 ? 6 : 4) }

    var body: some View {
        let accent = Color(hex: accentHex)
        VStack(spacing: 16) {
            Image(systemName: isSetup ? "lock.shield.fill" : "lock.fill")
                .font(.system(size: 36))
                .foregroundStyle(accent)
            Text(isSetup ? (firstPin == nil ? "Create Vault PIN" : "Confirm Vault PIN") : "Unlock Vault")
                .font(.noteflow(20, weight: .bold))

            if isSetup && firstPin == nil {
                Picker("Length", selection: $targetLen) {
                    Text("4-digit").tag(4)
                    Text("6-digit").tag(6)
                }
                .pickerStyle(.segmented)
                .frame(width: 180)
                .onChange(of: targetLen) { _, _ in pin = "" }
            }

            HStack(spacing: 14) {
                ForEach(0..<activeLen, id: \.self) { idx in
                    Circle()
                        .fill(idx < pin.count ? accent : NoteFlowColors.bgElevated)
                        .frame(width: 14, height: 14)
                }
            }
            .padding(.vertical, 6)

            if let error {
                Text(error).font(.noteflow(12.5, weight: .semibold)).foregroundStyle(NoteFlowColors.dangerRed)
            }

            let grid = [["1", "2", "3"], ["4", "5", "6"], ["7", "8", "9"], ["", "0", "DEL"]]
            VStack(spacing: 10) {
                ForEach(grid, id: \.self) { row in
                    HStack(spacing: 10) {
                        ForEach(row, id: \.self) { key in
                            if key.isEmpty {
                                Spacer().frame(maxWidth: .infinity)
                            } else {
                                Button { handleKey(key) } label: {
                                    Group {
                                        if key == "DEL" {
                                            Image(systemName: "delete.left")
                                        } else {
                                            Text(key).font(.noteflow(22, weight: .semibold))
                                        }
                                    }
                                    .foregroundStyle(NoteFlowColors.ink)
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 54)
                                    .background(NoteFlowColors.bgElevated, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                                }
                            }
                        }
                    }
                }
            }
            Button("Cancel") { dismiss() }.padding(.top, 4)
        }
        .padding(24)
        .onAppear { targetLen = expectedLength == 6 ? 6 : 4 }
    }

    private func handleKey(_ key: String) {
        if key == "DEL" {
            if !pin.isEmpty { pin.removeLast() }
            return
        }
        guard pin.count < activeLen else { return }
        pin.append(key)
        error = nil
        if pin.count == activeLen {
            if isSetup && firstPin == nil {
                firstPin = pin
                pin = ""
            } else if isSetup && firstPin != pin {
                error = "PINs do not match"
                firstPin = nil
                pin = ""
            } else {
                let candidate = pin
                Task {
                    let ok = await onSubmit(candidate)
                    if ok {
                        dismiss()
                    } else {
                        error = "Incorrect PIN"
                        pin = ""
                    }
                }
            }
        }
    }
}
