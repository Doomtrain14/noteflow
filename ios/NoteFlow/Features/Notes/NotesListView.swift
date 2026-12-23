import SwiftUI

// MARK: - Notes list

struct NotesListView: View {
    @ObservedObject var vm: NoteFlowViewModel
    let isTablet: Bool
    var onOpenNote: (String) -> Void
    var onNewNote: () -> Void

    @State private var headerCollapsed = false
    @State private var contentScrolled = false
    @State private var expandedHeaderHeight: CGFloat = 0
    @State private var collapsedGroups: Set<String> = []

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.nfAccent) private var accent

    private var heading: String {
        if let section = vm.sections.first(where: { $0.id == vm.activeSectionId }) { return section.name }
        if let tag = vm.activeTag { return "#\(tag)" }
        if vm.quickFilter == .trash { return "Trash" }
        return "Notes"
    }

    private var springAnimation: Animation { .spring(response: 0.4, dampingFraction: 0.86) }

    /// Scroll tracking (collapse + chrome) needs iOS 18; on iOS 17 the header keeps its bar background.
    private static var tracksScrolling: Bool {
        if #available(iOS 18.0, *) { return true }
        return false
    }

    var body: some View {
        let groups = vm.noteGroups
        let count = vm.filteredNotes.count
        let total = vm.quickFilter == .trash ? vm.trashedNotes.count : vm.activeNotes.count

        // The header floats over the scroll view; a fixed top inset (the expanded header height) keeps
        // the scroll view's frame stable while the header collapses, so content just slides under it.
        ZStack(alignment: .top) {
            Group {
                if count == 0 {
                    emptyContent
                } else {
                    listContent(groups)
                }
            }
            .safeAreaInset(edge: .top, spacing: 0) {
                Color.clear.frame(height: expandedHeaderHeight)
            }

            header(count: count, total: total)
                .background {
                    GeometryReader { geo in
                        Color.clear.preference(key: NFHeaderHeightKey.self, value: geo.size.height)
                    }
                }
        }
        .onPreferenceChange(NFHeaderHeightKey.self) { height in
            guard !headerCollapsed, height > expandedHeaderHeight + 0.5 else { return }
            expandedHeaderHeight = height
        }
        .onChange(of: count == 0) { _, empty in
            guard empty else { return }
            withAnimation(.spring(response: 0.35, dampingFraction: 0.86)) {
                headerCollapsed = false
                contentScrolled = false
            }
        }
        .background(NoteFlowColors.bgCanvas.ignoresSafeArea())
    }

    // MARK: Header

    private func header(count: Int, total: Int) -> some View {
        let chrome = headerCollapsed || contentScrolled || !Self.tracksScrolling
        return VStack(alignment: .leading, spacing: 12) {
            if !headerCollapsed {
                titleRow(count: count, total: total)
                    .transition(.opacity.combined(with: .offset(y: -12)))
            }
            actionRow
            if !headerCollapsed {
                filterRow
                    .transition(.opacity.combined(with: .offset(y: -12)))
            }
        }
        .padding(.horizontal, 16)
        .padding(.top, headerCollapsed ? 6 : 8)
        .padding(.bottom, 10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background {
            ZStack(alignment: .bottom) {
                Rectangle().fill(.bar)
                Rectangle().fill(NoteFlowColors.borderSubtle).frame(height: 1)
            }
            .opacity(chrome ? 1 : 0)
            .ignoresSafeArea(edges: .top)
        }
        .animation(.spring(response: 0.35, dampingFraction: 0.86), value: headerCollapsed)
        .animation(.easeOut(duration: 0.2), value: chrome)
    }

    private func titleRow(count: Int, total: Int) -> some View {
        let noun = total == 1 ? "note" : "notes"
        let subtitle = count == total ? "\(total) \(noun)" : "\(count) of \(total) \(noun)"
        return HStack(alignment: .center, spacing: 10) {
            VStack(alignment: .leading, spacing: 2) {
                Text(heading)
                    .font(.noteflow(28, weight: .bold))
                    .foregroundStyle(NoteFlowColors.ink)
                    .lineLimit(1)
                Text(subtitle)
                    .font(.noteflow(13, weight: .medium))
                    .foregroundStyle(NoteFlowColors.muted)
                    .lineLimit(1)
            }
            Spacer(minLength: 8)
            if vm.isOffline || vm.pendingOpsCount > 0 {
                NFChip(
                    text: vm.pendingOpsCount > 0 ? "\(vm.pendingOpsCount) queued" : "Offline",
                    systemImage: "icloud.slash",
                    tint: NoteFlowColors.warningAmber
                )
                .transition(.opacity.combined(with: .scale(scale: 0.9)))
            }
            layoutMenu
        }
    }

    private var actionRow: some View {
        HStack(spacing: 10) {
            Button {
                NoteFlowHaptics.tap()
                onNewNote()
            } label: {
                Image(systemName: "plus")
                    .font(.system(size: 18, weight: .bold))
                    .foregroundStyle(Color.white)
                    .frame(width: 24, height: 28)
            }
            .nfHeaderButton(prominent: true)
            .accessibilityLabel("New note")
            .accessibilityIdentifier("newNote")

            NFTextField(
                placeholder: "Search notes",
                text: $vm.searchQuery,
                systemImage: "magnifyingglass",
                clearable: true,
                identifier: "searchField"
            )

            sortMenu
        }
    }

    private func setLayout(_ value: NotesLayout) {
        guard value != vm.notesLayout else { return }
        NoteFlowHaptics.tick()
        withAnimation(springAnimation) { vm.notesLayout = value }
    }

    private func setGrouping(_ value: NotesGrouping) {
        guard value != vm.notesGrouping else { return }
        NoteFlowHaptics.tick()
        withAnimation(springAnimation) {
            collapsedGroups = []
            vm.notesGrouping = value
        }
    }

    private func setSort(_ value: SortOrder) {
        guard value != vm.sortOrder else { return }
        NoteFlowHaptics.tick()
        withAnimation(springAnimation) { vm.sortOrder = value }
    }

    /// Menu toggles render with the native checkmark and keep the section titles visible.
    private func choice(_ isOn: Bool, select: @escaping () -> Void) -> Binding<Bool> {
        Binding(get: { isOn }, set: { on in if on { select() } })
    }

    private var layoutMenu: some View {
        Menu {
            Section("Layout") {
                ForEach(NotesLayout.allCases) { layout in
                    Toggle(isOn: choice(vm.notesLayout == layout) { setLayout(layout) }) {
                        Label(layout.title, systemImage: layout.symbol)
                    }
                }
            }
            Section("Group by") {
                ForEach(NotesGrouping.allCases) { grouping in
                    Toggle(isOn: choice(vm.notesGrouping == grouping) { setGrouping(grouping) }) {
                        Label(grouping.title, systemImage: grouping.symbol)
                    }
                }
            }
        } label: {
            Image(systemName: vm.notesLayout.symbol)
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(NoteFlowColors.ink)
                .frame(width: 24, height: 28)
                .contentTransition(.symbolEffect(.replace))
        }
        .nfHeaderButton()
        .accessibilityLabel("Layout and grouping")
        .accessibilityIdentifier("layoutMenu")
    }

    private var sortMenu: some View {
        Menu {
            Section("Sort by") {
                ForEach(SortOrder.allCases) { order in
                    Toggle(isOn: choice(vm.sortOrder == order) { setSort(order) }) {
                        Label(order.title, systemImage: order.symbol)
                    }
                }
            }
        } label: {
            Image(systemName: "arrow.up.arrow.down")
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(NoteFlowColors.ink)
                .frame(width: 24, height: 28)
        }
        .nfHeaderButton()
        .accessibilityLabel("Sort notes")
        .accessibilityIdentifier("sortMenu")
    }

    private func filterIcon(_ filter: QuickFilter) -> String? {
        switch filter {
        case .all: return nil
        case .pinned: return "pin"
        case .checklists: return "checklist"
        case .attachments: return "paperclip"
        case .trash: return "trash"
        }
    }

    private var filterRow: some View {
        let hasScopedFilter = vm.activeSectionId != nil || vm.activeTag != nil
        return ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                if hasScopedFilter {
                    NFFilterChip(text: "Clear filter", systemImage: "xmark") {
                        NoteFlowHaptics.tick()
                        withAnimation(springAnimation) {
                            vm.activeSectionId = nil
                            vm.activeTag = nil
                        }
                    }
                }
                ForEach(QuickFilter.allCases) { filter in
                    let trashCount = vm.trashedNotes.count
                    let label = (filter == .trash && trashCount > 0) ? "Trash (\(trashCount))" : filter.rawValue
                    NFFilterChip(text: label, systemImage: filterIcon(filter), active: vm.quickFilter == filter) {
                        NoteFlowHaptics.tick()
                        withAnimation(springAnimation) { vm.quickFilter = filter }
                    }
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 1)
        }
        .padding(.horizontal, -16)
    }

    // MARK: Content

    private var cardContext: NoteCardContext {
        NoteCardContext(
            sections: vm.sections,
            dark: colorScheme == .dark,
            vaultUnlocked: vm.pinUnlocked,
            isTrash: vm.quickFilter == .trash,
            accent: accent,
            selectedId: isTablet ? vm.activeNoteId : nil,
            resolveURL: vm.api.resolveFileURL,
            onRestore: { id in vm.restoreNote(id) },
            onDelete: { id in vm.permanentlyDeleteNote(id) }
        )
    }

    private func refresh() async {
        // Unstructured so SwiftUI cancelling the refresh task can't cancel the sync's requests.
        await Task { await vm.syncNow(userInitiated: true) }.value
    }

    private func listContent(_ groups: [NoteGroup]) -> some View {
        let layout = vm.notesLayout
        let grouped = vm.notesGrouping != .none
        let context = cardContext
        let identity = "\(layout.rawValue)-\(vm.notesGrouping.rawValue)-\(vm.sortOrder.rawValue)"
        return ScrollView {
            LazyVStack(alignment: .leading, spacing: layout == .timeline ? 0 : 14) {
                ForEach(groups) { group in
                    NotesGroupSection(
                        group: group,
                        layout: layout,
                        sort: vm.sortOrder,
                        showHeader: grouped,
                        collapsed: collapsedGroups.contains(group.id),
                        context: context,
                        onToggle: { toggleGroup(group.id) },
                        onOpen: onOpenNote
                    )
                }
            }
            .background(alignment: .topLeading) {
                if layout == .timeline {
                    Rectangle()
                        .fill(NoteFlowColors.borderStrong)
                        .frame(width: 2)
                        .padding(.leading, 9)
                        .padding(.vertical, 10)
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 6)
            .padding(.bottom, 28)
            .id(identity)
            .transition(.opacity)
            .animation(springAnimation, value: collapsedGroups)
            .animation(springAnimation, value: groups.map(\.id))
        }
        .scrollDismissesKeyboard(.interactively)
        .refreshable { await refresh() }
        .nfCollapseOnScroll($headerCollapsed, scrolled: $contentScrolled)
    }

    private func toggleGroup(_ id: String) {
        NoteFlowHaptics.tick()
        withAnimation(springAnimation) {
            if collapsedGroups.contains(id) {
                collapsedGroups.remove(id)
            } else {
                collapsedGroups.insert(id)
            }
        }
    }

    private var emptyContent: some View {
        ScrollView {
            emptyState
                .padding(.horizontal, 24)
                .padding(.top, 48)
                .frame(maxWidth: .infinity)
        }
        .refreshable { await refresh() }
    }

    @ViewBuilder
    private var emptyState: some View {
        if vm.quickFilter == .trash {
            NFEmptyState(systemImage: "trash", tint: NoteFlowColors.muted, title: "Trash is empty", message: "Deleted notes stay here until you remove them for good.")
        } else if !vm.searchQuery.trimmingCharacters(in: .whitespaces).isEmpty {
            NFEmptyState(systemImage: "magnifyingglass", tint: accent, title: "No matches", message: "Try a different word, tag, or checklist item.")
        } else {
            NFEmptyState(
                systemImage: "note.text",
                tint: accent,
                title: "No notes yet",
                message: "Capture ideas, checklists, code and photos. They sync everywhere.",
                actionTitle: "New note",
                action: onNewNote
            )
        }
    }
}

