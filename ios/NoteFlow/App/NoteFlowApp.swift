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
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @State private var notesPath: [String] = []
    @State private var lockedPath: [String] = []
    @State private var showPinUnlock = false
    @State private var showPinSetup = false
    @State private var afterPinSetup: (() -> Void)?
    @State private var tabTransition = NFTabTransition(tab: .notes, offset: 0, serial: 0)
    @State private var tabEpochs: [NoteFlowTab: Int] = [:]

    private var isPhone: Bool { horizontalSizeClass != .regular }

    private var tabSelection: Binding<NoteFlowTab> {
        Binding(
            get: { vm.activeTab },
            set: { tab in
                if tab != vm.activeTab {
                    NFKeyboard.dismiss()
                    NoteFlowHaptics.tick()
                    prepareTabChange(from: vm.activeTab, to: tab)
                }
                vm.activeTab = tab
            }
        )
    }

    /// Records the slide direction and bumps the incoming tab's reveal epoch before the switch renders.
    private func prepareTabChange(from old: NoteFlowTab, to new: NoteFlowTab) {
        guard old != new else { return }
        tabTransition = NFTabTransition(
            tab: new,
            offset: NFMotion.tabSlideOffset(from: old, to: new),
            serial: tabTransition.serial + 1
        )
        tabEpochs[new, default: 0] += 1
    }

    private func badgeCount(_ tab: NoteFlowTab) -> Int {
        tab == .locked && !vm.pinUnlocked ? vm.lockedNotes.count : 0
    }

    var body: some View {
        let accent = Color(hex: vm.accentHex)
        let bannerText: String? = vm.isAuthenticated ? (vm.errorMessage ?? vm.bannerMessage) : vm.bannerMessage

        ZStack(alignment: .top) {
            Group {
                if !vm.isAuthenticated {
                    AuthView(vm: vm)
                        .transition(reduceMotion ? .opacity : .opacity.combined(with: .scale(scale: 0.98)))
                } else if isPhone {
                    phoneShell
                        .transition(.opacity)
                } else {
                    tabletShell
                        .transition(.opacity)
                }
            }

            if let message = bannerText {
                NFBanner(message: message, isError: vm.isAuthenticated && vm.errorMessage != nil, accent: accent) {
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
        .nfDismissKeyboardOnTap()
        .animation(.spring(response: 0.32, dampingFraction: 0.85), value: bannerText)
        .animation(.easeInOut(duration: 0.25), value: vm.isAuthenticated)
        .sheet(isPresented: $showPinUnlock) {
            PinSheetView(isSetup: false, expectedLength: vm.pinCodeLength ?? 4) { pin in
                vm.unlockWithPin(pin)
            }
            .environment(\.nfAccent, accent)
            .tint(accent)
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
            .tint(accent)
        }
        .onChange(of: notesPath) { _, path in
            if isPhone && path.isEmpty && lockedPath.isEmpty { vm.activeNoteId = nil }
        }
        .onChange(of: lockedPath) { _, path in
            if isPhone && path.isEmpty && notesPath.isEmpty { vm.activeNoteId = nil }
        }
        .onChange(of: vm.activeSectionId) { _, _ in notesPath = [] }
        .onChange(of: vm.activeTag) { _, _ in notesPath = [] }
        .onChange(of: vm.activeTab) { old, new in
            NFKeyboard.dismiss()
            // Programmatic switches (opening a folder or tag, new note) animate too.
            if tabTransition.tab != new { prepareTabChange(from: old, to: new) }
        }
        .onChange(of: vm.isAuthenticated) { _, signedIn in
            if !signedIn {
                notesPath = []
                lockedPath = []
            }
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .background {
                vm.onBackground()
            } else if phase == .active {
                vm.onForeground()
            }
        }
    }

    // MARK: Phone: native TabView (Liquid Glass tab bar on iOS 26+) with a stack per tab

    private var phoneShell: some View {
        TabView(selection: tabSelection) {
            ForEach(NoteFlowTab.allCases) { tab in
                phoneTab(tab)
                    .nfTabEntrance(tab, transition: tabTransition)
                    .environment(\.nfRevealEpoch, tabEpochs[tab] ?? 0)
                    .tabItem {
                        Label(tab.rawValue, systemImage: tab.outlinedSymbol)
                    }
                    .badge(badgeCount(tab))
                    .tag(tab)
            }
        }
        .noteflowTabBarMinimizeOnScroll()
    }

    @ViewBuilder
    private func phoneTab(_ tab: NoteFlowTab) -> some View {
        switch tab {
        case .notes:
            NavigationStack(path: $notesPath) {
                NotesListView(vm: vm, isTablet: false, onOpenNote: { openNote($0, locked: false) }, onNewNote: { newNote(locked: false) })
                    .navigationTitle("Notes")
                    .toolbar(.hidden, for: .navigationBar)
                    .navigationDestination(for: String.self) { id in
                        editor(for: id, isTablet: false)
                    }
            }
        case .folders:
            NavigationStack {
                FoldersView(vm: vm)
                    .navigationTitle("Folders")
                    .toolbar(.hidden, for: .navigationBar)
            }
        case .tags:
            NavigationStack {
                TagsView(vm: vm)
                    .navigationTitle("Tags")
                    .toolbar(.hidden, for: .navigationBar)
            }
        case .locked:
            NavigationStack(path: $lockedPath) {
                lockedVault(isTablet: false)
                    .navigationTitle("Locked")
                    .toolbar(.hidden, for: .navigationBar)
                    .navigationDestination(for: String.self) { id in
                        editor(for: id, isTablet: false)
                    }
            }
        case .settings:
            NavigationStack {
                settings
                    .navigationTitle("Settings")
                    .toolbar(.hidden, for: .navigationBar)
            }
        }
    }

    // MARK: iPad: NavigationSplitView (sidebar · list · editor)

    @ViewBuilder
    private var tabletShell: some View {
        if vm.activeTab == .notes || vm.activeTab == .locked {
            NavigationSplitView {
                sidebar
            } content: {
                tabletList
                    .toolbar(.hidden, for: .navigationBar)
                    .navigationSplitViewColumnWidth(min: 320, ideal: listPaneWidth, max: 640)
            } detail: {
                NavigationStack {
                    tabletEditor
                }
            }
            .navigationSplitViewStyle(.balanced)
            .animation(.spring(response: 0.4, dampingFraction: 0.86), value: listPaneWidth)
        } else {
            NavigationSplitView {
                sidebar
            } detail: {
                NavigationStack {
                    tabletSecondary
                        .toolbar(.hidden, for: .navigationBar)
                }
            }
        }
    }

    private var listPaneWidth: CGFloat {
        vm.activeTab == .notes ? vm.notesLayout.paneWidth : 360
    }

    private var sidebarSelection: Binding<NoteFlowTab?> {
        Binding(
            get: { Optional(vm.activeTab) },
            set: { tab in
                guard let tab, tab != vm.activeTab else { return }
                NoteFlowHaptics.tick()
                prepareTabChange(from: vm.activeTab, to: tab)
                vm.activeTab = tab
            }
        )
    }

    private var sidebar: some View {
        List(NoteFlowTab.allCases, id: \.self, selection: sidebarSelection) { tab in
            Label(tab.rawValue, systemImage: tab.outlinedSymbol)
                .badge(badgeCount(tab))
        }
        .navigationTitle("NoteFlow")
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Button {
                    NoteFlowHaptics.tap()
                    newNote(locked: vm.activeTab == .locked && vm.pinUnlocked)
                } label: {
                    Image(systemName: "square.and.pencil")
                }
                .accessibilityLabel("New note")
            }
        }
    }

    @ViewBuilder
    private var tabletList: some View {
        if vm.activeTab == .locked {
            lockedVault(isTablet: true)
                .nfEntrance(offset: CGSize(width: tabTransition.offset, height: 0))
                .environment(\.nfRevealEpoch, tabEpochs[.locked] ?? 0)
        } else {
            NotesListView(vm: vm, isTablet: true, onOpenNote: { openNote($0, locked: false) }, onNewNote: { newNote(locked: false) })
                .nfEntrance(offset: CGSize(width: tabTransition.offset, height: 0))
                .environment(\.nfRevealEpoch, tabEpochs[.notes] ?? 0)
        }
    }

    @ViewBuilder
    private var tabletSecondary: some View {
        Group {
            switch vm.activeTab {
            case .folders:
                FoldersView(vm: vm)
            case .tags:
                TagsView(vm: vm)
            default:
                settings
            }
        }
        .id(vm.activeTab)
        .nfEntrance(offset: CGSize(width: tabTransition.offset, height: 0))
        .environment(\.nfRevealEpoch, tabEpochs[vm.activeTab] ?? 0)
    }

    @ViewBuilder
    private var tabletEditor: some View {
        if let activeId = vm.activeNoteId, vm.notes.contains(where: { $0.id == activeId && $0.deletedAt == nil }) {
            editor(for: activeId, isTablet: true)
                .id(activeId)
                .nfEntrance(offset: CGSize(width: 0, height: 12), animation: NFMotion.standardEnter)
        } else {
            NFEmptyState(
                systemImage: "square.and.pencil",
                tint: Color(hex: vm.accentHex),
                title: "Select or create a note",
                message: "Pick a note from the list or start a fresh one.",
                actionTitle: "New note",
                action: { newNote(locked: false) }
            )
            .padding(24)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(NoteFlowColors.bgCanvas.ignoresSafeArea())
            .toolbar(.hidden, for: .navigationBar)
        }
    }

    // MARK: Shared builders

    private func editor(for id: String, isTablet: Bool) -> some View {
        NoteEditorView(
            noteId: id,
            vm: vm,
            isTablet: isTablet,
            onClose: { closeEditor(id) },
            onRequestUnlock: { showPinUnlock = true },
            onRequestPinSetup: requestPinSetup
        )
    }

    private func lockedVault(isTablet: Bool) -> some View {
        LockedVaultView(
            vm: vm,
            isTablet: isTablet,
            onOpenNote: { openNote($0, locked: true) },
            onCreateNote: { newNote(locked: true) },
            onRequestUnlock: { showPinUnlock = true },
            onRequestPinSetup: {
                afterPinSetup = nil
                showPinSetup = true
            }
        )
    }

    private var settings: some View {
        SettingsView(vm: vm) {
            afterPinSetup = nil
            showPinSetup = true
        }
    }

    private func openNote(_ id: String, locked: Bool) {
        vm.activeNoteId = id
        guard isPhone else { return }
        if locked || vm.activeTab == .locked {
            lockedPath = [id]
        } else {
            notesPath = [id]
        }
    }

    private func newNote(locked: Bool) {
        guard let created = vm.createNote(locked: locked) else { return }
        guard isPhone else { return }
        if locked {
            lockedPath = [created.id]
        } else {
            if vm.activeTab != .notes { vm.activeTab = .notes }
            notesPath = [created.id]
        }
    }

    private func closeEditor(_ id: String) {
        if let index = notesPath.firstIndex(of: id) { notesPath.removeSubrange(index...) }
        if let index = lockedPath.firstIndex(of: id) { lockedPath.removeSubrange(index...) }
        if vm.activeNoteId == id { vm.activeNoteId = nil }
    }

    private func requestPinSetup(_ callback: @escaping () -> Void) {
        afterPinSetup = callback
        showPinSetup = true
    }
}

/// Sanka-style capsule banner for sync results and errors.
struct NFBanner: View {
    let message: String
    let isError: Bool
    let accent: Color
    let onDismiss: () -> Void

    var body: some View {
        HStack(spacing: 8) {
            Image(systemName: isError ? "exclamationmark.triangle.fill" : "checkmark.circle.fill")
            Text(message)
                .font(.noteflow(13, weight: .semibold))
                .lineLimit(2)
        }
        .foregroundStyle(.white)
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
        .background(isError ? NoteFlowColors.dangerRed : accent, in: Capsule())
        .shadow(color: .black.opacity(0.20), radius: 8, y: 4)
        .padding(.horizontal, 20)
        .padding(.top, 8)
        .onTapGesture(perform: onDismiss)
        .task(id: message) {
            try? await Task.sleep(nanoseconds: 3_000_000_000)
            guard !Task.isCancelled else { return }
            onDismiss()
        }
        .accessibilityAddTraits(.isStaticText)
    }
}
