import SwiftUI

@main
struct NoteFlowApp: App {
    @StateObject private var vm = NoteFlowViewModel()

    var body: some Scene {
        WindowGroup {
            NoteFlowRootShell(vm: vm)
                .font(.noteflow(15))
                .preferredColorScheme(vm.themeMode.colorScheme)
        }
    }
}

struct NoteFlowRootShell: View {
    @ObservedObject var vm: NoteFlowViewModel
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @Environment(\.scenePhase) private var scenePhase

    @State private var phoneEditorNoteId: String?
    @State private var showPinUnlock = false
    @State private var showPinSetup = false
    @State private var afterPinSetup: (() -> Void)?

    private var isPhone: Bool { horizontalSizeClass != .regular }

    private var badges: [NoteFlowTab: Int] {
        [.locked: (!vm.pinUnlocked && !vm.lockedNotes.isEmpty) ? vm.lockedNotes.count : 0]
    }

    private var tabSelection: Binding<NoteFlowTab> {
        Binding(get: { vm.activeTab }, set: { vm.activeTab = $0 })
    }

    var body: some View {
        let accent = Color(hex: vm.accentHex)
        let bannerText = vm.errorMessage ?? vm.bannerMessage

        ZStack(alignment: .top) {
            Group {
                if !vm.isAuthenticated {
                    AuthView(vm: vm)
                        .transition(.opacity)
                } else if isPhone {
                    phoneShell
                } else {
                    tabletShell
                }
            }

            if let message = bannerText {
                NFBanner(message: message, isError: vm.errorMessage != nil) {
                    vm.errorMessage = nil
                    vm.bannerMessage = nil
                }
                .id(message)
                .transition(.move(edge: .top).combined(with: .opacity))
                .zIndex(10)
            }
        }
        .environment(\.nfAccent, accent)
        .tint(accent)
        .animation(.spring(response: 0.4, dampingFraction: 0.82), value: bannerText)
        .animation(.easeInOut(duration: 0.25), value: vm.isAuthenticated)
        .sheet(isPresented: $showPinUnlock) {
            PinSheetView(isSetup: false, expectedLength: vm.pinCodeLength ?? 4) { pin in
                vm.unlockWithPin(pin)
            }
            .environment(\.nfAccent, accent)
        }
        .sheet(isPresented: $showPinSetup) {
            PinSheetView(isSetup: true, expectedLength: vm.pinCodeLength ?? 4) { pin in
                let ok = await vm.setPinCode(pin)
                if ok {
                    afterPinSetup?()
                    afterPinSetup = nil
                }
                return ok
            }
            .environment(\.nfAccent, accent)
        }
        .onChange(of: vm.activeNoteId) { _, id in
            if id == nil { phoneEditorNoteId = nil }
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .background {
                vm.onBackground()
            } else if phase == .active && vm.isAuthenticated {
                Task { await vm.syncNow() }
            }
        }
    }

    // MARK: Phone: content + floating glass tab bar + slide-over editor

    private var phoneShell: some View {
        let editorOpen = phoneEditorNoteId != nil
        let showFab = vm.activeTab == .notes && vm.quickFilter != .trash

        return ZStack(alignment: .bottom) {
            tabContent(for: vm.activeTab, isTablet: false)
                .id(vm.activeTab)
                .transition(.asymmetric(insertion: .opacity.combined(with: .offset(y: 10)), removal: .opacity))
                .frame(maxWidth: .infinity, maxHeight: .infinity)

            VStack(spacing: 12) {
                Spacer(minLength: 0)
                if showFab {
                    NFFab { openNew(locked: false) }
                        .frame(maxWidth: .infinity, alignment: .trailing)
                        .padding(.trailing, 18)
                        .offset(y: vm.tabBarMinimized ? 14 : 0)
                        .transition(.scale(scale: 0.4).combined(with: .opacity))
                }
                NFFloatingTabBar(selection: tabSelection, minimized: vm.tabBarMinimized, badges: badges) {
                    vm.setTabBarMinimized(false)
                }
                .padding(.horizontal, 16)
                .padding(.bottom, 4)
            }
            .offset(y: editorOpen ? 180 : 0)
            .opacity(editorOpen ? 0 : 1)
            .allowsHitTesting(!editorOpen)
            .ignoresSafeArea(.keyboard, edges: .bottom)

            if let noteId = phoneEditorNoteId {
                NoteEditorView(
                    noteId: noteId,
                    vm: vm,
                    showBack: true,
                    onClose: closePhoneEditor,
                    onRequestUnlock: { showPinUnlock = true },
                    onRequestPinSetup: requestPinSetup
                )
                .id(noteId)
                .transition(.move(edge: .trailing))
                .zIndex(5)
            }
        }
        .animation(.spring(response: 0.42, dampingFraction: 0.78), value: vm.tabBarMinimized)
        .animation(.spring(response: 0.44, dampingFraction: 0.88), value: phoneEditorNoteId)
        .animation(.spring(response: 0.36, dampingFraction: 0.8), value: showFab)
        .animation(.easeOut(duration: 0.22), value: vm.activeTab)
    }