// MARK: - Group section

struct NotesGroupSection: View {
    let group: NoteGroup
    let layout: NotesLayout
    let sort: SortOrder
    let showHeader: Bool
    let collapsed: Bool
    let context: NoteCardContext
    let onToggle: () -> Void
    let onOpen: (String) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: layout == .timeline ? 0 : 10) {
            if showHeader {
                NoteGroupHeader(group: group, count: group.notes.count, collapsed: collapsed, pill: layout == .timeline, onToggle: onToggle)
                    .padding(.vertical, layout == .timeline ? 8 : 0)
            }
            if !collapsed {
                groupContent
                    .transition(.opacity.combined(with: .offset(y: -6)))
            }
        }
    }

    @ViewBuilder
    private var groupContent: some View {
        switch layout {
        case .list:
            LazyVStack(spacing: 10) {
                ForEach(group.notes) { note in
                    NoteCard(note: note, style: .list, context: context) { onOpen(note.id) }
                }
            }
        case .grid2:
            NotesMasonryGrid(notes: group.notes, columns: 2, style: .grid2, context: context, onOpen: onOpen)
        case .grid3:
            NotesMasonryGrid(notes: group.notes, columns: 3, style: .grid3, context: context, onOpen: onOpen)
        case .timeline:
            NotesTimeline(
                items: NoteOrganizer.timelineItems(group.notes, order: sort, daySeparators: !showHeader && sort != .title),
                sort: sort,
                context: context,
                onOpen: onOpen
            )
        }
    }
}

