import SwiftUI

struct AuthView: View {
    @ObservedObject var vm: NoteFlowViewModel

    @State private var isRegister = false
    @State private var identifier = ""
    @State private var username = ""
    @State private var email = ""
    @State private var password = ""
    @State private var selectedMode: ServerMode = .cloud
    @State private var serverDraft = ""
    @State private var serverCheck: ServerCheckResult?
    @State private var checkingServer = false
    @State private var animOrigin = Date()
    @FocusState private var passwordFocused: Bool

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.nfAccent) private var accent

    private var canSubmit: Bool {
        guard password.count >= 6, !vm.isLoading else { return false }
        if isRegister {
            return !username.trimmingCharacters(in: .whitespaces).isEmpty && email.contains("@")
        }
        return !identifier.trimmingCharacters(in: .whitespaces).isEmpty
    }

    private var serverLabel: String {
        if selectedMode == .cloud { return "NoteFlow Cloud" }
        if let host = LocalStore.hostLabel(serverDraft), !LocalStore.isCloudAlias(serverDraft) { return "Self-hosted · \(host)" }
        return "Use self-hosted"
    }

    var body: some View {
        ZStack {
            NoteFlowColors.bgCanvas.ignoresSafeArea()

            TimelineView(.animation(minimumInterval: 1.0 / 30.0, paused: reduceMotion)) { timeline in
                AuthBackdrop(
                    seconds: reduceMotion ? 0 : timeline.date.timeIntervalSince(animOrigin),
                    isDark: colorScheme == .dark
                )
            }
            .ignoresSafeArea()
            .allowsHitTesting(false)
            .accessibilityHidden(true)

            ScrollView {
                VStack(spacing: 18) {
                    hero
                    serverSection
                    formCard
                    versionLabel
                }
                .padding(.horizontal, 24)
                .padding(.top, 36)
                .padding(.bottom, 32)
                .frame(maxWidth: 440)
                .frame(maxWidth: .infinity)
                .animation(.spring(response: 0.34, dampingFraction: 0.86), value: selectedMode)
                .animation(.spring(response: 0.34, dampingFraction: 0.86), value: serverCheck)
            }
            .scrollDismissesKeyboard(.immediately)
        }
        .nfDismissKeyboardOnTap()
        .onAppear {
            selectedMode = vm.serverMode
            serverDraft = vm.customServerURL
        }
    }

    // MARK: Hero

    private var hero: some View {
        VStack(spacing: 10) {
            TimelineView(.animation(minimumInterval: 1.0 / 30.0, paused: reduceMotion)) { timeline in
                let t: Double = reduceMotion ? 0 : timeline.date.timeIntervalSince(animOrigin)
                logoTile
                    .offset(y: CGFloat(sin(t * 2 * Double.pi / 3.0) * 2.0))
            }
            .frame(width: 96, height: 96)

            VStack(spacing: 6) {
                Text("NoteFlow")
                    .font(.noteflow(30, weight: .bold))
                    .foregroundStyle(NoteFlowColors.ink)
                Text("Fast, private notes synced across iOS, Android & Web.")
                    .font(.noteflow(14))
                    .foregroundStyle(NoteFlowColors.muted)
                    .multilineTextAlignment(.center)
            }
        }
        .frame(maxWidth: .infinity)
    }

    private var logoTile: some View {
        let dark = colorScheme == .dark
        return Image("AppLogo")
            .resizable()
            .scaledToFit()
            .frame(width: 88, height: 88)
            .shadow(color: Color.black.opacity(dark ? 0.35 : 0.10), radius: 12, y: 5)
            .accessibilityLabel("NoteFlow")
    }

    // MARK: Server selection

    private var modeBinding: Binding<ServerMode> {
        Binding(
            get: { selectedMode },
            set: { mode in
                guard mode != selectedMode else { return }
                NoteFlowHaptics.tick()
                serverCheck = nil
                vm.errorMessage = nil
                withAnimation(.spring(response: 0.34, dampingFraction: 0.86)) { selectedMode = mode }
                if mode == .cloud { vm.useCloudServer() }
            }
        )
    }

    private var serverSection: some View {
        VStack(spacing: 10) {
            serverMenu
            if selectedMode == .custom {
                customServerCard
                    .transition(.opacity.combined(with: .move(edge: .top)))
            }
        }
    }

    private var serverMenu: some View {
        let dotColor: Color = selectedMode == .cloud || serverCheck?.ok == true ? NoteFlowColors.successGreen : NoteFlowColors.muted
        return Menu {
            Picker("Server", selection: modeBinding) {
                ForEach(ServerMode.allCases) { mode in
                    Label(mode.title, systemImage: mode.symbol).tag(mode)
                }
            }
            .pickerStyle(.inline)
        } label: {
            HStack(spacing: 8) {
                Circle()
                    .fill(dotColor)
                    .frame(width: 7, height: 7)
                Image(systemName: selectedMode == .cloud ? "cloud.fill" : "server.rack")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(accent)
                Text(serverLabel)
                    .font(.noteflow(13.5, weight: .semibold))
                    .foregroundStyle(NoteFlowColors.ink)
                    .lineLimit(1)
                Image(systemName: "chevron.up.chevron.down")
                    .font(.system(size: 10, weight: .bold))
                    .foregroundStyle(NoteFlowColors.muted)
            }
            .padding(.horizontal, 14)
            .frame(height: 36)
            .background(NoteFlowColors.bgSurface.opacity(colorScheme == .dark ? 0.85 : 0.94), in: Capsule())
            .overlay(Capsule().strokeBorder(NoteFlowColors.borderStrong, lineWidth: 1))
        }
        .accessibilityLabel("Server: \(serverLabel)")
        .accessibilityIdentifier("serverMenu")
    }

    private var customServerCard: some View {
        let trimmedDraft = serverDraft.trimmingCharacters(in: .whitespacesAndNewlines)
        return VStack(alignment: .leading, spacing: 10) {
            NFFieldLabel(text: "Self-hosted server URL")
            NFTextField(
                placeholder: "https://noteflow.example.com",
                text: $serverDraft,
                systemImage: "link",
                keyboard: .URL,
                identifier: "serverURLField",
                onSubmit: connect
            )
            Button(action: connect) {
                HStack(spacing: 8) {
                    if checkingServer {
                        ProgressView().tint(.white)
                    } else {
                        Image(systemName: "checkmark.icloud.fill")
                    }
                    Text(checkingServer ? "Connecting…" : "Connect")
                }
            }
            .buttonStyle(NFPrimaryButtonStyle())
            .disabled(trimmedDraft.isEmpty || checkingServer)
            .accessibilityIdentifier("connectServer")

            if let serverCheck {
                HStack(alignment: .top, spacing: 6) {
                    Image(systemName: serverCheck.ok ? "checkmark.circle.fill" : "exclamationmark.triangle.fill")
                    Text(serverCheck.message)
                        .fixedSize(horizontal: false, vertical: true)
                }
                .font(.noteflow(12.5, weight: .semibold))
                .foregroundStyle(serverCheck.ok ? NoteFlowColors.successGreen : NoteFlowColors.dangerRed)
                .transition(.opacity)
                .accessibilityIdentifier("serverCheckMessage")
            }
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
            withAnimation(.spring(response: 0.34, dampingFraction: 0.86)) {
                serverCheck = result
                if result.ok && vm.serverMode == .cloud { selectedMode = .cloud }
            }
        }
    }

    // MARK: Form

    private var authModeBinding: Binding<Bool> {
        Binding(
            get: { isRegister },
            set: { value in
                vm.errorMessage = nil
                withAnimation(.spring(response: 0.36, dampingFraction: 0.85)) { isRegister = value }
            }
        )
    }

    private var formCard: some View {
        VStack(spacing: 14) {
            Picker("Account", selection: authModeBinding) {
                Text("Sign in").tag(false)
                Text("Create account").tag(true)
            }
            .pickerStyle(.segmented)

            if isRegister {
                VStack(spacing: 6) {
                    NFFieldLabel(text: "Username")
                    NFTextField(placeholder: "yourname", text: $username, systemImage: "person", identifier: "registerUsername")
                }
                VStack(spacing: 6) {
                    NFFieldLabel(text: "Email")
                    NFTextField(placeholder: "you@example.com", text: $email, systemImage: "envelope", keyboard: .emailAddress, identifier: "registerEmail")
                }
            } else {
                VStack(spacing: 6) {
                    NFFieldLabel(text: "Email or username")
                    NFTextField(
                        placeholder: "you@example.com or username",
                        text: $identifier,
                        systemImage: "person",
                        identifier: "loginIdentifier",
                        submitLabel: .next,
                        onSubmit: { passwordFocused = true }
                    )
                }
            }

            VStack(spacing: 6) {
                NFFieldLabel(text: "Password")
                NFTextField(
                    placeholder: "At least 6 characters",
                    text: $password,
                    systemImage: "lock",
                    secure: true,
                    identifier: "loginPassword",
                    submitLabel: .go,
                    externalFocus: $passwordFocused,
                    onSubmit: submit
                )
            }

            if let err = vm.errorMessage {
                HStack(alignment: .top, spacing: 6) {
                    Image(systemName: "exclamationmark.triangle.fill")
                    Text(err)
                        .fixedSize(horizontal: false, vertical: true)
                }
                .font(.noteflow(12.5, weight: .semibold))
                .foregroundStyle(NoteFlowColors.dangerRed)
                .frame(maxWidth: .infinity, alignment: .leading)
                .transition(.opacity)
            }

            Button(action: submit) {
                HStack(spacing: 8) {
                    if vm.isLoading {
                        ProgressView().tint(.white)
                    }
                    Text(isRegister ? "Create account" : "Sign in")
                }
            }
            .buttonStyle(NFPrimaryButtonStyle())
            .disabled(!canSubmit)
            .accessibilityIdentifier("loginSubmit")
        }
        .padding(20)
        .nfCard()
        .animation(.spring(response: 0.36, dampingFraction: 0.85), value: isRegister)
        .animation(.easeOut(duration: 0.2), value: vm.errorMessage)
    }

    private var versionLabel: some View {
        let ver = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "0.1.0"
        return Text("NoteFlow v\(ver)")
            .font(.noteflow(12))
            .foregroundStyle(NoteFlowColors.muted)
    }

    private func submit() {
        guard canSubmit else { return }
        if selectedMode == .custom {
            let draft = serverDraft.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !draft.isEmpty else {
                vm.errorMessage = "Enter your self-hosted server URL first."
                return
            }
            vm.applyCustomServer(draft)
        } else {
            vm.useCloudServer()
        }
        Task {
            if isRegister {
                await vm.register(username: username, email: email, password: password)
            } else {
                await vm.login(identifier: identifier, password: password)
            }
        }
    }
}