    // MARK: iPad: rail + list + editor

    private var tabletShell: some View {
        HStack(spacing: 0) {
            NFSideRail(selection: tabSelection, badges: badges) {
                openNew(locked: vm.activeTab == .locked && vm.pinUnlocked)
            }
            Rectangle()
                .fill(NoteFlowColors.borderSubtle)
                .frame(width: 1)
                .ignoresSafeArea()

            if vm.activeTab == .settings {
                tabContent(for: .settings, isTablet: true)
                    .frame(maxWidth: .infinity)
            } else {
                tabContent(for: vm.activeTab, isTablet: true)
                    .id(vm.activeTab)
                    .transition(.opacity)
                    .frame(width: 360)
                Rectangle()
                    .fill(NoteFlowColors.borderSubtle)
                    .frame(width: 1)
                    .ignoresSafeArea()
                tabletEditor
                    .frame(maxWidth: .infinity)
            }
        }
        .background(NoteFlowColors.bgCanvas.ignoresSafeArea())
        .animation(.easeOut(duration: 0.2), value: vm.activeTab)
        .animation(.easeOut(duration: 0.2), value: vm.activeNoteId)
    }

    @ViewBuilder
    private var tabletEditor: some View {
        if let activeId = vm.activeNoteId, vm.notes.contains(where: { $0.id == activeId && $0.deletedAt == nil }) {
            NoteEditorView(
                noteId: activeId,
                vm: vm,
                showBack: false,
                onClose: { vm.activeNoteId = nil },
                onRequestUnlock: { showPinUnlock = true },
                onRequestPinSetup: requestPinSetup
            )
            .id(activeId)
            .transition(.opacity)
        } else {
            NFEmptyState(
                systemImage: "square.and.pencil",
                tint: Color(hex: vm.accentHex),
                title: "Select or create a note",
                message: "Pick a note from the list or start a fresh one.",
                actionTitle: "New note",
                action: { openNew(locked: false) }
            )
            .padding(24)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(NoteFlowColors.bgCanvas.ignoresSafeArea())
        }
    }

    // MARK: Shared

    @ViewBuilder
    private func tabContent(for tab: NoteFlowTab, isTablet: Bool) -> some View {
        switch tab {
        case .notes:
            NotesListView(vm: vm, isTablet: isTablet, onOpenNote: openNote)
        case .folders:
            FoldersView(vm: vm)
        case .tags:
            TagsView(vm: vm)
        case .locked:
            LockedVaultView(
                vm: vm,
                onOpenNote: openNote,
                onCreateNote: { openNew(locked: true) },
                onRequestUnlock: { showPinUnlock = true },
                onRequestPinSetup: {
                    afterPinSetup = nil
                    showPinSetup = true
                }
            )
        case .settings:
            SettingsView(vm: vm) {
                afterPinSetup = nil
                showPinSetup = true
            }
        }
    }

    private func openNote(_ id: String) {
        vm.activeNoteId = id
        if isPhone { phoneEditorNoteId = id }
    }

    private func openNew(locked: Bool) {
        guard let created = vm.createNote(locked: locked) else { return }
        if isPhone { phoneEditorNoteId = created.id }
    }

    private func closePhoneEditor() {
        phoneEditorNoteId = nil
        vm.activeNoteId = nil
    }

    private func requestPinSetup(_ callback: @escaping () -> Void) {
        afterPinSetup = callback
        showPinSetup = true
    }
}

/// Glass toast shown at the top for sync results and errors.
struct NFBanner: View {
    let message: String
    let isError: Bool
    let onDismiss: () -> Void

    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: isError ? "exclamationmark.triangle.fill" : "checkmark.circle.fill")
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(isError ? NoteFlowColors.dangerRed : NoteFlowColors.successGreen)
            Text(message)
                .font(.noteflow(13.5, weight: .semibold))
                .foregroundStyle(NoteFlowColors.ink)
                .lineLimit(2)
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 11)
        .noteflowGlass(RoundedRectangle(cornerRadius: NFRadius.lg, style: .continuous))
        .padding(.horizontal, 16)
        .padding(.top, 6)
        .onTapGesture(perform: onDismiss)
        .task {
            try? await Task.sleep(nanoseconds: 2_800_000_000)
            onDismiss()
        }
    }
}