// MARK: - Masonry grid

struct NotesMasonryGrid: View {
    let notes: [Note]
    let columns: Int
    let style: NoteCardStyle
    let context: NoteCardContext
    let onOpen: (String) -> Void

    private func estimate(_ note: Note) -> Double {
        let lockedHidden = note.isLocked && !context.vaultUnlocked
        let charsPerLine: Double = columns == 2 ? 24 : 14
        let maxLines: Double = columns == 2 ? 5 : 3
        var height: Double = 64
        if !lockedHidden {
            let length = Double(note.plainTextSummary.count)
            height += min(maxLines, (length / charsPerLine).rounded(.up)) * 17
            if note.firstPhotoUrl != nil { height += columns == 2 ? 110 : 70 }
            if note.checklistProgress.total > 0 || (columns == 2 && !note.tags.isEmpty) { height += 28 }
        } else {
            height += 40
        }
        if Double(NoteOrganizer.displayTitle(note).count) > charsPerLine * 0.9 { height += 18 }
        return height
    }

    var body: some View {
        let distributed: [[Note]] = NoteOrganizer.masonry(notes, columns: columns) { note in estimate(note) }
        HStack(alignment: .top, spacing: 10) {
            ForEach(0..<distributed.count, id: \.self) { index in
                LazyVStack(spacing: 10) {
                    ForEach(distributed[index]) { note in
                        NoteCard(note: note, style: style, context: context) { onOpen(note.id) }
                    }
                }
                .frame(maxWidth: .infinity, alignment: .top)
            }
        }
    }
}