/// Soft aurora blobs and drifting note silhouettes behind the sign-in card.
struct AuthBackdrop: View {
    let seconds: Double
    let isDark: Bool

    private struct Blob {
        let color: Color
        let baseX: Double
        let baseY: Double
        let ampX: Double
        let ampY: Double
        let periodX: Double
        let periodY: Double
        let phase: Double
        let radius: Double
        let lightAlpha: Double
        let darkAlpha: Double
    }

    private struct Sheet {
        let x: Double
        let period: Double
        let phase: Double
        let scale: Double
        let lines: Int
        let opacity: Double
    }

    private static let blobs: [Blob] = [
        Blob(color: Color(hex: "#448AFF"), baseX: 0.22, baseY: 0.20, ampX: 0.16, ampY: 0.10, periodX: 22, periodY: 27, phase: 0.0, radius: 0.62, lightAlpha: 0.16, darkAlpha: 0.20),
        Blob(color: Color(hex: "#0D9488"), baseX: 0.82, baseY: 0.52, ampX: 0.12, ampY: 0.14, periodX: 26, periodY: 19, phase: 1.7, radius: 0.56, lightAlpha: 0.12, darkAlpha: 0.17),
        Blob(color: Color(hex: "#F43F5E"), baseX: 0.30, baseY: 0.86, ampX: 0.15, ampY: 0.08, periodX: 30, periodY: 24, phase: 3.4, radius: 0.50, lightAlpha: 0.10, darkAlpha: 0.14),
    ]

