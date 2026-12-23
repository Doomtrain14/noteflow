import SwiftUI

struct AuthView: View {
    @ObservedObject var vm: NoteFlowViewModel
    @State private var isRegister = false
    @State private var identifier = ""
    @State private var username = ""
    @State private var email = ""
    @State private var password = ""
    @State private var showServerEditor = false
    @State private var serverDraft = ""
    @State private var appeared = false

    @Environment(\.nfAccent) private var accent

    private var canSubmit: Bool {
        guard password.count >= 6, !vm.isLoading else { return false }
        if isRegister {
            return !username.trimmingCharacters(in: .whitespaces).isEmpty && email.contains("@")
        }
        return !identifier.trimmingCharacters(in: .whitespaces).isEmpty
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 18) {
                Spacer(minLength: 40)

                Image("AppLogo")
                    .resizable()
                    .scaledToFit()
                    .frame(width: 88, height: 88)
                    .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
                    .shadow(color: accent.opacity(0.30), radius: 16, y: 8)
                    .scaleEffect(appeared ? 1 : 0.85)
                    .opacity(appeared ? 1 : 0)

                VStack(spacing: 6) {
                    Text("NoteFlow")
                        .font(.noteflow(30, weight: .bold))
                        .foregroundStyle(NoteFlowColors.ink)
                    Text("Fast, private notes synced across iOS, Android & Web.")
                        .font(.noteflow(14))
                        .foregroundStyle(NoteFlowColors.muted)
                        .multilineTextAlignment(.center)
                }

                serverChip

                if showServerEditor {
                    HStack(spacing: 8) {
                        NFTextField(placeholder: "https://notes.yourdomain.com", text: $serverDraft, keyboard: .URL, height: 42, fontSize: 14) {
                            saveServer()
                        }
                        Button("Save", action: saveServer)
                            .buttonStyle(NFButtonStyle(kind: .primary, height: 42))
                    }
                    .padding(10)
                    .background(NoteFlowColors.bgElevated.opacity(0.6), in: RoundedRectangle(cornerRadius: NFRadius.lg, style: .continuous))
                    .transition(.move(edge: .top).combined(with: .opacity))
                }

                VStack(spacing: 14) {
                    NFSegmented(options: [(false, "Sign in"), (true, "Create account")], selection: $isRegister)

                    if isRegister {
                        VStack(spacing: 6) {
                            NFFieldLabel(text: "Username")
                            NFTextField(placeholder: "yourname", text: $username, systemImage: "person")
                        }
                        VStack(spacing: 6) {
                            NFFieldLabel(text: "Email")
                            NFTextField(placeholder: "you@example.com", text: $email, systemImage: "envelope", keyboard: .emailAddress)
                        }
                    } else {
                        VStack(spacing: 6) {
                            NFFieldLabel(text: "Email or username")
                            NFTextField(placeholder: "you@example.com or username", text: $identifier, systemImage: "person")
                        }
                    }

                    VStack(spacing: 6) {
                        NFFieldLabel(text: "Password")
                        NFTextField(placeholder: "At least 6 characters", text: $password, systemImage: "lock", secure: true) {
                            submit()
                        }
                    }

                    if let err = vm.errorMessage {
                        HStack(spacing: 6) {
                            Image(systemName: "exclamationmark.triangle.fill")
                            Text(err)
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
                    .buttonStyle(NFButtonStyle(kind: .primary, height: 48, fullWidth: true, fontSize: 15.5))
                    .disabled(!canSubmit)
                }
                .padding(20)
                .nfCard()
                .shadow(color: .black.opacity(0.06), radius: 18, y: 8)
                .animation(.spring(response: 0.36, dampingFraction: 0.85), value: isRegister)

                let ver = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "0.1.0"
                Text("NoteFlow v\(ver)")
                    .font(.noteflow(12))
                    .foregroundStyle(NoteFlowColors.muted)
            }
            .padding(.horizontal, 24)
            .padding(.bottom, 32)
            .frame(maxWidth: 440)
            .frame(maxWidth: .infinity)
            .animation(.spring(response: 0.34, dampingFraction: 0.86), value: showServerEditor)
        }
        .scrollDismissesKeyboard(.interactively)
        .background {
            ZStack {
                NoteFlowColors.bgCanvas
                RadialGradient(colors: [accent.opacity(0.18), .clear], center: .topLeading, startRadius: 0, endRadius: 420)
                RadialGradient(colors: [Color(hex: "#0D9488").opacity(0.14), .clear], center: .bottomTrailing, startRadius: 0, endRadius: 460)
            }
            .ignoresSafeArea()
        }
        .onAppear {
            withAnimation(.spring(response: 0.6, dampingFraction: 0.7)) { appeared = true }
        }
    }

    private var serverChip: some View {
        let shape = RoundedRectangle(cornerRadius: NFRadius.md, style: .continuous)
        return Button {
            serverDraft = vm.serverURL
            showServerEditor.toggle()
        } label: {
            HStack(spacing: 6) {
                Image(systemName: "server.rack")
                    .foregroundStyle(accent)
                Text(vm.serverURL)
                    .lineLimit(1)
                Image(systemName: "chevron.down")
                    .font(.system(size: 9, weight: .bold))
                    .rotationEffect(.degrees(showServerEditor ? 180 : 0))
            }
            .font(.noteflow(12.5, weight: .semibold))
            .foregroundStyle(NoteFlowColors.muted)
            .padding(.horizontal, 12)
            .frame(height: 32)
            .background(NoteFlowColors.bgSurface.opacity(0.8), in: shape)
            .overlay(shape.strokeBorder(NoteFlowColors.borderStrong, lineWidth: 1))
        }
        .buttonStyle(NFPressStyle(scale: 0.96))
        .accessibilityLabel("Server \(vm.serverURL)")
    }

    private func saveServer() {
        Task {
            await vm.updateServerURL(serverDraft)
            showServerEditor = false
        }
    }

    private func submit() {
        guard canSubmit else { return }
        Task {
            if isRegister {
                await vm.register(username: username, email: email, password: password)
            } else {
                await vm.login(identifier: identifier, password: password)
            }
        }
    }
}