// MARK: - Timeline

struct NotesTimeline: View {
    let items: [NoteTimelineItem]
    let sort: SortOrder
    let context: NoteCardContext
    let onOpen: (String) -> Void

    var body: some View {
        LazyVStack(alignment: .leading, spacing: 0) {
            ForEach(items) { item in
                row(item)
            }
        }
    }

    @ViewBuilder
    private func row(_ item: NoteTimelineItem) -> some View {
        switch item.kind {
        case .separator(let title):
            Text(title)
                .font(.noteflow(12, weight: .semibold))
                .foregroundStyle(NoteFlowColors.muted)
                .padding(.horizontal, 10)
                .frame(height: 24)
                .background(Capsule().fill(NoteFlowColors.bgElevated))
                .overlay(Capsule().strokeBorder(NoteFlowColors.borderSubtle, lineWidth: 1))
                .padding(.top, 6)
                .padding(.bottom, 10)
        case .note(let note):
            TimelineNoteRow(note: note, sort: sort, context: context) { onOpen(note.id) }
        }
    }
}

struct TimelineNoteRow: View {
    let note: Note
    let sort: SortOrder
    let context: NoteCardContext
    let onTap: () -> Void

    var body: some View {
        let date: Date? = NoteOrganizer.sortDate(note, order: sort)
        HStack(alignment: .top, spacing: 10) {
            TimelineNode(note: note, accent: context.accent)
                .frame(width: 20)
                .padding(.top, 1)
            VStack(alignment: .leading, spacing: 6) {
                if let date {
                    Text(NFTime.timelineCaption(date))
                        .font(.noteflow(11.5, weight: .semibold))
                        .foregroundStyle(NoteFlowColors.muted)
                        .lineLimit(1)
                }
                NoteCard(note: note, style: .timeline, context: context, onTap: onTap)
            }
        }
        .padding(.bottom, 14)
    }
}

struct TimelineNode: View {
    let note: Note
    let accent: Color

    var body: some View {
        let color: Color = note.color == "default" ? accent : NoteFlowColors.swatch(note.color)
        ZStack {
            if note.isPinned {
                Circle().fill(NoteFlowColors.bgCanvas).frame(width: 22, height: 22)
                Circle().fill(color).frame(width: 16, height: 16)
                Image(systemName: "pin.fill")
                    .font(.system(size: 8, weight: .bold))
                    .foregroundStyle(Color.white)
            } else {
                Circle().fill(NoteFlowColors.bgCanvas).frame(width: 18, height: 18)
                Circle().fill(color).frame(width: 12, height: 12)
            }
        }
        .frame(width: 22, height: 22)
        .accessibilityHidden(true)
    }
}
