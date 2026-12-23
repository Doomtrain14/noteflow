import SwiftUI

struct SettingsView: View {
    @ObservedObject var vm: NoteFlowViewModel
    var onRequestPinSetup: () -> Void

    @State private var selectedMode: ServerMode = .cloud
    @State private var serverDraft = ""
    @State private var serverCheck: ServerCheckResult?
    @State private var checkingServer = false
    @State private var confirmCloudSwitch = false
    @State private var confirmSignOut = false
    @State private var confirmRemovePin = false
    @Environment(\.nfAccent) private var accent
    @Environment(\.nfRevealEpoch) private var revealEpoch
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private static let themeOrder: [NoteFlowThemeMode] = [.light, .dark, .system]

    var body: some View {
        let revealKey = "settings-\(revealEpoch)"
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                NFScreenHeader(title: "Settings")
                    .padding(.bottom, 2)
                accountCard
                    .nfBubbleReveal(itemKey: "account", revealKey: revealKey, staggerIndex: 0, style: .subtle)
                appearanceCard
                    .nfBubbleReveal(itemKey: "appearance", revealKey: revealKey, staggerIndex: 1, style: .subtle)
                securityCard
                    .nfBubbleReveal(itemKey: "security", revealKey: revealKey, staggerIndex: 2, style: .subtle)
                syncCard
                    .nfBubbleReveal(itemKey: "sync", revealKey: revealKey, staggerIndex: 3, style: .subtle)
                versionLabel
                    .nfBubbleReveal(itemKey: "version", revealKey: revealKey, staggerIndex: 4, style: .subtle)
            }
            .padding(16)
            .padding(.bottom, 24)
            .frame(maxWidth: 720)
            .frame(maxWidth: .infinity)
            .animation(.spring(response: 0.34, dampingFraction: 0.86), value: selectedMode)
            .animation(.spring(response: 0.34, dampingFraction: 0.86), value: serverCheck)
        }
        .scrollDismissesKeyboard(.immediately)
        .nfDismissKeyboardOnTap()
        .background(NoteFlowColors.bgCanvas.ignoresSafeArea())
        .onAppear {
            selectedMode = vm.serverMode
            serverDraft = vm.customServerURL
        }
        .alert("Switch to NoteFlow Cloud?", isPresented: $confirmCloudSwitch) {
            Button("Cancel", role: .cancel) { selectedMode = vm.serverMode }
            Button("Switch & sign out", role: .destructive) { vm.useCloudServer() }
        } message: {
            Text("You'll be signed out of \(vm.serverDisplayName) and can sign in to NoteFlow Cloud.")
        }
        .alert("Sign out?", isPresented: $confirmSignOut) {
            Button("Cancel", role: .cancel) {}
            Button("Sign out", role: .destructive) {
                NoteFlowHaptics.tap()
                vm.logout()
            }
        } message: {
            Text("Are you sure you want to sign out of NoteFlow?")
        }
        .alert("Remove Vault PIN?", isPresented: $confirmRemovePin) {
            Button("Cancel", role: .cancel) {}
            Button("Remove PIN", role: .destructive) {
                NoteFlowHaptics.tap()
                Task { await vm.removePinCode() }
            }
        } message: {
            Text("Locked notes will require setting a new PIN before locking again.")
        }
    }

    private var versionLabel: some View {
        let ver = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "0.1.0"
        return Text("NoteFlow v\(ver)")
            .font(.noteflow(12))
            .foregroundStyle(NoteFlowColors.muted)
            .frame(maxWidth: .infinity, alignment: .center)
            .padding(.top, 4)
    }

    private func cardTitle(_ title: String, subtitle: String? = nil) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(title)
                .font(.noteflow(16, weight: .semibold))
                .foregroundStyle(NoteFlowColors.ink)
            if let subtitle {
                Text(subtitle)
                    .font(.noteflow(12.5))
                    .foregroundStyle(NoteFlowColors.muted)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    // MARK: Account

    private var accountCard: some View {
        HStack(spacing: 12) {
            Text(String((vm.user?.username ?? "U").prefix(2)).uppercased())
                .font(.noteflow(17, weight: .bold))
                .foregroundStyle(.white)
                .frame(width: 48, height: 48)
                .background(accent, in: Circle())
            VStack(alignment: .leading, spacing: 2) {
                Text(vm.user?.username ?? "")
                    .font(.noteflow(17, weight: .bold))
                    .foregroundStyle(NoteFlowColors.ink)
                Text(vm.user?.email ?? "")
                    .font(.noteflow(12.5))
                    .foregroundStyle(NoteFlowColors.muted)
                    .lineLimit(1)
            }
            Spacer(minLength: 8)
            Button {
                confirmSignOut = true
            } label: {
                Label("Sign out", systemImage: "rectangle.portrait.and.arrow.right")
            }
            .buttonStyle(NFSecondaryButtonStyle(tint: NoteFlowColors.dangerRed, height: 36, fullWidth: false))
            .accessibilityIdentifier("signOutButton")
        }
        .padding(14)
        .nfCard()
    }

    // MARK: Appearance

    private var themeBinding: Binding<NoteFlowThemeMode> {
        Binding(
            get: { vm.themeMode },
            set: { mode in
                guard mode != vm.themeMode else { return }
                NoteFlowHaptics.tick()
                NFMotion.crossFadeWindow(reduceMotion: reduceMotion)
                vm.setThemeMode(mode)
            }
        )
    }

    private var appearanceCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            cardTitle("Appearance", subtitle: "Gallery Daylight and One Dark Pro with 9 accents.")
            Picker("Theme", selection: themeBinding) {
                ForEach(Self.themeOrder) { mode in
                    Text(mode.rawValue).tag(mode)
                }
            }
            .pickerStyle(.segmented)

            Text("Accent color")
                .font(.noteflow(12.5, weight: .semibold))
                .foregroundStyle(NoteFlowColors.muted)
            HStack(spacing: 0) {
                ForEach(Array(NOTEFLOW_ACCENT_PRESETS.enumerated()), id: \.element.id) { index, preset in
                    accentSwatch(preset)
                    if index < NOTEFLOW_ACCENT_PRESETS.count - 1 {
                        Spacer(minLength: 4)
                    }
                }
            }
            .padding(.vertical, 4)
            .padding(.horizontal, 2)
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .nfCard()
    }

    private func accentSwatch(_ preset: NoteFlowAccentPreset) -> some View {
        let selected = vm.accentHex.caseInsensitiveCompare(preset.hex) == .orderedSame
        return Button {
            guard !selected else { return }
            NoteFlowHaptics.tick()
            NFMotion.crossFadeWindow(reduceMotion: reduceMotion)
            withAnimation(.easeOut(duration: 0.2)) { vm.setAccentHex(preset.hex) }
        } label: {
            Circle()
                .fill(Color(hex: preset.hex))
                .frame(width: 26, height: 26)
                .overlay(
                    Image(systemName: "checkmark")
                        .font(.system(size: 10.5, weight: .bold))
                        .foregroundStyle(.white)
                        .opacity(selected ? 1 : 0)
                )
                .overlay(
                    Circle()
                        .stroke(NoteFlowColors.ink, lineWidth: selected ? 2 : 0)
                        .padding(-3)
                )
        }
        .buttonStyle(NFPressStyle(scale: 0.88))
        .accessibilityLabel(preset.name)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }

    // MARK: Security

    private var securityCard: some View {
        let pinSubtitle = vm.hasPinCode ? "Vault PIN set (\(vm.pinCodeLength ?? 4)-digit)." : "No vault PIN configured yet."
        let biometricBinding = Binding<Bool>(get: { vm.biometricEnabled }, set: { vm.setBiometricEnabled($0) })
        let relockBinding = Binding<Bool>(get: { vm.user?.autoRelock == true }, set: { vm.setAutoRelock($0) })
        return VStack(alignment: .leading, spacing: 12) {
            cardTitle("Note lock & biometrics", subtitle: pinSubtitle)
            HStack(spacing: 8) {
                Button(action: onRequestPinSetup) {
                    Label(vm.hasPinCode ? "Change PIN" : "Set vault PIN", systemImage: "key.fill")
                }
                .buttonStyle(NFSecondaryButtonStyle())
                if vm.hasPinCode {
                    Button {
                        confirmRemovePin = true
                    } label: {
                        Label("Remove PIN", systemImage: "trash")
                    }
                    .buttonStyle(NFSecondaryButtonStyle(tint: NoteFlowColors.dangerRed))
                    .accessibilityIdentifier("removePinButton")
                }
            }
            Divider().overlay(NoteFlowColors.borderSubtle)
            Toggle(isOn: biometricBinding) {
                toggleLabel("Face ID / Touch ID unlock", "Open the vault with device biometrics.")
            }
            .tint(accent)
            Toggle(isOn: relockBinding) {
                toggleLabel("Auto-relock vault", "Lock protected notes when you leave the app.")
            }
            .tint(accent)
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
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    // MARK: Server & sync

    private var modeBinding: Binding<ServerMode> {
        Binding(
            get: { selectedMode },
            set: { mode in
                guard mode != selectedMode else { return }
                NoteFlowHaptics.tick()
                serverCheck = nil
                if mode == .cloud {
                    if vm.serverMode == .cloud {
                        selectedMode = .cloud
                    } else {
                        selectedMode = .cloud
                        confirmCloudSwitch = true
                    }
                } else {
                    selectedMode = .custom
                    if serverDraft.isEmpty { serverDraft = vm.customServerURL }
                }
            }
        )
    }

    private var serverMenu: some View {
        let shape = RoundedRectangle(cornerRadius: NFRadius.card, style: .continuous)
        let label = selectedMode == .cloud ? "NoteFlow Cloud" : (vm.serverMode == .custom ? vm.serverDisplayName : "Use self-hosted")
        return Menu {
            Picker("Server", selection: modeBinding) {
                ForEach(ServerMode.allCases) { mode in
                    Label(mode.title, systemImage: mode.symbol).tag(mode)
                }
            }
            .pickerStyle(.inline)
        } label: {
            HStack(spacing: 10) {
                Image(systemName: selectedMode == .cloud ? "cloud.fill" : "server.rack")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(accent)
                Text(label)
                    .font(.noteflow(15, weight: .medium))
                    .foregroundStyle(NoteFlowColors.ink)
                    .lineLimit(1)
                Spacer(minLength: 0)
                Image(systemName: "chevron.up.chevron.down")
                    .font(.system(size: 11, weight: .bold))
                    .foregroundStyle(NoteFlowColors.muted)
            }
            .padding(.horizontal, 12)
            .frame(height: 44)
            .background(NoteFlowColors.bgChrome, in: shape)
            .overlay(shape.strokeBorder(Color(.separator), lineWidth: 1))
            .contentShape(shape)
        }
        .accessibilityLabel("Server: \(label)")
        .accessibilityIdentifier("settingsServerMenu")
    }

    private var syncCard: some View {
        let trimmedDraft = serverDraft.trimmingCharacters(in: .whitespacesAndNewlines)
        let pendingText = vm.pendingOpsCount > 0
            ? "\(vm.pendingOpsCount) change\(vm.pendingOpsCount == 1 ? "" : "s") waiting to sync"
            : "All changes synced"
        return VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .top) {
                cardTitle("Server & sync", subtitle: pendingText)
                Spacer(minLength: 8)
                NFChip(
                    text: vm.isOffline ? "Offline" : "Connected",
                    systemImage: vm.isOffline ? "icloud.slash" : "checkmark.icloud.fill",
                    tint: vm.isOffline ? NoteFlowColors.warningAmber : NoteFlowColors.successGreen
                )
            }
            serverMenu
            if selectedMode == .custom {
                VStack(alignment: .leading, spacing: 10) {
                    NFTextField(
                        placeholder: "https://noteflow.example.com",
                        text: $serverDraft,
                        systemImage: "link",
                        keyboard: .URL,
                        identifier: "settingsServerURLField",
                        onSubmit: connect
                    )
                    Button(action: connect) {
                        HStack(spacing: 8) {
                            if checkingServer {
                                ProgressView()
                            } else {
                                Image(systemName: "checkmark.icloud.fill")
                            }
                            Text(checkingServer ? "Connecting…" : "Connect")
                        }
                    }
                    .buttonStyle(NFSecondaryButtonStyle())
                    .disabled(trimmedDraft.isEmpty || checkingServer)
                }
                .transition(.opacity.combined(with: .move(edge: .top)))
            }
            if let serverCheck {
                HStack(alignment: .top, spacing: 6) {
                    Image(systemName: serverCheck.ok ? "checkmark.circle.fill" : "exclamationmark.triangle.fill")
                    Text(serverCheck.message)
                        .fixedSize(horizontal: false, vertical: true)
                }
                .font(.noteflow(12.5, weight: .semibold))
                .foregroundStyle(serverCheck.ok ? NoteFlowColors.successGreen : NoteFlowColors.dangerRed)
                .transition(.opacity)
            }
            Button {
                Task { await vm.syncNow(userInitiated: true) }
            } label: {
                HStack(spacing: 8) {
                    Image(systemName: "arrow.triangle.2.circlepath")
                        .rotationEffect(.degrees(vm.isSyncing ? 360 : 0))
                        .animation(vm.isSyncing ? Animation.linear(duration: 0.9).repeatForever(autoreverses: false) : Animation.default, value: vm.isSyncing)
                    Text(vm.isSyncing ? "Syncing…" : "Sync now")
                }
            }
            .buttonStyle(NFPrimaryButtonStyle())
            .disabled(vm.isSyncing)
        }
        .padding(14)
        .nfCard()
    }

    private func connect() {
        let draft = serverDraft
        guard !draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty, !checkingServer else { return }
        checkingServer = true
        serverCheck = nil
        Task {
            let result = await vm.connectCustomServer(draft)
            checkingServer = false
            withAnimation(.spring(response: 0.34, dampingFraction: 0.86)) { serverCheck = result }
        }
    }
}
