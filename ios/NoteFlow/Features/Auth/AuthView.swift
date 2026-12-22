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

    var body: some View {
        let accent = Color(hex: vm.accentHex)
        ScrollView {
            VStack(spacing: 18) {
                Spacer(minLength: 36)

                ZStack {
                    RoundedRectangle(cornerRadius: 24, style: .continuous)
                        .fill(LinearGradient(colors: [accent, Color(hex: "#0D9488")], startPoint: .topLeading, endPoint: .bottomTrailing))
                        .frame(width: 84, height: 84)
                        .shadow(color: accent.opacity(0.28), radius: 12, y: 6)
                    Image(systemName: "note.text")
                        .font(.system(size: 38, weight: .semibold))
                        .foregroundStyle(.white)
                }

                VStack(spacing: 6) {
                    Text("NoteFlow")
                        .font(.noteflow(28, weight: .bold))
                        .foregroundStyle(NoteFlowColors.ink)
                    Text("Fast, private notes synced across iOS, Android & Web.")
                        .font(.noteflow(14))
                        .foregroundStyle(NoteFlowColors.muted)
                        .multilineTextAlignment(.center)
                }

                Button {
                    serverDraft = vm.serverURL
                    withAnimation(.spring(response: 0.3, dampingFraction: 0.85)) {
                        showServerEditor.toggle()
                    }
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: "server.rack")
                            .foregroundStyle(accent)
                        Text(vm.serverURL)
                            .lineLimit(1)
                    }
                    .font(.noteflow(12, weight: .semibold))
                    .foregroundStyle(NoteFlowColors.muted)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                    .background(NoteFlowColors.bgElevated, in: Capsule())
                }

                if showServerEditor {
                    HStack(spacing: 8) {
                        TextField("https://notes.yourdomain.com", text: $serverDraft)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .padding(12)
                            .background(NoteFlowColors.bgSurface, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        Button("Save") {
                            Task {
                                await vm.updateServerURL(serverDraft)
                                showServerEditor = false
                            }
                        }
                        .font(.noteflow(13, weight: .semibold))
                        .padding(.horizontal, 14)
                        .frame(height: 44)
                        .background(accent, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .foregroundStyle(.white)
                    }
                    .padding(12)
                    .background(NoteFlowColors.bgElevated, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                }

                VStack(spacing: 14) {
                    Picker("Auth Mode", selection: $isRegister) {
                        Text("Sign In").tag(false)
                        Text("Create Account").tag(true)
                    }
                    .pickerStyle(.segmented)

                    if !isRegister {
                        TextField("Email or Username", text: $identifier)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .padding(13)
                            .background(NoteFlowColors.bgElevated, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    } else {
                        TextField("Username", text: $username)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .padding(13)
                            .background(NoteFlowColors.bgElevated, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        TextField("Email", text: $email)
                            .textInputAutocapitalization(.never)
                            .keyboardType(.emailAddress)
                            .autocorrectionDisabled()
                            .padding(13)
                            .background(NoteFlowColors.bgElevated, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }

                    SecureField("Password", text: $password)
                        .padding(13)
                        .background(NoteFlowColors.bgElevated, in: RoundedRectangle(cornerRadius: 12, style: .continuous))

                    if let err = vm.errorMessage {
                        Text(err)
                            .font(.noteflow(12, weight: .semibold))
                            .foregroundStyle(NoteFlowColors.dangerRed)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }

                    Button {
                        Task {
                            if isRegister {
                                await vm.register(username: username, email: email, password: password)
                            } else {
                                await vm.login(identifier: identifier, password: password)
                            }
                        }
                    } label: {
                        HStack {
                            if vm.isLoading { ProgressView().tint(.white) }
                            Text(isRegister ? "Create Account" : "Sign In")
                                .font(.noteflow(15, weight: .semibold))
                        }
                        .frame(maxWidth: .infinity)
                        .frame(height: 48)
                        .background(accent, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .foregroundStyle(.white)
                    }
                    .disabled(vm.isLoading || password.count < 6)
                }
                .padding(20)
                .background(NoteFlowColors.bgSurface, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 22, style: .continuous).stroke(NoteFlowColors.borderSubtle, lineWidth: 1))

                let ver = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "0.1.0"
                Text("NoteFlow v\(ver)")
                    .font(.noteflow(12))
                    .foregroundStyle(NoteFlowColors.muted)
            }
            .padding(.horizontal, 24)
            .frame(maxWidth: 440)
            .frame(maxWidth: .infinity)
        }
        .background(NoteFlowColors.bgCanvas.ignoresSafeArea())
    }
}