    private static let sheets: [Sheet] = [
        Sheet(x: 0.08, period: 34, phase: 0.05, scale: 0.92, lines: 3, opacity: 0.14),
        Sheet(x: 0.24, period: 27, phase: 0.55, scale: 0.80, lines: 2, opacity: 0.11),
        Sheet(x: 0.42, period: 38, phase: 0.30, scale: 1.00, lines: 3, opacity: 0.12),
        Sheet(x: 0.60, period: 30, phase: 0.80, scale: 0.86, lines: 2, opacity: 0.15),
        Sheet(x: 0.77, period: 25, phase: 0.18, scale: 0.95, lines: 3, opacity: 0.13),
        Sheet(x: 0.92, period: 36, phase: 0.64, scale: 0.82, lines: 2, opacity: 0.12),
        Sheet(x: 0.34, period: 40, phase: 0.92, scale: 0.74, lines: 3, opacity: 0.10),
    ]

    var body: some View {
        Canvas { ctx, size in
            drawBlobs(ctx, size: size)
            drawSheets(ctx, size: size)
        }
    }

    private func drawBlobs(_ ctx: GraphicsContext, size: CGSize) {
        let w = Double(size.width)
        let h = Double(size.height)
        let span = max(w, h)
        for blob in Self.blobs {
            let angleX: Double = 2 * Double.pi * seconds / blob.periodX + blob.phase
            let angleY: Double = 2 * Double.pi * seconds / blob.periodY + blob.phase * 1.3
            let cx: Double = w * (blob.baseX + blob.ampX * sin(angleX))
            let cy: Double = h * (blob.baseY + blob.ampY * cos(angleY))
            let r: Double = span * blob.radius
            let alpha: Double = isDark ? blob.darkAlpha : blob.lightAlpha
            let rect = CGRect(x: cx - r, y: cy - r, width: r * 2, height: r * 2)
            let gradient = Gradient(colors: [blob.color.opacity(alpha), blob.color.opacity(alpha * 0.45), blob.color.opacity(0)])
            ctx.fill(
                Path(ellipseIn: rect),
                with: .radialGradient(gradient, center: CGPoint(x: cx, y: cy), startRadius: 0, endRadius: CGFloat(r))
            )
        }
    }

