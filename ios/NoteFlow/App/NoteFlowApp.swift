import SwiftUI

@main
struct NoteFlowApp: App {
    @StateObject private var vm = NoteFlowViewModel()

    var body: some Scene {
        WindowGroup {
            NoteFlowRootShell(vm: vm)
                .font(.noteflow(15))
                .preferredColorScheme(vm.themeMode.colorScheme)
                .tint(Color(hex: vm.accentHex))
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

    private var lockedBadge: Int {
        (!vm.pinUnlocked && !vm.lockedNotes.isEmpty) ? vm.lockedNotes.count : 0
    }

    var body: some View {
        let accent = Color(hex: vm.accentHex)
        ZStack(alignment: .top) {
            if !vm.isAuthenticated {
                AuthView(vm: vm)
            } else if horizontalSizeClass == .regular {
                // iPad Adaptive NavigationSplitView matching Sanka
                NavigationSplitView {
                    List(NoteFlowTab.allCases, selection: Binding(
                        get: { Optional(vm.activeTab) },
                        set: { if let t = $0 { vm.activeTab = t } }
                    )) { tab in
                        Label(tab.rawValue, systemImage: vm.activeTab == tab ? tab.symbol : tab.outlinedSymbol)
                            .badge(tab == .locked ? lockedBadge : 0)
                            .tag(tab)
                    }
                    .navigationTitle("NoteFlow")
                    .toolbar {
                        ToolbarItem(placement: .topBarTrailing) {
                            Button {
                                _ = vm.createNote()
                            } label: {
                                Image(systemName: "plus")
                            }
                        }
                    }
                } content: {
                    tabContent(for: vm.activeTab, isTablet: true) { id in
                        vm.activeNoteId = id
                    }
                } detail: {
                    if let activeId = vm.activeNoteId, vm.notes.contains(where: { $0.id == activeId && $0.deletedAt == nil }) {
                        NoteEditorView(
                            noteId: activeId,
                            vm: vm,
                            onRequestUnlock: { showPinUnlock = true },
                            onRequestPinSetup: { cb in
                                afterPinSetup = cb
                                showPinSetup = true
                            }
                        )
                    } else {
                        ContentUnavailableView("Select or create a note", systemImage: "square.and.pencil")
                    }
                }
                .tint(accent)
            } else {
                // Native SwiftUI TabView with iOS 26 Liquid Glass / frosted ultraThinMaterial & scroll-to-minimize (Sanka pattern)
                TabView(selection: Binding(
                    get: { vm.activeTab },
                    set: { tab in
                        if tab != vm.activeTab { NoteFlowHaptics.tick() }
                        vm.activeTab = tab
                    }
                )) {
                    ForEach(NoteFlowTab.allCases) { tab in
                        NavigationStack {
                            tabContent(for: tab, isTablet: false) { id in
                                vm.activeNoteId = id
                                phoneEditorNoteId = id
                            }
                            .navigationDestination(item: Binding(
                                get: { vm.activeTab == tab ? phoneEditorNoteId : nil },
                                set: { if vm.activeTab == tab { phoneEditorNoteId = $0 } }
                            )) { noteId in
                                NoteEditorView(
                                    noteId: noteId,
                                    vm: vm,
                                    onRequestUnlock: { showPinUnlock = true },
                                    onRequestPinSetup: { cb in
                                        afterPinSetup = cb
                                        showPinSetup = true
                                    }
                                )
                            }
                            .toolbar(.hidden, for: .navigationBar)
                        }
                        .tabItem {
                            Label(tab.rawValue, systemImage: vm.activeTab == tab ? tab.symbol : tab.outlinedSymbol)
                        }
                        .badge(tab == .locked ? lockedBadge : 0)
                        .tag(tab)
                    }
                }
                .tint(accent)
                .noteflowTabBarMinimizeOnScroll()
            }

            if let msg = vm.errorMessage ?? vm.bannerMessage {
                let isErr = vm.errorMessage != nil
                HStack(spacing: 8) {
                    Image(systemName: isErr ? "exclamationmark.triangle.fill" : "checkmark.circle.fill")
                    Text(msg).font(.noteflow(13, weight: .semibold))
                }
                .foregroundStyle(.white)
                .padding(.horizontal, 14)
                .padding(.vertical, 10)
                .background(isErr ? NoteFlowColors.dangerRed : accent, in: Capsule())
                .shadow(color: .black.opacity(0.20), radius: 8, y: 4)
                .padding(.top, 12)
                .onTapGesture {
                    vm.errorMessage = nil
                    vm.bannerMessage = nil
                }
                .task(id: msg) {
                    try? await Task.sleep(nanoseconds: 2_800_000_000)
                    vm.errorMessage = nil
                    vm.bannerMessage = nil
                }
            }
        }
        .sheet(isPresented: $showPinUnlock) {
            PinSheetView(isSetup: false, expectedLength: vm.pinCodeLength ?? 4, accentHex: vm.accentHex) { pin in
                vm.unlockWithPin(pin)
            }
            .presentationDetents([.medium])
        }
        .sheet(isPresented: $showPinSetup) {
            PinSheetView(isSetup: true, expectedLength: vm.pinCodeLength ?? 4, accentHex: vm.accentHex) { pin in
                let ok = await vm.setPinCode(pin)
                if ok { afterPinSetup?(); afterPinSetup = nil }
                return ok
            }
            .presentationDetents([.medium])
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .background {
                vm.onBackground()
            } else if phase == .active && vm.isAuthenticated {
                Task { await vm.syncNow() }
            }
        }
    }

    @ViewBuilder
    private func tabContent(for tab: NoteFlowTab, isTablet: Bool, onOpenNote: @escaping (String) -> Void) -> some View {
        switch tab {
        case .notes:
            NotesListView(vm: vm, isTablet: isTablet, onOpenNote: onOpenNote)
        case .folders:
            FoldersView(vm: vm)
        case .tags:
            TagsView(vm: vm)
        case .locked:
            LockedVaultView(
                vm: vm,
                onOpenNote: onOpenNote,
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
}