    private func drawSheets(_ ctx: GraphicsContext, size: CGSize) {
        let w = Double(size.width)
        let h = Double(size.height)
        let ink: Color = isDark ? Color.white : Color(hex: "#0F131A")
        let travel: Double = h + 160
        for (index, sheet) in Self.sheets.enumerated() {
            let raw: Double = seconds / sheet.period + sheet.phase
            let progress: Double = raw - floor(raw)
            let y: Double = h + 80 - progress * travel
            let drift: Double = 10 * sin(seconds / 6 + Double(index))
            let x: Double = w * sheet.x + drift
            let angle: Double = 6 * sin(2 * Double.pi * seconds / 9 + Double(index) * 1.4)
            let alpha: Double = isDark ? sheet.opacity + 0.02 : sheet.opacity

            var g = ctx
            g.translateBy(x: CGFloat(x), y: CGFloat(y))
            g.rotate(by: .degrees(angle))
            g.scaleBy(x: CGFloat(sheet.scale), y: CGFloat(sheet.scale))

            let card = Path(roundedRect: CGRect(x: -22, y: -28, width: 44, height: 56), cornerRadius: 8, style: .continuous)
            g.fill(card, with: .color(ink.opacity(alpha * 0.25)))
            g.stroke(card, with: .color(ink.opacity(alpha)), lineWidth: 1.3)

            let widths: [Double] = [26, 22, 16]
            for line in 0..<sheet.lines {
                let ly: Double = -14 + Double(line) * 9
                var stroke = Path()
                stroke.move(to: CGPoint(x: -13, y: ly))
                stroke.addLine(to: CGPoint(x: -13 + widths[line % widths.count], y: ly))
                g.stroke(stroke, with: .color(ink.opacity(alpha * 1.1)), style: StrokeStyle(lineWidth: 2.4, lineCap: .round))
            }
        }
    }
}
